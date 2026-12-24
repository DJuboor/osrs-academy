package java.awt;

import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.event.MouseMotionListener;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;
import java.awt.image.BufferedImage;
import java.awt.image.ImageObserver;
import java.awt.image.ImageProducer;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import academy.awt.Host;
import academy.awt.IntGraphics;

/**
 * The phone's stand-in (../../../../ios/awt) with what Swing's panels add: sizes asked for, layout that goes stale, colours and
 * fonts taken from the parent. The game's canvas still draws into the window's one pixel array; the panels are Screens' layers.
 */
public abstract class Component implements ImageObserver {
	int x, y, width, height;
	boolean visible = true;
	Container parent;
	private final List<FocusListener> focusListeners = new CopyOnWriteArrayList<>();
	private final List<KeyListener> keyListeners = new CopyOnWriteArrayList<>();
	private final List<MouseListener> mouseListeners = new CopyOnWriteArrayList<>();
	private final List<MouseMotionListener> mouseMotionListeners = new CopyOnWriteArrayList<>();
	private final List<MouseWheelListener> mouseWheelListeners = new CopyOnWriteArrayList<>();

	public void addFocusListener(FocusListener l) {
		focusListeners.add(l);
	}

	public void removeFocusListener(FocusListener l) {
		focusListeners.remove(l);
	}

	/** The phone's one window is never moved or resized by hand: no component events. */
	public void addComponentListener(java.awt.event.ComponentListener l) {
	}

	public void addKeyListener(KeyListener l) {
		keyListeners.add(l);
	}

	public void removeKeyListener(KeyListener l) {
		keyListeners.remove(l);
	}

	public void addMouseListener(MouseListener l) {
		mouseListeners.add(l);
	}

	public void removeMouseListener(MouseListener l) {
		mouseListeners.remove(l);
	}

	public void addMouseMotionListener(MouseMotionListener l) {
		mouseMotionListeners.add(l);
	}

	public void removeMouseMotionListener(MouseMotionListener l) {
		mouseMotionListeners.remove(l);
	}

	public void addMouseWheelListener(MouseWheelListener l) {
		mouseWheelListeners.add(l);
	}

	public void removeMouseWheelListener(MouseWheelListener l) {
		mouseWheelListeners.remove(l);
	}

	public MouseListener[] getMouseListeners() {
		return mouseListeners.toArray(new MouseListener[0]);
	}

	public KeyListener[] getKeyListeners() {
		return keyListeners.toArray(new KeyListener[0]);
	}

	/** An event from the platform (or a test driver): straight to this component's listeners. */
	public final void dispatchEvent(AWTEvent e) {
		if (e instanceof java.awt.event.WindowEvent) {
			window((java.awt.event.WindowEvent) e);
		} else if (e instanceof MouseWheelEvent) {
			for (MouseWheelListener l : mouseWheelListeners) {
				l.mouseWheelMoved((MouseWheelEvent) e);
			}
		} else if (e instanceof MouseEvent) {
			MouseEvent m = (MouseEvent) e;
			switch (m.getID()) {
				case MouseEvent.MOUSE_PRESSED: for (MouseListener l : mouseListeners) l.mousePressed(m); break;
				case MouseEvent.MOUSE_RELEASED: for (MouseListener l : mouseListeners) l.mouseReleased(m); break;
				case MouseEvent.MOUSE_CLICKED: for (MouseListener l : mouseListeners) l.mouseClicked(m); break;
				case MouseEvent.MOUSE_ENTERED: for (MouseListener l : mouseListeners) l.mouseEntered(m); break;
				case MouseEvent.MOUSE_EXITED: for (MouseListener l : mouseListeners) l.mouseExited(m); break;
				case MouseEvent.MOUSE_MOVED: for (MouseMotionListener l : mouseMotionListeners) l.mouseMoved(m); break;
				case MouseEvent.MOUSE_DRAGGED: for (MouseMotionListener l : mouseMotionListeners) l.mouseDragged(m); break;
				default:
			}
		} else if (e instanceof KeyEvent) {
			KeyEvent k = (KeyEvent) e;
			switch (k.getID()) {
				case KeyEvent.KEY_PRESSED: for (KeyListener l : keyListeners) l.keyPressed(k); break;
				case KeyEvent.KEY_RELEASED: for (KeyListener l : keyListeners) l.keyReleased(k); break;
				case KeyEvent.KEY_TYPED: for (KeyListener l : keyListeners) l.keyTyped(k); break;
				default:
			}
		} else if (e instanceof FocusEvent) {
			for (FocusListener l : focusListeners) {
				if (e.getID() == FocusEvent.FOCUS_GAINED) {
					l.focusGained((FocusEvent) e);
				} else {
					l.focusLost((FocusEvent) e);
				}
			}
		}
	}

