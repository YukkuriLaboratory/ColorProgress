package net.yukulab.colorprogress.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.player.Player;
import net.yukulab.colorprogress.restriction.RestrictionHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EnderDragon.class)
public abstract class EnderDragonMixin {
	private static final String ENDER_DRAGON_ID = "minecraft:ender_dragon";

	@Inject(
		method = "hurt(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/boss/enderdragon/EnderDragonPart;Lnet/minecraft/world/damagesource/DamageSource;F)Z",
		at = @At("HEAD"),
		cancellable = true
	)
	private void colorprogress$guardDamage(
		ServerLevel level,
		EnderDragonPart part,
		DamageSource source,
		float damage,
		CallbackInfoReturnable<Boolean> cir
	) {
		if (RestrictionHooks.isBossDamageAllowed(level, ENDER_DRAGON_ID)) {
			return;
		}

		Entity attacker = source.getEntity();
		String colorName = RestrictionHooks.bossColorFor(ENDER_DRAGON_ID);
		if (attacker instanceof Player player && colorName != null) {
			RestrictionHooks.denyFeedback(player, colorName);
		}
		cir.setReturnValue(false);
	}
}
