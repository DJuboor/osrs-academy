package java.awt;

import academy.awt.Host;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.nio.IntBuffer;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.JComponent;
import javax.swing.JPopupMenu;
import javax.swing.JToolTip;

/**
 * The panels beside and over the game: each is painted to a picture of its own when something in it changes, and laid over the
 * canvas's pixels when a frame is shown. The page's pointer and keyboard go to the panel they are over, or to the canvas.
 */
public final class Screens {
	private static final class Layer {
		final Component root;
		BufferedImage image;
		/** What of it has to be painted again. */
		Rectangle stale = new Rectangle(0, 0, 1 << 14, 1 << 14);

		Layer(Component root) {
			this.root = root;
		}
	}

	/** Bottom to top: what is in the frame, dialogs, menus, the tip. */
	private static final List<Layer> layers = new CopyOnWriteArrayList<>();
	static int mouseX, mouseY;
	private static boolean asked, painting;
	/** What has the keyboard, what the pointer is over, and what a button went down on. Null is the canvas for the first. */
	private static Component focus, over, held;
	private static Canvas canvas;
	private static JToolTip tip;
	private static int hover;

	private Screens() {
	}

	// ---- the pictures

	static boolean panel(Component c) {
		return !(c instanceof Canvas) && !(c instanceof Frame);
	}

	private static Component root(Component c) {
		while (c.parent != null && !(c.parent instanceof Frame)) {
			c = c.parent;
		}
		return c;
	}

	private static Layer layer(Component root) {
		for (Layer l : layers) {
			if (l.root == root) {
				return l;
			}
		}
		return null;
	}

	public static void show(Component root) {
		if (layer(root) == null) {
			layers.add(tip != null && root != tip && layer(tip) != null ? layers.size() - 1 : layers.size(), new Layer(root));
		}
		dirty(root);
	}

	public static void hide(Component root) {
		Layer l = layer(root);
		if (l != null) {
			layers.remove(l);
			gone(root);
		}
	}

	/** [c] has left the screen: it no longer has the pointer or the keyboard. */
	static void gone(Component c) {
		if (within(focus, c)) {
			focus(null);
		}
		if (within(over, c)) {
			over = null;
		}
		if (within(held, c)) {
			held = null;
		}
		if (c.parent instanceof Frame) {
			layers.remove(layer(c));
		}
	}

	private static boolean within(Component c, Component ancestor) {
		for (; c != null; c = c.parent) {
			if (c == ancestor) {
				return true;
			}
		}
		return false;
	}

	/** [c] looks different: its place in its panel is painted again, soon and once however much of it changes. */
	static void dirty(Component c) {
		int x = 0, y = 0;
		Component r = c;
		for (; ; r = r.parent) {
			if (!r.visible) {
				return;
			}
			if (r.parent == null || r.parent instanceof Frame) {
				break;
			}
			x += r.x;
			y += r.y;
		}
		Layer l = layer(r);
		if (l == null) {
			return;
		}
		Rectangle at = new Rectangle(x, y, c.width, c.height);
		l.stale = l.stale == null ? at : l.stale.union(at);
		if (!asked && !painting) {
			asked = true;
			EventQueue.invokeLater(Screens::paint);
		}
	}

	private static void paint() {
		asked = false;
		painting = true;
		try {
			for (Layer l : layers) {
				if (l.stale == null || !l.root.visible) {
					continue;
				}
				l.root.validate();
				int w = l.root.getWidth(), h = l.root.getHeight();
				Rectangle stale = l.stale;
				l.stale = null;
				if (w <= 0 || h <= 0) {
					l.image = null;
					continue;
				}
				BufferedImage image = l.image;
				if (image == null || image.getWidth() != w || image.getHeight() != h) {
					image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
					stale = new Rectangle(0, 0, w, h);
				}
				Graphics g = image.createGraphics();
				g.clipRect(stale.x, stale.y, stale.width, stale.height);
				g.setColor(l.root.getBackground());
				g.fillRect(0, 0, w, h);
				l.root.paint(g);
				g.dispose();
				l.image = image;
				painted++;
			}
		} finally {
			painting = false;
		}
	}

	public interface Picture {
		void at(int[] pixels, int x, int y, int w, int h);
	}

	private static int painted;

	/** A number that differs once the panels look different: painted, moved, come or gone. */
	public static int changes() {
		int h = painted;
		for (Layer l : layers) {
			h = h * 31 + (l.image == null || !l.root.visible ? 0 : System.identityHashCode(l)) + l.root.x * 7919 + l.root.y;
		}
		return h == -1 ? 0 : h;
	}

