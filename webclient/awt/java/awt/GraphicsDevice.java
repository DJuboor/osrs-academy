package java.awt;

/** The one screen: the window fills it, at 60 Hz. */
public class GraphicsDevice {
	private final GraphicsConfiguration configuration = new GraphicsConfiguration();

	public GraphicsConfiguration getDefaultConfiguration() {
		return configuration;
	}

	public DisplayMode getDisplayMode() {
		return new DisplayMode(academy.awt.Host.width, academy.awt.Host.height, 32, 60);
	}

	public DisplayMode[] getDisplayModes() {
		return new DisplayMode[] {getDisplayMode()};
	}

	public boolean isFullScreenSupported() {
		return false;
	}

	public void setDisplayMode(DisplayMode mode) {
	}

	public void setFullScreenWindow(Window window) {
	}
}
