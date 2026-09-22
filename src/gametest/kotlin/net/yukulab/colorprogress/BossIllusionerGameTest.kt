package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.Difficulty
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.monster.illager.Illusioner
import net.minecraft.world.entity.projectile.arrow.AbstractArrow
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.boss.BossSummonSpawner

class BossIllusionerGameTest {
    @GameTest
    fun summonedIllusionerUsesBowAndBlindnessAtLowLocalDifficulty(helper: GameTestHelper) {
        verifyCombat(helper, summoned = true)
    }

    @GameTest
    fun ordinaryIllusionerKeepsVanillaBlindnessDifficultyGate(helper: GameTestHelper) {
        verifyCombat(helper, summoned = false)
    }

    private fun verifyCombat(helper: GameTestHelper, summoned: Boolean) {
        val level = helper.level
        val illusioner = helper.spawn(EntityTypes.ILLUSIONER, BlockPos(1, 30, 1))
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        player.setPos(illusioner.x, illusioner.y, illusioner.z + 8.0)
        level.addFreshEntity(player)
        illusioner.setNoGravity(true)
        illusioner.getAttribute(Attributes.MOVEMENT_SPEED)?.baseValue = 0.0
        illusioner.setItemSlot(EquipmentSlot.MAINHAND, ItemStack(Items.BOW))
        if (summoned) illusioner.addTag(BossSummonSpawner.SUMMON_TAG)
        check(!level.getCurrentDifficultyAt(illusioner.blockPosition()).isHarderThan(Difficulty.NORMAL.ordinal.toFloat())) {
            "The fixture must exercise the vanilla local-difficulty restriction"
        }
        val position = illusioner.position()
        try {
            // Tick the actual goal selector, spell warm-up and bow attack. Keep both actors
            // stationary and do not tick arrows, so the target survives to observe both actions.
            repeat(300) {
                illusioner.target = player
                illusioner.tickCount++
                illusioner.tick()
                illusioner.setPos(position)
                illusioner.deltaMovement = Vec3.ZERO
            }
            val arrows = arrowsFrom(illusioner)
            check(arrows.isNotEmpty()) { "Illusioner did not fire its bow" }
            check(player.hasEffect(MobEffects.BLINDNESS) == summoned) {
                "Blindness must bypass local difficulty only for tagged summons"
            }
            if (summoned) {
                check(player.getEffect(MobEffects.BLINDNESS)?.duration == 400)
                player.removeEffect(MobEffects.BLINDNESS)
                repeat(200) {
                    illusioner.target = player
                    illusioner.tickCount++
                    illusioner.tick()
                    illusioner.setPos(position)
                    illusioner.deltaMovement = Vec3.ZERO
                }
                check(!player.hasEffect(MobEffects.BLINDNESS)) { "Vanilla same-target spell suppression must remain intact" }
            }
        } finally {
            arrowsFrom(illusioner).forEach { it.discard() }
            player.discard()
            illusioner.discard()
        }
        helper.succeed()
    }

    private fun arrowsFrom(illusioner: Illusioner): List<AbstractArrow> = (illusioner.level() as net.minecraft.server.level.ServerLevel)
        .allEntities.filterIsInstance<AbstractArrow>().filter { it.owner === illusioner }
}
