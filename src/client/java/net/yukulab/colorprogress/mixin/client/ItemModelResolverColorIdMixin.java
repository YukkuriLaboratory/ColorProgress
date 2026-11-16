package net.yukulab.colorprogress.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.yukulab.colorprogress.client.compat.IrisItemColorCompat;
import net.yukulab.colorprogress.client.render.ItemColorIdHolder;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ItemModelResolver.class)
public abstract class ItemModelResolverColorIdMixin {
	@WrapMethod(method = "appendItemLayers")
	private void colorprogress$tagLayersWithItemColor(ItemStackRenderState output, ItemStack item,
		ItemDisplayContext displayContext, @Nullable Level level, @Nullable ItemOwner owner, int seed,
		Operation<Void> original) {
		ItemColorIdHolder holder = (ItemColorIdHolder) output;
		int enclosing = holder.colorprogress$itemColorId();
		holder.colorprogress$setItemColorId(IrisItemColorCompat.colorIdFor(item));
		try {
			original.call(output, item, displayContext, level, owner, seed);
		} finally {
			holder.colorprogress$setItemColorId(enclosing);
		}
	}
}
