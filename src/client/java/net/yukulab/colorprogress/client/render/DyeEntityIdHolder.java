package net.yukulab.colorprogress.client.render;

/** A submit that remembers the dye-owned Iris entity id that was current when it was submitted ({@code 0} for none). */
public interface DyeEntityIdHolder {
	int colorprogress$dyeEntityId();

	void colorprogress$setDyeEntityId(int id);
}
