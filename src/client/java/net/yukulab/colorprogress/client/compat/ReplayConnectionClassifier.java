package net.yukulab.colorprogress.client.compat;

import java.util.stream.Stream;

/** No ReplayMod classes are linked or loaded, including when the mod is absent. */
public final class ReplayConnectionClassifier {
	private ReplayConnectionClassifier() {
	}

	public static boolean isReplayChannel(boolean embedded, Stream<String> handlerClasses) {
		return embedded && handlerClasses.anyMatch(name ->
			name.equals("com.replaymod.replay.FullReplaySender")
				|| name.equals("com.replaymod.replay.QuickReplaySender"));
	}
}
