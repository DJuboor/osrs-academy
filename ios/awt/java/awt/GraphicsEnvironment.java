package java.awt;

public class GraphicsEnvironment {
	static final GraphicsDevice DEVICE = new GraphicsDevice();
	private static final GraphicsEnvironment LOCAL = new GraphicsEnvironment();

	public static GraphicsEnvironment getLocalGraphicsEnvironment() {
		return LOCAL;
	}

	public static boolean isHeadless() {
		return false;
	}

	public GraphicsDevice getDefaultScreenDevice() {
		return DEVICE;
	}

	public GraphicsDevice[] getScreenDevices() {
		return new GraphicsDevice[] {DEVICE};
	}

	public Rectangle getMaximumWindowBounds() {
		return new Rectangle(0, 0, academy.awt.Host.width, academy.awt.Host.height);
	}

	public boolean registerFont(Font font) {
		return true;
	}
}
