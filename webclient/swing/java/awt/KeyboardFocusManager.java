package java.awt;

public class KeyboardFocusManager {
	private static final KeyboardFocusManager CURRENT = new KeyboardFocusManager();

	public static KeyboardFocusManager getCurrentKeyboardFocusManager() {
		return CURRENT;
	}

	public Component getFocusOwner() {
		return Screens.focused();
	}

	public Window getFocusedWindow() {
		return Frame.shown;
	}

	public Window getActiveWindow() {
		return Frame.shown;
	}
}
