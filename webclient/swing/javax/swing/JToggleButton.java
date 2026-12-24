package javax.swing;

public class JToggleButton extends AbstractButton {
	public JToggleButton() {
		super(null, null);
	}

	public JToggleButton(String text) {
		super(text, null);
	}

	public JToggleButton(Icon icon) {
		super(null, icon);
	}

	public JToggleButton(String text, Icon icon) {
		super(text, icon);
	}

	@Override
	protected void clicked() {
		if (!isSelected() || group == null) {
			setSelected(!isSelected());
		}
		super.clicked();
	}
}
