package java.awt;

import java.util.HashMap;
import java.util.Map;

public class CardLayout implements LayoutManager2 {
	private final Map<String, Component> cards = new HashMap<>();
	private Component shown;

	public CardLayout() {
	}

	public CardLayout(int hgap, int vgap) {
	}

	@Override
	public void addLayoutComponent(Component c, Object name) {
		cards.put((String) name, c);
		if (shown == null) {
			shown = c;
		}
		c.setVisible(c == shown);
	}

	@Override
	public void addLayoutComponent(String name, Component c) {
		addLayoutComponent(c, name);
	}

	@Override
	public void removeLayoutComponent(Component c) {
		cards.values().remove(c);
		if (shown == c) {
			shown = null;
		}
	}

	public void show(Container p, String name) {
		Component c = cards.get(name);
		if (c != null && c != shown) {
			if (shown != null) {
				shown.setVisible(false);
			}
			shown = c;
			c.setVisible(true);
			p.revalidate();
		}
	}

	private static Dimension size(Container p, boolean least) {
		Insets in = p.getInsets();
		int w = 0, h = 0;
		for (Component c : p.getComponents()) {
			Dimension d = least ? c.getMinimumSize() : c.getPreferredSize();
			w = Math.max(w, d.width);
			h = Math.max(h, d.height);
		}
		return new Dimension(w + in.left + in.right, h + in.top + in.bottom);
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
	public Dimension maximumLayoutSize(Container p) {
		return new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE);
	}

	@Override
	public void layoutContainer(Container p) {
		Insets in = p.getInsets();
		for (Component c : p.getComponents()) {
			c.setBounds(in.left, in.top, p.getWidth() - in.left - in.right, p.getHeight() - in.top - in.bottom);
		}
	}

	@Override
	public float getLayoutAlignmentX(Container p) {
		return 0.5f;
	}

	@Override
	public float getLayoutAlignmentY(Container p) {
		return 0.5f;
	}

	@Override
	public void invalidateLayout(Container p) {
	}
}
