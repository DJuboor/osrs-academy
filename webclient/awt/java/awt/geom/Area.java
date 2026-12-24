package java.awt.geom;

import java.awt.Rectangle;
import java.awt.Shape;
import java.util.ArrayList;
import java.util.List;

/**
 * Shapes added together. Two convex outlines that touch become the one convex outline round both (what the client
 * adds are the hulls of one creature's models); any others are kept side by side, each turned the same way round, so
 * that filling them fills their union.
 */
public class Area implements Shape, Cloneable {
	private final List<float[]> runs = new ArrayList<>();

	public Area() {
	}

	public Area(Shape s) {
		if (s != null) {
			for (float[] r : s.outline()) {
				if (r.length >= 7) {
					runs.add(turned(r));
				}
			}
		}
	}

	private static double area(float[] r) {
		double sum = 0;
		int count = (r.length - 1) / 2;
		for (int i = 0, j = count - 1; i < count; j = i++) {
			sum += (double) r[1 + j * 2] * r[2 + i * 2] - (double) r[1 + i * 2] * r[2 + j * 2];
		}
		return sum / 2;
	}

	private static float[] turned(float[] r) {
		float[] out = r.clone();
		out[0] = 1;
		if (area(r) < 0) {
			int count = (r.length - 1) / 2;
			for (int i = 0; i < count; i++) {
				out[1 + i * 2] = r[1 + (count - 1 - i) * 2];
				out[2 + i * 2] = r[2 + (count - 1 - i) * 2];
			}
		}
		return out;
	}

	private static boolean convex(float[] r) {
		int count = (r.length - 1) / 2;
		for (int i = 0; i < count; i++) {
			int a = 1 + i * 2, b = 1 + (i + 1) % count * 2, c = 1 + (i + 2) % count * 2;
			if ((double) (r[b] - r[a]) * (r[c + 1] - r[b + 1]) - (double) (r[b + 1] - r[a + 1]) * (r[c] - r[b]) < -1e-3) {
				return false;
			}
		}
		return true;
	}

	/** The convex outline round two (Andrew's chain), turned as turned() turns. */
	private static float[] hull(float[] a, float[] b) {
		int count = (a.length - 1) / 2 + (b.length - 1) / 2;
		float[][] pts = new float[count][];
		int n = 0;
		for (float[] r : new float[][] {a, b}) {
			for (int i = 1; i + 1 < r.length; i += 2) {
				pts[n++] = new float[] {r[i], r[i + 1]};
			}
		}
		java.util.Arrays.sort(pts, (p, q) -> p[0] != q[0] ? java.lang.Float.compare(p[0], q[0]) : java.lang.Float.compare(p[1], q[1]));
		float[][] h = new float[count * 2][];
		int k = 0;
		for (int i = 0; i < count; i++) {
			while (k >= 2 && cross(h[k - 2], h[k - 1], pts[i]) <= 0) {
				k--;
			}
			h[k++] = pts[i];
		}
		for (int i = count - 2, low = k + 1; i >= 0; i--) {
			while (k >= low && cross(h[k - 2], h[k - 1], pts[i]) <= 0) {
				k--;
			}
			h[k++] = pts[i];
		}
		k = Math.max(1, k - 1);
		float[] out = new float[1 + k * 2];
		out[0] = 1;
		for (int i = 0; i < k; i++) {
			out[1 + i * 2] = h[i][0];
			out[2 + i * 2] = h[i][1];
		}
		return out;
	}

	private static double cross(float[] o, float[] a, float[] b) {
		return (double) (a[0] - o[0]) * (b[1] - o[1]) - (double) (a[1] - o[1]) * (b[0] - o[0]);
	}

	public void add(Area other) {
		for (float[] r : other.runs) {
			float[] merged = null;
			if (convex(r)) {
				for (int i = 0; i < runs.size() && merged == null; i++) {
					float[] mine = runs.get(i);
					if (convex(mine) && Path2D.bounds(new float[][] {mine}).intersects(Path2D.bounds(new float[][] {r}))) {
						merged = hull(mine, r);
						runs.remove(i);
					}
				}
			}
			runs.add(merged == null ? r : merged);
		}
	}

	public boolean isEmpty() {
		return runs.isEmpty();
	}

	public void reset() {
		runs.clear();
	}

	@Override
	public float[][] outline() {
		return runs.toArray(new float[0][]);
	}

	@Override
	public Rectangle getBounds() {
		return Path2D.bounds(outline());
	}

	public Rectangle2D getBounds2D() {
		return getBounds();
	}

	@Override
	public boolean contains(double x, double y) {
		return Path2D.contains(outline(), x, y);
	}

	public boolean contains(Point2D p) {
		return contains(p.getX(), p.getY());
	}
}
