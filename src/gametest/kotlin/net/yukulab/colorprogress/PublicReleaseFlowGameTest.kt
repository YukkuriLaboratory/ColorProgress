package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.Identifier
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.InsideBlockEffectApplier
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.dimension.DimensionType
import net.minecraft.world.level.storage.LevelResource
import net.minecraft.world.level.storage.SavedDataStorage
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.altar.AltarBlock
import net.yukulab.colorprogress.altar.AltarBlockEntity
import net.yukulab.colorprogress.altar.AltarBlockItem
import net.yukulab.colorprogress.altar.AltarMenu
import net.yukulab.colorprogress.altar.StarterAltar
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.network.UnlockSync
import net.yukulab.colorprogress.portal.ToriiStructure
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.state.ColorProgressState
import net.yukulab.colorprogress.support.BossContentGuard

/**
 * The normal course of a world, played with the real actors: the first player to join gets the one altar, places it,
 * offers the last color, and later every walk through the gate starts the fight. Each test swaps in fresh saved states
 * for the duration of one synchronous step (nothing else can interleave) and puts the originals back.
 */
class PublicReleaseFlowGameTest {
    private fun <T> withFreshWorld(server: MinecraftServer, block: (ColorProgressState, BossFightState) -> T): T {
        val storage = server.overworld().dataStorage
        val progress0 = ColorProgressState.get(server)
        val boss0 = BossFightState.get(server)
        val progress = ColorProgressState()
        val boss = BossFightState()
        storage.set(ColorProgressState.TYPE, progress)
        storage.set(BossFightState.TYPE, boss)
        try {
            return block(progress, boss)
        } finally {
            storage.set(ColorProgressState.TYPE, progress0)
            storage.set(BossFightState.TYPE, boss0)
            progress0.setDirty()
            boss0.setDirty()
        }
    }

    private fun altars(player: ServerPlayer): Int = (0 until player.inventory.containerSize).sumOf {
        player.inventory.getItem(it).let { stack -> if (stack.`is`(ModBlocks.ALTAR_ITEM)) stack.count else 0 }
    }

    private fun survivor(helper: GameTestHelper): ServerPlayer {
        @Suppress("DEPRECATION")
        val player = helper.makeMockServerPlayerInLevel()
        player.setGameMode(GameType.SURVIVAL)
        return player
    }

    @GameTest
    fun theFirstPlayerToJoinGetsTheOnlyAltar(helper: GameTestHelper) {
        val server = helper.level.server
        withFreshWorld(server) { progress, _ ->
            val first = survivor(helper)
            val second = survivor(helper)
            check(altars(first) == 1 && altars(second) == 0) { "first=${altars(first)} second=${altars(second)}" }
            check(progress.starterAltarGranted && progress.isDirty)
            // The same player coming back, and a late JOIN of the other one, hand out nothing.
            ServerPlayConnectionEvents.JOIN.invoker().onPlayReady(first.connection, ServerPlayNetworking.getSender(first), server)
            ServerPlayConnectionEvents.JOIN.invoker().onPlayReady(second.connection, ServerPlayNetworking.getSender(second), server)
            check(altars(first) == 1 && altars(second) == 0)
            val stray = helper.level.getEntitiesOfClass(ItemEntity::class.java, first.boundingBox.inflate(8.0)).count {
                it.item.`is`(ModBlocks.ALTAR_ITEM)
            }
            check(stray == 0) { "No altar item may lie around: $stray" }
        }
        helper.succeed()
    }