	public Container getParent() {
		return parent;
	}

	public int getX() {
		return x;
	}

	public int getY() {
		return y;
	}

	public int getWidth() {
		return width;
	}

	public int getHeight() {
		return height;
	}

	public Dimension getSize() {
		return new Dimension(getWidth(), getHeight());
	}

	public Rectangle getBounds() {
		return new Rectangle(x, y, getWidth(), getHeight());
	}

	public Point getLocation() {
		return new Point(x, y);
	}

	/** The pointer over this component, or null when it is elsewhere. */
	public Point getMousePosition() {
		Point on = getLocationOnScreen(), p = new Point(Screens.mouseX - on.x, Screens.mouseY - on.y);
		return contains(p) ? p : null;
	}

	public Point getLocationOnScreen() {
		Point p = parent == null ? new Point() : parent.getLocationOnScreen();
		p.translate(x, y);
		return p;
	}

	public void setSize(int width, int height) {
		if (this.width != width || this.height != height) {
			this.width = width;
			this.height = height;
			valid = false;
			Screens.dirty(parent != null ? parent : this);
		}
	}

	public void setSize(Dimension d) {
		setSize(d.width, d.height);
	}

	public void setLocation(int x, int y) {
		if (this.x != x || this.y != y) {
			this.x = x;
			this.y = y;
			Screens.dirty(parent != null ? parent : this);
		}
	}

	public void setBounds(Rectangle r) {
		setBounds(r.x, r.y, r.width, r.height);
	}

	public void setBounds(int x, int y, int width, int height) {
		setLocation(x, y);
		setSize(width, height);
	}

	public void setVisible(boolean visible) {
		if (this.visible != visible) {
			this.visible = visible;
			invalidate();
			Screens.dirty(parent != null ? parent : this);
		}
	}

	public boolean isVisible() {
		return visible;
	}

	public boolean isShowing() {
		return visible && (parent == null || parent.isShowing());
	}

	public boolean isDisplayable() {
		return true;
	}

	public void setIgnoreRepaint(boolean ignore) {
	}

	public void setFocusTraversalKeysEnabled(boolean enabled) {
	}

	public void enableInputMethods(boolean enable) {
	}

	public void requestFocus() {
		Screens.focus(this);
	}

	public boolean requestFocusInWindow() {
		Screens.focus(this);
		return true;
	}

	public boolean hasFocus() {
		return Screens.hasFocus(this);
	}

	public Toolkit getToolkit() {
		return Toolkit.getDefaultToolkit();
	}

	public GraphicsConfiguration getGraphicsConfiguration() {
		return GraphicsEnvironment.DEVICE.getDefaultConfiguration();
	}

	/** Graphics over this component's part of the window; what it draws is shown at once. */
	public Graphics getGraphics() {
		Point p = getLocationOnScreen();
		return new IntGraphics(Host.surface(), Host.width, Host.height, p.x, p.y, getWidth(), getHeight(), true);
	}

	public FontMetrics getFontMetrics(Font font) {
		return new FontMetrics(font);
	}

	public Image createImage(int width, int height) {
		return new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
	}

	public Image createImage(ImageProducer producer) {
		throw new UnsupportedOperationException("createImage(ImageProducer)");
	}

	public boolean prepareImage(Image image, ImageObserver observer) {
		return true;
	}

	public void paint(Graphics g) {
	}

	public void update(Graphics g) {
		paint(g);
	}

	public void repaint() {
		if (Screens.panel(this)) {
			Screens.dirty(this);
		} else {
			update(getGraphics());
		}
	}

	private Color background, foreground;
	private Font font;
	private Cursor cursor;
	private boolean enabled = true, focusable = true;
	private String name;
	private Dimension least, preferred, most;
	/** What it last worked out it wants, until something in it changes. */
	private Dimension leastFound, wantedFound;
	boolean valid;

