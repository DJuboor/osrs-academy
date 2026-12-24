package javax.swing;

import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.border.Border;
import javax.swing.text.JTextComponent;

public class JTextField extends JTextComponent implements SwingConstants {
	private final List<ActionListener> does = new CopyOnWriteArrayList<>();
	private int columns, across = LEADING;
	/** The look's own border, until one (or none) is set. */
	private boolean own = true;

	public JTextField() {
	}

	public JTextField(String text) {
		setText(text);
	}

	public JTextField(int columns) {
		this.columns = columns;
	}

	public JTextField(String text, int columns) {
		this(columns);
		setText(text);
	}

	public void addActionListener(ActionListener l) {
		does.add(l);
	}

	public void postActionEvent() {
		for (ActionListener l : does) {
			l.actionPerformed(new ActionEvent(this, ActionEvent.ACTION_PERFORMED, getText()));
		}
	}

	@Override
	protected void entered() {
		postActionEvent();
	}

	public void setColumns(int columns) {
		this.columns = columns;
		revalidate();
	}

	public void setHorizontalAlignment(int side) {
		across = side;
		repaint();
	}

	@Override
	protected int inset(int room, int wide) {
		return Math.max(0, Look.place(across, room, wide));
	}

	@Override
	public void setBorder(Border b) {
		own = false;
		super.setBorder(b);
	}

	@Override
	public Insets getInsets() {
		return own ? new Insets(3, 6, 3, 6) : super.getInsets();
	}

	@Override
	protected void paintBorder(Graphics g) {
		if (own) {
			g.setColor(hasFocus() ? Look.SELECTED : Look.BORDER);
			g.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
		} else {
			super.paintBorder(g);
		}
	}

	@Override
	protected Dimension wantedSize() {
		Dimension d = super.wantedSize();
		Insets in = getInsets();
		return columns == 0 ? d : new Dimension(columns * metrics().charWidth('m') + in.left + in.right, d.height);
	}

	@Override
	protected Dimension leastSize() {
		return new Dimension(getInsets().left + getInsets().right, super.wantedSize().height);
	}
}
