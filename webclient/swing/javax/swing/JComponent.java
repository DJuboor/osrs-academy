package javax.swing;

import java.awt.AWTEvent;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.HashMap;
import java.util.Map;
import javax.swing.border.Border;

/** A component of a panel: a border, a background, children, a tip and a menu. */
public abstract class JComponent extends Container {
	public static final int WHEN_FOCUSED = 0, WHEN_ANCESTOR_OF_FOCUSED_COMPONENT = 1, WHEN_IN_FOCUSED_WINDOW = 2;
	private final Map<Object, Object> properties = new HashMap<>();
	private Border border;
	private boolean opaque, inheritsMenu;
	private String tip;
	private JPopupMenu menu;
	private Float alignX, alignY;
	private final InputMap keys = new InputMap();
	private final ActionMap actions = new ActionMap();

	/** The look's colours where the component was given none; null: its parent's. */
	protected Color lookBackground() {
		return null;
	}

	protected Color lookForeground() {
		return Look.TEXT;
	}

	@Override
	public Color getBackground() {
		return isBackgroundSet() || lookBackground() == null ? super.getBackground() : lookBackground();
	}

	@Override
	public Color getForeground() {
		return isForegroundSet() ? super.getForeground() : lookForeground();
	}

	@Override
	public Font getFont() {
		return isFontSet() ? super.getFont() : Look.font();
	}

	protected FontMetrics metrics() {
		return getFontMetrics(getFont());
	}

	public Border getBorder() {
		return border;
	}

	public void setBorder(Border border) {
		this.border = border;
		revalidate();
	}

	@Override
	public Insets getInsets() {
		return border == null ? super.getInsets() : border.getBorderInsets(this);
	}

	public boolean isOpaque() {
		return opaque;
	}

	public void setOpaque(boolean opaque) {
		this.opaque = opaque;
		repaint();
	}

	@Override
	public float getAlignmentX() {
		return alignX != null ? alignX : lookAlignmentX();
	}

	protected float lookAlignmentX() {
		return 0.5f;
	}

	public void setAlignmentX(float x) {
		alignX = x;
		revalidate();
	}

	@Override
	public float getAlignmentY() {
		return alignY != null ? alignY : 0.5f;
	}

	public void setAlignmentY(float y) {
		alignY = y;
		revalidate();
	}

	public final Object getClientProperty(Object key) {
		return properties.get(key);
	}

	public final void putClientProperty(Object key, Object value) {
		properties.put(key, value);
		propertySet(key, value);
		revalidate();
	}

	protected void propertySet(Object key, Object value) {
	}

	/** Whether it was given a style of the look's (FlatClientProperties.STYLE_CLASS). */
	boolean styled(String name) {
		Object s = properties.get("FlatLaf.styleClass");
		return s != null && s.toString().contains(name);
	}

	public String getToolTipText() {
		return tip;
	}

	public String getToolTipText(MouseEvent e) {
		return tip;
	}

	public void setToolTipText(String tip) {
		this.tip = tip;
	}

	public JToolTip createToolTip() {
		return new JToolTip();
	}

	public JPopupMenu getComponentPopupMenu() {
		return menu != null || !inheritsMenu || !(getParent() instanceof JComponent) ? menu : ((JComponent) getParent()).getComponentPopupMenu();
	}

	public void setComponentPopupMenu(JPopupMenu menu) {
		this.menu = menu;
	}

	public void setInheritsPopupMenu(boolean inherits) {
		inheritsMenu = inherits;
	}

	public InputMap getInputMap() {
		return keys;
	}

	public InputMap getInputMap(int condition) {
		return keys;
	}

	public ActionMap getActionMap() {
		return actions;
	}

	public void registerKeyboardAction(ActionListener does, KeyStroke key, int condition) {
		keys.put(key, does);
		actions.put(does, does instanceof Action ? (Action) does : does::actionPerformed);
	}

	/** Does what a key is bound to here. */
	boolean bound(KeyEvent e) {
		Action a = actions.get(keys.get(KeyStroke.of(e)));
		if (a == null) {
			return false;
		}
		e.consume();
		a.actionPerformed(new ActionEvent(this, ActionEvent.ACTION_PERFORMED, null));
		return true;
	}

	@Override
	protected boolean takesMouse() {
		return super.takesMouse() || tip != null || menu != null || inheritsMenu;
	}

	@Override
	protected void own(AWTEvent e) {
		if (e.getID() == MouseEvent.MOUSE_RELEASED && ((MouseEvent) e).getButton() == MouseEvent.BUTTON3 && getComponentPopupMenu() != null) {
			getComponentPopupMenu().show(this, ((MouseEvent) e).getX(), ((MouseEvent) e).getY());
		} else if (e.getID() == KeyEvent.KEY_PRESSED) {
			bound((KeyEvent) e);
		}
	}

	@Override
	public void paint(Graphics g) {
		paintComponent(g);
		paintBorder(g);
		paintChildren(g);
	}

	protected void paintComponent(Graphics g) {
		if (opaque) {
			g.setColor(getBackground());
			g.fillRect(0, 0, getWidth(), getHeight());
		}
	}

	protected void paintBorder(Graphics g) {
		if (border != null) {
			border.paintBorder(this, g, 0, 0, getWidth(), getHeight());
		}
	}

	protected void paintChildren(Graphics g) {
		paintComponents(g);
	}

	public void paintImmediately(int x, int y, int w, int h) {
		repaint();
	}

	/** Scrolls whatever it is in until [r] shows. */
	public void scrollRectToVisible(Rectangle r) {
		Rectangle at = new Rectangle(r);
		for (Component c = this; c != null; c = c.getParent()) {
			if (c.getParent() instanceof JScrollPane) {
				((JScrollPane) c.getParent()).reveal(at);
				return;
			}
			at.translate(c.getX(), c.getY());
		}
	}
}
