package java.awt.event;

public interface WindowFocusListener extends java.util.EventListener {
	default void windowGainedFocus(WindowEvent e) {
	}

	default void windowLostFocus(WindowEvent e) {
	}
}
