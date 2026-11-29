package net.yukulab.colorprogress.client.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.item.ItemStack;
import net.yukulab.colorprogress.client.render.ItemColorIdHolder;
import net.yukulab.colorprogress.color.ColorLookup;
import net.yukulab.colorprogress.iris.IrisShaderPackConfig;
import net.yukulab.colorprogress.iris.ShaderIdMapKt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Iris resolves a {@code BlockItem}'s {@code currentRenderedItemId} from its block (wheat_seeds renders as
 * the YELLOW wheat crop) and leaves unassigned items to HSV fallback, so held, dropped and framed items could
 * disagree with the GUI. While the ColorProgress pack is active this replaces the id with the item's own
 * {@link ColorLookup} color, as the GUI uses; other packs keep their own item ids.
 */
public final class IrisItemColorCompat {
	private static final Logger LOGGER = LoggerFactory.getLogger(IrisItemColorCompat.class);
	private static final MethodType PACK_NAME_TYPE = MethodType.methodType(String.class);
	private static final MethodType PACK_IN_USE_TYPE = MethodType.methodType(boolean.class);
	private static boolean unavailable = !FabricLoader.getInstance().isModLoaded("iris");
	private static MethodHandle setCurrentRenderedItem;
	private static MethodHandle getCurrentPackName;
	private static MethodHandle isPackInUseQuick;
	private static boolean captureUnavailable = !FabricLoader.getInstance().isModLoaded("iris");
	private static Class<?> modelStorage;
	private static MethodHandle captureIds;

	private IrisItemColorCompat() { }

	public static int colorIdFor(ItemStack stack) {
		if (stack.isEmpty() || !isColorProgressPackActive()) {
			return ItemColorIdHolder.NONE;
		}
		return ShaderIdMapKt.colorId(ColorLookup.INSTANCE.colorOf(stack));
	}

	public static void applyCurrentRenderedItem(int colorId) {
		if (colorId == ItemColorIdHolder.NONE || !resolve()) {
			return;
		}
		try {
			setCurrentRenderedItem.invokeExact(colorId);
		} catch (Throwable throwable) {
			disable("Unable to set the Iris rendered item id", throwable);
		}
	}

	/**
	 * Iris records the entity, block entity and item ids of an item submit when it is queued and sets them again when
	 * the vertices are built, but only hooks the plain phase. Submits queued in the translucent phase (glass panes and
	 * other translucent block items, held, dropped or framed) would be built with all ids 0, so the compat takes the
	 * same capture for them. It runs after {@link #applyCurrentRenderedItem}, so the item's own color is what is kept.
	 * Not a failure of the item id handling above: a missing hook only leaves those items to Iris.
	 */
	public static void captureTranslucentItemSubmit(Object submit) {
		if (captureUnavailable || !isColorProgressPackActive() || !resolveCapture() || !modelStorage.isInstance(submit)) {
			return;
		}
		try {
			captureIds.invoke(submit);
		} catch (Throwable throwable) {
			captureUnavailable = true;
			LOGGER.warn("Unable to capture the Iris ids of a translucent item; translucent held items fall back to Iris", throwable);
		}
	}

	private static boolean resolveCapture() {
		if (captureIds != null) {
			return true;
		}
		try {
			modelStorage = Class.forName("net.irisshaders.iris.mixinterface.ModelStorage");
			captureIds = MethodHandles.publicLookup().findVirtual(modelStorage, "iris$capture", MethodType.methodType(void.class));
			return true;
		} catch (Throwable throwable) {
			captureUnavailable = true;
			LOGGER.warn("Iris item submit capture is unavailable; translucent held items fall back to Iris", throwable);
			return false;
		}
	}

	private static boolean isColorProgressPackActive() {
		if (!resolve()) {
			return false;
		}
		try {
			return (boolean) isPackInUseQuick.invokeExact()
				&& IrisShaderPackConfig.PACK_NAME.equals((String) getCurrentPackName.invokeExact());
		} catch (Throwable throwable) {
			disable("Unable to read the active Iris shader pack", throwable);
			return false;
		}
	}

	private static boolean resolve() {
		if (unavailable) {
			return false;
		}
		if (setCurrentRenderedItem != null) {
			return true;
		}
		try {
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
			Class<?> state = Class.forName("net.irisshaders.iris.uniforms.CapturedRenderingState");
			Object instance = lookup.findStaticGetter(state, "INSTANCE", state).invoke();
			getCurrentPackName = lookup.findStatic(iris, "getCurrentPackName", PACK_NAME_TYPE);
			isPackInUseQuick = lookup.findStatic(iris, "isPackInUseQuick", PACK_IN_USE_TYPE);
			setCurrentRenderedItem = lookup
				.findVirtual(state, "setCurrentRenderedItem", MethodType.methodType(void.class, int.class))
				.bindTo(instance);
			return true;
		} catch (Throwable throwable) {
			disable("Iris rendering state is unavailable", throwable);
			return false;
		}
	}

	private static void disable(String message, Throwable throwable) {
		unavailable = true;
		LOGGER.warn("{}; held and dropped item colors fall back to Iris", message, throwable);
	}
}
