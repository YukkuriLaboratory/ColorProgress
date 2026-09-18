package net.yukulab.colorprogress.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.yukulab.colorprogress.boss.ClientBossState;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FogRenderer.class)
public abstract class BossSkyColorMixin {
	@Inject(method = "computeFogColor", at = @At("TAIL"))
	private void colorprogress$bossSky(Camera camera, float partialTicks, ClientLevel level, int renderDistance,
			float darkenWorldAmount, Vector4f dest, CallbackInfo ci) {
		if (!ClientBossState.INSTANCE.getInBossDim()) return;
		int rgb = ClientBossState.INSTANCE.getSkyTintColor();
		// The arena has no skybox; both vanilla and Iris clear their background with this color.
		// Set it before Iris captures FogData.color at setupFog RETURN.
		dest.set((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, 1f);
	}
}
