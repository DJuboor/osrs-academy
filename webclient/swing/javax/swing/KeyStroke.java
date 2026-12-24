package javax.swing;

import java.awt.AWTKeyStroke;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;

public class KeyStroke extends AWTKeyStroke {
	private static final int ALL = InputEvent.SHIFT_DOWN_MASK | InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK;
	private final int code, modifiers;

	private KeyStroke(int code, int modifiers) {
		this.code = code;
		this.modifiers = modifiers;
	}

	public static KeyStroke getKeyStroke(int code, int modifiers) {
		return new KeyStroke(code, modifiers & ALL);
	}

	/** "control Z": modifiers, then a letter or a digit. */
	public static KeyStroke getKeyStroke(String s) {
		int m = 0;
		String[] parts = s.trim().split(" +");
		for (int i = 0; i < parts.length - 1; i++) {
			m |= parts[i].equals("shift") ? InputEvent.SHIFT_DOWN_MASK : parts[i].equals("alt") ? InputEvent.ALT_DOWN_MASK : parts[i].equals("meta") ? InputEvent.META_DOWN_MASK : InputEvent.CTRL_DOWN_MASK;
		}
		return new KeyStroke(parts[parts.length - 1].charAt(0), m);
	}

	/** The key pressed; a Mac's Command counts as Control. */
	static KeyStroke of(KeyEvent e) {
		int m = e.getModifiersEx() & ALL;
		return new KeyStroke(e.getKeyCode(), (m & InputEvent.META_DOWN_MASK) != 0 ? m & ~InputEvent.META_DOWN_MASK | InputEvent.CTRL_DOWN_MASK : m);
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof KeyStroke && ((KeyStroke) o).code == code && ((KeyStroke) o).modifiers == modifiers;
	}

	@Override
	public int hashCode() {
		return code * 31 + modifiers;
	}
}
