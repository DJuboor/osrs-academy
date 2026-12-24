package javax.swing;

/** Whole numbers when it was given them, else doubles. */
public class SpinnerNumberModel extends AbstractSpinnerModel {
	private final boolean whole;
	private final double least, most, step;
	private Number value;

	public SpinnerNumberModel() {
		this(0, Integer.MIN_VALUE, Integer.MAX_VALUE, 1);
	}

	public SpinnerNumberModel(int value, int least, int most, int step) {
		this(true, value, least, most, step);
	}

	public SpinnerNumberModel(double value, double least, double most, double step) {
		this(false, value, least, most, step);
	}

	private SpinnerNumberModel(boolean whole, double value, double least, double most, double step) {
		this.whole = whole;
		this.least = least;
		this.most = most;
		this.step = step;
		this.value = number(value);
	}

	private Number number(double d) {
		if (whole) {
			return (int) d;
		}
		return d;
	}

	boolean whole() {
		return whole;
	}

	boolean holds(double d) {
		return d >= least && d <= most;
	}

	public Number getNumber() {
		return value;
	}

	@Override
	public Object getValue() {
		return value;
	}

	@Override
	public void setValue(Object v) {
		Number n = number(((Number) v).doubleValue());
		if (!n.equals(value)) {
			value = n;
			fireStateChanged();
		}
	}

	private Object stepped(int way) {
		// tenths added up stay tenths
		double d = Math.round((value.doubleValue() + way * step) * 1e6) / 1e6;
		return holds(d) ? number(d) : null;
	}

	@Override
	public Object getNextValue() {
		return stepped(1);
	}

	@Override
	public Object getPreviousValue() {
		return stepped(-1);
	}
}
