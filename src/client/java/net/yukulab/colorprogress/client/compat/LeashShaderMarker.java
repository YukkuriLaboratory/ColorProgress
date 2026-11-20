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
 * The id is resolved like the {@code leash_knot} entry of {@code entity.properties}, which moves with the lead's
 * color, so a changed assignment reloads the pack and recompiles the leash with it.
 */
public final class LeashShaderMarker {
	public static final String LEASH_PROGRAM = "leash";
	public static final String UNMARKED = "const int COLORPROGRESS_LEASH_COLOR_ID = -1;";
	private static final Logger LOGGER = LoggerFactory.getLogger(LeashShaderMarker.class);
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
		return mark(fragment, ShaderIdMapKt.colorId(ColorLookup.INSTANCE.resolveSource(EntityColorBindings.INSTANCE.getLEASH_ITEM()).getColor()));
	}

	public static String mark(String fragment, int colorId) {
		return fragment.replace(UNMARKED, "const int COLORPROGRESS_LEASH_COLOR_ID = " + colorId + ";");
	}
}
