package java.awt;

public class Dimension implements java.io.Serializable {
	public int width, height;

	public Dimension() {
	}

	public Dimension(int width, int height) {
		this.width = width;
		this.height = height;
	}

	public Dimension(Dimension d) {
		this(d.width, d.height);
	}

	public double getWidth() {
		return width;
	}

	public double getHeight() {
		return height;
	}

	public void setSize(int width, int height) {
		this.width = width;
		this.height = height;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof Dimension && ((Dimension) o).width == width && ((Dimension) o).height == height;
	}

	@Override
	public int hashCode() {
		return width * 31 + height;
	}

	@Override
	public String toString() {
		return "java.awt.Dimension[width=" + width + ",height=" + height + "]";
	}
}
