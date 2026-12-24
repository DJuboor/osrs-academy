package java.awt.event;

import java.awt.AWTEvent;

public class ItemEvent extends AWTEvent {
	public static final int SELECTED = 1, DESELECTED = 2, ITEM_STATE_CHANGED = 701;
	private final Object item;
	private final int change;

	public ItemEvent(Object source, int id, Object item, int change) {
		super(source, id);
		this.item = item;
		this.change = change;
	}

	public Object getItem() {
		return item;
	}

	public int getStateChange() {
		return change;
	}
}
