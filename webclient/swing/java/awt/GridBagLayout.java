package java.awt;

import java.util.HashMap;
import java.util.Map;

/** Columns and rows as wide and high as what is in them asks, the room left over (or missing) shared by weight. */
public class GridBagLayout implements LayoutManager2 {
	private final Map<Component, GridBagConstraints> asked = new HashMap<>();

	public void setConstraints(Component c, GridBagConstraints k) {
		asked.put(c, (GridBagConstraints) k.clone());
	}

	@Override
	public void addLayoutComponent(Component c, Object constraints) {
		setConstraints(c, constraints == null ? new GridBagConstraints() : (GridBagConstraints) constraints);
	}

	@Override
	public void addLayoutComponent(String name, Component c) {
	}

	@Override
	public void removeLayoutComponent(Component c) {
		asked.remove(c);
	}

	/** Where each visible component is, and the sizes and weights of the columns and rows. */
	private final class Grid {
		final Component[] all;
		final int[] x, y, w, h;
		int[] wide, high;
		double[] weightX, weightY;

		Grid(Container p, boolean least) {
			java.util.List<Component> shown = new java.util.ArrayList<>();
			for (Component c : p.getComponents()) {
				if (c.isVisible()) {
					shown.add(c);
				}
			}
			all = shown.toArray(new Component[0]);
			int n = all.length, columns = 0, rows = 0, atX = 0, atY = 0;
			x = new int[n];
			y = new int[n];
			w = new int[n];
			h = new int[n];
			for (int i = 0; i < n; i++) {
				GridBagConstraints k = asked.computeIfAbsent(all[i], c -> new GridBagConstraints());
				w[i] = Math.max(1, k.gridwidth);
				h[i] = Math.max(1, k.gridheight);
				if (k.gridy >= 0 && k.gridx < 0 && k.gridy != atY) { // the next free place of the row it names
					atX = 0;
					for (int j = 0; j < i; j++) {
						atX = y[j] == k.gridy ? Math.max(atX, x[j] + w[j]) : atX;
					}
				}
				if (k.gridx >= 0 && k.gridy < 0) { // under what its column holds
					atY = 0;
					for (int j = 0; j < i; j++) {
						atY = x[j] < k.gridx + w[i] && k.gridx < x[j] + w[j] ? Math.max(atY, y[j] + h[j]) : atY;
					}
				}
				x[i] = k.gridx >= 0 ? k.gridx : atX;
				y[i] = k.gridy >= 0 ? k.gridy : atY;
				atX = x[i] + w[i];
				atY = y[i];
				if (k.gridwidth == GridBagConstraints.REMAINDER) {
					w[i] = -1; // to the last column, known below
					atX = 0;
					atY = y[i] + h[i];
				}
				columns = Math.max(columns, x[i] + Math.max(1, w[i]));
				rows = Math.max(rows, y[i] + h[i]);
			}
			wide = new int[columns];
			high = new int[rows];
			weightX = new double[columns];
			weightY = new double[rows];
			for (int i = 0; i < n; i++) {
				w[i] = w[i] < 0 ? columns - x[i] : w[i];
			}
			for (int span = 1; span <= Math.max(columns, rows); span++) {
				for (int i = 0; i < n; i++) {
					GridBagConstraints k = asked.get(all[i]);
					Dimension d = least ? all[i].getMinimumSize() : all[i].getPreferredSize();
					if (w[i] == span) {
						need(wide, weightX, x[i], span, d.width + k.ipadx + k.insets.left + k.insets.right, k.weightx);
					}
					if (h[i] == span) {
						need(high, weightY, y[i], span, d.height + k.ipady + k.insets.top + k.insets.bottom, k.weighty);
					}
				}
			}
		}

		private void need(int[] size, double[] weight, int at, int span, int asks, double pulls) {
			double w = 0;
			int s = 0;
			for (int i = at; i < at + span; i++) {
				w += weight[i];
				s += size[i];
			}
			if (pulls > w) {
				for (int i = at; w > 0 && i < at + span - 1; i++) {
					weight[i] *= pulls / w;
				}
				weight[at + span - 1] = w > 0 ? weight[at + span - 1] * pulls / w : pulls;
			}
			if (asks > s) {
				share(size, weight, at, at + span, asks - s, true);
			}
		}

		/** [more] pixels (or fewer) over size[from..to) by weight; with none, to the last when [always]. */
		void share(int[] size, double[] weight, int from, int to, int more, boolean always) {
			double sum = 0;
			for (int i = from; i < to; i++) {
				sum += weight[i];
			}
			if (sum == 0) {
				if (always) {
					size[to - 1] += more;
				}
				return;
			}
			int given = 0, last = from;
			for (int i = from; i < to; i++) {
				if (weight[i] > 0) {
					int d = (int) (more * weight[i] / sum);
					d = Math.max(-size[i], d);
					size[i] += d;
					given += d;
					last = i;
				}
			}
			size[last] = Math.max(0, size[last] + more - given);
		}
	}

	private static int sum(int[] a, int from, int to) {
		int s = 0;
		for (int i = from; i < to; i++) {
			s += a[i];
		}
		return s;
	}

	private Dimension size(Container p, boolean least) {
		Grid g = new Grid(p, least);
		Insets in = p.getInsets();
		return new Dimension(sum(g.wide, 0, g.wide.length) + in.left + in.right, sum(g.high, 0, g.high.length) + in.top + in.bottom);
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
		int w = p.getWidth() - in.left - in.right, h = p.getHeight() - in.top - in.bottom;
		Grid g = new Grid(p, false);
		if (g.all.length == 0) {
			return;
		}
		g.share(g.wide, g.weightX, 0, g.wide.length, w - sum(g.wide, 0, g.wide.length), w < sum(g.wide, 0, g.wide.length));
		g.share(g.high, g.weightY, 0, g.high.length, h - sum(g.high, 0, g.high.length), false);
		int left = in.left + Math.max(0, w - sum(g.wide, 0, g.wide.length)) / 2, top = in.top + Math.max(0, h - sum(g.high, 0, g.high.length)) / 2;
		for (int i = 0; i < g.all.length; i++) {
			GridBagConstraints k = asked.get(g.all[i]);
			int x = left + sum(g.wide, 0, g.x[i]) + k.insets.left, y = top + sum(g.high, 0, g.y[i]) + k.insets.top;
			int cw = sum(g.wide, g.x[i], g.x[i] + g.w[i]) - k.insets.left - k.insets.right, ch = sum(g.high, g.y[i], g.y[i] + g.h[i]) - k.insets.top - k.insets.bottom;
			Dimension d = g.all[i].getPreferredSize();
			int aw = k.fill == GridBagConstraints.BOTH || k.fill == GridBagConstraints.HORIZONTAL ? cw : Math.min(cw, d.width + k.ipadx);
			int ah = k.fill == GridBagConstraints.BOTH || k.fill == GridBagConstraints.VERTICAL ? ch : Math.min(ch, d.height + k.ipady);
			int a = k.anchor;
			boolean west = a == 16 || a == 17 || a == 18 || a == 21 || a == 23 || a == 25, east = a == 12 || a == 13 || a == 14 || a == 22 || a == 24 || a == 26;
			boolean north = a == 11 || a == 12 || a == 18 || a == 19 || a == 23 || a == 24, south = a == 14 || a == 15 || a == 16 || a == 20 || a == 25 || a == 26;
			g.all[i].setBounds(west ? x : east ? x + cw - aw : x + (cw - aw) / 2, north ? y : south ? y + ch - ah : y + (ch - ah) / 2, Math.max(0, aw), Math.max(0, ah));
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
