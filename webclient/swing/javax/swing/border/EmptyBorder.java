package javax.swing.border;

import java.awt.Component;
import java.awt.Insets;

public class EmptyBorder extends AbstractBorder {
	protected final int top, left, bottom, right;

	public EmptyBorder(int top, int left, int bottom, int right) {
		this.top = top;
		this.left = left;
		this.bottom = bottom;
		this.right = right;
	}

	public EmptyBorder(Insets in) {
		this(in.top, in.left, in.bottom, in.right);
	}

	@Override
	public Insets getBorderInsets(Component c) {
		return new Insets(top, left, bottom, right);
	}
}
