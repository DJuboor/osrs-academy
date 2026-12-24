package javax.swing;

import java.awt.AWTEvent;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.event.MouseEvent;
import java.text.DecimalFormat;
import java.text.ParseException;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;

/** A number in a field, with an arrow to add and one to take away. */
public class JSpinner extends JComponent {
	private static final int ARROWS = 16;

	public static class DefaultEditor extends JPanel {
		private final JFormattedTextField field = new JFormattedTextField();

		public DefaultEditor(JSpinner spinner) {
			super(new BorderLayout());
			field.setBorder(new EmptyBorder(2, 5, 2, 3));
			field.setHorizontalAlignment(JTextField.RIGHT);
			add(field);
		}

		public JFormattedTextField getTextField() {
			return field;
		}
	}

	private final SpinnerNumberModel model;
	private final DefaultEditor editor;
	private boolean own = true;
	private int held;
	private final Timer again = new Timer(60, e -> step(held));

	public JSpinner() {
		this(new SpinnerNumberModel());
	}

	public JSpinner(SpinnerModel m) {
		model = (SpinnerNumberModel) m;
		editor = new DefaultEditor(this);
		again.setInitialDelay(300);
		setOpaque(true);
		add(editor);
		JFormattedTextField f = editor.field;
		f.setFormatterFactory(new JFormattedTextField.AbstractFormatterFactory() {
			@Override
			public JFormattedTextField.AbstractFormatter getFormatter(JFormattedTextField field) {
				return new JFormattedTextField.AbstractFormatter() {
					@Override
					public Object stringToValue(String s) throws ParseException {
						try {
							double d = Double.parseDouble(s.replace(",", "").trim());
							if (!model.holds(d)) {
								throw new ParseException("out of range", 0);
							}
							return model.whole() ? (Object) (int) d : (Object) d;
						} catch (NumberFormatException e) {
							throw new ParseException(s, 0);
						}
					}

					@Override
					public String valueToString(Object v) {
						return new DecimalFormat(model.whole() ? "#,##0" : "#,##0.###").format(v);
					}
				};
			}
		});
		f.setValue(model.getValue());
		f.setColumns(4);
		f.typed = model::setValue;
		model.addChangeListener(e -> f.setValue(model.getValue()));
	}

	/** The listeners' event is the spinner's, not the model's. */
	public void addChangeListener(ChangeListener l) {
		model.addChangeListener(e -> l.stateChanged(new ChangeEvent(this)));
	}

	public JComponent getEditor() {
		return editor;
	}

	public SpinnerModel getModel() {
		return model;
	}

	public Object getValue() {
		return model.getValue();
	}

	public void setValue(Object v) {
		model.setValue(v);
	}

	private void step(int way) {
		Object v = way > 0 ? model.getNextValue() : model.getPreviousValue();
		if (v != null) {
			model.setValue(v);
		}
	}

	@Override
	protected Color lookBackground() {
		return Look.CONTROL;
	}

	@Override
	public void setBackground(Color c) {
		super.setBackground(c);
		editor.field.setBackground(c);
	}

	@Override
	public void setEnabled(boolean on) {
		super.setEnabled(on);
		editor.field.setEnabled(on);
	}

	/** Who listens for the keyboard here means the field's. */
	@Override
	public void addFocusListener(java.awt.event.FocusListener l) {
		editor.field.addFocusListener(l);
	}

	@Override
	public void setBorder(Border b) {
		own = false;
		super.setBorder(b);
	}

	@Override
	public Insets getInsets() {
		return own ? new Insets(1, 1, 1, 1) : super.getInsets();
	}

	@Override
	protected Dimension wantedSize() {
		Insets in = getInsets();
		Dimension d = editor.getPreferredSize();
		return new Dimension(d.width + ARROWS + in.left + in.right, Math.max(20, d.height) + in.top + in.bottom);
	}

	@Override
	public void doLayout() {
		Insets in = getInsets();
		editor.setBounds(in.left, in.top, Math.max(0, getWidth() - in.left - in.right - ARROWS), getHeight() - in.top - in.bottom);
	}

	@Override
	protected boolean takesMouse() {
		return true;
	}

	@Override
	protected void own(AWTEvent e) {
		super.own(e);
		if (e.getID() == MouseEvent.MOUSE_PRESSED && ((MouseEvent) e).getButton() == MouseEvent.BUTTON1) {
			held = ((MouseEvent) e).getY() < getHeight() / 2 ? 1 : -1;
			step(held);
			again.restart();
		} else if (e.getID() == MouseEvent.MOUSE_RELEASED) {
			again.stop();
		}
	}

	@Override
	protected void paintComponent(Graphics g) {
		super.paintComponent(g);
		int x = getWidth() - getInsets().right - ARROWS / 2 - 1;
		g.setColor(isEnabled() ? Look.TEXT : Look.FAINT);
		Look.arrow(g, x, getHeight() / 4 + 1, true);
		Look.arrow(g, x, getHeight() * 3 / 4 - 1, false);
	}

	@Override
	protected void paintBorder(Graphics g) {
		if (own) {
			g.setColor(Look.BORDER);
			g.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
		} else {
			super.paintBorder(g);
		}
	}
}
