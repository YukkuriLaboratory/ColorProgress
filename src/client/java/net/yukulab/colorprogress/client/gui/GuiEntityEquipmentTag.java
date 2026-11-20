package net.yukulab.colorprogress.client.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.yukulab.colorprogress.client.postprocess.GuiEntityEquipmentMask;
import net.yukulab.colorprogress.client.postprocess.GuiItemMetadataPass;
import net.yukulab.colorprogress.color.ColorLookup;

/**
 * Collects worn equipment of the GUI entity (picture-in-picture) currently being rendered.
 *
 * <p>The entity is rendered into its own texture, so the final GUI pass only sees pixels. Every equipment layer
 * submitted meanwhile is submitted a second time, with a mask render type of its dye category, to a separate
 * storage. {@link GuiEntityEquipmentMask} draws that storage into an RG8 mask using the entity pass depth buffer, so
 * only texels where the equipment is the visible surface are marked. The mask is then copied to the GUI metadata target.
 */
public final class GuiEntityEquipmentTag {
	private static final SubmitNodeStorage MASK_SUBMITS = new SubmitNodeStorage();
	private static final Map<RenderType, Identifier> TEXTURES = Collections.synchronizedMap(new WeakHashMap<>());
	private static boolean active;
	private static boolean submitted;

	private GuiEntityEquipmentTag() {
	}

	public static void begin() {
		active = GuiItemMetadataPass.enabled();
		submitted = false;
	}

	public static void end() {
		active = false;
	}

	public static void remember(RenderType renderType, Identifier texture) {
		TEXTURES.put(renderType, texture);
	}

	public static boolean hasSubmits() {
		return submitted;
	}

	public static SubmitNodeStorage submits() {
		return MASK_SUBMITS;
	}

	/** True once per entity texture whose equipment mask was drawn. */
	public static boolean consumeSubmitted() {
		boolean result = submitted;
		submitted = false;
		return result;
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void submitMask(Model model, Object state, PoseStack poseStack, RenderType renderType,
		int lightCoords, int overlayCoords, UvMapping uvMapping, ItemStack stack) {
		if (!active) return;
		Identifier texture = TEXTURES.get(renderType);
		if (texture == null) return;
		int category = ColorLookup.INSTANCE.colorOf(stack).ordinal();
		MASK_SUBMITS.order(0).submitModel(
			model, state, poseStack, GuiEntityEquipmentMask.renderType(category, texture), lightCoords, overlayCoords, -1, uvMapping, 0
		);
		submitted = true;
	}
}
