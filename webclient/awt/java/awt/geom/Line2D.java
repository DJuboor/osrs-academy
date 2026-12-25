package java.awt.geom;

import java.awt.Rectangle;
import java.awt.Shape;

public abstract class Line2D implements Shape, Cloneable {
	public static class Double extends Line2D {
		public double x1, y1, x2, y2;

		public Double() {
		}

		public Double(double x1, double y1, double x2, double y2) {
			setLine(x1, y1, x2, y2);
		}

		public Double(Point2D a, Point2D b) {
			setLine(a.getX(), a.getY(), b.getX(), b.getY());
		}

		@Override
		public double getX1() {
			return x1;
		}

		@Override
		public double getY1() {
			return y1;
		}

		@Override
		public double getX2() {
			return x2;
		}

		@Override
		public double getY2() {
			return y2;
		}

		@Override
		public void setLine(double x1, double y1, double x2, double y2) {
			this.x1 = x1;
			this.y1 = y1;
			this.x2 = x2;
			this.y2 = y2;
		}
	}

	public static class Float extends Line2D {
		public float x1, y1, x2, y2;

		public Float() {
		}

		public Float(float x1, float y1, float x2, float y2) {
			setLine(x1, y1, x2, y2);
		}

		@Override
		public double getX1() {
			return x1;
		}

		@Override
		public double getY1() {
			return y1;
		}

		@Override
		public double getX2() {
			return x2;
		}

		@Override
		public double getY2() {
			return y2;
		}

		@Override
		public void setLine(double x1, double y1, double x2, double y2) {
			this.x1 = (float) x1;
			this.y1 = (float) y1;
			this.x2 = (float) x2;
			this.y2 = (float) y2;
		}
	}

	public abstract double getX1();

	public abstract double getY1();

	public abstract double getX2();

	public abstract double getY2();

	public abstract void setLine(double x1, double y1, double x2, double y2);

	public Point2D getP1() {
		return new Point2D.Double(getX1(), getY1());
	}

	public Point2D getP2() {
		return new Point2D.Double(getX2(), getY2());
	}

	@Override
	public boolean contains(double x, double y) {
		return false;
	}

	@Override
	public Rectangle getBounds() {
		int x0 = (int) Math.floor(Math.min(getX1(), getX2())), y0 = (int) Math.floor(Math.min(getY1(), getY2()));
		return new Rectangle(x0, y0, (int) Math.ceil(Math.max(getX1(), getX2())) - x0, (int) Math.ceil(Math.max(getY1(), getY2())) - y0);
	}

	@Override
	public float[][] outline() {
		return new float[][] {{0, (float) getX1(), (float) getY1(), (float) getX2(), (float) getY2()}};
	}
}
