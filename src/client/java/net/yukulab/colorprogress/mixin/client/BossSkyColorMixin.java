package net.yukulab.colorprogress.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.yukulab.colorprogress.boss.ClientBossState;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FogRenderer.class)
public abstract class BossSkyColorMixin {
	@ModifyExpressionValue(method = "computeFogColor", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/fog/environment/FogEnvironment;getBaseColor(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/client/Camera;IF)Lorg/joml/Vector3fc;"))
	private Vector3fc colorprogress$bossSky(Vector3fc original) {
		if (!ClientBossState.INSTANCE.getInBossDim()) return original;
		int rgb = ClientBossState.INSTANCE.getSkyTintColor();
		// Replace only the base tint, so vanilla can still apply Darkness, blindness,
		// night vision and other fog adjustments before Iris captures the final color.
		return new Vector3f((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
	}

	@ModifyExpressionValue(method = "computeFogColor", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;clamp(FFF)F"), require = 1, allow = 1)
	private float colorprogress$skipArenaVoidDarkness(float darkness) {
		// This clamp is the height-derived void darkness, before Darkness and blindness
		// modify it. The arena floor is at minY, so suppress only that height penalty.
		return ClientBossState.INSTANCE.getInBossDim() ? 0.0F : darkness;
	}
}
