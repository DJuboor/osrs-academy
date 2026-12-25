package java.awt.geom;

import java.awt.Shape;

public final class GeneralPath extends Path2D {
	public GeneralPath() {
	}

	public GeneralPath(int rule) {
	}

	public GeneralPath(Shape s) {
		append(s, false);
	}
}
