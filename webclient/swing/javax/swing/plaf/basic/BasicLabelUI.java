package javax.swing.plaf.basic;

import java.awt.Color;
import java.awt.Graphics;
import javax.swing.JLabel;
import javax.swing.plaf.LabelUI;

/** How a label's plain text is drawn. */
public class BasicLabelUI extends LabelUI {
	public final void text(JLabel l, Graphics g, String s, int x, int y) {
		if (l.isEnabled()) {
			paintEnabledText(l, g, s, x, y);
		} else {
			paintDisabledText(l, g, s, x, y);
		}
	}

	protected void paintEnabledText(JLabel l, Graphics g, String s, int x, int y) {
		g.setColor(l.getForeground());
		g.drawString(s, x, y);
	}

	protected void paintDisabledText(JLabel l, Graphics g, String s, int x, int y) {
		g.setColor(new Color(110, 110, 110));
		g.drawString(s, x, y);
	}
}
