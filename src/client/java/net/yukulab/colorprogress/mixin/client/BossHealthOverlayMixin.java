package net.yukulab.colorprogress.mixin.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.world.BossEvent;
import net.yukulab.colorprogress.client.render.boss.GontaroBossBar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BossHealthOverlay.class)
public abstract class BossHealthOverlayMixin {
	@Inject(method = "extractBar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IILnet/minecraft/world/BossEvent;)V", at = @At("HEAD"), cancellable = true)
	private void colorprogress$phaseBar(GuiGraphicsExtractor graphics, int x, int y, BossEvent event,
			CallbackInfo ci) {
		if (GontaroBossBar.INSTANCE.extract(graphics, x, y, event)) ci.cancel();
	}
}
