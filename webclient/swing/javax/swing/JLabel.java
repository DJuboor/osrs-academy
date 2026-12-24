package javax.swing;

import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Rectangle;
import javax.swing.plaf.LabelUI;
import javax.swing.plaf.basic.BasicLabelUI;

public class JLabel extends JComponent implements SwingConstants {
	private static final BasicLabelUI PLAIN = new BasicLabelUI();
	private BasicLabelUI ui = PLAIN;
	private String text;
	private Words words;
	private Icon icon, faded;
	private int across, down = CENTER, gap = 4;

	public JLabel() {
		this(null, null, LEADING);
	}

	public JLabel(String text) {
		this(text, null, LEADING);
	}

	public JLabel(Icon icon) {
		this(null, icon, CENTER);
	}

	public JLabel(Icon icon, int across) {
		this(null, icon, across);
	}

	public JLabel(String text, int across) {
		this(text, null, across);
	}

	public JLabel(String text, Icon icon, int across) {
		this.text = text;
		this.icon = icon;
		this.across = across;
	}

	public void setUI(LabelUI ui) {
		this.ui = (BasicLabelUI) ui;
	}

	public String getText() {
		return text;
	}

	public void setText(String text) {
		if (!java.util.Objects.equals(text, this.text)) {
			this.text = text;
			words = null;
			revalidate();
		}
	}

	public Icon getIcon() {
		return icon;
	}

	public void setIcon(Icon icon) {
		boolean same = this.icon != null && icon != null && this.icon.getIconWidth() == icon.getIconWidth() && this.icon.getIconHeight() == icon.getIconHeight();
		this.icon = icon;
		if (same) {
			repaint();
		} else {
			revalidate();
		}
	}

	public void setDisabledIcon(Icon icon) {
		faded = icon;
	}

	public void setIconTextGap(int gap) {
		this.gap = gap;
		revalidate();
	}

	public int getHorizontalAlignment() {
		return across;
	}

	public void setHorizontalAlignment(int side) {
		across = side;
		repaint();
	}

	public void setVerticalAlignment(int side) {
		down = side;
		repaint();
	}

	@Override
	public void setFont(java.awt.Font f) {
		super.setFont(f);
		words = null;
	}

	@Override
	protected float lookAlignmentX() {
		return 0;
	}

	private Words words() {
		if (words == null && Words.html(text)) {
			words = new Words(text, getFont());
		}
		return words;
	}

	@Override
	public void setSize(int w, int h) {
		boolean wraps = w != getWidth() && words() != null;
		super.setSize(w, h);
		if (wraps) {
			revalidate();
		}
	}

	private int besideIcon() {
		return icon == null ? 0 : icon.getIconWidth() + (text == null || text.isEmpty() ? 0 : gap);
	}

	@Override
	protected Dimension wantedSize() {
		java.awt.Insets in = getInsets();
		int w = 0, h = 0;
		if (words() != null) {
			w = words().size(Integer.MAX_VALUE).width;
			int room = getWidth() - in.left - in.right - besideIcon();
			h = words().size(room > 0 && room < w ? room : Integer.MAX_VALUE).height;
		} else if (text != null && !text.isEmpty()) {
			FontMetrics m = metrics();
			w = m.stringWidth(text);
			h = m.getHeight();
		}
		return new Dimension(in.left + in.right + besideIcon() + w, in.top + in.bottom + Math.max(h, icon == null ? 0 : icon.getIconHeight()));
	}

	@Override
	protected Dimension leastSize() {
		return getPreferredSize();
	}

	@Override
	protected Dimension mostSize() {
		return getPreferredSize();
	}

	@Override
	protected void paintComponent(Graphics g) {
		super.paintComponent(g);
		Rectangle in = Look.inside(this);
		Icon shown = isEnabled() || faded == null ? icon : faded;
		boolean written = text != null && !text.isEmpty();
		int room = in.width - besideIcon(), wide = 0;
		String s = text;
		FontMetrics m = null;
		if (words() != null) {
			wide = Math.min(room, words().size(room).width);
		} else if (written) {
			m = metrics();
			s = Look.fit(text, m, room);
			wide = m.stringWidth(s);
		}
		int x = in.x + Look.place(across, in.width, besideIcon() + wide);
		if (shown != null) {
			shown.paintIcon(this, g, x, in.y + Look.place(down, in.height, shown.getIconHeight()));
		}
		x += besideIcon();
		if (words() != null) {
			Dimension d = words().size(room);
			words().paint(g, across == CENTER ? x : in.x + besideIcon() + Look.place(across, room, d.width), in.y + Look.place(down, in.height, d.height), across == CENTER ? wide : room, isEnabled() ? getForeground() : Look.FAINT);
		} else if (written) {
			g.setFont(getFont());
			ui.text(this, g, s, x, in.y + Look.place(down, in.height, m.getHeight()) + m.getAscent());
		}
	}
}
