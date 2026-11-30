package net.yukulab.colorprogress.boss

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.network.chat.Component
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerBossEvent
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.BossEvent
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.GameType
import net.minecraft.world.level.Level
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.MOD_ID
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.network.payload.BossAppearanceS2CPayload
import net.yukulab.colorprogress.registry.ModEntities
import kotlin.math.sin

class GontaroEntity(type: EntityType<out GontaroEntity>, level: Level) : Mob(type, level) {
    val bossEvent: ServerBossEvent? by lazy {
        if (level is ServerLevel) {
            object : ServerBossEvent(
                uuid,
                Component.translatable("boss.colorprogress.gontaro"),
                barColor(BossPhase.entries[getSyncedPhase() - 1]),
                BossEvent.BossBarOverlay.PROGRESS,
            ) {
                override fun addPlayer(player: ServerPlayer) {
                    // Install the color before vanilla exposes the bar, even outside entity tracking range.
                    if (player !in players) ServerPlayNetworking.send(player, BossAppearanceS2CPayload(id, getSyncedPhase()))
                    super.addPlayer(player)
                }

                override fun removePlayer(player: ServerPlayer) {
                    val subscribed = player in players
                    super.removePlayer(player)
                    if (subscribed) ServerPlayNetworking.send(player, BossAppearanceS2CPayload(id, 0))
                }
            }
        } else {
            null
        }
    }
    private var previousHoverOffset = 0.0

    init {
        setNoGravity(true)
        setPersistenceRequired()
    }

    override fun registerGoals() = Unit

    // The arena boss must stay tracked/ticking regardless of chunk tickets so that
    // allEntities/getEntity see it the moment it is spawned with a cold arena chunk.
    override fun isAlwaysTicking(): Boolean = ModBossDimension.isArena(level())

    override fun defineSynchedData(builder: SynchedEntityData.Builder) {
        super.defineSynchedData(builder)
        builder.define(PHASE, 1)
        builder.define(BARRIER_ACTIVE, false)
    }

    fun getSyncedPhase(): Int = entityData.get(PHASE)

    fun setBarrierActive(active: Boolean) {
        entityData.set(BARRIER_ACTIVE, active)
    }

    fun isBarrierActive(): Boolean = entityData.get(BARRIER_ACTIVE)

    fun fireBreathAt(target: Player): GontaroBreathEntity? {
        val server = level() as? ServerLevel ?: return null
        val phase = BossPhase.entries[getSyncedPhase() - 1]
        if (!isAlive || phase.breathEffect == null || !target.isAlive ||
            target.level() !== server || target.gameMode() != GameType.SURVIVAL
        ) {
            return null
        }
        val breath = GontaroBreathEntity(ModEntities.GONTARO_BREATH, server)
        breath.phase = phase
        breath.owner = this
        // The orbiting brush replaces the mouth as the breath source; there is always exactly one.
        val brush = server.allEntities.filterIsInstance<GontaroBrushEntity>().firstOrNull { it.isAlive }
        val origin = brush?.position() ?: Vec3(x, eyeY, z)
        breath.setPos(origin.x, origin.y, origin.z)
        val direction = target.position().add(0.0, target.bbHeight / 2.0, 0.0).subtract(breath.position())
        breath.shoot(direction.x, direction.y, direction.z, 2.4f, 0f)
        return if (server.addFreshEntity(breath)) {
            server.playSound(
                null,
                origin.x,
                origin.y,
                origin.z,
                SoundEvents.BUCKET_FILL,
                SoundSource.HOSTILE,
                2.0f,
                1.2f,
            )
            breath
        } else {
            null
        }
    }

    fun fireBreathAtNearestSurvivalPlayer(): GontaroBreathEntity? {
        val server = level() as? ServerLevel ?: return null
        if (!ModBossDimension.isArena(server)) return null
        val target = server.players().filter { it.isAlive && it.gameMode() == GameType.SURVIVAL }
            .minByOrNull { distanceToSqr(it) } ?: return null
        return fireBreathAt(target)
    }

    fun setPhase(phase: Int) {
        require(phase in 1..16) { "Boss phase must be between 1 and 16" }
        val changed = getSyncedPhase() != phase
        entityData.set(PHASE, phase)
        val event = bossEvent ?: return
        if (changed) {
            val payload = BossAppearanceS2CPayload(event.id, phase)
            event.players.forEach { ServerPlayNetworking.send(it, payload) }
        }
        event.color = barColor(BossPhase.entries[phase - 1])
    }

