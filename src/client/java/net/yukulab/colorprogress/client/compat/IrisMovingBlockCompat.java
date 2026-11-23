package net.yukulab.colorprogress.client.compat;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.block.state.BlockState;
import net.yukulab.colorprogress.iris.ShaderIdMapKt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Falling blocks, blocks moved by pistons and the temporary blocks of the level renderer reach Iris as
 * {@code MOVING_BLOCK} geometry whose vertices carry the block id in {@code mc_Entity}; vanilla's moving block
 * renderer never sets it. While such a group is built, the vertex builder handed out for each quad is marked
 * with the id Iris itself holds for the submitted block state, the table placed blocks are drawn with, so a
 * moving block follows the same classification and overrides as the placed one. Blocks that table has no color
 * id for are left without an id and keep the HSV guess.
 *
 * <p>Everything runs on the render thread. The mark is only a field of the builder, and the vertices of a quad
 * are written after the builder is handed out, so the mark stays on until the builder changes, a block without
 * id follows, or the group ends.
 */
public final class IrisMovingBlockCompat {
	public static final int NO_ID = -1;
	private static final Logger LOGGER = LoggerFactory.getLogger(IrisMovingBlockCompat.class);
	private static boolean stopped = !FabricLoader.getInstance().isModLoaded("iris");
	private static Access access;
	private static Group current;
	private static int warnings;

	private IrisMovingBlockCompat() { }

	/** Block id lookup of Iris: the raw value of the block state, whatever it means. */
	public interface BlockIds {
		int rawId(BlockState state);
	}

	/** The part of Iris this compat reads and writes; replaced in tests, reflective otherwise. */
	public interface Access {
		/** The id table, {@code null} while Iris has none (no shader pack loaded yet). */
		BlockIds blockIds() throws Throwable;

		boolean isMarkable(Object builder);

		void begin(Object builder, int id) throws Throwable;

		void end(Object builder) throws Throwable;
	}

	/** One build group of the moving block renderer; {@code null} everywhere when it is not marked. */
	public static final class Group {
		private final Object owner;
		private final Access origin;
		private final BlockIds ids;
		private final Group outer;
		private int currentId = NO_ID;
		private Object builder;

		private Group(Object owner, Access origin, BlockIds ids, Group outer) {
			this.owner = owner;
			this.origin = origin;
			this.ids = ids;
			this.outer = outer;
		}
	}

	/** Replaces the Iris access (tests); {@code null} resolves Iris by reflection again. */
	public static synchronized void useAccess(Access replacement) {
		access = replacement;
		stopped = replacement == null && !FabricLoader.getInstance().isModLoaded("iris");
		current = null;
		warnings = 0;
	}

	/** Adapts Iris's block state id table; a block state without an entry reads as {@link #NO_ID}. */
	public static BlockIds adapt(Object2IntMap<BlockState> table) {
		return state -> table.getOrDefault(state, NO_ID);
	}

	/** The id a moving block carries for a raw table value: the altar or a color id, anything else is none. */
	public static int normalize(int raw) {
		boolean color = raw >= ShaderIdMapKt.COLOR_ID_BASE && raw < ShaderIdMapKt.COLOR_ID_BASE + ShaderIdMapKt.COLOR_COUNT;
		return color || raw == ShaderIdMapKt.ALTAR_ID ? raw : NO_ID;
	}

	/**
	 * Opens the marking of one build group of {@code owner}, a moving block feature renderer. {@code null} when
	 * another pack is active, Iris has no id table yet or the compat stopped.
	 */
	public static Group beginGroup(Object owner) {
		if (stopped || !IrisPackCompat.isColorProgressPackActive()) {
			return null;
		}
		Access resolved = resolve();
		if (resolved == null) {
			return null;
		}
		try {
			BlockIds ids = resolved.blockIds();
			if (ids == null) {
				return null;
			}
			Group group = new Group(owner, resolved, ids, current);
			current = group;
			return group;
		} catch (Throwable throwable) {
			stop("Unable to read the Iris block ids", throwable);
			return null;
		}
	}

