package javax.swing.event;

public class ListSelectionEvent extends java.util.EventObject {
	private final int from, to;
	private final boolean adjusting;

	public ListSelectionEvent(Object source, int from, int to, boolean adjusting) {
		super(source);
		this.from = from;
		this.to = to;
		this.adjusting = adjusting;
	}

	public int getFirstIndex() {
		return from;
	}

	public int getLastIndex() {
		return to;
	}

	public boolean getValueIsAdjusting() {
		return adjusting;
	}
}
