package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.MerchantMenu
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.trading.ItemCost
import net.minecraft.world.item.trading.Merchant
import net.minecraft.world.item.trading.MerchantOffer
import net.minecraft.world.item.trading.MerchantOffers
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.state.ColorProgressState

class TradeRestrictionGameTest {
    @GameTest
    fun emeraldTradeRequiresGreenUnlockAndConsumesCost(helper: GameTestHelper) {
        val player = helper.makeMockServerPlayerInLevel()
        val merchant = object : Merchant {
            private val offers =
                MerchantOffers().apply {
                    add(MerchantOffer(ItemCost(Items.EMERALD, 2), ItemStack(Items.STONE), 9999, 0, 0f))
                }

            override fun setTradingPlayer(player: Player?) {}

            override fun getTradingPlayer(): Player? = null

            override fun getOffers(): MerchantOffers = offers

            override fun overrideOffers(offers: MerchantOffers) {}

            override fun notifyTrade(offer: MerchantOffer) {
                offer.increaseUses()
            }

            override fun notifyTradeUpdated(stack: ItemStack) {}

            override fun getVillagerXp(): Int = 0

            override fun overrideXp(xp: Int) {}

            override fun showProgressBar(): Boolean = false

            override fun getNotifyTradeSound(): SoundEvent = SoundEvents.VILLAGER_YES

            override fun isClientSide(): Boolean = false

            override fun stillValid(player: Player): Boolean = true
        }
        val state = ColorProgressState.get(helper.level.server)
        val previousUnlocked = state.unlocked.toSet()
        val restrictions = AutoConfig.getConfigHolder(ModConfig::class.java).config.restrictions
        val previousTrade = restrictions.trade
        val stoneColor = ColorLookup.colorOf(Items.STONE)
        try {
            restrictions.trade = true
            state.unlock(stoneColor)
            state.removeUnlocked(DyeColor.GREEN)

            player.inventory.add(ItemStack(Items.EMERALD, 5))
            val menu = MerchantMenu(1, player.inventory, merchant)
            menu.getSlot(0).set(ItemStack(Items.EMERALD, 2))
            helper.assertValueEqual(menu.getSlot(2).item.item, Items.STONE, "result available before click")

            menu.clicked(2, 0, ContainerInput.PICKUP, player)
            helper.assertTrue(menu.carried.isEmpty, "locked trade must not put result on cursor")
            helper.assertValueEqual(menu.getSlot(0).item.count, 2, "locked trade must keep payment emeralds")

            menu.clicked(2, 0, ContainerInput.QUICK_MOVE, player)
            helper.assertValueEqual(player.inventory.countItem(Items.STONE), 0, "locked shift-click must give nothing")
            helper.assertValueEqual(player.inventory.countItem(Items.EMERALD), 5, "locked shift-click must keep emeralds")

            state.unlock(DyeColor.GREEN)
            menu.clicked(2, 0, ContainerInput.PICKUP, player)
            helper.assertValueEqual(menu.carried.item, Items.STONE, "unlocked trade must put result on cursor")
            helper.assertValueEqual(menu.getSlot(0).item.count, 0, "unlocked trade must consume payment emeralds")
            helper.succeed()
        } finally {
            DyeColor.entries.forEach(state::removeUnlocked)
            previousUnlocked.forEach(state::unlock)
            restrictions.trade = previousTrade
        }
    }
}
