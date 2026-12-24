package java.awt.event;

import java.awt.Component;

public class KeyEvent extends InputEvent {
	public static final int KEY_TYPED = 400, KEY_PRESSED = 401, KEY_RELEASED = 402;
	public static final char CHAR_UNDEFINED = 0xFFFF;
	public static final int VK_UNDEFINED = 0, VK_BACK_SPACE = 8, VK_TAB = 9, VK_ENTER = 10, VK_SHIFT = 16, VK_CONTROL = 17, VK_ALT = 18, VK_ESCAPE = 27, VK_SPACE = 32;
	public static final int VK_PAGE_UP = 33, VK_PAGE_DOWN = 34, VK_END = 35, VK_HOME = 36, VK_LEFT = 37, VK_UP = 38, VK_RIGHT = 39, VK_DOWN = 40, VK_DELETE = 127, VK_INSERT = 155;
	public static final int VK_0 = 48, VK_9 = 57, VK_A = 65, VK_Z = 90, VK_F1 = 112, VK_F12 = 123, VK_META = 157;
	private int keyCode;
	private char keyChar;

	public KeyEvent(Component source, int id, long when, int modifiers, int keyCode, char keyChar) {
		super(source, id, when, modifiers);
		this.keyCode = keyCode;
		this.keyChar = keyChar;
	}

	/** The key that types a character: its upper case for a letter, itself for a digit or ASCII punctuation. */
	public static int getExtendedKeyCodeForChar(int c) {
		if (c >= 'a' && c <= 'z') {
			return c - 32;
		}
		return c >= ' ' && c < 127 ? c : 0x1000000 + c;
	}

	public static String getKeyText(int code) {
		if (code >= VK_F1 && code <= VK_F12) {
			return "F" + (code - VK_F1 + 1);
		}
		switch (code) {
			case VK_BACK_SPACE: return "Backspace";
			case VK_TAB: return "Tab";
			case VK_ENTER: return "Enter";
			case VK_SHIFT: return "Shift";
			case VK_CONTROL: return "Ctrl";
			case VK_ALT: return "Alt";
			case VK_ESCAPE: return "Escape";
			case VK_SPACE: return "Space";
			case VK_PAGE_UP: return "Page Up";
			case VK_PAGE_DOWN: return "Page Down";
			case VK_END: return "End";
			case VK_HOME: return "Home";
			case VK_LEFT: return "Left";
			case VK_UP: return "Up";
			case VK_RIGHT: return "Right";
			case VK_DOWN: return "Down";
			case VK_DELETE: return "Delete";
			case VK_INSERT: return "Insert";
			default: return code > 32 && code < 127 ? String.valueOf((char) code) : "Unknown keyCode: 0x" + Integer.toHexString(code);
		}
	}

	public int getKeyCode() {
		return keyCode;
	}

	public char getKeyChar() {
		return keyChar;
	}

	public void setKeyCode(int keyCode) {
		this.keyCode = keyCode;
	}

	public void setKeyChar(char keyChar) {
		this.keyChar = keyChar;
	}

	public int getExtendedKeyCode() {
		return keyCode;
	}

	public String paramString() {
		return "keyCode=" + keyCode + ",keyChar=" + (int) keyChar;
	}
}
