package java.awt.geom;

import java.awt.Rectangle;
import java.awt.Shape;

/** An arc of an ellipse in a frame, from a start angle over an extent (degrees, counterclockwise): open, a chord, or a pie. */
public abstract class Arc2D implements Shape, Cloneable {
	public static final int OPEN = 0, CHORD = 1, PIE = 2;

	public static class Double extends Arc2D {
		public Double() {
			super(OPEN);
		}

		public Double(int type) {
			super(type);
		}

		public Double(double x, double y, double w, double h, double start, double extent, int type) {
			super(type);
			setArc(x, y, w, h, start, extent, type);
		}
	}

	public static class Float extends Arc2D {
		public Float() {
			super(OPEN);
		}

		public Float(int type) {
			super(type);
		}

		public Float(float x, float y, float w, float h, float start, float extent, int type) {
			super(type);
			setArc(x, y, w, h, start, extent, type);
		}
	}

	private double x, y, width, height, start, extent;
	private int type;

	protected Arc2D(int type) {
		this.type = type;
	}

	public void setArc(double x, double y, double w, double h, double start, double extent, int type) {
		setFrame(x, y, w, h);
		this.start = start;
		this.extent = extent;
		this.type = type;
	}

	public void setFrame(double x, double y, double w, double h) {
		this.x = x;
		this.y = y;
		this.width = w;
		this.height = h;
	}

	public void setAngleStart(double start) {
		this.start = start;
	}

	public void setAngleExtent(double extent) {
		this.extent = extent;
	}

	public void setArcType(int type) {
		this.type = type;
	}

	public double getAngleStart() {
		return start;
	}

	public double getAngleExtent() {
		return extent;
	}

	public int getArcType() {
		return type;
	}

	public double getX() {
		return x;
	}

	public double getY() {
		return y;
	}

	public double getWidth() {
		return width;
	}

	public double getHeight() {
		return height;
	}

	@Override
	public Rectangle getBounds() {
		int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
		return new Rectangle(x0, y0, (int) Math.ceil(x + width) - x0, (int) Math.ceil(y + height) - y0);
	}

	@Override
	public boolean contains(double px, double py) {
		double nx = (px - x) / width - 0.5, ny = (py - y) / height - 0.5;
		if (nx * nx + ny * ny >= 0.25) {
			return false;
		}
		double angle = Math.toDegrees(Math.atan2(-ny, nx)), from = extent < 0 ? start + extent : start, turn = ((angle - from) % 360 + 360) % 360;
		return Math.abs(extent) >= 360 || turn <= Math.abs(extent);
	}

	@Override
	public float[][] outline() {
		double sweep = Math.max(-360, Math.min(360, extent));
		int steps = Math.max(2, (int) Math.ceil(Math.abs(sweep) / 360 * Math.max(16, Math.min(128, (width + height) * 1.2))));
		boolean pie = type == PIE && Math.abs(sweep) < 360;
		float[] run = new float[1 + (steps + 1 + (pie ? 1 : 0)) * 2];
		run[0] = type == OPEN && Math.abs(sweep) < 360 ? 0 : 1;
		int n = 1;
		double cx = x + width / 2, cy = y + height / 2;
		for (int i = 0; i <= steps; i++) {
			double a = Math.toRadians(start + sweep * i / steps);
			run[n++] = (float) (cx + Math.cos(a) * width / 2);
			run[n++] = (float) (cy - Math.sin(a) * height / 2);
		}
		if (pie) {
			run[n++] = (float) cx;
			run[n] = (float) cy;
		}
		return new float[][] {run};
	}
}
