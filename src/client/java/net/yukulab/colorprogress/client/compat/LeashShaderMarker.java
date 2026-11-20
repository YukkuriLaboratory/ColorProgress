package net.yukulab.colorprogress.client.compat;

import net.yukulab.colorprogress.color.ColorLookup;
import net.yukulab.colorprogress.color.EntityColorBindings;
import net.yukulab.colorprogress.iris.ShaderIdMapKt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The vanilla leash string is drawn by a Basic program without entity or item ids. The pack's fragment source
 * carries {@link #UNMARKED}; only while Iris compiles the program named {@value #LEASH_PROGRAM} it is rewritten
 * to the lead's color id, so every other Basic program (lines, debug shapes, shadows) stays on the HSV guess.
 *
 * <p>The id is baked into the compiled program, so the id it was compiled with is remembered:
 * {@link #isStale()} tells the sync handler that the lead's color changed since, even when no shader property
 * file changed (the leash knot in {@code entity.properties} may already hold the new color).
 */
public final class LeashShaderMarker {
	public static final String LEASH_PROGRAM = "leash";
	public static final String UNMARKED = "const int COLORPROGRESS_LEASH_COLOR_ID = -1;";
	public static final int NONE = -1;
	private static final Logger LOGGER = LoggerFactory.getLogger(LeashShaderMarker.class);
	private static volatile int compiledColorId = NONE;
	private static boolean warned;

	private LeashShaderMarker() { }

	public static String mark(String programName, String fragment) {
		if (!LEASH_PROGRAM.equals(programName) || fragment == null) {
			return fragment;
		}
		if (!fragment.contains(UNMARKED)) {
			if (!warned) {
				warned = true;
				LOGGER.info("The active shader pack has no leash color marker; the leash keeps the pack's own coloring");
			}
			return fragment;
		}
		int colorId = expectedColorId();
		compiledColorId = colorId;
		return mark(fragment, colorId);
	}

	public static String mark(String fragment, int colorId) {
		return fragment.replace(UNMARKED, "const int COLORPROGRESS_LEASH_COLOR_ID = " + colorId + ";");
	}

	/** The color id the leash must currently be compiled with: the lead's resolved color. */
	public static int expectedColorId() {
		return ShaderIdMapKt.colorId(ColorLookup.INSTANCE.resolveSource(EntityColorBindings.INSTANCE.getLEASH_ITEM()).getColor());
	}

	/** Whether a compiled leash program carries a color other than the lead's current one. */
	public static boolean isStale() {
		int compiled = compiledColorId;
		return compiled != NONE && compiled != expectedColorId();
	}

	/** Forgets the compiled id; the next compilation of the leash program records it again. */
	public static void forgetCompiled() {
		compiledColorId = NONE;
	}
}
