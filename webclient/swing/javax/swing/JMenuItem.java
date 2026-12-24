package javax.swing;

import java.awt.AWTEvent;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.event.MouseEvent;

public class JMenuItem extends AbstractButton {
	public JMenuItem() {
		this(null, null);
	}

	public JMenuItem(String text) {
		this(text, null);
	}

	public JMenuItem(String text, Icon icon) {
		super(text, icon);
		setHorizontalAlignment(LEADING);
		setFocusable(false);
	}

	@Override
	protected void own(AWTEvent e) {
		if (e.getID() == MouseEvent.MOUSE_RELEASED && contains(((MouseEvent) e).getPoint()) && getParent() instanceof JPopupMenu) {
			getParent().setVisible(false);
		}
		super.own(e);
	}

	@Override
	protected Color lookForeground() {
		return Look.TEXT;
	}

	@Override
	public Insets getInsets() {
		return getBorder() != null ? super.getInsets() : new Insets(3, 10, 3, 10);
	}

	@Override
	protected Dimension mostSize() {
		return new Dimension(Short.MAX_VALUE, getPreferredSize().height);
	}

	@Override
	protected void paintComponent(Graphics g) {
		g.setColor(getModel().isRollover() && isEnabled() ? Look.SELECTED : Look.MENU);
		g.fillRect(0, 0, getWidth(), getHeight());
		content(g, Look.inside(this));
	}
}
