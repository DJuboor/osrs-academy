package java.awt;

import java.util.ArrayList;
import java.util.List;

public class Container extends Component {
	public Point getMousePosition(boolean allowChildren) {
		return null;
	}

	private final List<Component> children = new ArrayList<>();

	public synchronized Component add(Component c) {
		if (c == null) { // a part a panel that does nothing gave: nothing to add
			return null;
		}
		children.add(c);
		c.parent = this;
		return c;
	}

	public synchronized void remove(Component c) {
		if (children.remove(c)) {
			c.parent = null;
		}
	}

	public synchronized Component[] getComponents() {
		return children.toArray(new Component[0]);
	}

	public void setLayout(LayoutManager layout) {
	}

	public Insets getInsets() {
		return new Insets(0, 0, 0, 0);
	}

	public void setFocusCycleRoot(boolean root) {
	}

	public void validate() {
	}

	public synchronized Component add(Component c, int index) {
		if (c == null) {
			return null;
		}
		children.remove(c);
		children.add(index < 0 || index > children.size() ? children.size() : index, c);
		c.parent = this;
		return c;
	}

	public void add(Component c, Object constraints) {
		add(c);
	}

	public void add(Component c, Object constraints, int index) {
		add(c, index);
	}

	public Component add(String name, Component c) {
		return add(c);
	}

	public synchronized Component getComponent(int n) {
		return children.get(n);
	}

	public synchronized int getComponentCount() {
		return children.size();
	}

	public synchronized void remove(int index) {
		children.remove(index).parent = null;
	}

	public synchronized void removeAll() {
		for (Component c : children) {
			c.parent = null;
		}
		children.clear();
	}

	public synchronized void setComponentZOrder(Component c, int index) {
		if (children.remove(c)) {
			children.add(Math.max(0, Math.min(children.size(), index)), c);
		}
	}

	public Component findComponentAt(int x, int y) {
		return contains(x, y) ? this : null;
	}

	public void paintComponents(Graphics g) {
	}

	public LayoutManager getLayout() {
		return null;
	}

	public void doLayout() {
	}
}
