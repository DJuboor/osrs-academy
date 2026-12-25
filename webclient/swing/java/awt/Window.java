package java.awt;

import academy.awt.Host;
import java.awt.event.WindowListener;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** A window over the page (a dialog), placed where it is asked; the game's own, a Frame, is the page. */
public class Window extends Container {
	private final List<WindowListener> windowListeners = new CopyOnWriteArrayList<>();
	private Window owner;

	public Window() {
		visible = false;
	}

	public Window(Window owner) {
		this();
		this.owner = owner;
	}

	public void addWindowListener(WindowListener l) {
		windowListeners.add(l);
	}

	public void removeWindowListener(WindowListener l) {
		windowListeners.remove(l);
	}

	/** Nobody is told: the page is the only window there is. */
	public void addWindowFocusListener(java.awt.event.WindowFocusListener l) {
	}

	public void removeWindowFocusListener(java.awt.event.WindowFocusListener l) {
	}

	protected WindowListener[] windowListeners() {
		return windowListeners.toArray(new WindowListener[0]);
	}

	@Override
	public void setVisible(boolean on) {
		if (on) {
			visible = true;
			Screens.show(this);
			Screens.focus(this);
		} else if (visible) {
			visible = false;
			Screens.hide(this);
		}
	}

	public void pack() {
		setSize(getPreferredSize());
	}

	public void setLocationRelativeTo(Component c) {
		Point p = c == null ? new Point() : c.getLocationOnScreen();
		int w = c == null ? Host.width : c.getWidth(), h = c == null ? Host.height : c.getHeight();
		setLocation(Math.max(0, Math.min(Host.width - getWidth(), p.x + (w - getWidth()) / 2)), Math.max(0, Math.min(Host.height - getHeight(), p.y + (h - getHeight()) / 2)));
	}

	public void dispose() {
		setVisible(false);
	}

	public Window getOwner() {
		return owner;
	}

	public void addWindowStateListener(java.awt.event.WindowStateListener l) {
	}

	public void setFocusableWindowState(boolean focusable) {
	}

	public void setIconImage(Image image) {
	}

	public void toFront() {
	}

	public void toBack() {
	}

	public boolean isActive() {
		return true;
	}

	public boolean isFocused() {
		return true;
	}

	public boolean isAlwaysOnTop() {
		return false;
	}

	public boolean isAlwaysOnTopSupported() {
		return false;
	}

	public void setAlwaysOnTop(boolean onTop) {
	}
}