    @GameTest(maxTicks = 100)
    fun theStarterFlagSurvivesAFreshSavedDataStorage(helper: GameTestHelper) {
        val server = helper.level.server
        val overworld = server.overworld()
        withFreshWorld(server) { progress, _ ->
            val first = survivor(helper)
            check(altars(first) == 1 && progress.starterAltarGranted)
            overworld.dataStorage.saveAndJoin()
            val reloaded = SavedDataStorage(
                DimensionType.getStorageFolder(Level.OVERWORLD, server.getWorldPath(LevelResource.ROOT)).resolve("data"),
                server.fixerUpper,
                overworld.registryAccess(),
            ).computeIfAbsent(ColorProgressState.TYPE)
            check(reloaded.starterAltarGranted) { "The starter altar flag must be on disk" }
            server.overworld().dataStorage.set(ColorProgressState.TYPE, reloaded)
            val later = survivor(helper)
            check(altars(later) == 0) { "A player joining after a restart must not get another altar" }
        }
        server.overworld().dataStorage.saveAndJoin()
        helper.succeed()
    }

    @GameTest
    fun aFullInventoryDropsTheAltarAtThePlayer(helper: GameTestHelper) {
        val server = helper.level.server
        withFreshWorld(server) { _, _ ->
            val player = survivor(helper)
            player.inventory.clearContent()
            for (slot in 0 until player.inventory.nonEquipmentItems.size) {
                player.inventory.setItem(slot, ItemStack(Items.DIAMOND_SWORD))
            }
            server.overworld().dataStorage.set(ColorProgressState.TYPE, ColorProgressState())
            check(StarterAltar.grantIfFirst(player, server))
            check(altars(player) == 0)
            val dropped = helper.level.getEntitiesOfClass(ItemEntity::class.java, player.boundingBox.inflate(3.0)).filter {
                it.item.`is`(ModBlocks.ALTAR_ITEM)
            }
            check(dropped.size == 1 && dropped.single().item.count == 1) { "The altar must be dropped once: $dropped" }
            dropped.forEach { it.discard() }
            check(!StarterAltar.grantIfFirst(player, server)) { "Handing over once is final" }
        }
        helper.succeed()
    }

    @GameTest
    fun aFullCreativeInventoryStillDropsExactlyOneAltar(helper: GameTestHelper) {
        val server = helper.level.server
        withFreshWorld(server) { _, _ ->
            @Suppress("DEPRECATION")
            val player = helper.makeMockServerPlayerInLevel()
            player.setGameMode(GameType.CREATIVE)
            check(player.hasInfiniteMaterials())
            player.inventory.clearContent()
            for (slot in 0 until player.inventory.nonEquipmentItems.size) {
                player.inventory.setItem(slot, ItemStack(Items.DIAMOND_SWORD))
            }
            server.overworld().dataStorage.set(ColorProgressState.TYPE, ColorProgressState())
            check(StarterAltar.grantIfFirst(player, server))
            check(altars(player) == 0)
            val dropped = helper.level.getEntitiesOfClass(ItemEntity::class.java, player.boundingBox.inflate(3.0)).filter {
                it.item.`is`(ModBlocks.ALTAR_ITEM)
            }
            check(dropped.size == 1 && dropped.single().item.count == 1) { "The altar must be dropped once: $dropped" }
            dropped.forEach { it.discard() }
        }
        helper.succeed()
    }

    @GameTest
    fun olderSavesWithARecordedAltarOrGateGetNone(helper: GameTestHelper) {
        val server = helper.level.server
        val spots = listOf<(ColorProgressState, BossFightState) -> Unit>(
            { progress, _ -> progress.setAltarPos(BlockPos(5, 70, 5)) },
            { _, boss -> boss.entryPortalPos = BlockPos(5, 70, 5) },
            { _, boss -> boss.exitPortalPos = BlockPos(0, 1, 0) },
        )
        for ((index, record) in spots.withIndex()) {
            withFreshWorld(server) { progress, boss ->
                record(progress, boss)
                val player = survivor(helper)
                check(altars(player) == 0) { "A world with a recorded altar or gate (case $index) must not hand out another altar" }
                check(progress.starterAltarGranted) { "The decision is saved as made (case $index)" }
            }
        }
        // Offerings and unlocks alone say nothing about whether an altar stands somewhere: this world still gets one.
        withFreshWorld(server) { progress, _ ->
            progress.unlock(DyeColor.WHITE)
            progress.addOffered(DyeColor.WHITE, Identifier.withDefaultNamespace("snow_block"))
            val player = survivor(helper)
            check(altars(player) == 1) { "History without any recorded position must not stop the handout" }
        }
        helper.succeed()
    }

