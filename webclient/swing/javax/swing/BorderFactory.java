package javax.swing;

import java.awt.Color;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.border.MatteBorder;

public class BorderFactory {
	public static Border createEmptyBorder() {
		return new EmptyBorder(0, 0, 0, 0);
	}

	public static Border createEmptyBorder(int top, int left, int bottom, int right) {
		return new EmptyBorder(top, left, bottom, right);
	}

	public static Border createLineBorder(Color color) {
		return new LineBorder(color);
	}

	public static Border createLineBorder(Color color, int thickness) {
		return new LineBorder(color, thickness);
	}

	public static MatteBorder createMatteBorder(int top, int left, int bottom, int right, Color color) {
		return new MatteBorder(top, left, bottom, right, color);
	}

	public static CompoundBorder createCompoundBorder(Border outside, Border inside) {
		return new CompoundBorder(outside, inside);
	}
}