	/** Each panel's picture, bottom to top. */
	public static void each(Picture to) {
		for (Layer l : layers) {
			if (l.image != null && l.root.visible) {
				to.at(l.image.pixels(), l.root.x, l.root.y, l.image.getWidth(), l.image.getHeight());
			}
		}
	}

	/** Lays the panels over a frame of [w] by [h]. */
	public static void over(IntBuffer frame, int w, int h) {
		for (Layer l : layers) {
			BufferedImage image = l.image;
			if (image == null || !l.root.visible) {
				continue;
			}
			int[] from = image.pixels();
			int iw = image.getWidth(), left = Math.max(0, l.root.x), right = Math.min(w, l.root.x + iw);
			for (int y = Math.max(0, l.root.y); right > left && y < Math.min(h, l.root.y + image.getHeight()); y++) {
				frame.position(y * w + left);
				frame.put(from, (y - l.root.y) * iw + left - l.root.x, right - left);
			}
		}
		frame.rewind();
	}

	// ---- the pointer

	/** The panel at a point, or null where the canvas shows. */
	private static Component panelAt(int x, int y) {
		for (int i = layers.size() - 1; i >= 0; i--) {
			Component r = layers.get(i).root;
			if (r.visible && r != tip && r.contains(x - r.x, y - r.y)) {
				return r;
			}
		}
		return null;
	}

	private static Dialog modal() {
		for (int i = layers.size() - 1; i >= 0; i--) {
			Component r = layers.get(i).root;
			if (r instanceof Dialog && ((Dialog) r).isModal()) {
				return (Dialog) r;
			}
		}
		return null;
	}

	private static Component target(int x, int y, boolean wheel) {
		Component r = panelAt(x, y);
		Dialog modal = modal();
		if (modal != null && r != modal && !(r instanceof JPopupMenu)) {
			return null;
		}
		if (r == null) {
			return canvas;
		}
		Component c = r instanceof Container ? ((Container) r).findComponentAt(x - r.x, y - r.y) : r;
		while (c != r && !(wheel ? c.wheels() : c.takesMouse())) {
			c = c.parent;
		}
		return c;
	}

	private static void send(Component to, int id, int x, int y, int button, int mods, int clicks) {
		if (to == null) {
			return;
		}
		Point at = to.getLocationOnScreen();
		MouseEvent e = new MouseEvent(to, id, System.currentTimeMillis(), mods, x - at.x, y - at.y, clicks, button == MouseEvent.BUTTON3, button);
		if (to instanceof Canvas) {
			to.dispatchEvent(e);
		} else {
			EventQueue.invokeLater(() -> to.deliver(e));
		}
	}

	public static void mouse(Canvas game, int id, int x, int y, int button, int mods, int clicks) {
		canvas = game;
		mouseX = x;
		mouseY = y;
		if (id == MouseEvent.MOUSE_ENTERED) {
			return; // the move after it says what was entered
		}
		if (id == MouseEvent.MOUSE_EXITED) {
			enter(null, x, y, mods);
			return;
		}
		if (id == MouseEvent.MOUSE_PRESSED) {
			Component to = target(x, y, false);
			enter(to, x, y, mods);
			untip();
			hover++;
			boolean closed = closeMenus(to);
			if (closed && !(to instanceof Canvas) && !menu(to)) {
				held = null;
				return; // the press that closes a menu presses nothing else in the panels
			}
			held = to;
			if (to instanceof Canvas) {
				focus(null);
			}
			send(to, id, x, y, button, mods, clicks);
			return;
		}
		if (id == MouseEvent.MOUSE_MOVED) {
			Component to = target(x, y, false);
			enter(to, x, y, mods);
			send(to, id, x, y, button, mods, clicks);
			return;
		}
		// dragged or let go: what the button went down on
		send(held, id, x, y, button, mods, clicks);
		if (id == MouseEvent.MOUSE_RELEASED) {
			if (held != null && !(held instanceof Canvas) && held == target(x, y, false)) { // the canvas works by presses alone
				send(held, MouseEvent.MOUSE_CLICKED, x, y, button, mods, clicks);
			}
			enter(target(x, y, false), x, y, mods);
		}
	}

