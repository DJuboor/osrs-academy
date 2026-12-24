package javax.swing;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;

public class JCheckBox extends JToggleButton {
	private static Icon box(boolean on) {
		return new Icon() {
			@Override
			public int getIconWidth() {
				return 22;
			}

			@Override
			public int getIconHeight() {
				return 22;
			}

			@Override
			public void paintIcon(Component c, Graphics g, int x, int y) {
				g.setColor(((AbstractButton) c).getModel().isRollover() ? Look.HOVER : Look.CONTROL);
				g.fillRect(x, y, 22, 22);
				g.setColor(Look.BORDER);
				g.drawRect(x, y, 21, 21);
				if (on) {
					Graphics2D d = (Graphics2D) g.create();
					d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
					d.setStroke(new BasicStroke(2.5f));
					d.setColor(c.isEnabled() ? Look.ACCENT : Look.FAINT);
					d.drawLine(x + 6, y + 11, x + 9, y + 15);
					d.drawLine(x + 9, y + 15, x + 16, y + 7);
					d.dispose();
				}
			}
		};
	}

	public JCheckBox() {
		this("");
	}

	public JCheckBox(String text) {
		this(text, false);
	}

	public JCheckBox(String text, boolean on) {
		super(text, box(false));
		setSelectedIcon(box(true));
		setHorizontalAlignment(LEADING);
		setSelected(on);
	}

	@Override
	protected boolean framed() {
		return false;
	}

	@Override
	public Insets getInsets() {
		return getBorder() != null ? super.getInsets() : new Insets(2, 2, 2, 2);
	}

	@Override
	protected Color lookForeground() {
		return Look.TEXT;
	}
}
