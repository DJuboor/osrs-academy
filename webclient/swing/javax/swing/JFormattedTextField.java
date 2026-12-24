package javax.swing;

import java.awt.AWTEvent;
import java.awt.event.FocusEvent;
import java.text.ParseException;
import java.util.function.Consumer;

/** A field for a value: Enter, or leaving it, takes the text as one, or puts the old one back. */
public class JFormattedTextField extends JTextField {
	public abstract static class AbstractFormatter implements java.io.Serializable {
		public abstract Object stringToValue(String text) throws ParseException;

		public abstract String valueToString(Object value) throws ParseException;
	}

	public abstract static class AbstractFormatterFactory {
		public abstract AbstractFormatter getFormatter(JFormattedTextField field);
	}

	private AbstractFormatterFactory factory;
	private Object value;
	/** Who hears of a value typed in. */
	Consumer<Object> typed;

	public AbstractFormatterFactory getFormatterFactory() {
		return factory;
	}

	public void setFormatterFactory(AbstractFormatterFactory factory) {
		this.factory = factory;
		setValue(value);
	}

	public Object getValue() {
		return value;
	}

	public void setValue(Object value) {
		this.value = value;
		try {
			setText(value == null || factory == null ? "" : factory.getFormatter(this).valueToString(value));
		} catch (ParseException e) {
			setText("");
		}
	}

	public void commitEdit() throws ParseException {
		Object v = factory.getFormatter(this).stringToValue(getText());
		setValue(v);
		if (typed != null) {
			typed.accept(v);
		}
	}

	private void commit() {
		try {
			commitEdit();
		} catch (ParseException | NumberFormatException e) {
			setValue(value);
		}
	}

	@Override
	protected void entered() {
		commit();
		super.entered();
	}

	@Override
	protected void own(AWTEvent e) {
		if (e.getID() == FocusEvent.FOCUS_LOST && isEditable()) {
			commit();
		}
		super.own(e);
	}
}
