package javax.swing;

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.MouseWheelEvent;

/** A window on something bigger, with a bar on each side that needs one. */
public class JScrollPane extends JComponent {
	public static final int VERTICAL_SCROLLBAR_AS_NEEDED = 20, VERTICAL_SCROLLBAR_NEVER = 21, VERTICAL_SCROLLBAR_ALWAYS = 22;
	public static final int HORIZONTAL_SCROLLBAR_AS_NEEDED = 30, HORIZONTAL_SCROLLBAR_NEVER = 31, HORIZONTAL_SCROLLBAR_ALWAYS = 32;

	private static final class Port extends JComponent {
		/** The view's place is the pane's to say. */
		@Override
		public void doLayout() {
		}
	}

	private final JComponent port = new Port();
	private final JScrollBar v = new JScrollBar(JScrollBar.VERTICAL), h = new JScrollBar(JScrollBar.HORIZONTAL);
	private Component view;
	private int vPolicy = VERTICAL_SCROLLBAR_AS_NEEDED, hPolicy = HORIZONTAL_SCROLLBAR_AS_NEEDED;

	public JScrollPane() {
		this(null);
	}

	public JScrollPane(Component view) {
		setOpaque(true);
		add(v);
		add(h);
		add(port);
		v.pane = h.pane = this;
		v.setVisible(false);
		h.setVisible(false);
		setViewportView(view);
	}

	@Override
	protected java.awt.Color lookBackground() {
		return Look.BACKGROUND;
	}

	public void setViewportView(Component view) {
		port.removeAll();
		this.view = view;
		if (view != null) {
			port.add(view);
		}
	}

	public JScrollBar getVerticalScrollBar() {
		return v;
	}

	public JScrollBar getHorizontalScrollBar() {
		return h;
	}

	public void setVerticalScrollBarPolicy(int policy) {
		vPolicy = policy;
		revalidate();
	}

	public void setHorizontalScrollBarPolicy(int policy) {
		hPolicy = policy;
		revalidate();
	}

	@Override
	protected Dimension wantedSize() {
		Insets in = getInsets();
		Dimension d = view == null ? new Dimension() : view.getPreferredSize();
		return new Dimension(d.width + in.left + in.right + (vPolicy == VERTICAL_SCROLLBAR_ALWAYS ? v.getPreferredSize().width : 0), d.height + in.top + in.bottom);
	}

	@Override
	protected Dimension leastSize() {
		return new Dimension(20, 20);
	}

	/** A text that wraps, or a list, is as wide as the pane; anything else at least that. */
	private int width(int room) {
		return view instanceof JList || view instanceof JTextArea && ((JTextArea) view).getLineWrap() ? room : Math.max(room, view.getPreferredSize().width);
	}

	@Override
	public void doLayout() {
		Rectangle in = Look.inside(this);
		int bar = v.getPreferredSize().width, low = h.getPreferredSize().height;
		boolean right = vPolicy == VERTICAL_SCROLLBAR_ALWAYS, under = hPolicy == HORIZONTAL_SCROLLBAR_ALWAYS;
		int w = 0, tall = 0;
		for (int i = 0; view != null && i < 3; i++) {
			int room = in.width - (right ? bar : 0);
			w = width(room);
			view.setSize(w, view.getHeight());
			tall = view.getPreferredSize().height;
			boolean r = right || vPolicy == VERTICAL_SCROLLBAR_AS_NEEDED && tall > in.height - (under ? low : 0);
			boolean u = under || hPolicy == HORIZONTAL_SCROLLBAR_AS_NEEDED && w > in.width - (r ? bar : 0);
			if (r == right && u == under) {
				break;
			}
			right = r;
			under = u;
		}
		int pw = Math.max(0, in.width - (right ? bar : 0)), ph = Math.max(0, in.height - (under ? low : 0));
		v.setVisible(right);
		h.setVisible(under);
		v.setBounds(in.x + pw, in.y, bar, ph);
		h.setBounds(in.x, in.y + ph, pw, low);
		port.setBounds(in.x, in.y, pw, ph);
		if (view != null) {
			view.setSize(w, Math.max(ph, tall));
			v.range(ph, Math.max(ph, tall));
			h.range(pw, Math.max(pw, w));
			scrolled();
		}
	}

	void scrolled() {
		if (view != null) {
			view.setLocation(-h.getValue(), -v.getValue());
		}
	}

	/** [r], a place in the port as it is scrolled now. */
	void reveal(Rectangle r) {
		if (r.y < 0) {
			v.setValue(v.getValue() + r.y);
		} else if (r.y + r.height > port.getHeight()) {
			v.setValue(v.getValue() + r.y + r.height - port.getHeight());
		}
	}

	@Override
	protected boolean wheels() {
		return v.needed() && v.isVisible() || super.wheels();
	}

	@Override
	protected void own(AWTEvent e) {
		if (e instanceof MouseWheelEvent) {
			v.setValue(v.getValue() + ((MouseWheelEvent) e).getWheelRotation() * 3 * v.getUnitIncrement());
		} else {
			super.own(e);
		}
	}

	@Override
	protected void paintComponent(Graphics g) {
		super.paintComponent(g);
	}
}
