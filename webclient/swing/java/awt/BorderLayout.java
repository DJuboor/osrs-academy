package java.awt;

public class BorderLayout implements LayoutManager2 {
	public static final String NORTH = "North", SOUTH = "South", EAST = "East", WEST = "West", CENTER = "Center";
	public static final String PAGE_START = "First", PAGE_END = "Last", LINE_START = "Before", LINE_END = "After";
	private final int hgap, vgap;
	/** North, south, west, east, centre. */
	private final Component[] at = new Component[5];

	public BorderLayout() {
		this(0, 0);
	}

	public BorderLayout(int hgap, int vgap) {
		this.hgap = hgap;
		this.vgap = vgap;
	}

	@Override
	public void addLayoutComponent(Component c, Object side) {
		String s = side == null ? CENTER : (String) side;
		at[s.equals(NORTH) || s.equals(PAGE_START) ? 0 : s.equals(SOUTH) || s.equals(PAGE_END) ? 1 : s.equals(WEST) || s.equals(LINE_START) ? 2 : s.equals(EAST) || s.equals(LINE_END) ? 3 : 4] = c;
	}

	@Override
	public void addLayoutComponent(String name, Component c) {
		addLayoutComponent(c, name);
	}

	@Override
	public void removeLayoutComponent(Component c) {
		for (int i = 0; i < at.length; i++) {
			if (at[i] == c) {
				at[i] = null;
			}
		}
	}

	private Component shown(int i) {
		return at[i] != null && at[i].isVisible() ? at[i] : null;
	}

	private Dimension size(Container p, boolean least) {
		Insets in = p.getInsets();
		int w = 0, h = 0, across = 0;
		for (int i = 4; i >= 0; i--) {
			Component c = shown(i);
			if (c == null) {
				continue;
			}
			Dimension d = least ? c.getMinimumSize() : c.getPreferredSize();
			if (i >= 2) {
				across += d.width + (i < 4 ? hgap : 0);
				h = Math.max(h, d.height);
			} else {
				w = Math.max(w, d.width);
				h += d.height + vgap;
			}
		}
		return new Dimension(Math.max(w, across) + in.left + in.right, h + in.top + in.bottom);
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
		int top = in.top, bottom = p.getHeight() - in.bottom, left = in.left, right = p.getWidth() - in.right;
		Component c = shown(0);
		if (c != null) {
			int h = height(c, right - left);
			c.setBounds(left, top, right - left, h);
			top += h + vgap;
		}
		if ((c = shown(1)) != null) {
			int h = height(c, right - left);
			c.setBounds(left, bottom - h, right - left, h);
			bottom -= h + vgap;
		}
		if ((c = shown(3)) != null) {
			int w = c.getPreferredSize().width;
			c.setBounds(right - w, top, w, bottom - top);
			right -= w + hgap;
		}
		if ((c = shown(2)) != null) {
			int w = c.getPreferredSize().width;
			c.setBounds(left, top, w, bottom - top);
			left += w + hgap;
		}
		if ((c = shown(4)) != null) {
			c.setBounds(left, top, right - left, bottom - top);
		}
	}

	/** Its height at that width: text wraps to it. */
	private static int height(Component c, int w) {
		c.setSize(w, c.getHeight());
		return c.getPreferredSize().height;
	}

	@Override
	public Dimension maximumLayoutSize(Container target) {
		return new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE);
	}

	@Override
	public float getLayoutAlignmentX(Container target) {
		return 0.5f;
	}

	@Override
	public float getLayoutAlignmentY(Container target) {
		return 0.5f;
	}

	@Override
	public void invalidateLayout(Container target) {
	}
}