    @GameTest
    fun anOlderCompleteSaveOpensTheBossBeforeTheFirstPayloadAndKeepsItsGrayscale(helper: GameTestHelper) {
        val server = helper.level.server
        for (forced in listOf(true, false)) {
            withFreshWorld(server) { progress, boss ->
                DyeColor.entries.forEach(progress::unlock)
                progress.setGrayscaleForced(forced)
                check(!boss.bossContentUnlocked)
                val payload = UnlockSync.joinPayload(server)
                check(payload.bossUnlocked) { "The very first payload already carries the boss content (forced=$forced)" }
                check(payload.grayscaleForced == forced) { "The saved grayscale setting stays as it was (forced=$forced)" }
                check(payload.unlockedMask == (1 shl DyeColor.entries.size) - 1)
                check(boss.bossContentUnlocked && boss.isDirty) { "The completion is saved" }
            }
        }
        helper.succeed()
    }

    @GameTest
    fun theAltarItemIsPlacedOnceInTheOverworldAndOpens(helper: GameTestHelper) {
        val server = helper.level.server
        val level = helper.level
        withFreshWorld(server) { progress, _ ->
            val player = survivor(helper)
            player.inventory.clearContent()
            player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(BlockPos(1, 2, 4))))
            player.yRot = 0f
            val floor = helper.absolutePos(BlockPos(1, 1, 1))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState())
            val stack = ItemStack(ModBlocks.ALTAR_ITEM, 2)
            player.setItemInHand(InteractionHand.MAIN_HAND, stack)
            val result = player.gameMode.useItemOn(
                player,
                level,
                stack,
                InteractionHand.MAIN_HAND,
                BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false),
            )
            val placed = floor.above()
            check(result.consumesAction() && level.getBlockState(placed).`is`(ModBlocks.ALTAR)) { "The altar item must place: $result" }
            check(stack.count == 1) { "One altar item is used up: ${stack.count}" }
            check(progress.altarPos == placed) { "The placed altar is the registered one" }
            val state = level.getBlockState(placed)
            check(state.getValue(AltarBlock.FOX)) { "The fox waits until every color is unlocked" }
            check(state.getValue(AltarBlock.FACING) == player.direction.opposite) { "The altar faces its placer" }
            check(level.getBlockEntity(placed) is AltarBlockEntity)

            // A second one is refused whole: nothing is placed, used up or registered.
            val other = helper.absolutePos(BlockPos(3, 1, 1))
            level.setBlockAndUpdate(other, Blocks.STONE.defaultBlockState())
            val refused = player.gameMode.useItemOn(
                player,
                level,
                stack,
                InteractionHand.MAIN_HAND,
                BlockHitResult(Vec3.atCenterOf(other), Direction.UP, other, false),
            )
            check(!refused.consumesAction() && stack.count == 1 && level.getBlockState(other.above()).isAir) {
                "A second altar must be refused without using the item up: $refused ${stack.count}"
            }
            check(progress.altarPos == placed)

            // The placed altar opens for a player who has unlocked nothing and is no operator.
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY)
            val opened = player.gameMode.useItemOn(
                player,
                level,
                ItemStack.EMPTY,
                InteractionHand.MAIN_HAND,
                BlockHitResult(Vec3.atCenterOf(placed), Direction.UP, placed, false),
            )
            check(opened.consumesAction() && player.containerMenu is AltarMenu) { "The altar must open its menu: $opened" }
            player.closeContainer()
            level.setBlockAndUpdate(placed, Blocks.AIR.defaultBlockState())
            level.setBlockAndUpdate(floor, Blocks.AIR.defaultBlockState())
            level.setBlockAndUpdate(other, Blocks.AIR.defaultBlockState())
        }
        helper.succeed()
    }

    @GameTest
    fun recoveredAltarCanBePlacedOfferedAtAndChased(helper: GameTestHelper) {
        val server = helper.level.server
        val level = helper.level
        withFreshWorld(server) { progress, boss ->
            val player = survivor(helper)
            check(altars(player) == 1) { "The first player receives the starter altar" }
            player.inventory.clearContent()
            player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(BlockPos(1, 2, 4))))
            player.yRot = 0f
            val floorA = helper.absolutePos(BlockPos(1, 1, 1))
            val floorB = helper.absolutePos(BlockPos(3, 1, 1))
            val spotA = floorA.above()
            val spotB = floorB.above()
            val before = level.allEntities.filterIsInstance<ItemEntity>().map { it.uuid }.toSet()
            val volume = ToriiStructure.volumePositions(spotB, Direction.NORTH).filter(level::isInWorldBounds)
            val previous = (volume + listOf(floorA, floorB, spotA, spotB)).distinct().associateWith(level::getBlockState)
            fun place(floor: BlockPos): Boolean {
                level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState())
                val stack = player.getItemInHand(InteractionHand.MAIN_HAND)
                return player.gameMode.useItemOn(
                    player,
                    level,
                    stack,
                    InteractionHand.MAIN_HAND,
                    BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false),
                ).consumesAction()
            }

            try {
                // The starter altar goes down, receives an offering and is then picked up again by hand.
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(ModBlocks.ALTAR_ITEM))
                check(place(floorA) && progress.altarPos == spotA)
                val altarA = level.getBlockEntity(spotA) as AltarBlockEntity
                altarA.container.setItem(
                    0,
                    ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("white_wool"))),
                )
                check(AltarMenu(31, player.inventory, altarA).clickMenuButton(player, 0))
                check(progress.offered.isNotEmpty())
                val history = Triple(
                    progress.offered.mapValues { it.value.toList() },
                    progress.offeredNames.mapValues { (_, names) -> names.toMap() },
                    progress.unlocked.toSet(),
                )
                val counts = progress.counts()

                val mark = level.allEntities.filterIsInstance<ItemEntity>().map { it.uuid }.toSet()
                check(player.gameMode.destroyBlock(spotA)) { "A bare hand must break the altar" }
                check(level.getBlockState(spotA).isAir && progress.altarPos == null)
                val drops = level.allEntities.filterIsInstance<ItemEntity>().filter { it.uuid !in mark }
                check(drops.size == 1 && drops.single().item.`is`(ModBlocks.ALTAR_ITEM) && drops.single().item.count == 1) {
                    "Exactly the one altar item drops: $drops"
                }
                val recovered = drops.single().item.copy()
                drops.single().discard()
                check(
                    Triple(
                        progress.offered.mapValues {
                            it.value.toList()
                        },
                        progress.offeredNames.mapValues { (_, n) -> n.toMap() },
                        progress.unlocked.toSet(),
                    ) ==
                        history,
                ) {
                    "Breaking the altar must not touch the offering history"
                }
                check(progress.counts() == counts && progress.starterAltarGranted)

                // The recovered item is placed somewhere else; the world now has exactly that one altar.
                player.setItemInHand(InteractionHand.MAIN_HAND, recovered)
                check(place(floorB) && level.getBlockState(spotB).`is`(ModBlocks.ALTAR)) {
                    "The recovered altar must be placeable elsewhere"
                }
                check(progress.altarPos == spotB && !level.getBlockState(spotA).`is`(ModBlocks.ALTAR))
                check(history.first == progress.offered.mapValues { it.value.toList() } && counts == progress.counts())
                ServerPlayConnectionEvents.JOIN.invoker().onPlayReady(player.connection, ServerPlayNetworking.getSender(player), server)
                check(altars(player) == 0) { "Rejoining must not hand out another altar" }
                val newcomer = survivor(helper)
                check(altars(newcomer) == 0) { "A newcomer gets no second altar" }

                // Offerings keep working at the new spot; the fox leaving does not unregister it.
                val altarB = level.getBlockEntity(spotB) as AltarBlockEntity
                altarB.container.setItem(0, ItemStack(Items.SNOW_BLOCK))
                check(AltarMenu(32, player.inventory, altarB).clickMenuButton(player, 0))
                check(progress.offered.values.sumOf { it.size } == 2) { "The second offering is recorded: ${progress.offered}" }
                val altarState = level.getBlockState(spotB)
                level.setBlock(spotB, altarState.setValue(AltarBlock.FOX, false), Block.UPDATE_ALL)
                check(progress.altarPos == spotB && level.getBlockEntity(spotB) is AltarBlockEntity) { "A state update is not a removal" }

                // Chasing from the new spot builds the gate there, for free, and ends altar placement.
                boss.bossContentUnlocked = true
                val facing = level.getBlockState(spotB).getValue(AltarBlock.FACING)
                player.setPos(Vec3.atBottomCenterOf(spotB.relative(facing)))
                player.openMenu(level.getBlockEntity(spotB) as AltarBlockEntity)
                val menu = player.containerMenu as AltarMenu
                val beforeChase = level.allEntities.filterIsInstance<ItemEntity>().map { it.uuid }.toSet()
                check(menu.clickMenuButton(player, 1)) { "Chase must work from the relocated altar" }
                check(ToriiStructure.hasPortal(level, spotB, facing)) { "Six portal blocks open in its facing" }
                check(boss.entryPortalPos == spotB && progress.altarPos == null)
                val gateDrops = level.allEntities.filterIsInstance<ItemEntity>().filter { it.uuid !in beforeChase }
                check(gateDrops.none { it.item.`is`(ModBlocks.ALTAR_ITEM) }) { "The gate replaces the altar without leaving an altar item" }
                check(AltarBlockItem.rejection(level, spotA, Direction.NORTH) == "already_placed") {
                    "No altar can be placed once the gate stands"
                }
                println("Recovered altar evidence: 1 drop, relocated A=$spotA -> B=$spotB, history kept, gate at B")
            } finally {
                player.closeContainer()
                previous.forEach { (pos, state) -> level.setBlock(pos, state, Block.UPDATE_ALL or Block.UPDATE_KNOWN_SHAPE) }
                level.allEntities.filterIsInstance<ItemEntity>().filter { it.uuid !in before }.toList().forEach { it.discard() }
            }
        }
        helper.succeed()
    }

    @GameTest
    fun theAltarIsRefusedOutsideTheOverworldAfterAGateAndWhereTheToriiDoesNotFit(helper: GameTestHelper) {
        val server = helper.level.server
        val level = helper.level
        val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
        withFreshWorld(server) { _, boss ->
            val spot = helper.absolutePos(BlockPos(1, 2, 1))
            check(AltarBlockItem.rejection(level, spot, Direction.NORTH) == null) { "A free spot in the overworld is fine" }
            check(AltarBlockItem.rejection(arena, BlockPos(0, 2, 0), Direction.NORTH) == "wrong_dimension")
            check(AltarBlockItem.rejection(level, BlockPos(spot.x, level.maxY - 1, spot.z), Direction.NORTH) == "no_room") {
                "The torii needs height above the altar"
            }
            check(AltarBlockItem.rejection(level, BlockPos(spot.x, level.minY, spot.z), Direction.NORTH) == "no_room") {
                "The torii needs a row below the altar"
            }
            boss.entryPortalPos = spot
            check(AltarBlockItem.rejection(level, spot.east(10), Direction.NORTH) == "already_placed") {
                "Once the gate stands there is no second altar"
            }
        }
        helper.succeed()
    }

    @GameTest
    fun theLastOfferingOpensTheBossOnceAndNeverForcesGrayscaleAgain(helper: GameTestHelper) {
        val server = helper.level.server
        val level = helper.level
        val config = me.shedaniel.autoconfig.AutoConfig.getConfigHolder(ModConfig::class.java).config
        val saved = config.requiredTypesPerColor.copy()
        withFreshWorld(server) { progress, boss ->
            try {
                DyeColor.entries.forEach { config.requiredTypesPerColor.set(it, 1) }
                val position = BlockPos(1, 1, 1)
                helper.setBlock(position, ModBlocks.ALTAR)
                progress.setAltarPos(helper.absolutePos(position))
                val altar = helper.getBlockEntity(position, AltarBlockEntity::class.java)
                val player = survivor(helper)
                val menu = AltarMenu(7, player.inventory, altar)
                fun offer(color: DyeColor) {
                    val wool = net.minecraft.core.registries.BuiltInRegistries.ITEM
                        .getValue(Identifier.withDefaultNamespace("${color.getName()}_wool"))
                    altar.container.setItem(0, ItemStack(wool))
                    check(menu.clickMenuButton(player, 0))
                }
                DyeColor.entries.dropLast(1).forEach(::offer)
                check(!progress.grayscaleForced && !boss.bossContentUnlocked) { "Nothing happens before the last color" }
                check(helper.getBlockState(position).getValue(AltarBlock.FOX))
                offer(DyeColor.entries.last())
                check(progress.allColorsUnlocked() && progress.grayscaleForced && boss.bossContentUnlocked)
                check(!helper.getBlockState(position).getValue(AltarBlock.FOX)) { "The fox leaves with the last color" }
                check(progress.unlockedMask() == (1 shl 16) - 1) { "The true mask stays complete" }

                // The brush ends the forced grayscale; offering again, or a join, never turns it back on.
                progress.setGrayscaleForced(false)
                altar.container.setItem(0, ItemStack(Items.SNOW_BLOCK))
                check(menu.clickMenuButton(player, 0))
                ServerPlayConnectionEvents.JOIN.invoker().onPlayReady(player.connection, ServerPlayNetworking.getSender(player), server)
                check(!progress.grayscaleForced) { "Forced grayscale must stay off after the brush" }
                check(boss.bossContentUnlocked && progress.unlockedMask() == (1 shl 16) - 1)
            } finally {
                config.requiredTypesPerColor = saved
                level.setBlockAndUpdate(helper.absolutePos(BlockPos(1, 1, 1)), Blocks.AIR.defaultBlockState())
            }
        }
        helper.succeed()
    }

    @GameTest
    fun everyWalkThroughTheGateStartsTheFightButOnlyOnce(helper: GameTestHelper) = helper.whenBossArenaReady {
        val server = helper.level.server
        val overworld = helper.level
        val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
        val guard = BossContentGuard(server)
        val fight = BossFightState.get(server)
        val saved = Snapshot(fight)
        val entry = helper.absolutePos(BlockPos(4, 2, 2))
        val entryVolume = ToriiStructure.volumePositions(entry).associateWith(overworld::getBlockState)
        val exitVolume = ToriiStructure.volumePositions(ToriiStructure.RETURN_ANCHOR).associateWith(arena::getBlockState)
        val previous = arena.allEntities.map { it.uuid }.toSet()
        val players = mutableListOf<ServerPlayer>()
        try {
            arena.setChunkForced(0, 0, true)
            check(ToriiStructure.place(overworld, entry) && ToriiStructure.place(arena, ToriiStructure.RETURN_ANCHOR))
            fight.entryPortalPos = entry
            fight.bossContentUnlocked = true
            fight.defeatedOnce = false
            fight.fightActive = false
            fight.awaitingReentry = false

            fun walkIn(player: ServerPlayer) {
                player.teleportTo(overworld, entry.x + 0.5, entry.y.toDouble(), entry.z - 0.5, emptySet(), 0f, 0f, false)
                player.setPortalCooldown(0)
                val portal = overworld.getBlockState(entry)
                check(portal.`is`(ModBlocks.TORII_PORTAL))
                portal.entityInside(overworld, entry, player, InsideBlockEffectApplier.NOOP, true)
            }

            // A first fight begins with the first walk in, no brush needed.
            val first = survivor(helper).also(players::add)
            walkIn(first)
            check(first.level() === arena) { "The player must be in the arena" }
            check(fight.fightActive && fight.currentPhase == 1) {
                "Walking in starts the fight: ${fight.fightActive} ${fight.currentPhase}"
            }

            // A second player joining the running fight changes nothing about it.
            fight.phaseCumulativeDamage = 12f
            val summons = fight.summonAliveIds
            val second = survivor(helper).also(players::add)
            walkIn(second)
            check(second.level() === arena && fight.fightActive)
            check(fight.currentPhase == 1 && fight.phaseCumulativeDamage == 12f && fight.summonAliveIds == summons) {
                "A second walk-in must not reset the fight"
            }

            // Walking out starts nothing; a rematch (after a victory, brush unused) starts when walked in again.
            BossFightController.stop(server)
            check(!fight.fightActive)
            fight.defeatedOnce = true
            val outside = survivor(helper).also(players::add)
            outside.teleportTo(overworld, entry.x + 0.5, entry.y.toDouble(), entry.z - 0.5, emptySet(), 0f, 0f, false)
            check(!fight.fightActive) { "Standing in front of the gate starts nothing" }
            walkIn(outside)
            check(fight.fightActive && fight.defeatedOnce && fight.currentPhase == 1) { "A rematch starts at the first phase" }

            // A mob passing through is not a challenger.
            BossFightController.stop(server)
            val pig =
                checkNotNull(
                    net.minecraft.world.entity.EntityTypes.PIG.create(overworld, net.minecraft.world.entity.EntitySpawnReason.EVENT),
                )
            pig.setPos(Vec3.atBottomCenterOf(entry.north()))
            overworld.addFreshEntity(pig)
            overworld.getBlockState(entry).entityInside(overworld, entry, pig, InsideBlockEffectApplier.NOOP, true)
            check(!fight.fightActive) { "A mob must not start the fight" }
            pig.discard()
            arena.getEntity(pig.uuid)?.discard()
        } finally {
            BossFightController.stop(server)
            players.forEach { it.discard() }
            saved.restore(fight)
            guard.restore()
            entryVolume.forEach { (pos, state) -> overworld.setBlockAndUpdate(pos, state) }
            exitVolume.forEach { (pos, state) -> arena.setBlockAndUpdate(pos, state) }
            BossFightController.discardTrackedRewards(arena)
            arena.allEntities.toList().filter { it.uuid !in previous }.forEach { it.discard() }
        }
        helper.succeed()
    }

    private class Snapshot(state: BossFightState) {
        private val entry = state.entryPortalPos
        private val exit = state.exitPortalPos
        private val unlocked = state.bossContentUnlocked
        private val defeated = state.defeatedOnce
        private val active = state.fightActive
        private val phase = state.currentPhase
        private val damage = state.phaseCumulativeDamage
        private val awaiting = state.awaitingReentry
        private val summons = state.summonAliveIds
        private val waves = state.tntWavesSpawned
        private val stage = state.transitionStage

        fun restore(state: BossFightState) {
            state.entryPortalPos = entry
            state.exitPortalPos = exit
            state.bossContentUnlocked = unlocked
            state.defeatedOnce = defeated
            state.fightActive = active
            state.currentPhase = phase
            state.phaseCumulativeDamage = damage
            state.awaitingReentry = awaiting
            state.summonAliveIds = summons
            state.tntWavesSpawned = waves
            state.transitionStage = stage
        }
    }
}
