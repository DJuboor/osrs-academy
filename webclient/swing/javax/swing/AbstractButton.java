package javax.swing;

import java.awt.AWTEvent;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.FocusEvent;
import java.awt.event.ItemEvent;
import java.awt.event.ItemListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;
import javax.swing.plaf.ButtonUI;

public abstract class AbstractButton extends JComponent implements SwingConstants {
	private final List<ActionListener> does = new CopyOnWriteArrayList<>();
	private final List<ItemListener> items = new CopyOnWriteArrayList<>();
	private final List<ChangeListener> changes = new CopyOnWriteArrayList<>();
	ButtonGroup group;
	private String text = "", command;
	private Words words;
	private Icon icon, over, on, overOn, off;
	/** The icon greyed, made once. */
	private Icon grey, greyOf;
	private boolean selected, rollover, pressed, rolls = true, filled = true, lined = true, plain;
	private int gap = 4, across = CENTER;
	private Insets margin;
	private final ButtonModel model = new ButtonModel() {
		@Override
		public boolean isRollover() {
			return rollover;
		}

		@Override
		public boolean isPressed() {
			return pressed;
		}

		@Override
		public boolean isArmed() {
			return pressed && rollover;
		}

		@Override
		public boolean isSelected() {
			return selected;
		}

		@Override
		public boolean isEnabled() {
			return AbstractButton.this.isEnabled();
		}
	};

	protected AbstractButton(String text, Icon icon) {
		this.text = text == null ? "" : text;
		this.icon = icon;
		setFocusable(true);
	}

	public ButtonModel getModel() {
		return model;
	}

	/** Any of the client's own is the bare one: no background or border of the look's. */
	public void setUI(ButtonUI ui) {
		plain = true;
		repaint();
	}

	public void addActionListener(ActionListener l) {
		does.add(l);
	}

	public void removeActionListener(ActionListener l) {
		does.remove(l);
	}

	public ActionListener[] getActionListeners() {
		return does.toArray(new ActionListener[0]);
	}

	public void addItemListener(ItemListener l) {
		items.add(l);
	}

	public void addChangeListener(ChangeListener l) {
		changes.add(l);
	}

	public void setActionCommand(String command) {
		this.command = command;
	}

	public String getText() {
		return text;
	}

	public void setText(String s) {
		s = s == null ? "" : s;
		if (!s.equals(text)) {
			text = s;
			words = null;
			revalidate();
		}
	}

	private void icons() {
		revalidate();
	}

	public Icon getIcon() {
		return icon;
	}

	public void setIcon(Icon i) {
		icon = i;
		icons();
	}

	public Icon getRolloverIcon() {
		return over;
	}

	public void setRolloverIcon(Icon i) {
		over = i;
		icons();
	}

	public Icon getSelectedIcon() {
		return on;
	}

	public void setSelectedIcon(Icon i) {
		on = i;
		icons();
	}

	public Icon getRolloverSelectedIcon() {
		return overOn;
	}

	public void setRolloverSelectedIcon(Icon i) {
		overOn = i;
		icons();
	}

	public void setDisabledIcon(Icon i) {
		off = i;
		icons();
	}

	public boolean isRolloverEnabled() {
		return rolls;
	}

	public void setRolloverEnabled(boolean rolls) {
		this.rolls = rolls;
	}

	public void setContentAreaFilled(boolean filled) {
		this.filled = filled;
		repaint();
	}

	public void setBorderPainted(boolean lined) {
		this.lined = lined;
		repaint();
	}

	public void setFocusPainted(boolean painted) {
	}

	public void setMargin(Insets margin) {
		this.margin = margin;
		revalidate();
	}

	public void setIconTextGap(int gap) {
		this.gap = gap;
		revalidate();
	}

	public void setHorizontalAlignment(int side) {
		across = side;
		repaint();
	}

	public boolean isSelected() {
		return selected;
	}

	public void setSelected(boolean on) {
		if (selected == on) {
			return;
		}
		selected = on;
		if (on && group != null) {
			group.selected(this);
		}
		changed();
		for (ItemListener l : items) {
			l.itemStateChanged(new ItemEvent(this, ItemEvent.ITEM_STATE_CHANGED, this, on ? ItemEvent.SELECTED : ItemEvent.DESELECTED));
		}
	}

	private void changed() {
		repaint();
		for (ChangeListener l : changes) {
			l.stateChanged(new ChangeEvent(this));
		}
	}

	public void doClick() {
		if (isEnabled()) {
			clicked();
		}
	}

	/** Pressed and let go: a toggle turns first. */
	protected void clicked() {
		for (ActionListener l : does) {
			l.actionPerformed(new ActionEvent(this, ActionEvent.ACTION_PERFORMED, command != null ? command : text));
		}
	}

	@Override
	protected boolean takesMouse() {
		return true;
	}

