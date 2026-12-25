package java.awt.geom;

public abstract class Ellipse2D extends Arc2D {
	public static class Double extends Ellipse2D {
		public Double() {
		}

		public Double(double x, double y, double w, double h) {
			setArc(x, y, w, h, 0, 360, CHORD);
		}
	}

	public static class Float extends Ellipse2D {
		public Float() {
		}

		public Float(float x, float y, float w, float h) {
			setArc(x, y, w, h, 0, 360, CHORD);
		}
	}

	protected Ellipse2D() {
		super(CHORD);
		setAngleExtent(360);
	}
}
