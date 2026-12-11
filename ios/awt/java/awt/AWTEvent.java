package java.awt;

public abstract class AWTEvent extends java.util.EventObject {
	protected int id;
	protected boolean consumed;

	public AWTEvent(Object source, int id) {
		super(source);
		this.id = id;
	}

	public int getID() {
		return id;
	}

	protected void consume() {
		consumed = true;
	}

	protected boolean isConsumed() {
		return consumed;
	}
}
