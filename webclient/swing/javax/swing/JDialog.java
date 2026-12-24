package javax.swing;

import java.awt.AWTEvent;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Point;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.WindowEvent;
import java.awt.event.WindowListener;

/** A window over the game, with a title to move it by and a cross to close it. */
public class JDialog extends Dialog {
	public static final int DO_NOTHING_ON_CLOSE = 0, HIDE_ON_CLOSE = 1, DISPOSE_ON_CLOSE = 2;
	private static final int TITLE = 24;
	private final JRootPane root = new JRootPane();
	private Point grabbed;
	private int onClose = HIDE_ON_CLOSE;

	public JDialog() {
		this(null, "", ModalityType.MODELESS);
	}

	public JDialog(Window owner, String title, ModalityType modality) {
		super(owner, title, modality);
		super.put(root, null, -1);
		setBackground(Look.BACKGROUND);
	}

	public JRootPane getRootPane() {
		return root;
	}

	public void setContentPane(Container pane) {
		root.removeAll();
		root.add(pane);
	}

	public Container getContentPane() {
		return root.getComponentCount() == 0 ? root : (Container) root.getComponent(0);
	}

	public void setDefaultCloseOperation(int onClose) {
		this.onClose = onClose;
	}

	@Override
	protected Dimension wantedSize() {
		Dimension d = root.getPreferredSize();
		return new Dimension(Math.max(d.width, 120) + 2, d.height + TITLE + 1);
	}

	@Override
	public void doLayout() {
		root.setBounds(1, TITLE, getWidth() - 2, getHeight() - TITLE - 1);
	}

	@Override
	protected void window(WindowEvent e) {
		if (e.getID() == WindowEvent.WINDOW_CLOSING) {
			for (WindowListener l : windowListeners()) {
				l.windowClosing(e);
			}
			if (onClose != DO_NOTHING_ON_CLOSE) {
				dispose();
			}
		}
	}

	private boolean onCross(MouseEvent e) {
		return contains(e.getPoint()) && e.getY() < TITLE && e.getX() >= getWidth() - TITLE;
	}

	@Override
	protected void own(AWTEvent e) {
		if (e.getID() == KeyEvent.KEY_PRESSED) {
			if (!root.bound((KeyEvent) e) && ((KeyEvent) e).getKeyCode() == KeyEvent.VK_ESCAPE) {
				dispatchEvent(new WindowEvent(this, WindowEvent.WINDOW_CLOSING));
			}
		} else if (e.getID() == MouseEvent.MOUSE_PRESSED) {
			grabbed = ((MouseEvent) e).getY() < TITLE && !onCross((MouseEvent) e) ? ((MouseEvent) e).getPoint() : null;
		} else if (e.getID() == MouseEvent.MOUSE_DRAGGED && grabbed != null) {
			setLocation(getX() + ((MouseEvent) e).getX() - grabbed.x, Math.max(0, getY() + ((MouseEvent) e).getY() - grabbed.y));
		} else if (e.getID() == MouseEvent.MOUSE_RELEASED && onCross((MouseEvent) e)) {
			dispatchEvent(new WindowEvent(this, WindowEvent.WINDOW_CLOSING));
		}
	}

	@Override
	public void paint(Graphics g) {
		g.setColor(Look.CONTROL);
		g.fillRect(0, 0, getWidth(), TITLE);
		Font f = Look.font();
		FontMetrics m = getFontMetrics(f);
		g.setFont(f);
		g.setColor(Look.TEXT);
		g.drawString(Look.fit(getTitle() == null ? "" : getTitle(), m, getWidth() - TITLE - 12), 8, (TITLE - m.getHeight()) / 2 + m.getAscent());
		int x = getWidth() - TITLE / 2, y = TITLE / 2;
		for (int i = -4; i <= 4; i++) {
			g.fillRect(x + i, y + i, 2, 1);
			g.fillRect(x + i, y - i, 2, 1);
		}
		super.paint(g);
		g.setColor(Look.BORDER);
		g.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
	}
}
