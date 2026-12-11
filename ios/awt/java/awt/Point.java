package java.awt;

public class Point extends java.awt.geom.Point2D implements java.io.Serializable {
	public int x, y;

	public Point() {
	}

	public Point(int x, int y) {
		this.x = x;
		this.y = y;
	}

	public Point(Point p) {
		this(p.x, p.y);
	}

	@Override
	public double getX() {
		return x;
	}

	@Override
	public double getY() {
		return y;
	}

	public Point getLocation() {
		return new Point(x, y);
	}

	public void setLocation(int x, int y) {
		this.x = x;
		this.y = y;
	}

	public void setLocation(Point p) {
		setLocation(p.x, p.y);
	}

	@Override
	public void setLocation(double x, double y) {
		this.x = (int) Math.floor(x + 0.5);
		this.y = (int) Math.floor(y + 0.5);
	}

	public void move(int x, int y) {
		setLocation(x, y);
	}

	public void translate(int dx, int dy) {
		x += dx;
		y += dy;
	}

	public double distance(Point p) {
		return Math.hypot(x - p.x, y - p.y);
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof Point && ((Point) o).x == x && ((Point) o).y == y;
	}

	@Override
	public int hashCode() {
		return x * 31 + y;
	}

	@Override
	public String toString() {
		return "java.awt.Point[x=" + x + ",y=" + y + "]";
	}
}