	@Override
	protected void own(AWTEvent e) {
		super.own(e);
		switch (e.getID()) {
			case MouseEvent.MOUSE_ENTERED:
				rollover = true;
				changed();
				break;
			case MouseEvent.MOUSE_EXITED:
				rollover = false;
				changed();
				break;
			case MouseEvent.MOUSE_PRESSED:
				if (((MouseEvent) e).getButton() == MouseEvent.BUTTON1) {
					pressed = true;
					requestFocusInWindow();
					changed();
				}
				break;
			case MouseEvent.MOUSE_DRAGGED:
				rollover = contains(((MouseEvent) e).getPoint());
				repaint();
				break;
			case MouseEvent.MOUSE_RELEASED:
				if (pressed && ((MouseEvent) e).getButton() == MouseEvent.BUTTON1) {
					pressed = false;
					changed();
					if (contains(((MouseEvent) e).getPoint())) {
						clicked();
					}
				}
				break;
			case KeyEvent.KEY_PRESSED:
				if (((KeyEvent) e).getKeyCode() == KeyEvent.VK_SPACE) {
					clicked();
				}
				break;
			case FocusEvent.FOCUS_GAINED: case FocusEvent.FOCUS_LOST:
				repaint();
				break;
			default:
		}
	}

	/** Whether the look draws its button behind the icon and text. */
	protected boolean framed() {
		return !plain && !styled("iconButton");
	}

	@Override
	protected Color lookBackground() {
		return framed() ? Look.CONTROL : null;
	}

	@Override
	protected Color lookForeground() {
		return Color.white;
	}

	@Override
	protected float lookAlignmentX() {
		return 0;
	}

	@Override
	public Insets getInsets() {
		if (getBorder() != null) {
			return super.getInsets();
		}
		if (margin != null) {
			return new Insets(margin.top, margin.left, margin.bottom, margin.right);
		}
		return styled("legacyIconButton") ? new Insets(3, 10, 3, 10) : framed() ? new Insets(4, 14, 4, 14) : new Insets(0, 0, 0, 0);
	}

	/** The icon as the button is now; null for none. */
	protected Icon shown() {
		if (!isEnabled()) {
			if (off != null) {
				return off;
			}
			Icon i = selected && on != null ? on : icon;
			if (greyOf != i) {
				greyOf = i;
				grey = i instanceof ImageIcon && ((ImageIcon) i).getImage() != null ? new ImageIcon(GrayFilter.createDisabledImage(((ImageIcon) i).getImage())) : i;
			}
			return grey;
		}
		boolean hot = rollover && rolls;
		if (selected && on != null) {
			return hot && overOn != null ? overOn : on;
		}
		return hot && over != null ? over : icon;
	}

	private Words words() {
		if (words == null && Words.html(text)) {
			words = new Words(text, getFont());
		}
		return words;
	}

	@Override
	protected Dimension wantedSize() {
		Insets in = getInsets();
		Icon i = icon != null ? icon : shown();
		int w = i == null ? 0 : i.getIconWidth(), h = i == null ? 0 : i.getIconHeight();
		if (!text.isEmpty()) {
			FontMetrics m = metrics();
			Dimension d = words() != null ? words().size(Integer.MAX_VALUE) : new Dimension(m.stringWidth(text), m.getHeight());
			w += d.width + (i == null ? 0 : gap);
			h = Math.max(h, d.height);
		}
		return new Dimension(w + in.left + in.right, h + in.top + in.bottom);
	}

	@Override
	protected Dimension leastSize() {
		return getPreferredSize();
	}

	@Override
	protected Dimension mostSize() {
		return getPreferredSize();
	}

	@Override
	protected void paintComponent(Graphics g) {
		if (filled && framed()) {
			Color b = getBackground();
			boolean own = isBackgroundSet();
			g.setColor(!isEnabled() ? b : pressed && rollover || selected ? own ? b.darker() : Look.SELECTED : rollover ? own ? b.brighter() : Look.HOVER : b);
			g.fillRect(0, 0, getWidth(), getHeight());
			if (lined && getBorder() == null) {
				g.setColor(hasFocus() ? Look.SELECTED : Look.BORDER);
				g.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
			}
		} else if (isOpaque() || !styled("iconButton") && isBackgroundSet() && filled) {
			g.setColor(getBackground());
			g.fillRect(0, 0, getWidth(), getHeight());
		}
		content(g, Look.inside(this));
	}

	void content(Graphics g, Rectangle in) {
		Icon i = shown();
		int iw = i == null ? 0 : i.getIconWidth() + (text.isEmpty() ? 0 : gap), wide = 0;
		FontMetrics m = null;
		String s = text;
		if (words() != null) {
			wide = Math.min(in.width - iw, words().size(in.width - iw).width);
		} else if (!text.isEmpty()) {
			m = metrics();
			s = Look.fit(text, m, Math.max(in.width, getWidth() - 4) - iw);
			wide = m.stringWidth(s);
		}
		int x = in.x + Look.place(across, in.width, iw + wide);
		if (i != null) {
			boolean fade = rollover && isEnabled() && rolls && styled("iconButton") && (selected ? overOn : over) == null;
			Composite was = fade ? ((Graphics2D) g).getComposite() : null;
			if (fade) {
				((Graphics2D) g).setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.7f));
			}
			i.paintIcon(this, g, x, in.y + (in.height - i.getIconHeight()) / 2);
			if (fade) {
				((Graphics2D) g).setComposite(was);
			}
		}
		Color ink = isEnabled() ? getForeground() : Look.FAINT;
		if (words() != null) {
			words().paint(g, x + iw, in.y + (in.height - words().size(in.width - iw).height) / 2, wide, ink);
		} else if (!text.isEmpty()) {
			g.setFont(getFont());
			g.setColor(ink);
			g.drawString(s, x + iw, in.y + (in.height - m.getHeight()) / 2 + m.getAscent());
		}
	}
}
