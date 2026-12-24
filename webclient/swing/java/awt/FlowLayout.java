package java.awt;

public class FlowLayout implements LayoutManager {
	public static final int LEFT = 0, CENTER = 1, RIGHT = 2, LEADING = 3, TRAILING = 4;
	private final int align, hgap, vgap;

	public FlowLayout() {
		this(CENTER, 5, 5);
	}

	public FlowLayout(int align) {
		this(align, 5, 5);
	}

	public FlowLayout(int align, int hgap, int vgap) {
		this.align = align;
		this.hgap = hgap;
		this.vgap = vgap;
	}

	@Override
	public void addLayoutComponent(String name, Component c) {
	}

	@Override
	public void removeLayoutComponent(Component c) {
	}

	private Dimension size(Container p, boolean least) {
		Insets in = p.getInsets();
		int w = hgap, h = 0;
		for (Component c : p.getComponents()) {
			if (c.isVisible()) {
				Dimension d = least ? c.getMinimumSize() : c.getPreferredSize();
				w += d.width + hgap;
				h = Math.max(h, d.height);
			}
		}
		return new Dimension(in.left + in.right + Math.max(w, 2 * hgap), in.top + in.bottom + h + 2 * vgap);
	}

	@Override
	public Dimension preferredLayoutSize(Container p) {
		return size(p, false);
	}

	@Override
	public Dimension minimumLayoutSize(Container p) {
		return size(p, true);
	}

	@Override
	public void layoutContainer(Container p) {
		Insets in = p.getInsets();
		int most = p.getWidth() - in.left - in.right - 2 * hgap, y = in.top + vgap, n = p.getComponentCount();
		for (int from = 0; from < n; ) {
			int to = from, w = 0, h = 0;
			for (; to < n; to++) {
				Component c = p.getComponent(to);
				if (!c.isVisible()) {
					continue;
				}
				Dimension d = c.getPreferredSize();
				if (w > 0 && w + hgap + d.width > most) {
					break;
				}
				c.setSize(d);
				w += (w > 0 ? hgap : 0) + d.width;
				h = Math.max(h, d.height);
			}
			int x = in.left + hgap + (align == CENTER ? (most - w) / 2 : align == RIGHT || align == TRAILING ? most - w : 0);
			for (int i = from; i < to; i++) {
				Component c = p.getComponent(i);
				if (c.isVisible()) {
					c.setLocation(x, y + (h - c.getHeight()) / 2);
					x += c.getWidth() + hgap;
				}
			}
			y += h + vgap;
			from = to;
		}
	}
}
