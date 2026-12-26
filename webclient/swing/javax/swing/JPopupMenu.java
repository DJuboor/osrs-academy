package javax.swing;

import academy.awt.Host;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.Screens;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.border.LineBorder;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;

/** A menu over everything, until a press elsewhere, Escape or a choice. */
public class JPopupMenu extends JComponent {
	private final List<PopupMenuListener> listeners = new CopyOnWriteArrayList<>();

	private Component invoker;

	public JPopupMenu() {
		super.setVisible(false);
		setOpaque(true);
		setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
		setBorder(new LineBorder(Look.BORDER));
	}

	@Override
	protected Color lookBackground() {
		return Look.MENU;
	}

	public JMenuItem add(JMenuItem item) {
		super.add(item);
		return item;
	}

	public void addSeparator() {
		add(Box.createVerticalStrut(5));
	}

	public void setLightWeightPopupEnabled(boolean light) {
	}

	public void addPopupMenuListener(PopupMenuListener l) {
		listeners.add(l);
	}

	/** What it was last shown over. */
	public Component getInvoker() {
		return invoker;
	}

	public void show(Component by, int x, int y) {
		invoker = by;
		for (PopupMenuListener l : listeners) {
			l.popupMenuWillBecomeVisible(new PopupMenuEvent(this));
		}
		if (getComponentCount() == 0) {
			return;
		}
		Point at = by == null ? new Point() : by.getLocationOnScreen();
		Dimension d = getPreferredSize();
		setSize(d);
		setLocation(Math.max(0, Math.min(at.x + x, Host.width - d.width)), Math.max(0, Math.min(at.y + y, Host.height - d.height)));
		setVisible(true);
	}

	@Override
	public void setVisible(boolean on) {
		if (on == isVisible()) {
			return;
		}
		super.setVisible(on);
		if (on) {
			Screens.show(this);
		} else {
			for (PopupMenuListener l : listeners) {
				l.popupMenuWillBecomeInvisible(new PopupMenuEvent(this));
			}
			Screens.hide(this);
		}
	}
}
