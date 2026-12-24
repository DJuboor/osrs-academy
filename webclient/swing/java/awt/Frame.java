package java.awt;

import academy.awt.Host;

/** The game's window: the page, whatever size it is asked to be. */
public class Frame extends Window {
	public static final int NORMAL = 0, MAXIMIZED_BOTH = 6;
	static volatile Frame shown;
	private String title = "";

	public Frame() {
	}

	public Frame(String title) {
		this.title = title;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	@Override
	public void setVisible(boolean on) {
		visible = on;
		if (on) {
			shown = this;
		}
	}

	@Override
	public int getWidth() {
		return Host.width;
	}

	@Override
	public int getHeight() {
		return Host.height;
	}

	@Override
	public void setSize(int width, int height) {
	}

	@Override
	public void setLocation(int x, int y) {
	}

	@Override
	public void setLocationRelativeTo(Component c) {
	}

	@Override
	public Point getLocationOnScreen() {
		return new Point();
	}

	/** The canvas and the sidebar are placed by the client. */
	@Override
	public void doLayout() {
	}

	@Override
	public void pack() {
	}

	@Override
	public void dispose() {
	}

	public void setResizable(boolean resizable) {
	}

	public void setUndecorated(boolean undecorated) {
	}

	public int getExtendedState() {
		return MAXIMIZED_BOTH;
	}

	public void setExtendedState(int state) {
	}
}
