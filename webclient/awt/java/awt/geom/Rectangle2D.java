package java.awt.geom;

import java.awt.Rectangle;
import java.awt.Shape;

public abstract class Rectangle2D implements Shape, Cloneable {
	public static final int OUT_LEFT = 1, OUT_TOP = 2, OUT_RIGHT = 4, OUT_BOTTOM = 8;

	public static class Double extends Rectangle2D {
		public double x, y, width, height;

		public Double() {
		}

		public Double(double x, double y, double w, double h) {
			setRect(x, y, w, h);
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
		public void setRect(double x, double y, double w, double h) {
			this.x = x;
			this.y = y;
			this.width = w;
			this.height = h;
		}
	}

	public static class Float extends Rectangle2D {
		public float x, y, width, height;

		public Float() {
		}

		public Float(float x, float y, float w, float h) {
			setRect(x, y, w, h);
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
		public void setRect(double x, double y, double w, double h) {
			this.x = (float) x;
			this.y = (float) y;
			this.width = (float) w;
			this.height = (float) h;
		}
	}

	public abstract double getX();

	public abstract double getY();

	public abstract double getWidth();

	public abstract double getHeight();

	public abstract void setRect(double x, double y, double w, double h);

	public void setRect(Rectangle2D r) {
		setRect(r.getX(), r.getY(), r.getWidth(), r.getHeight());
	}

	public void setFrame(double x, double y, double w, double h) {
		setRect(x, y, w, h);
	}

	public double getMinX() {
		return getX();
	}

	public double getMinY() {
		return getY();
	}

	public double getMaxX() {
		return getX() + getWidth();
	}

	public double getMaxY() {
		return getY() + getHeight();
	}

	public double getCenterX() {
		return getX() + getWidth() / 2;
	}

	public double getCenterY() {
		return getY() + getHeight() / 2;
	}

	public boolean isEmpty() {
		return getWidth() <= 0 || getHeight() <= 0;
	}

	public Rectangle2D getBounds2D() {
		return new Double(getX(), getY(), getWidth(), getHeight());
	}

	public Rectangle2D createUnion(Rectangle2D r) {
		double x0 = Math.min(getMinX(), r.getMinX()), y0 = Math.min(getMinY(), r.getMinY());
		return new Double(x0, y0, Math.max(getMaxX(), r.getMaxX()) - x0, Math.max(getMaxY(), r.getMaxY()) - y0);
	}

	public Rectangle2D createIntersection(Rectangle2D r) {
		double x0 = Math.max(getMinX(), r.getMinX()), y0 = Math.max(getMinY(), r.getMinY());
		return new Double(x0, y0, Math.min(getMaxX(), r.getMaxX()) - x0, Math.min(getMaxY(), r.getMaxY()) - y0);
	}

	public int outcode(double px, double py) {
		int out = 0;
		if (getWidth() <= 0) {
			out |= OUT_LEFT | OUT_RIGHT;
		} else if (px < getX()) {
			out |= OUT_LEFT;
		} else if (px > getX() + getWidth()) {
			out |= OUT_RIGHT;
		}
		if (getHeight() <= 0) {
			out |= OUT_TOP | OUT_BOTTOM;
		} else if (py < getY()) {
			out |= OUT_TOP;
		} else if (py > getY() + getHeight()) {
			out |= OUT_BOTTOM;
		}
		return out;
	}

	public int outcode(Point2D p) {
		return outcode(p.getX(), p.getY());
	}

	@Override
	public boolean contains(double px, double py) {
		return px >= getX() && py >= getY() && px < getX() + getWidth() && py < getY() + getHeight();
	}

	public boolean contains(Point2D p) {
		return contains(p.getX(), p.getY());
	}

	public boolean intersects(double rx, double ry, double rw, double rh) {
		return !isEmpty() && rw > 0 && rh > 0 && rx < getMaxX() && rx + rw > getX() && ry < getMaxY() && ry + rh > getY();
	}

	public boolean intersects(Rectangle2D r) {
		return intersects(r.getX(), r.getY(), r.getWidth(), r.getHeight());
	}

	@Override
	public Rectangle getBounds() {
		int x0 = (int) Math.floor(getMinX()), y0 = (int) Math.floor(getMinY());
		return new Rectangle(x0, y0, (int) Math.ceil(getMaxX()) - x0, (int) Math.ceil(getMaxY()) - y0);
	}

	@Override
	public float[][] outline() {
		float x0 = (float) getMinX(), y0 = (float) getMinY(), x1 = (float) getMaxX(), y1 = (float) getMaxY();
		return new float[][] {{1, x0, y0, x1, y0, x1, y1, x0, y1}};
	}

	@Override
	public Object clone() {
		try {
			return super.clone();
		} catch (CloneNotSupportedException e) {
			throw new InternalError(e);
		}
	}
}
