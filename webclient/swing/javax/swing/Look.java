package javax.swing;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Rectangle;

/** RuneLite's look (ui/laf/RuneLiteLAF.properties): its colours, and an icon with a text beside it. */
final class Look {
	static final Color BACKGROUND = new Color(40, 40, 40), CONTROL = new Color(30, 30, 30), BORDER = new Color(23, 23, 23);
	static final Color TEXT = new Color(198, 198, 198), FAINT = new Color(110, 110, 110), SELECTED = new Color(77, 77, 77);
	static final Color MENU = new Color(50, 50, 50), TRACK = new Color(25, 25, 25), ACCENT = new Color(220, 138, 0);
	static final Color HOVER = new Color(38, 38, 38), PRESSED = new Color(46, 46, 46);

	private Look() {
	}

	static Font font() {
		Object f = UIManager.get("defaultFont");
		return f == null ? new Font(Font.DIALOG, Font.PLAIN, 12) : (Font) f;
	}

	/** Where [size] starts in [room], by a SwingConstants side. */
	static int place(int side, int room, int size) {
		return side == SwingConstants.CENTER ? (room - size) / 2 : side == SwingConstants.RIGHT || side == SwingConstants.TRAILING || side == SwingConstants.BOTTOM ? room - size : 0;
	}

	/** [s], or its beginning and dots where it is wider than [w]. */
	static String fit(String s, FontMetrics m, int w) {
		if (m.stringWidth(s) <= w) {
			return s;
		}
		int n = s.length();
		while (n > 0 && m.stringWidth(s.substring(0, n) + "...") > w) {
			n--;
		}
		return n == 0 && m.stringWidth("...") > w ? "" : s.substring(0, n) + "...";
	}

	/** An arrow of a menu or a spinner, about [x], [y]. */
	static void arrow(Graphics g, int x, int y, boolean up) {
		for (int i = 0; i < 4; i++) {
			int row = up ? y - 2 + i : y + 1 - i;
			g.fillRect(x - i, row, 2 * i + 1, 1);
		}
	}

	static Rectangle inside(JComponent c) {
		java.awt.Insets in = c.getInsets();
		return new Rectangle(in.left, in.top, c.getWidth() - in.left - in.right, c.getHeight() - in.top - in.bottom);
	}
}
