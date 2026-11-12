package net.yukulab.colorprogress.mixin.client;

import net.minecraft.client.gui.font.FontTexture;
import net.yukulab.colorprogress.client.compat.IrisTextCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FontTexture.class)
public abstract class FontTextureIrisCompatMixin {
	@Inject(method = "<init>", at = @At("RETURN"))
	private void colorprogress$configureGrayscaleFont(CallbackInfo ci) {
		IrisTextCompat.configureFontTexture(((FontTexture) (Object) this).getTexture());
	}
}