	public boolean contains(int px, int py) {
		return px >= 0 && py >= 0 && px < getWidth() && py < getHeight();
	}

	public boolean contains(Point p) {
		return contains(p.x, p.y);
	}

	public boolean isBackgroundSet() {
		return background != null;
	}

	public boolean isForegroundSet() {
		return foreground != null;
	}

	public boolean isFontSet() {
		return font != null;
	}

	public Color getBackground() {
		return background != null ? background : parent != null ? parent.getBackground() : Color.black;
	}

	public void setBackground(Color c) {
		background = c;
		Screens.dirty(this);
	}

	public Color getForeground() {
		return foreground != null ? foreground : parent != null ? parent.getForeground() : Color.white;
	}

	public void setForeground(Color c) {
		foreground = c;
		Screens.dirty(this);
	}

	public Font getFont() {
		return font != null ? font : parent != null ? parent.getFont() : null;
	}

	public void setFont(Font f) {
		font = f;
		revalidate();
		Screens.dirty(this);
	}

	public Cursor getCursor() {
		return cursor != null ? cursor : parent != null ? parent.getCursor() : Cursor.getDefaultCursor();
	}

	public void setCursor(Cursor cursor) {
		this.cursor = cursor;
	}

	public Dimension getMinimumSize() {
		if (least != null) {
			return new Dimension(least);
		}
		if (leastFound == null) {
			leastFound = leastSize();
		}
		return new Dimension(leastFound);
	}

	public Dimension getPreferredSize() {
		if (preferred != null) {
			return new Dimension(preferred);
		}
		if (wantedFound == null) {
			wantedFound = wantedSize();
		}
		return new Dimension(wantedFound);
	}

	public Dimension getMaximumSize() {
		return most != null ? new Dimension(most) : mostSize();
	}

	/** The sizes of a component nobody gave one. */
	protected Dimension leastSize() {
		return getSize();
	}

	protected Dimension wantedSize() {
		return getSize();
	}

	protected Dimension mostSize() {
		return new Dimension(Short.MAX_VALUE, Short.MAX_VALUE);
	}

	public boolean isMinimumSizeSet() {
		return least != null;
	}

	public boolean isPreferredSizeSet() {
		return preferred != null;
	}

	public void setMinimumSize(Dimension d) {
		least = d == null ? null : new Dimension(d);
		revalidate();
	}

	public void setPreferredSize(Dimension d) {
		preferred = d == null ? null : new Dimension(d);
		revalidate();
	}

	public void setMaximumSize(Dimension d) {
		most = d == null ? null : new Dimension(d);
		revalidate();
	}

	public float getAlignmentX() {
		return 0.5f;
	}

	public float getAlignmentY() {
		return 0.5f;
	}

	public final Object getTreeLock() {
		return Component.class;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
		Screens.dirty(this);
	}

	public void printAll(Graphics g) {
		paint(g);
	}

	public void addNotify() {
	}

	public void removeNotify() {
	}

	public void setFocusable(boolean focusable) {
		this.focusable = focusable;
	}

	public boolean isFocusable() {
		return focusable;
	}

	public void setLocation(Point p) {
		setLocation(p.x, p.y);
	}

	public void revalidate() {
		invalidate();
		Screens.dirty(this);
	}

	public void invalidate() {
		for (Component c = this; c != null; c = c.parent) {
			c.valid = false;
			c.leastFound = c.wantedFound = null;
		}
	}

	public void validate() {
		valid = true;
	}

	/** Whether the pointer's events stop here rather than at what is behind: a listener is on, or the component works by them. */
	protected boolean takesMouse() {
		return !mouseListeners.isEmpty() || !mouseMotionListeners.isEmpty();
	}

	/** What a widget does of its own with an event, before its listeners (a button pressed, text typed). */
	protected void own(AWTEvent e) {
	}

	/** An event of the pointer or the keyboard: the widget's own part, then its listeners. */
	final void deliver(AWTEvent e) {
		if (enabled) {
			own(e);
		}
		dispatchEvent(e);
	}

	protected void window(java.awt.event.WindowEvent e) {
	}

	/** Whether the wheel does something here. */
	protected boolean wheels() {
		return !mouseWheelListeners.isEmpty();
	}
}