	/** The block state whose quads the group builds from now on. */
	public static void select(BlockState state) {
		Group group = current;
		if (group == null || stopped) {
			return;
		}
		try {
			group.currentId = normalize(group.ids.rawId(state));
		} catch (Throwable throwable) {
			group.currentId = NO_ID;
			stop("Unable to read the Iris block ids", throwable);
		}
		if (group.currentId == NO_ID) {
			// The previous submit's quads are complete: a block without id must not inherit its mark.
			release(group);
		}
	}

	/** Marks the builder just handed out by {@code owner} with the id of the selected block. */
	public static void stamp(Object owner, Object builder, boolean outline) {
		Group group = current;
		if (group == null || group.owner != owner || outline || stopped || !group.origin.isMarkable(builder)) {
			return;
		}
		try {
			// The builder reference is only dropped once its mark is known to be gone, so a failure keeps it
			// for the cleanup below and at the end of the group.
			if (group.builder != null && group.builder != builder) {
				group.origin.end(group.builder);
				group.builder = null;
			}
			if (group.currentId != NO_ID) {
				group.builder = builder;
				group.origin.begin(builder, group.currentId);
			} else if (group.builder == builder) {
				group.origin.end(builder);
				group.builder = null;
			}
		} catch (Throwable throwable) {
			stop("Unable to mark a moving block vertex builder", throwable);
			release(group);
		}
	}

	/** Ends the marking, whatever stopped it, so no id outlives the group. */
	public static void endGroup(Group group) {
		if (group == null) {
			return;
		}
		current = group.outer;
		release(group);
	}

	/**
	 * Takes the mark off the builder the group still holds, through the access that marked it, also after the
	 * compat stopped. The reference is kept while that fails; a failure is reported every time.
	 */
	private static void release(Group group) {
		Object marked = group.builder;
		if (marked == null) {
			return;
		}
		try {
			group.origin.end(marked);
			group.builder = null;
		} catch (Throwable throwable) {
			// The reference stays for the next attempt; the diagnostic is the one-time stop message.
			stop("Unable to clear the id of a moving block vertex builder", throwable);
		}
	}

	private static Access resolve() {
		Access resolved = access;
		if (resolved == null) {
			try {
				resolved = new ReflectiveAccess();
			} catch (Throwable throwable) {
				stop("Iris block ids are unavailable", throwable);
				return null;
			}
			access = resolved;
		}
		return resolved;
	}

	private static void stop(String message, Throwable throwable) {
		if (!stopped) {
			warnings++;
			LOGGER.warn("{}; moving blocks fall back to the HSV guess", message, throwable);
		}
		stopped = true;
	}

	/** How many warnings were logged since the access was last replaced (tests pin that a failure logs once). */
	static int warnings() {
		return warnings;
	}

	private static final class ReflectiveAccess implements Access {
		private final MethodHandle settings;
		private final MethodHandle blockStateIds;
		private final Class<?> sensitive;
		private final MethodHandle begin;
		private final MethodHandle end;

		private ReflectiveAccess() throws ReflectiveOperationException {
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			Class<?> worldSettings = Class.forName("net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings");
			settings = lookup.findStaticGetter(worldSettings, "INSTANCE", worldSettings);
			blockStateIds = lookup.findVirtual(worldSettings, "getBlockStateIds", MethodType.methodType(Object2IntMap.class));
			sensitive = Class.forName("net.irisshaders.iris.vertices.BlockSensitiveBufferBuilder");
			begin = lookup.findVirtual(sensitive, "beginBlock",
				MethodType.methodType(void.class, int.class, byte.class, byte.class, int.class, int.class, int.class));
			end = lookup.findVirtual(sensitive, "endBlock", MethodType.methodType(void.class));
		}

		@Override
		@SuppressWarnings("unchecked")
		public BlockIds blockIds() throws Throwable {
			Object instance = settings.invoke();
			Object table = blockStateIds.invoke(instance);
			return table == null ? null : adapt((Object2IntMap<BlockState>) table);
		}

		@Override
		public boolean isMarkable(Object builder) {
			return sensitive.isInstance(builder);
		}

		@Override
		public void begin(Object builder, int id) throws Throwable {
			begin.invoke(builder, id, (byte) 0, (byte) 0, 0, 0, 0);
		}

		@Override
		public void end(Object builder) throws Throwable {
			end.invoke(builder);
		}
	}
}
