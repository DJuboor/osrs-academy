package java.awt;

public class Cursor implements java.io.Serializable {
	public static final int DEFAULT_CURSOR = 0, HAND_CURSOR = 12;
	private final int type;

	public Cursor(int type) {
		this.type = type;
	}

	public int getType() {
		return type;
	}

	public static Cursor getPredefinedCursor(int type) {
		return new Cursor(type);
	}

	public static Cursor getDefaultCursor() {
		return new Cursor(DEFAULT_CURSOR);
	}
}
