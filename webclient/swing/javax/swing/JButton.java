package javax.swing;

public class JButton extends AbstractButton {
	public JButton() {
		super(null, null);
	}

	public JButton(String text) {
		super(text, null);
	}

	public JButton(Icon icon) {
		super(null, icon);
	}

	public JButton(String text, Icon icon) {
		super(text, icon);
	}
}
