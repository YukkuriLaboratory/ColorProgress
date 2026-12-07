package net.yukulab.colorprogress.client.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.item.Item;
import net.yukulab.colorprogress.color.ColorLookup;
import net.yukulab.colorprogress.iris.ShaderIdMapKt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Armor stand and item frame bodies have no entity id of their own in {@code entity.properties}: the id would
 * also reach their equipment, held items and framed contents. While the body model is submitted, the Iris
 * entity id is set to the dye-owned id of the body's item and the rendered item id is cleared, then both are
 * restored. Block models are built later than they are submitted, when Iris has long reset the ids it held
 * for them: each submit remembers all three ids ({@link IdSnapshot}) and the build sets them again. Everything
 * is resolved once by reflection and only active with the ColorProgress pack: with another pack every entry
 * point leaves the Iris state alone, and any failure disables the compat and leaves the HSV guess.
 */
public final class IrisEntityColorCompat {
	private static final Logger LOGGER = LoggerFactory.getLogger(IrisEntityColorCompat.class);
	private static boolean unavailable = !FabricLoader.getInstance().isModLoaded("iris");
	private static IrisAccess access;
	private static Saved buildScope;
	private static int warnings;

	private IrisEntityColorCompat() { }

	/** The part of Iris this compat reads and writes; replaced in tests, reflective otherwise. */
	public interface IrisAccess {
		boolean isColorProgressPackActive() throws Throwable;

		int entity() throws Throwable;

		int blockEntity() throws Throwable;

		int item() throws Throwable;

		void setEntity(int id) throws Throwable;

		void setBlockEntity(int id) throws Throwable;

		void setItem(int id) throws Throwable;
	}

	/** The three Iris ids that were current when a block model was submitted; any of them may be an invalid id. */
	public record IdSnapshot(int entity, int blockEntity, int item) {
		boolean dyeOwned() {
			int base = ShaderIdMapKt.ENTITY_COLOR_ID_BASE;
			return entity >= base && entity < base + ShaderIdMapKt.COLOR_COUNT;
		}
	}

	/**
	 * The scope of one set of Iris id changes: the ids at its start are handed back by {@link #end} or
	 * {@link #endBuild} however it ends, through the access that saved them.
	 */
	public static final class Saved {
		private final IdSnapshot ids;
		private final IrisAccess origin;
		private final Saved outer;
		private boolean changed;

		private Saved(IdSnapshot ids, IrisAccess origin, Saved outer) {
			this.ids = ids;
			this.origin = origin;
			this.outer = outer;
		}

		public IdSnapshot ids() {
			return ids;
		}
	}

	/** Replaces the Iris access (tests); {@code null} resolves Iris by reflection again. */
	public static synchronized void useAccess(IrisAccess replacement) {
		access = replacement;
		unavailable = replacement == null && !FabricLoader.getInstance().isModLoaded("iris");
		buildScope = null;
		warnings = 0;
	}

	public static Saved begin(Item bodyItem) {
		if (!isActive()) {
			return null;
		}
		IrisAccess current = access;
		Saved saved = null;
		try {
			saved = new Saved(new IdSnapshot(current.entity(), current.blockEntity(), current.item()), current, null);
			saved.changed = true;
			current.setEntity(ShaderIdMapKt.entityColorId(ColorLookup.INSTANCE.colorOf(bodyItem)));
			current.setItem(0);
			return saved;
		} catch (Throwable throwable) {
			disable("Unable to set the Iris entity id", throwable);
			if (saved != null) {
				restore(saved);
			}
			return null;
		}
	}

	/**
	 * Clears the Iris entity id while a block model is submitted inside an entity of a fixed dye (the block a sulfur
	 * cube swallowed): the block is then judged as if it stood alone, by its own color id or the HSV guess, and does
	 * not take the dye of its carrier. The ids are handed back by {@link #end}.
	 */
	public static Saved beginStandaloneBlock() {
		if (!isActive()) {
			return null;
		}
		IrisAccess current = access;
		Saved saved = null;
		try {
			saved = new Saved(new IdSnapshot(current.entity(), current.blockEntity(), current.item()), current, null);
			saved.changed = true;
			current.setEntity(0);
			return saved;
		} catch (Throwable throwable) {
			disable("Unable to set the Iris entity id", throwable);
			if (saved != null) {
				restore(saved);
			}
			return null;
		}
	}

	public static void end(Saved saved) {
		if (saved != null) {
			restore(saved);
		}
	}

