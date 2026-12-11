package java.awt;

public class Toolkit {
	private static final Toolkit DEFAULT = new Toolkit();
	private final EventQueue queue = new EventQueue();

	public static Toolkit getDefaultToolkit() {
		return DEFAULT;
	}

	public EventQueue getSystemEventQueue() {
		return queue;
	}

	public Cursor createCustomCursor(Image cursor, Point hotSpot, String name) {
		return new Cursor(Cursor.DEFAULT_CURSOR);
	}

	public java.awt.datatransfer.Clipboard getSystemClipboard() {
		return java.awt.datatransfer.Clipboard.SYSTEM;
	}

	public Dimension getScreenSize() {
		return new Dimension(academy.awt.Host.width, academy.awt.Host.height);
	}

	public void beep() {
	}

	public void sync() {
	}

	public Insets getScreenInsets(GraphicsConfiguration gc) {
		return new Insets(0, 0, 0, 0);
	}
}
