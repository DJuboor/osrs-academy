package javax.swing.event;

public class ListDataEvent extends java.util.EventObject {
	public static final int CONTENTS_CHANGED = 0, INTERVAL_ADDED = 1, INTERVAL_REMOVED = 2;
	private final int type, from, to;

	public ListDataEvent(Object source, int type, int from, int to) {
		super(source);
		this.type = type;
		this.from = from;
		this.to = to;
	}

	public int getType() {
		return type;
	}

	public int getIndex0() {
		return from;
	}

	public int getIndex1() {
		return to;
	}
}
