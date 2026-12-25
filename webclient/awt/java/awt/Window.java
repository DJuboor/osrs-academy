package java.awt;

import java.awt.event.WindowListener;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import academy.awt.Host;

/** The window is the screen: its size is the platform's, whatever it is asked to be. */
public class Window extends Container {
	static volatile Window shown;
	private final List<WindowListener> windowListeners = new CopyOnWriteArrayList<>();

	public void addWindowListener(WindowListener l) {
		windowListeners.add(l);
	}

	public void removeWindowListener(WindowListener l) {
		windowListeners.remove(l);
	}

	/** Nobody is told: the game is the only window there is. */
	public void addWindowFocusListener(java.awt.event.WindowFocusListener l) {
	}

	public void removeWindowFocusListener(java.awt.event.WindowFocusListener l) {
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
	public Point getLocationOnScreen() {
		return new Point();
	}

	@Override
	public void setVisible(boolean visible) {
		super.setVisible(visible);
		if (visible) {
			shown = this;
		}
	}

	public void setLocationRelativeTo(Component c) {
	}

	/** Never maximised or minimised by hand on the phone: no state events. */
	public void addWindowStateListener(java.awt.event.WindowStateListener l) {
	}

	public void setFocusableWindowState(boolean focusable) {
	}

	public void setIconImage(Image image) {
	}

	public void toFront() {
	}

	public void pack() {
	}

	public void dispose() {
	}

	public boolean isActive() {
		return true;
	}

	public boolean isFocused() {
		return true;
	}

	public Window getOwner() {
		return null;
	}

	public boolean isAlwaysOnTop() {
		return false;
	}

	public boolean isAlwaysOnTopSupported() {
		return false;
	}

	public void setAlwaysOnTop(boolean onTop) {
	}

	public void setMinimumSize(Dimension d) {
	}

	public void toBack() {
	}
}
