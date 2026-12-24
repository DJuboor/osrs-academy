package javax.swing;

import java.awt.Component;
import java.awt.Dimension;

public class Box extends JComponent {
	public Box(int axis) {
		setLayout(new BoxLayout(this, axis));
	}

	public static class Filler extends JComponent {
		public Filler(Dimension least, Dimension wanted, Dimension most) {
			setMinimumSize(least);
			setPreferredSize(wanted);
			setMaximumSize(most);
		}
	}

	private static Component of(int w, int h, int mostW, int mostH) {
		return new Filler(new Dimension(w, h), new Dimension(w, h), new Dimension(mostW, mostH));
	}

	public static Component createHorizontalGlue() {
		return of(0, 0, Short.MAX_VALUE, 0);
	}

	public static Component createVerticalGlue() {
		return of(0, 0, 0, Short.MAX_VALUE);
	}

	public static Component createGlue() {
		return of(0, 0, Short.MAX_VALUE, Short.MAX_VALUE);
	}

	public static Component createHorizontalStrut(int width) {
		return of(width, 0, width, Short.MAX_VALUE);
	}

	public static Component createVerticalStrut(int height) {
		return of(0, height, Short.MAX_VALUE, height);
	}

	public static Component createRigidArea(Dimension d) {
		return of(d.width, d.height, d.width, d.height);
	}
}
