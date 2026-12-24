package javax.swing;

import java.awt.AWTEvent;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;

public class JScrollBar extends JComponent {
	public static final int HORIZONTAL = 0, VERTICAL = 1;
	private final boolean down;
	private int value, extent, most, unit = 16, grabbed = -1;
	private boolean hot;
	/** What it scrolls. */
	JScrollPane pane;

	public JScrollBar() {
		this(VERTICAL);
	}

	public JScrollBar(int orientation) {
		down = orientation == VERTICAL;
		setOpaque(true);
	}

	public int getValue() {
		return value;
	}

	public void setValue(int v) {
		v = Math.max(0, Math.min(most - extent, v));
		if (v != value) {
			value = v;
			repaint();
			if (pane != null) {
				pane.scrolled();
			}
		}
	}

	/** So much of so much shows. */
	void range(int extent, int most) {
		if (extent != this.extent || most != this.most) {
			this.extent = extent;
			this.most = most;
			repaint();
		}
		setValue(value);
	}

	boolean needed() {
		return most > extent;
	}

	public int getMaximum() {
		return most;
	}

	public int getVisibleAmount() {
		return extent;
	}

	public int getUnitIncrement() {
		return unit;
	}

	public void setUnitIncrement(int unit) {
		this.unit = unit;
	}

	@Override
	protected Dimension wantedSize() {
		java.awt.Insets in = getInsets();
		return new Dimension((down ? 7 : 48) + in.left + in.right, (down ? 48 : 7) + in.top + in.bottom);
	}

	private Rectangle thumb() {
		Rectangle in = Look.inside(this);
		int track = down ? in.height : in.width;
		if (!needed() || track <= 0) {
			return new Rectangle();
		}
		int size = Math.max(20, (int) ((long) track * extent / most)), at = (int) ((long) (track - size) * value / (most - extent));
		return down ? new Rectangle(in.x, in.y + at, in.width, size) : new Rectangle(in.x + at, in.y, size, in.height);
	}

	@Override
	protected void paintComponent(Graphics g) {
		g.setColor(Look.TRACK);
		g.fillRect(0, 0, getWidth(), getHeight());
		Rectangle t = thumb();
		g.setColor(hot || grabbed >= 0 ? Look.FAINT : Look.SELECTED);
		g.fillRect(t.x, t.y, t.width, t.height);
	}

	@Override
	protected boolean takesMouse() {
		return true;
	}

	@Override
	protected void own(AWTEvent e) {
		super.own(e);
		if (!(e instanceof MouseEvent)) {
			return;
		}
		MouseEvent m = (MouseEvent) e;
		Rectangle t = thumb(), in = Look.inside(this);
		int at = down ? m.getY() : m.getX(), start = down ? t.y : t.x, size = down ? t.height : t.width;
		switch (m.getID()) {
			case MouseEvent.MOUSE_PRESSED:
				if (needed()) {
					grabbed = at >= start && at < start + size ? at - start : size / 2;
					drag(at, in, size);
				}
				break;
			case MouseEvent.MOUSE_DRAGGED:
				if (grabbed >= 0) {
					drag(at, in, size);
				}
				break;
			case MouseEvent.MOUSE_RELEASED:
				grabbed = -1;
				repaint();
				break;
			case MouseEvent.MOUSE_ENTERED: case MouseEvent.MOUSE_EXITED:
				hot = m.getID() == MouseEvent.MOUSE_ENTERED;
				repaint();
				break;
			default:
		}
	}

	private void drag(int at, Rectangle in, int size) {
		int track = (down ? in.height : in.width) - size;
		if (track > 0) {
			setValue((int) ((long) (at - grabbed - (down ? in.y : in.x)) * (most - extent) / track));
		}
	}
}
