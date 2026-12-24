package javax.swing;

import java.awt.Component;
import java.awt.Container;
import java.awt.EventQueue;
import java.awt.Point;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;

public class SwingUtilities {
	public static boolean isLeftMouseButton(MouseEvent e) {
		return e.getButton() == MouseEvent.BUTTON1 || (e.getModifiersEx() & InputEvent.BUTTON1_DOWN_MASK) != 0;
	}

	public static boolean isMiddleMouseButton(MouseEvent e) {
		return e.getButton() == MouseEvent.BUTTON2 || (e.getModifiersEx() & InputEvent.BUTTON2_DOWN_MASK) != 0;
	}

	public static boolean isRightMouseButton(MouseEvent e) {
		return e.getButton() == MouseEvent.BUTTON3 || (e.getModifiersEx() & InputEvent.BUTTON3_DOWN_MASK) != 0;
	}

	public static void invokeLater(Runnable r) {
		EventQueue.invokeLater(r);
	}

	public static void invokeAndWait(Runnable r) throws InterruptedException, java.lang.reflect.InvocationTargetException {
		EventQueue.invokeAndWait(r);
	}

	public static boolean isEventDispatchThread() {
		return EventQueue.isDispatchThread();
	}

	public static Point convertPoint(Component from, Point p, Component to) {
		return convertPoint(from, p.x, p.y, to);
	}

	public static Point convertPoint(Component from, int x, int y, Component to) {
		Point p = new Point(x, y);
		if (from != null) {
			convertPointToScreen(p, from);
		}
		if (to != null) {
			convertPointFromScreen(p, to);
		}
		return p;
	}

	public static void convertPointFromScreen(Point p, Component c) {
		Point at = c.getLocationOnScreen();
		p.translate(-at.x, -at.y);
	}

	public static void convertPointToScreen(Point p, Component c) {
		Point at = c.getLocationOnScreen();
		p.translate(at.x, at.y);
	}

	public static MouseEvent convertMouseEvent(Component from, MouseEvent e, Component to) {
		Point p = convertPoint(from, e.getX(), e.getY(), to);
		return new MouseEvent(to, e.getID(), e.getWhen(), e.getModifiersEx(), p.x, p.y, e.getClickCount(), e.isPopupTrigger(), e.getButton());
	}

	public static Container getAncestorOfClass(Class<?> of, Component c) {
		for (Container p = c == null ? null : c.getParent(); p != null; p = p.getParent()) {
			if (of.isInstance(p)) {
				return p;
			}
		}
		return null;
	}

	public static Window windowForComponent(Component c) {
		return getWindowAncestor(c);
	}

	public static Window getWindowAncestor(Component c) {
		for (; c != null; c = c.getParent()) {
			if (c instanceof Window) {
				return (Window) c;
			}
		}
		return null;
	}
}
