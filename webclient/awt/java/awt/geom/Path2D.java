package java.awt.geom;

import java.awt.Rectangle;
import java.awt.Shape;
import java.util.ArrayList;
import java.util.List;

/** A path of straight runs: curves are cut into short lines as they are added. */
public abstract class Path2D implements Shape, Cloneable {
	public static final int WIND_EVEN_ODD = 0, WIND_NON_ZERO = 1;

	public static class Float extends Path2D {
		public Float() {
		}

		public Float(Shape s) {
			append(s, false);
		}
	}

	public static class Double extends Path2D {
		public Double() {
		}

		public Double(Shape s) {
			append(s, false);
		}
	}

	private final List<float[]> runs = new ArrayList<>();
	private float[] run = new float[17];
	private int n;

	private void end() {
		if (n > 1) {
			runs.add(java.util.Arrays.copyOf(run, n));
		}
		n = 0;
	}

	private void point(double x, double y) {
		if (n + 2 > run.length) {
			run = java.util.Arrays.copyOf(run, run.length * 2);
		}
		run[n++] = (float) x;
		run[n++] = (float) y;
	}

	public final void moveTo(double x, double y) {
		end();
		run[0] = 0;
		n = 1;
		point(x, y);
	}

	public final void moveTo(float x, float y) {
		moveTo((double) x, (double) y);
	}

	public final void lineTo(double x, double y) {
		if (n == 0) {
			moveTo(x, y);
		} else {
			point(x, y);
		}
	}

	public final void lineTo(float x, float y) {
		lineTo((double) x, (double) y);
	}

	public final void quadTo(double cx, double cy, double x, double y) {
		double x0 = n < 3 ? cx : run[n - 2], y0 = n < 3 ? cy : run[n - 1];
		for (int i = 1; i <= 8; i++) {
			double t = i / 8.0, u = 1 - t;
			lineTo(u * u * x0 + 2 * u * t * cx + t * t * x, u * u * y0 + 2 * u * t * cy + t * t * y);
		}
	}

	public final void curveTo(double ax, double ay, double bx, double by, double x, double y) {
		double x0 = n < 3 ? ax : run[n - 2], y0 = n < 3 ? ay : run[n - 1];
		for (int i = 1; i <= 12; i++) {
			double t = i / 12.0, u = 1 - t;
			lineTo(u * u * u * x0 + 3 * u * u * t * ax + 3 * u * t * t * bx + t * t * t * x, u * u * u * y0 + 3 * u * u * t * ay + 3 * u * t * t * by + t * t * t * y);
		}
	}

	public final void closePath() {
		if (n > 1) {
			float x = run[1], y = run[2];
			run[0] = 1;
			end();
			run[0] = 0;
			n = 1;
			point(x, y);
		}
	}

	public final void append(Shape s, boolean connect) {
		end();
		for (float[] r : s.outline()) {
			runs.add(r.clone());
		}
	}

	public final void reset() {
		runs.clear();
		n = 0;
	}

	public void setWindingRule(int rule) {
	}

	public Point2D getCurrentPoint() {
		return n < 3 ? null : new Point2D.Float(run[n - 2], run[n - 1]);
	}

	@Override
	public float[][] outline() {
		List<float[]> all = new ArrayList<>(runs);
		if (n > 3) {
			all.add(java.util.Arrays.copyOf(run, n));
		}
		return all.toArray(new float[0][]);
	}

	@Override
	public Rectangle getBounds() {
		return bounds(outline());
	}

	static Rectangle bounds(float[][] outline) {
		float x0 = java.lang.Float.MAX_VALUE, y0 = x0, x1 = -x0, y1 = -x0;
		for (float[] r : outline) {
			for (int i = 1; i + 1 < r.length; i += 2) {
				x0 = Math.min(x0, r[i]);
				x1 = Math.max(x1, r[i]);
				y0 = Math.min(y0, r[i + 1]);
				y1 = Math.max(y1, r[i + 1]);
			}
		}
		if (x1 < x0) {
			return new Rectangle();
		}
		int x = (int) Math.floor(x0), y = (int) Math.floor(y0);
		return new Rectangle(x, y, (int) Math.ceil(x1) - x, (int) Math.ceil(y1) - y);
	}

	@Override
	public boolean contains(double x, double y) {
		return contains(outline(), x, y);
	}

	/** Non-zero winding over every run, each taken as closed. */
	static boolean contains(float[][] outline, double x, double y) {
		int winding = 0;
		for (float[] r : outline) {
			int count = (r.length - 1) / 2;
			for (int i = 0, j = count - 1; i < count; j = i++) {
				float xi = r[1 + i * 2], yi = r[2 + i * 2], xj = r[1 + j * 2], yj = r[2 + j * 2];
				if (yi > y != yj > y && x < (xj - xi) * (y - yi) / (yj - yi) + xi) {
					winding += yi > yj ? 1 : -1;
				}
			}
		}
		return winding != 0;
	}
}
