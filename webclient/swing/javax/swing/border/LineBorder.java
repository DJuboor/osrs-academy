package javax.swing.border;

import java.awt.Color;

public class LineBorder extends MatteBorder {
	public LineBorder(Color color) {
		this(color, 1);
	}

	public LineBorder(Color color, int thickness) {
		super(thickness, thickness, thickness, thickness, color);
	}
}
