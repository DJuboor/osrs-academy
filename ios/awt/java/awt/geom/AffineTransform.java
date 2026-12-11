package java.awt.geom;

/** x' = m00 x + m01 y + m02, y' = m10 x + m11 y + m12. */
public class AffineTransform implements Cloneable {
	private double m00 = 1, m10, m01, m11 = 1, m02, m12;

	public AffineTransform() {
	}

	public AffineTransform(AffineTransform t) {
		setTransform(t);
	}

	public AffineTransform(double m00, double m10, double m01, double m11, double m02, double m12) {
		setTransform(m00, m10, m01, m11, m02, m12);
	}

	public static AffineTransform getTranslateInstance(double x, double y) {
		AffineTransform t = new AffineTransform();
		t.translate(x, y);
		return t;
	}

	public static AffineTransform getRotateInstance(double theta) {
		AffineTransform t = new AffineTransform();
		t.rotate(theta);
		return t;
	}

	public static AffineTransform getRotateInstance(double theta, double x, double y) {
		AffineTransform t = new AffineTransform();
		t.rotate(theta, x, y);
		return t;
	}

	public static AffineTransform getScaleInstance(double sx, double sy) {
		AffineTransform t = new AffineTransform();
		t.scale(sx, sy);
		return t;
	}

	public void setTransform(AffineTransform t) {
		setTransform(t.m00, t.m10, t.m01, t.m11, t.m02, t.m12);
	}

	public void setTransform(double m00, double m10, double m01, double m11, double m02, double m12) {
		this.m00 = m00;
		this.m10 = m10;
		this.m01 = m01;
		this.m11 = m11;
		this.m02 = m02;
		this.m12 = m12;
	}

	public void setToIdentity() {
		setTransform(1, 0, 0, 1, 0, 0);
	}

	/** This, then (before it, in the user's space) the other: [this] = [this] x [t]. */
	public void concatenate(AffineTransform t) {
		setTransform(m00 * t.m00 + m01 * t.m10, m10 * t.m00 + m11 * t.m10, m00 * t.m01 + m01 * t.m11, m10 * t.m01 + m11 * t.m11, m00 * t.m02 + m01 * t.m12 + m02, m10 * t.m02 + m11 * t.m12 + m12);
	}

	public void translate(double x, double y) {
		m02 += m00 * x + m01 * y;
		m12 += m10 * x + m11 * y;
	}

	public void rotate(double theta) {
		double c = Math.cos(theta), s = Math.sin(theta);
		setTransform(m00 * c + m01 * s, m10 * c + m11 * s, m01 * c - m00 * s, m11 * c - m10 * s, m02, m12);
	}

	public void rotate(double theta, double x, double y) {
		translate(x, y);
		rotate(theta);
		translate(-x, -y);
	}

	public void scale(double sx, double sy) {
		m00 *= sx;
		m10 *= sx;
		m01 *= sy;
		m11 *= sy;
	}

	public double getScaleX() {
		return m00;
	}

	public double getScaleY() {
		return m11;
	}

	public double getShearX() {
		return m01;
	}

	public double getShearY() {
		return m10;
	}

	public double getTranslateX() {
		return m02;
	}

	public double getTranslateY() {
		return m12;
	}

	public double getDeterminant() {
		return m00 * m11 - m01 * m10;
	}

	public boolean isIdentity() {
		return m00 == 1 && m11 == 1 && m01 == 0 && m10 == 0 && m02 == 0 && m12 == 0;
	}

	public AffineTransform createInverse() throws NoninvertibleTransformException {
		double det = getDeterminant();
		if (Math.abs(det) < 1e-12) {
			throw new NoninvertibleTransformException("determinant is " + det);
		}
		return new AffineTransform(m11 / det, -m10 / det, -m01 / det, m00 / det, (m01 * m12 - m11 * m02) / det, (m10 * m02 - m00 * m12) / det);
	}

	public Point2D transform(Point2D src, Point2D dst) {
		if (dst == null) {
			dst = new Point2D.Double();
		}
		double x = src.getX(), y = src.getY();
		dst.setLocation(m00 * x + m01 * y + m02, m10 * x + m11 * y + m12);
		return dst;
	}

	@Override
	public Object clone() {
		return new AffineTransform(this);
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof AffineTransform)) {
			return false;
		}
		AffineTransform t = (AffineTransform) o;
		return m00 == t.m00 && m10 == t.m10 && m01 == t.m01 && m11 == t.m11 && m02 == t.m02 && m12 == t.m12;
	}

	@Override
	public int hashCode() {
		return java.util.Arrays.hashCode(new double[] {m00, m10, m01, m11, m02, m12});
	}
}
