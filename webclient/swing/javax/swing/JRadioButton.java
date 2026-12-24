package javax.swing;

import java.awt.Insets;

/** The client's always bring their own icons. */
public class JRadioButton extends JToggleButton {
	public JRadioButton() {
	}

	public JRadioButton(String text) {
		super(text);
	}

	@Override
	protected boolean framed() {
		return false;
	}

	@Override
	public Insets getInsets() {
		return getBorder() != null ? super.getInsets() : new Insets(2, 2, 2, 2);
	}
}
