package java.awt.event;

import java.awt.Window;

public class WindowEvent extends ComponentEvent {
	public static final int WINDOW_CLOSING = 201;

	public WindowEvent(Window source, int id) {
		super(source, id);
	}
}
