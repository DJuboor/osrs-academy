package javax.swing.border;

import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;

public class MatteBorder extends EmptyBorder {
	private final Color color;

	public MatteBorder(int top, int left, int bottom, int right, Color color) {
		super(top, left, bottom, right);
		this.color = color;
	}

	@Override
	public void paintBorder(Component c, Graphics g, int x, int y, int w, int h) {
		g.setColor(color == null ? c.getForeground() : color);
		g.fillRect(x, y, w, top);
		g.fillRect(x, y + h - bottom, w, bottom);
		g.fillRect(x, y + top, left, h - top - bottom);
		g.fillRect(x + w - right, y + top, right, h - top - bottom);
	}
}
