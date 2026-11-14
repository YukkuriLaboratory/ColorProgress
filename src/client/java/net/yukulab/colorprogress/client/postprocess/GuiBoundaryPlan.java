package net.yukulab.colorprogress.client.postprocess;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import net.minecraft.client.renderer.state.gui.GuiRenderState.TraverseRange;

/** Absolute draw cuts. A frost flush includes a coincident metadata-only transfer. */
public final class GuiBoundaryPlan {
	public enum Operation { FULL_SEGMENT, METADATA_ONLY }
	public record Cut(int drawIndex, TraverseRange range, Operation operation) {}

	private final TreeMap<Integer, Cut> cuts = new TreeMap<>();
	private boolean dimmerSeen;

	public void reset() {
		cuts.clear();
		dimmerSeen = false;
	}

	public void addFrost(TraverseRange range, int drawIndex) {
		cuts.put(drawIndex, new Cut(drawIndex, range, Operation.FULL_SEGMENT));
		cuts.put(drawIndex + 1, new Cut(drawIndex + 1, range, Operation.FULL_SEGMENT));
	}

	public void addDimmer(TraverseRange range, int drawIndex) {
		if (dimmerSeen) return;
		dimmerSeen = true;
		cuts.putIfAbsent(drawIndex, new Cut(drawIndex, range, Operation.METADATA_ONLY));
	}

	public List<Cut> cuts(TraverseRange range, int start, int end) {
		if (cuts.isEmpty()) return List.of();
		List<Cut> result = new ArrayList<>();
		for (Cut cut : cuts.subMap(start, true, end, true).values()) {
			if (cut.range() == range && (cut.drawIndex() < end || cut.operation() == Operation.FULL_SEGMENT)) result.add(cut);
		}
		return result;
	}
}