    override fun tick() {
        if (!level().isClientSide) deltaMovement = Vec3.ZERO
        super.tick()
        val serverLevel = level() as? ServerLevel ?: return
        if (!isAlive) return
        // Apply the difference, not sin itself: adding the full offset every tick causes drift.
        val hoverOffset = sin(tickCount / 20.0) * 0.3
        setPos(x, y + hoverOffset - previousHoverOffset, z)
        previousHoverOffset = hoverOffset
        deltaMovement = Vec3.ZERO
        faceNearestSurvivalPlayer(serverLevel.players())
        updateBossEvent(serverLevel)
    }

    fun faceNearestSurvivalPlayer(players: List<Player>) {
        val nearest = players.asSequence()
            .filter { it.isAlive && it.level() === level() && it.gameMode() == GameType.SURVIVAL }
            .minByOrNull { distanceToSqr(it) } ?: return
        lookAt(nearest, 360f, 360f)
        setYBodyRot(yRot)
        setYHeadRot(yRot)
    }

    private fun updateBossEvent(level: ServerLevel) {
        val event = bossEvent ?: return
        event.progress = (health / maxHealth).coerceIn(0f, 1f)
        // The bar belongs to an active fight only; before start, after stop and after defeat nobody sees it.
        val nearby = if (BossFightState.get(level.server).fightActive) {
            level.players().filter { !it.isRemoved && distanceToSqr(it) <= 128.0 * 128.0 }.toSet()
        } else {
            emptySet()
        }
        event.players.toList().filter { it !in nearby }.forEach(event::removePlayer)
        nearby.forEach(event::addPlayer)
    }

    override fun canBeAffected(effect: MobEffectInstance): Boolean = false

    override fun hurtServer(level: ServerLevel, source: DamageSource, damage: Float): Boolean {
        if (!ModBossDimension.isArena(level)) return super.hurtServer(level, source, damage)
        return BossFightController.hurt(this, source, damage)
    }

    override fun causeFallDamage(distance: Double, multiplier: Float, source: DamageSource): Boolean = false

    override fun removeWhenFarAway(distance: Double): Boolean = false

    override fun die(source: DamageSource) {
        bossEvent?.removeAllPlayers()
        super.die(source)
    }

    override fun remove(reason: RemovalReason) {
        bossEvent?.removeAllPlayers()
        super.remove(reason)
    }

    override fun addAdditionalSaveData(output: ValueOutput) {
        super.addAdditionalSaveData(output)
        output.putInt("GontaroPhase", getSyncedPhase())
        output.putDouble("GontaroHoverOffset", previousHoverOffset)
    }

    override fun readAdditionalSaveData(input: ValueInput) {
        super.readAdditionalSaveData(input)
        setPhase(input.getIntOr("GontaroPhase", 1).coerceIn(1, 16))
        previousHoverOffset = input.getDoubleOr("GontaroHoverOffset", 0.0)
        setNoGravity(true)
        setPersistenceRequired()
    }

    companion object {
        private val BARRIER_ACTIVE: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(GontaroEntity::class.java, EntityDataSerializers.BOOLEAN)
        private val PHASE: EntityDataAccessor<Int> = SynchedEntityData.defineId(GontaroEntity::class.java, EntityDataSerializers.INT)

        fun textureForPhase(phase: Int): Identifier {
            require(phase in 1..16)
            return Identifier.fromNamespaceAndPath(
                MOD_ID,
                if (phase == BossPhase.BLACK.number) {
                    "textures/entity/boss/gontaro_base.png"
                } else {
                    "textures/entity/boss/gontaro_phase_${BossPhase.entries[phase - 1].dye.getName()}.png"
                },
            )
        }

        // Protocol fallback only. GontaroBossBar renders the independently synced appearance.
        // The event UUID matches the entity UUID, including after loading a saved entity.
        fun barColor(phase: BossPhase): BossEvent.BossBarColor = when (phase) {
            BossPhase.GREEN, BossPhase.LIME -> BossEvent.BossBarColor.GREEN
            BossPhase.WHITE, BossPhase.GRAY, BossPhase.LIGHT_GRAY, BossPhase.BLACK -> BossEvent.BossBarColor.WHITE
            BossPhase.MAGENTA, BossPhase.PURPLE -> BossEvent.BossBarColor.PURPLE
            BossPhase.PINK -> BossEvent.BossBarColor.PINK
            BossPhase.RED -> BossEvent.BossBarColor.RED
            BossPhase.ORANGE, BossPhase.YELLOW, BossPhase.BROWN -> BossEvent.BossBarColor.YELLOW
            BossPhase.CYAN, BossPhase.LIGHT_BLUE, BossPhase.BLUE -> BossEvent.BossBarColor.BLUE
        }
    }
}
