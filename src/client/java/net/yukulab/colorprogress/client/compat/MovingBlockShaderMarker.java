package net.yukulab.colorprogress.client.compat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Translucent moving blocks are drawn by the pack's block program like block entities, but only their vertex
 * format has the {@code mc_Entity} attribute that holds the block id; declaring it for block entities would read
 * an unrelated attribute. The pack's vertex source carries {@link #UNMARKED}, a stub that returns no id; only
 * while Iris compiles the program named {@value #MOVING_BLOCK_PROGRAM} it is rewritten to declare and read
 * {@code mc_Entity}.
 */
public final class MovingBlockShaderMarker {
	public static final String MOVING_BLOCK_PROGRAM = "moving_block";
	public static final String UNMARKED = "vec4 colorprogressMovingBlockEntity() { return vec4(-1.0); }";
	public static final String MARKED = "in vec4 mc_Entity;\nvec4 colorprogressMovingBlockEntity() { return mc_Entity; }";
	private static final Logger LOGGER = LoggerFactory.getLogger(MovingBlockShaderMarker.class);
	private static boolean warned;

	private MovingBlockShaderMarker() { }

	public static String mark(String programName, String vertex) {
		if (!MOVING_BLOCK_PROGRAM.equals(programName) || vertex == null) {
			return vertex;
		}
		if (!vertex.contains(UNMARKED)) {
			if (!warned) {
				warned = true;
				LOGGER.info("The active shader pack has no moving block marker; translucent moving blocks keep the pack's own coloring");
			}
			return vertex;
		}
		return vertex.replace(UNMARKED, MARKED);
	}
}
