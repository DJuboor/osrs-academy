package java.awt;

public class Polygon implements Shape, java.io.Serializable {
	public int npoints;
	public int[] xpoints, ypoints;

	public Polygon() {
		xpoints = new int[4];
		ypoints = new int[4];
	}

	public Polygon(int[] xpoints, int[] ypoints, int npoints) {
		this.npoints = npoints;
		this.xpoints = java.util.Arrays.copyOf(xpoints, npoints);
		this.ypoints = java.util.Arrays.copyOf(ypoints, npoints);
	}

	public void addPoint(int x, int y) {
		if (npoints == xpoints.length) {
			xpoints = java.util.Arrays.copyOf(xpoints, npoints * 2);
			ypoints = java.util.Arrays.copyOf(ypoints, npoints * 2);
		}
		xpoints[npoints] = x;
		ypoints[npoints++] = y;
	}

	@Override
	public Rectangle getBounds() {
		if (npoints == 0) {
			return new Rectangle();
		}
		int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE;
		for (int i = 0; i < npoints; i++) {
			x0 = Math.min(x0, xpoints[i]);
			x1 = Math.max(x1, xpoints[i]);
			y0 = Math.min(y0, ypoints[i]);
			y1 = Math.max(y1, ypoints[i]);
		}
		return new Rectangle(x0, y0, x1 - x0, y1 - y0);
	}

	public boolean contains(int x, int y) {
		boolean in = false;
		for (int i = 0, j = npoints - 1; i < npoints; j = i++) {
			if (ypoints[i] > y != ypoints[j] > y && x < (long) (xpoints[j] - xpoints[i]) * (y - ypoints[i]) / (double) (ypoints[j] - ypoints[i]) + xpoints[i]) {
				in = !in;
			}
		}
		return in;
	}

	@Override
	public boolean contains(double x, double y) {
		boolean in = false;
		for (int i = 0, j = npoints - 1; i < npoints; j = i++) {
			if (ypoints[i] > y != ypoints[j] > y && x < (xpoints[j] - xpoints[i]) * (y - ypoints[i]) / (double) (ypoints[j] - ypoints[i]) + xpoints[i]) {
				in = !in;
			}
		}
		return in;
	}

	@Override
	public float[][] outline() {
		float[] run = new float[1 + npoints * 2];
		run[0] = 1;
		for (int i = 0; i < npoints; i++) {
			run[1 + i * 2] = xpoints[i];
			run[2 + i * 2] = ypoints[i];
		}
		return new float[][] {run};
	}

	public java.awt.geom.Rectangle2D getBounds2D() {
		return getBounds();
	}

	public void reset() {
		npoints = 0;
	}

	public void translate(int dx, int dy) {
		for (int i = 0; i < npoints; i++) {
			xpoints[i] += dx;
			ypoints[i] += dy;
		}
	}

	public boolean contains(Point p) {
		return contains(p.x, p.y);
	}
}
