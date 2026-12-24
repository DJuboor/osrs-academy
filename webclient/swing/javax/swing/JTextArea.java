package javax.swing;

import java.awt.Dimension;
import java.awt.Insets;
import javax.swing.text.JTextComponent;

public class JTextArea extends JTextComponent {
	private int rows, columns;
	private boolean wraps;

	public JTextArea() {
	}

	public JTextArea(String text) {
		setText(text);
	}

	public JTextArea(int rows, int columns) {
		this.rows = rows;
		this.columns = columns;
	}

	@Override
	protected boolean many() {
		return true;
	}

	@Override
	protected boolean wraps() {
		return wraps;
	}

	public boolean getLineWrap() {
		return wraps;
	}

	public void setLineWrap(boolean wraps) {
		this.wraps = wraps;
		revalidate();
	}

	/** Words are always kept whole. */
	public void setWrapStyleWord(boolean words) {
	}

	public void setTabSize(int size) {
	}

	@Override
	protected Dimension wantedSize() {
		Dimension d = super.wantedSize();
		Insets in = getInsets();
		return new Dimension(Math.max(d.width, columns * metrics().charWidth('m') + in.left + in.right), Math.max(d.height, rows * metrics().getHeight() + in.top + in.bottom));
	}
}
