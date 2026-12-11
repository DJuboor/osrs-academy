package java.awt;

public class KeyboardFocusManager {
	private static final KeyboardFocusManager CURRENT = new KeyboardFocusManager();

	public static KeyboardFocusManager getCurrentKeyboardFocusManager() {
		return CURRENT;
	}

	public Window getFocusedWindow() {
		return Window.shown;
	}

	public Window getActiveWindow() {
		return Window.shown;
	}
}
