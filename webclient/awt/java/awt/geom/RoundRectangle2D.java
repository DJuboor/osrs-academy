package java.awt.geom;

import academy.awt.IntGraphics;
import java.awt.Rectangle;
import java.awt.Shape;

/** A rectangle with rounded corners, filled and drawn by its outline (IntGraphics.round). */
public abstract class RoundRectangle2D implements Shape {
	public static class Double extends RoundRectangle2D {
		public double x, y, width, height, arcwidth, archeight;

		public Double() {
		}

		public Double(double x, double y, double w, double h, double arcw, double arch) {
			this.x = x;
			this.y = y;
			this.width = w;
			this.height = h;
			this.arcwidth = arcw;
			this.archeight = arch;
		}

		@Override
		public double getX() {
			return x;
		}

		@Override
		public double getY() {
			return y;
		}

		@Override
		public double getWidth() {
			return width;
		}

		@Override
		public double getHeight() {
			return height;
		}

		@Override
		public double getArcWidth() {
			return arcwidth;
		}

		@Override
		public double getArcHeight() {
			return archeight;
		}
	}

	public abstract double getX();

	public abstract double getY();

	public abstract double getWidth();

	public abstract double getHeight();

	public abstract double getArcWidth();

	public abstract double getArcHeight();

	@Override
	public Rectangle getBounds() {
		int x0 = (int) Math.floor(getX()), y0 = (int) Math.floor(getY());
		return new Rectangle(x0, y0, (int) Math.ceil(getX() + getWidth()) - x0, (int) Math.ceil(getY() + getHeight()) - y0);
	}

	@Override
	public boolean contains(double px, double py) {
		double x = getX(), y = getY(), w = getWidth(), h = getHeight();
		if (px < x || py < y || px >= x + w || py >= y + h) {
			return false;
		}
		double rx = Math.min(getArcWidth(), w) / 2, ry = Math.min(getArcHeight(), h) / 2;
		double dx = Math.max(0, Math.max(x + rx - px, px - (x + w - rx))), dy = Math.max(0, Math.max(y + ry - py, py - (y + h - ry)));
		return rx <= 0 || ry <= 0 || (dx / rx) * (dx / rx) + (dy / ry) * (dy / ry) <= 1;
	}

	@Override
	public float[][] outline() {
		return new float[][] {IntGraphics.round(getX(), getY(), getWidth(), getHeight(), getArcWidth(), getArcHeight())};
	}
}
