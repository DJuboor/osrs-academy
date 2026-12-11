package java.awt;

public class Rectangle extends java.awt.geom.Rectangle2D implements Shape, java.io.Serializable {
	public int x, y, width, height;

	public Rectangle() {
	}

	public Rectangle(int x, int y, int width, int height) {
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
	}

	public Rectangle(int width, int height) {
		this(0, 0, width, height);
	}

	public Rectangle(Rectangle r) {
		this(r.x, r.y, r.width, r.height);
	}

	public Rectangle(Point p, Dimension d) {
		this(p.x, p.y, d.width, d.height);
	}

	public Rectangle(Dimension d) {
		this(0, 0, d.width, d.height);
	}

	public Rectangle(Point p) {
		this(p.x, p.y, 0, 0);
	}

	@Override
	public void setRect(double x, double y, double w, double h) {
		int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
		setBounds(x0, y0, (int) Math.ceil(x + w) - x0, (int) Math.ceil(y + h) - y0);
	}

	public void setBounds(Rectangle r) {
		setBounds(r.x, r.y, r.width, r.height);
	}

	public void setLocation(Point p) {
		setLocation(p.x, p.y);
	}

	public void setSize(Dimension d) {
		setSize(d.width, d.height);
	}

	public void grow(int h, int v) {
		x -= h;
		y -= v;
		width += 2 * h;
		height += 2 * v;
	}

	public void add(Rectangle r) {
		setBounds(union(r));
	}

	public void add(int px, int py) {
		int x0 = Math.min(x, px), y0 = Math.min(y, py);
		setBounds(x0, y0, Math.max(x + width, px) - x0, Math.max(y + height, py) - y0);
	}

	@Override
	public java.awt.geom.Rectangle2D createUnion(java.awt.geom.Rectangle2D r) {
		return r instanceof Rectangle ? union((Rectangle) r) : super.createUnion(r);
	}

	@Override
	public java.awt.geom.Rectangle2D getBounds2D() {
		return new Rectangle(this);
	}

	public boolean contains(Rectangle r) {
		return r.x >= x && r.y >= y && r.x + r.width <= x + width && r.y + r.height <= y + height;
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

	public Point getLocation() {
		return new Point(x, y);
	}

	public Dimension getSize() {
		return new Dimension(width, height);
	}

	public void setBounds(int x, int y, int width, int height) {
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
	}

	public void setLocation(int x, int y) {
		this.x = x;
		this.y = y;
	}

	public void setSize(int width, int height) {
		this.width = width;
		this.height = height;
	}

	public boolean contains(int px, int py) {
		return px >= x && py >= y && px < x + width && py < y + height;
	}

	public boolean contains(Point p) {
		return contains(p.x, p.y);
	}

	@Override
	public boolean isEmpty() {
		return width <= 0 || height <= 0;
	}

	public boolean intersects(Rectangle r) {
		return r.x < x + width && r.x + r.width > x && r.y < y + height && r.y + r.height > y && !isEmpty() && !r.isEmpty();
	}

	public Rectangle intersection(Rectangle r) {
		int x0 = Math.max(x, r.x), y0 = Math.max(y, r.y), x1 = Math.min(x + width, r.x + r.width), y1 = Math.min(y + height, r.y + r.height);
		return new Rectangle(x0, y0, x1 - x0, y1 - y0);
	}

	public Rectangle union(Rectangle r) {
		int x0 = Math.min(x, r.x), y0 = Math.min(y, r.y), x1 = Math.max(x + width, r.x + r.width), y1 = Math.max(y + height, r.y + r.height);
		return new Rectangle(x0, y0, x1 - x0, y1 - y0);
	}

	public void translate(int dx, int dy) {
		x += dx;
		y += dy;
	}

	@Override
	public Rectangle getBounds() {
		return new Rectangle(this);
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof Rectangle)) {
			return false;
		}
		Rectangle r = (Rectangle) o;
		return x == r.x && y == r.y && width == r.width && height == r.height;
	}

	@Override
	public int hashCode() {
		return ((x * 31 + y) * 31 + width) * 31 + height;
	}

	@Override
	public String toString() {
		return "java.awt.Rectangle[x=" + x + ",y=" + y + ",width=" + width + ",height=" + height + "]";
	}
}
