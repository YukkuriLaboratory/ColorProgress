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
 * restored. Everything is resolved once by reflection and only active with the ColorProgress pack: with another
 * pack every entry point leaves the Iris state alone, and any failure disables the compat and leaves the HSV guess.
 */
public final class IrisEntityColorCompat {
	private static final Logger LOGGER = LoggerFactory.getLogger(IrisEntityColorCompat.class);
	private static boolean unavailable = !FabricLoader.getInstance().isModLoaded("iris");
	private static IrisAccess access;
	private static Saved buildSaved;
	private static boolean buildApplied;

	private IrisEntityColorCompat() { }

	/** The part of Iris this compat reads and writes; replaced in tests, reflective otherwise. */
	public interface IrisAccess {
		boolean isColorProgressPackActive() throws Throwable;

		int entity() throws Throwable;

		int item() throws Throwable;

		void setEntity(int id) throws Throwable;

		void setItem(int id) throws Throwable;
	}

	/** Previous Iris ids to hand back to {@link #end}; {@code null} when nothing was changed. */
	public record Saved(int entity, int item) { }

	/** Replaces the Iris access (tests); {@code null} resolves Iris by reflection again. */
	public static synchronized void useAccess(IrisAccess replacement) {
		access = replacement;
		unavailable = replacement == null && !FabricLoader.getInstance().isModLoaded("iris");
		buildSaved = null;
		buildApplied = false;
	}

	public static Saved begin(Item bodyItem) {
		if (!isActive()) {
			return null;
		}
		try {
			Saved saved = new Saved(access.entity(), access.item());
			access.setEntity(ShaderIdMapKt.entityColorId(ColorLookup.INSTANCE.colorOf(bodyItem)));
			access.setItem(0);
			return saved;
		} catch (Throwable throwable) {
			disable("Unable to set the Iris entity id", throwable);
			return null;
		}
	}

	public static void end(Saved saved) {
		if (saved != null) {
			restore(saved);
		}
	}

	/**
	 * The dye-owned entity id Iris currently reports, {@code 0} when it is anything else or another pack is
	 * active (its 40000-40015 ids are not ours).
	 */
	public static int currentDyeEntityId() {
		if (!isActive()) {
			return 0;
		}
		try {
			int id = access.entity();
			int base = ShaderIdMapKt.ENTITY_COLOR_ID_BASE;
			return id >= base && id < base + ShaderIdMapKt.COLOR_COUNT ? id : 0;
		} catch (Throwable throwable) {
			disable("Unable to read the Iris entity id", throwable);
			return 0;
		}
	}

	/**
	 * Opens the scope of one block model build group: the Iris ids at its start are saved and handed back by
	 * {@link #endBuild} however the build ends. {@code null} when another pack is active or Iris is unavailable.
	 */
	public static Saved beginBuild() {
		if (!isActive()) {
			return null;
		}
		try {
			buildSaved = new Saved(access.entity(), access.item());
			buildApplied = false;
			return buildSaved;
		} catch (Throwable throwable) {
			disable("Unable to read the Iris entity id", throwable);
			return null;
		}
	}

	/** Sets the dye-owned id for the vertices of the next submit, or hands the saved ids back for {@code 0}. */
	public static void applyForBuild(int id) {
		Saved saved = buildSaved;
		if (saved == null || unavailable || access == null) {
			return;
		}
		try {
			if (id != 0) {
				access.setEntity(id);
				access.setItem(0);
				buildApplied = true;
			} else if (buildApplied) {
				restore(saved);
				buildApplied = false;
			}
		} catch (Throwable throwable) {
			disable("Unable to set the Iris entity id", throwable);
		}
	}

	public static void endBuild(Saved scope) {
		if (scope == null) {
			return;
		}
		if (buildApplied) {
			restore(scope);
		}
		buildSaved = null;
		buildApplied = false;
	}

	private static void restore(Saved saved) {
		if (unavailable || access == null) {
			return;
		}
		try {
			access.setEntity(saved.entity());
			access.setItem(saved.item());
		} catch (Throwable throwable) {
			disable("Unable to restore the Iris entity id", throwable);
		}
	}

	private static boolean isActive() {
		if (!resolve()) {
			return false;
		}
		try {
			return access.isColorProgressPackActive();
		} catch (Throwable throwable) {
			disable("Unable to read the active Iris shader pack", throwable);
			return false;
		}
	}

	private static boolean resolve() {
		if (unavailable) {
			return false;
		}
		if (access != null) {
			return true;
		}
		try {
			access = new ReflectiveAccess();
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

	private static final class ReflectiveAccess implements IrisAccess {
		private final MethodHandle getCurrentPackName;
		private final MethodHandle isPackInUseQuick;
		private final MethodHandle getEntity;
		private final MethodHandle setEntity;
		private final MethodHandle getItem;
		private final MethodHandle setItem;

		private ReflectiveAccess() throws ReflectiveOperationException {
			MethodType intGetter = MethodType.methodType(int.class);
			MethodType intSetter = MethodType.methodType(void.class, int.class);
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
			Class<?> state = Class.forName("net.irisshaders.iris.uniforms.CapturedRenderingState");
			Object instance;
			try {
				instance = lookup.findStaticGetter(state, "INSTANCE", state).invoke();
			} catch (Throwable throwable) {
				throw new ReflectiveOperationException(throwable);
			}
			getCurrentPackName = lookup.findStatic(iris, "getCurrentPackName", MethodType.methodType(String.class));
			isPackInUseQuick = lookup.findStatic(iris, "isPackInUseQuick", MethodType.methodType(boolean.class));
			getEntity = lookup.findVirtual(state, "getCurrentRenderedEntity", intGetter).bindTo(instance);
			getItem = lookup.findVirtual(state, "getCurrentRenderedItem", intGetter).bindTo(instance);
			setItem = lookup.findVirtual(state, "setCurrentRenderedItem", intSetter).bindTo(instance);
			setEntity = lookup.findVirtual(state, "setCurrentEntity", intSetter).bindTo(instance);
		}

		@Override
		public boolean isColorProgressPackActive() throws Throwable {
			return (boolean) isPackInUseQuick.invokeExact()
				&& IrisShaderPackConfig.PACK_NAME.equals((String) getCurrentPackName.invokeExact());
		}

		@Override
		public int entity() throws Throwable {
			return (int) getEntity.invokeExact();
		}

		@Override
		public int item() throws Throwable {
			return (int) getItem.invokeExact();
		}

		@Override
		public void setEntity(int id) throws Throwable {
			setEntity.invokeExact(id);
		}

		@Override
		public void setItem(int id) throws Throwable {
			setItem.invokeExact(id);
		}
	}
}
