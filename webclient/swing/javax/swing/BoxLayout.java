package javax.swing;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.LayoutManager2;

/** One line of components: along it each as big as it wants, stretched or squeezed within its limits; across it lined up. */
public class BoxLayout implements LayoutManager2 {
	public static final int X_AXIS = 0, Y_AXIS = 1, LINE_AXIS = 2, PAGE_AXIS = 3;
	private final boolean down;

	public BoxLayout(Container target, int axis) {
		down = axis == Y_AXIS || axis == PAGE_AXIS;
	}

	private int along(Dimension d) {
		return down ? d.height : d.width;
	}

	private int across(Dimension d) {
		return down ? d.width : d.height;
	}

	private float align(Component c) {
		return down ? c.getAlignmentX() : c.getAlignmentY();
	}

	/** kind: 0 least, 1 wanted, 2 most. */
	private static Dimension of(Component c, int kind) {
		return kind == 0 ? c.getMinimumSize() : kind == 1 ? c.getPreferredSize() : c.getMaximumSize();
	}

	private Dimension size(Container p, int kind) {
		long sum = 0;
		int before = 0, after = 0;
		for (Component c : p.getComponents()) {
			if (c.isVisible()) {
				Dimension d = of(c, kind);
				sum += along(d);
				int b = (int) (align(c) * across(d));
				before = Math.max(before, b);
				after = Math.max(after, across(d) - b);
			}
		}
		Insets in = p.getInsets();
		int a = (int) Math.min(Short.MAX_VALUE, sum), b = Math.min(Short.MAX_VALUE, before + after);
		return new Dimension((down ? b : a) + in.left + in.right, (down ? a : b) + in.top + in.bottom);
	}

	@Override
	public Dimension preferredLayoutSize(Container p) {
		return size(p, 1);
	}

	@Override
	public Dimension minimumLayoutSize(Container p) {
		return size(p, 0);
	}

	@Override
	public Dimension maximumLayoutSize(Container p) {
		return size(p, 2);
	}

	@Override
	public void layoutContainer(Container p) {
		Insets in = p.getInsets();
		int wide = p.getWidth() - in.left - in.right, high = p.getHeight() - in.top - in.bottom;
		int room = down ? high : wide, breadth = down ? wide : high, n = 0;
		Component[] all = new Component[p.getComponentCount()];
		for (Component c : p.getComponents()) {
			if (c.isVisible()) {
				all[n++] = c;
			}
		}
		int before = 0, after = 0;
		long wanted = 0, give = 0, take = 0;
		int[] size = new int[n];
		for (int i = 0; i < n; i++) {
			int most = Math.min(breadth, across(of(all[i], 2)));
			if (down) {
				all[i].setSize(most, all[i].getHeight()); // text wraps to its width before its height is asked
			}
			Dimension least = of(all[i], 0), want = of(all[i], 1);
			size[i] = along(want);
			wanted += size[i];
			give += Math.max(0, along(of(all[i], 2)) - size[i]);
			take += Math.max(0, size[i] - along(least));
			int b = (int) (align(all[i]) * across(least));
			before = Math.max(before, b);
			after = Math.max(after, across(least) - b);
		}
		long more = room - wanted;
		for (int i = 0; i < n && more != 0; i++) {
			long part = more > 0 ? Math.max(0, along(of(all[i], 2)) - size[i]) : Math.max(0, size[i] - along(of(all[i], 0)));
			long of = more > 0 ? give : take;
			if (of > 0) {
				size[i] += (int) (more > 0 ? Math.min(part, more * part / of) : -Math.min(part, -more * part / of));
			}
		}
		double line = 0.5;
		if (before + after > 0) {
			line = (double) before / (before + after);
		} else if (n > 0) {
			line = align(all[0]);
		}
		int head = (int) (breadth * line), tail = breadth - head, at = down ? in.top : in.left;
		for (int i = 0; i < n; i++) {
			int most = across(of(all[i], 2));
			int b = Math.min(head, (int) (most * align(all[i]))), a = Math.min(tail, most - (int) (most * align(all[i])));
			if (down) {
				all[i].setBounds(in.left + head - b, at, b + a, size[i]);
			} else {
				all[i].setBounds(at, in.top + head - b, size[i], b + a);
			}
			at += size[i];
		}
	}

	@Override
	public void addLayoutComponent(Component c, Object constraints) {
	}

	@Override
	public void addLayoutComponent(String name, Component c) {
	}

	@Override
	public void removeLayoutComponent(Component c) {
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
