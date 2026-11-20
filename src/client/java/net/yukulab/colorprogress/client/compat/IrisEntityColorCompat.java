package net.yukulab.colorprogress.client.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.item.Item;
import net.yukulab.colorprogress.color.ColorLookup;
import net.yukulab.colorprogress.iris.IrisShaderPackConfig;
import net.yukulab.colorprogress.iris.ShaderIdMapKt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Armor stand and item frame bodies have no entity id of their own in {@code entity.properties}: the id would
 * also reach their equipment, held items and framed contents. While the body model is submitted, the Iris
 * entity id is set to the dye-owned id of the body's item and the rendered item id is cleared, then both are
 * restored. Everything is resolved once by reflection and only active with the ColorProgress pack; any failure
 * disables the compat and leaves the HSV guess.
 */
public final class IrisEntityColorCompat {
	private static final Logger LOGGER = LoggerFactory.getLogger(IrisEntityColorCompat.class);
	private static final MethodType INT_GETTER = MethodType.methodType(int.class);
	private static final MethodType INT_SETTER = MethodType.methodType(void.class, int.class);
	private static boolean unavailable = !FabricLoader.getInstance().isModLoaded("iris");
	private static boolean appliedForBuild;
	private static MethodHandle getCurrentPackName;
	private static MethodHandle isPackInUseQuick;
	private static MethodHandle getEntity;
	private static MethodHandle setEntity;
	private static MethodHandle getItem;
	private static MethodHandle setItem;

	private IrisEntityColorCompat() { }

	/** Previous Iris ids to hand back to {@link #end}; {@code null} when nothing was changed. */
	public record Saved(int entity, int item) { }

	public static Saved begin(Item bodyItem) {
		if (!resolve() || !isColorProgressPackActive()) {
			return null;
		}
		try {
			Saved saved = new Saved((int) getEntity.invokeExact(), (int) getItem.invokeExact());
			int id = ShaderIdMapKt.entityColorId(ColorLookup.INSTANCE.colorOf(bodyItem));
			setEntity.invokeExact(id);
			setItem.invokeExact(0);
			return saved;
		} catch (Throwable throwable) {
			disable("Unable to set the Iris entity id", throwable);
			return null;
		}
	}

	/** The dye-owned entity id Iris currently reports, {@code 0} when it is anything else. */
	public static int currentDyeEntityId() {
		if (!resolve()) {
			return 0;
		}
		try {
			int id = (int) getEntity.invokeExact();
			int base = ShaderIdMapKt.ENTITY_COLOR_ID_BASE;
			return id >= base && id < base + ShaderIdMapKt.COLOR_COUNT ? id : 0;
		} catch (Throwable throwable) {
			disable("Unable to read the Iris entity id", throwable);
			return 0;
		}
	}

	/** Sets (or, for {@code 0}, clears what an earlier call set) the entity id used for the vertices built next. */
	public static void applyForBuild(int id) {
		if (id == 0 && !appliedForBuild || !resolve()) {
			return;
		}
		try {
			setEntity.invokeExact(id);
			if (id != 0) {
				setItem.invokeExact(0);
			}
			appliedForBuild = id != 0;
		} catch (Throwable throwable) {
			disable("Unable to set the Iris entity id", throwable);
		}
	}

	public static void end(Saved saved) {
		if (saved == null || unavailable) {
			return;
		}
		try {
			setEntity.invokeExact(saved.entity());
			setItem.invokeExact(saved.item());
		} catch (Throwable throwable) {
			disable("Unable to restore the Iris entity id", throwable);
		}
	}

	private static boolean isColorProgressPackActive() {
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
		if (setEntity != null) {
			return true;
		}
		try {
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
			Class<?> state = Class.forName("net.irisshaders.iris.uniforms.CapturedRenderingState");
			Object instance = lookup.findStaticGetter(state, "INSTANCE", state).invoke();
			getCurrentPackName = lookup.findStatic(iris, "getCurrentPackName", MethodType.methodType(String.class));
			isPackInUseQuick = lookup.findStatic(iris, "isPackInUseQuick", MethodType.methodType(boolean.class));
			getEntity = lookup.findVirtual(state, "getCurrentRenderedEntity", INT_GETTER).bindTo(instance);
			getItem = lookup.findVirtual(state, "getCurrentRenderedItem", INT_GETTER).bindTo(instance);
			setItem = lookup.findVirtual(state, "setCurrentRenderedItem", INT_SETTER).bindTo(instance);
			setEntity = lookup.findVirtual(state, "setCurrentEntity", INT_SETTER).bindTo(instance);
			return true;
		} catch (Throwable throwable) {
			disable("Iris rendering state is unavailable", throwable);
			return false;
		}
	}

	private static void disable(String message, Throwable throwable) {
		unavailable = true;
		LOGGER.warn("{}; armor stand and item frame bodies fall back to the HSV guess", message, throwable);
	}
}