	/**
	 * The three Iris ids current right now, for a block model that is being submitted. {@code null} when another
	 * pack is active or Iris is unavailable (nothing was captured, as opposed to ids that are not colors).
	 */
	public static IdSnapshot captureIds() {
		if (!isActive()) {
			return null;
		}
		IrisAccess current = access;
		try {
			return new IdSnapshot(current.entity(), current.blockEntity(), current.item());
		} catch (Throwable throwable) {
			disable("Unable to read the Iris ids", throwable);
			return null;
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
		IrisAccess current = access;
		try {
			Saved scope = new Saved(new IdSnapshot(current.entity(), current.blockEntity(), current.item()), current, buildScope);
			buildScope = scope;
			return scope;
		} catch (Throwable throwable) {
			disable("Unable to read the Iris ids", throwable);
			return null;
		}
	}

	/**
	 * Sets the ids for the vertices of the next submit: those it captured, or only the dye-owned entity id for a
	 * dye-owned body. Without a capture the ids from before the build group are handed back if an earlier submit
	 * of the group changed them.
	 */
	public static void applyForBuild(IdSnapshot snapshot) {
		Saved scope = buildScope;
		if (scope == null || unavailable) {
			return;
		}
		IrisAccess current = scope.origin;
		try {
			if (snapshot == null) {
				if (scope.changed) {
					restore(scope);
				}
				return;
			}
			scope.changed = true;
			if (snapshot.dyeOwned()) {
				current.setEntity(snapshot.entity());
				current.setBlockEntity(0);
				current.setItem(0);
			} else {
				current.setEntity(snapshot.entity());
				current.setBlockEntity(snapshot.blockEntity());
				current.setItem(snapshot.item());
			}
		} catch (Throwable throwable) {
			disable("Unable to set the Iris entity id", throwable);
		}
	}

	public static void endBuild(Saved scope) {
		if (scope == null) {
			return;
		}
		if (scope.changed) {
			restore(scope);
		}
		buildScope = scope.outer;
	}

	private static void restore(Saved saved) {
		IrisAccess origin = saved.origin;
		Throwable failure = null;
		try {
			origin.setEntity(saved.ids.entity());
		} catch (Throwable throwable) {
			failure = throwable;
		}
		try {
			origin.setBlockEntity(saved.ids.blockEntity());
		} catch (Throwable throwable) {
			failure = add(failure, throwable);
		}
		try {
			origin.setItem(saved.ids.item());
		} catch (Throwable throwable) {
			failure = add(failure, throwable);
		}
		// Dirty until every id is back: the end of the scope tries again, however the compat is doing.
		saved.changed = failure != null;
		if (failure != null) {
			disable("Unable to restore the Iris ids", failure);
		}
	}

	/** How many warnings were logged since the access was last replaced (tests pin that a failure logs once). */
	static int warnings() {
		return warnings;
	}

	private static Throwable add(Throwable first, Throwable next) {
		if (first == null) {
			return next;
		}
		first.addSuppressed(next);
		return first;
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
		boolean first = !unavailable;
		unavailable = true;
		if (!first) {
			return;
		}
		warnings++;
		LOGGER.warn("{}; block models, armor stand and item frame bodies fall back to the HSV guess", message, throwable);
	}

	private static final class ReflectiveAccess implements IrisAccess {
		private final MethodHandle getEntity;
		private final MethodHandle setEntity;
		private final MethodHandle getBlockEntity;
		private final MethodHandle setBlockEntity;
		private final MethodHandle getItem;
		private final MethodHandle setItem;

		private ReflectiveAccess() throws ReflectiveOperationException {
			MethodType intGetter = MethodType.methodType(int.class);
			MethodType intSetter = MethodType.methodType(void.class, int.class);
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			Class<?> state = Class.forName("net.irisshaders.iris.uniforms.CapturedRenderingState");
			Object instance;
			try {
				instance = lookup.findStaticGetter(state, "INSTANCE", state).invoke();
			} catch (Throwable throwable) {
				throw new ReflectiveOperationException(throwable);
			}
			getEntity = lookup.findVirtual(state, "getCurrentRenderedEntity", intGetter).bindTo(instance);
			setEntity = lookup.findVirtual(state, "setCurrentEntity", intSetter).bindTo(instance);
			getBlockEntity = lookup.findVirtual(state, "getCurrentRenderedBlockEntity", intGetter).bindTo(instance);
			setBlockEntity = lookup.findVirtual(state, "setCurrentBlockEntity", intSetter).bindTo(instance);
			getItem = lookup.findVirtual(state, "getCurrentRenderedItem", intGetter).bindTo(instance);
			setItem = lookup.findVirtual(state, "setCurrentRenderedItem", intSetter).bindTo(instance);
		}

		@Override
		public boolean isColorProgressPackActive() {
			return IrisPackCompat.isColorProgressPackActive();
		}

		@Override
		public int entity() throws Throwable {
			return (int) getEntity.invokeExact();
		}

		@Override
		public int blockEntity() throws Throwable {
			return (int) getBlockEntity.invokeExact();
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
		public void setBlockEntity(int id) throws Throwable {
			setBlockEntity.invokeExact(id);
		}

		@Override
		public void setItem(int id) throws Throwable {
			setItem.invokeExact(id);
		}
	}
}