	private static void enter(Component to, int x, int y, int mods) {
		if (to != over) {
			Component from = over;
			over = to;
			untip();
			send(from, MouseEvent.MOUSE_EXITED, x, y, 0, mods, 0);
			send(to, MouseEvent.MOUSE_ENTERED, x, y, 0, mods, 0);
		}
		if (to instanceof JComponent && tip == null) {
			int now = ++hover;
			new Thread(() -> {
				try {
					Thread.sleep(600);
				} catch (InterruptedException e) {
					return;
				}
				if (now == hover && over == to) {
					EventQueue.invokeLater(() -> tip((JComponent) to));
				}
			}, "tip").start();
		}
	}

	public static void wheel(Canvas game, int x, int y, int turn, int mods) {
		canvas = game;
		untip();
		Component to = target(x, y, true);
		if (to == null) {
			return;
		}
		Point at = to.getLocationOnScreen();
		MouseWheelEvent e = new MouseWheelEvent(to, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), mods, x - at.x, y - at.y, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, turn);
		if (to instanceof Canvas) {
			to.dispatchEvent(e);
		} else {
			EventQueue.invokeLater(() -> to.deliver(e));
		}
	}

	private static void tip(JComponent c) {
		Point at = c.getLocationOnScreen();
		String text = c.getToolTipText(new MouseEvent(c, MouseEvent.MOUSE_MOVED, System.currentTimeMillis(), 0, mouseX - at.x, mouseY - at.y, 0, false));
		if (tip != null || over != c || text == null || text.isEmpty()) {
			return;
		}
		for (Layer l : layers) {
			if (l.root instanceof JPopupMenu && l.root != root(c)) {
				return; // under an open menu
			}
		}
		tip = c.createToolTip();
		tip.setTipText(text);
		tip.setSize(tip.getPreferredSize());
		int x = Math.min(mouseX, Host.width - tip.getWidth()), y = mouseY + 20;
		tip.setLocation(Math.max(0, x), y + tip.getHeight() > Host.height ? Math.max(0, mouseY - tip.getHeight() - 4) : y);
		show(tip);
	}

	private static void untip() {
		if (tip != null) {
			JToolTip t = tip;
			tip = null;
			hide(t);
		}
	}

	private static boolean menu(Component c) {
		return c != null && root(c) instanceof JPopupMenu;
	}

	/** Closes the menus but the one [at] is in. */
	private static boolean closeMenus(Component at) {
		boolean any = false;
		for (Layer l : layers) {
			if (l.root instanceof JPopupMenu && (at == null || root(at) != l.root)) {
				any = true;
				EventQueue.invokeLater(() -> l.root.setVisible(false));
			}
		}
		return any;
	}

	// ---- the keyboard

	static boolean hasFocus(Component c) {
		return c instanceof Canvas ? focus == null : focus == c;
	}

	static Component focused() {
		return focus != null ? focus : canvas;
	}

	/** Gives the keyboard to a component of a panel, or (null, or the canvas) back to the game. */
	static void focus(Component c) {
		Component to = c == null || c instanceof Canvas || c instanceof Frame ? null : c;
		if (to != null && !to.isFocusable() || to == focus) {
			return;
		}
		Component from = focus;
		focus = to;
		tell(from, FocusEvent.FOCUS_LOST);
		tell(to, FocusEvent.FOCUS_GAINED);
	}

	private static void tell(Component c, int id) {
		if (c == null) {
			if (canvas != null) {
				canvas.dispatchEvent(new FocusEvent(canvas, id));
			}
		} else {
			EventQueue.invokeLater(() -> c.deliver(new FocusEvent(c, id)));
		}
	}

	/** The page itself has lost the keyboard, or has it back. */
	public static void page(Canvas game, boolean on) {
		canvas = game;
		tell(focus, on ? FocusEvent.FOCUS_GAINED : FocusEvent.FOCUS_LOST);
	}

	public static void key(Canvas game, int id, int mods, int code, char c) {
		canvas = game;
		long now = System.currentTimeMillis();
		if (id == KeyEvent.KEY_PRESSED && code == KeyEvent.VK_ESCAPE && closeMenus(null)) {
			return;
		}
		if (focus != null && !focus.isShowing()) {
			focus(null);
		}
		Dialog modal = modal();
		Component to = modal != null && !within(focus, modal) ? modal : focus;
		if (to == null) {
			canvas.dispatchEvent(new KeyEvent(canvas, id, now, mods, code, c));
			return;
		}
		KeyEvent e = new KeyEvent(to, id, now, mods, code, c);
		EventQueue.invokeLater(() -> {
			to.deliver(e);
			// a dialog's own keys (Escape) work wherever in it the keyboard is
			Component r = root(to);
			if (r != to && r instanceof Dialog && !e.isConsumed()) {
				r.own(e);
			}
		});
	}
}
