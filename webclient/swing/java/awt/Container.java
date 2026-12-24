package java.awt;

import java.util.ArrayList;
import java.util.List;

/** Components laid out by a LayoutManager; the first is on top. */
public class Container extends Component {
	private final List<Component> children = new ArrayList<>();
	private LayoutManager layout;

	public Component add(Component c) {
		put(c, null, -1);
		return c;
	}

	public Component add(Component c, int index) {
		put(c, null, index);
		return c;
	}

	public Component add(String name, Component c) {
		put(c, name, -1);
		return c;
	}

	public void add(Component c, Object constraints) {
		put(c, constraints, -1);
	}

	public void add(Component c, Object constraints, int index) {
		put(c, constraints, index);
	}

	protected void put(Component c, Object constraints, int index) {
		if (c.parent != null) {
			c.parent.remove(c);
		}
		children.add(index < 0 || index > children.size() ? children.size() : index, c);
		c.parent = this;
		if (layout instanceof LayoutManager2) {
			((LayoutManager2) layout).addLayoutComponent(c, constraints);
		} else if (layout != null && constraints instanceof String) {
			layout.addLayoutComponent((String) constraints, c);
		}
		if (this instanceof Frame && !(c instanceof Canvas)) {
			Screens.show(c);
		}
		revalidate();
	}

	public void remove(Component c) {
		if (children.remove(c)) {
			if (layout != null) {
				layout.removeLayoutComponent(c);
			}
			Screens.gone(c);
			c.parent = null;
			revalidate();
		}
	}

	public void remove(int index) {
		remove(children.get(index));
	}

	public void removeAll() {
		for (Component c : getComponents()) {
			remove(c);
		}
	}

	public Component[] getComponents() {
		return children.toArray(new Component[0]);
	}

	public Component getComponent(int n) {
		return children.get(n);
	}

	public int getComponentCount() {
		return children.size();
	}

	public int getComponentZOrder(Component c) {
		return children.indexOf(c);
	}

	public void setComponentZOrder(Component c, int index) {
		if (children.remove(c)) {
			children.add(Math.max(0, Math.min(children.size(), index)), c);
			revalidate();
		}
	}

	public LayoutManager getLayout() {
		return layout;
	}

	public void setLayout(LayoutManager layout) {
		this.layout = layout;
		revalidate();
	}

	public Insets getInsets() {
		return new Insets(0, 0, 0, 0);
	}

	@Override
	protected Dimension wantedSize() {
		return layout == null ? getSize() : layout.preferredLayoutSize(this);
	}

	@Override
	protected Dimension leastSize() {
		return layout == null ? getSize() : layout.minimumLayoutSize(this);
	}

	@Override
	protected Dimension mostSize() {
		return layout instanceof LayoutManager2 ? ((LayoutManager2) layout).maximumLayoutSize(this) : super.mostSize();
	}

	public void doLayout() {
		if (layout != null) {
			layout.layoutContainer(this);
		}
	}

	/** Lays out what went stale. Text that wraps can change its height once it has a width: then once or twice more. */
	@Override
	public void validate() {
		for (int i = 0; i < 4 && !valid; i++) {
			valid = true;
			doLayout();
			for (Component c : getComponents()) {
				if (!c.valid && c.visible) {
					c.validate();
				}
			}
		}
	}

	@Override
	public void paint(Graphics g) {
		paintComponents(g);
	}

	public void paintComponents(Graphics g) {
		Rectangle clip = g.getClipBounds();
		for (int i = children.size() - 1; i >= 0; i--) {
			Component c = children.get(i);
			if (c.visible && c.width > 0 && c.height > 0 && (clip == null || clip.intersects(c.x, c.y, c.width, c.height))) {
				Graphics on = g.create(c.x, c.y, c.width, c.height);
				c.paint(on);
				on.dispose();
			}
		}
	}

	public Component findComponentAt(int px, int py) {
		if (!visible || !contains(px, py)) {
			return null;
		}
		for (Component c : getComponents()) {
			if (c.visible && c.contains(px - c.x, py - c.y)) {
				return c instanceof Container ? ((Container) c).findComponentAt(px - c.x, py - c.y) : c;
			}
		}
		return this;
	}

	public Point getMousePosition(boolean allowChildren) {
		return getMousePosition();
	}

	public void setFocusCycleRoot(boolean root) {
	}
}
