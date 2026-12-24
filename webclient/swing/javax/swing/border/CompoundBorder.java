package javax.swing.border;

import java.awt.Component;
import java.awt.Graphics;
import java.awt.Insets;

public class CompoundBorder extends AbstractBorder {
	private final Border outside, inside;

	public CompoundBorder(Border outside, Border inside) {
		this.outside = outside;
		this.inside = inside;
	}

	private static Insets of(Border b, Component c) {
		return b == null ? new Insets(0, 0, 0, 0) : b.getBorderInsets(c);
	}

	@Override
	public Insets getBorderInsets(Component c) {
		Insets o = of(outside, c), i = of(inside, c);
		return new Insets(o.top + i.top, o.left + i.left, o.bottom + i.bottom, o.right + i.right);
	}

	@Override
	public void paintBorder(Component c, Graphics g, int x, int y, int w, int h) {
		if (outside != null) {
			outside.paintBorder(c, g, x, y, w, h);
		}
		if (inside != null) {
			Insets o = of(outside, c);
			inside.paintBorder(c, g, x + o.left, y + o.top, w - o.left - o.right, h - o.top - o.bottom);
		}
	}
}
