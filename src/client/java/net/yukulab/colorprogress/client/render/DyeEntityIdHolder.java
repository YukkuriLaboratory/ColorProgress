package net.yukulab.colorprogress.client.render;

import net.yukulab.colorprogress.client.compat.IrisEntityColorCompat;

/**
 * A submit that remembers the Iris ids that were current when it was submitted, or {@code null} when nothing was
 * captured (another shader pack, or Iris unavailable): ids that were captured but are not colors are kept as they are.
 */
public interface DyeEntityIdHolder {
	IrisEntityColorCompat.IdSnapshot colorprogress$idSnapshot();
}
