package rt4;

/** academy: the convex hull of points (Andrew's monotone chain), as RuneLite's Jarvis.convexHull gives a model's. */
final class Hull {
	static java.awt.Polygon of(int[] xs, int[] ys, int n) {
		if (n < 3) {
			return null;
		}
		Integer[] order = new Integer[n];
		for (int i = 0; i < n; i++) {
			order[i] = i;
		}
		java.util.Arrays.sort(order, (a, b) -> xs[a] != xs[b] ? Integer.compare(xs[a], xs[b]) : Integer.compare(ys[a], ys[b]));
		int[] hx = new int[2 * n], hy = new int[2 * n];
		int k = 0;
		for (int pass = 0; pass < 2; pass++) {
			int start = k;
			for (int j = 0; j < n; j++) {
				int i = order[pass == 0 ? j : n - 1 - j];
				while (k >= start + 2 && cross(hx[k - 2], hy[k - 2], hx[k - 1], hy[k - 1], xs[i], ys[i]) <= 0) {
					k--;
				}
				hx[k] = xs[i];
				hy[k] = ys[i];
				k++;
			}
			k--; // the last point of each half is the first of the next
		}
		return k < 3 ? null : new java.awt.Polygon(hx, hy, k);
	}

	private static long cross(int ox, int oy, int ax, int ay, int bx, int by) {
		return (long) (ax - ox) * (by - oy) - (long) (ay - oy) * (bx - ox);
	}

	private Hull() {
	}
}
