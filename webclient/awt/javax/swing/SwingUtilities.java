package javax.swing;

import java.awt.EventQueue;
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

	public static java.awt.Point convertPoint(java.awt.Component from, java.awt.Point p, java.awt.Component to) {
		return new java.awt.Point(p);
	}

	public static java.awt.Point convertPoint(java.awt.Component from, int x, int y, java.awt.Component to) {
		return new java.awt.Point(x, y);
	}

	public static void convertPointFromScreen(java.awt.Point p, java.awt.Component c) {
	}

	public static void convertPointToScreen(java.awt.Point p, java.awt.Component c) {
	}

	public static MouseEvent convertMouseEvent(java.awt.Component from, MouseEvent e, java.awt.Component to) {
		return e;
	}

	public static java.awt.Container getAncestorOfClass(Class<?> of, java.awt.Component c) {
		return null;
	}

	public static java.awt.Window windowForComponent(java.awt.Component c) {
		return null;
	}

	public static java.awt.Window getWindowAncestor(java.awt.Component c) {
		return null;
	}
}
