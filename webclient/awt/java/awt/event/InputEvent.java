package java.awt.event;

import java.awt.Component;

public abstract class InputEvent extends ComponentEvent {
	public static final int SHIFT_MASK = 1, CTRL_MASK = 2, META_MASK = 4, ALT_MASK = 8, BUTTON1_MASK = 16, BUTTON2_MASK = 8, BUTTON3_MASK = 4;
	public static final int SHIFT_DOWN_MASK = 64, CTRL_DOWN_MASK = 128, META_DOWN_MASK = 256, ALT_DOWN_MASK = 512;
	public static final int BUTTON1_DOWN_MASK = 1024, BUTTON2_DOWN_MASK = 2048, BUTTON3_DOWN_MASK = 4096;
	private final long when;
	private final int modifiers;

	InputEvent(Component source, int id, long when, int modifiers) {
		super(source, id);
		this.when = when;
		this.modifiers = modifiers;
	}

	public long getWhen() {
		return when;
	}

	/** The old masks, from whichever kind this event was made with. */
	public int getModifiers() {
		int m = modifiers & 63;
		if ((modifiers & SHIFT_DOWN_MASK) != 0) m |= SHIFT_MASK;
		if ((modifiers & CTRL_DOWN_MASK) != 0) m |= CTRL_MASK;
		if ((modifiers & META_DOWN_MASK) != 0) m |= META_MASK;
		if ((modifiers & ALT_DOWN_MASK) != 0) m |= ALT_MASK;
		if ((modifiers & BUTTON1_DOWN_MASK) != 0) m |= BUTTON1_MASK;
		if ((modifiers & BUTTON2_DOWN_MASK) != 0) m |= BUTTON2_MASK;
		if ((modifiers & BUTTON3_DOWN_MASK) != 0) m |= BUTTON3_MASK;
		return m;
	}

	/** The extended masks, from whichever kind this event was made with. */
	public int getModifiersEx() {
		int m = modifiers & ~63;
		if ((modifiers & SHIFT_MASK) != 0) m |= SHIFT_DOWN_MASK;
		if ((modifiers & CTRL_MASK) != 0) m |= CTRL_DOWN_MASK;
		if ((modifiers & BUTTON1_MASK) != 0) m |= BUTTON1_DOWN_MASK;
		return m;
	}

	public boolean isShiftDown() {
		return (getModifiers() & SHIFT_MASK) != 0;
	}

	public boolean isControlDown() {
		return (getModifiers() & CTRL_MASK) != 0;
	}

	public boolean isAltDown() {
		return (modifiers & ALT_DOWN_MASK) != 0;
	}

	public boolean isMetaDown() {
		return (modifiers & META_DOWN_MASK) != 0;
	}

	@Override
	public void consume() {
		consumed = true;
	}

	@Override
	public boolean isConsumed() {
		return consumed;
	}

	public static String getModifiersExText(int modifiers) {
		StringBuilder s = new StringBuilder();
		String[] names = {"Meta", "Ctrl", "Alt", "Shift"};
		int[] masks = {META_DOWN_MASK, CTRL_DOWN_MASK, ALT_DOWN_MASK, SHIFT_DOWN_MASK};
		for (int i = 0; i < masks.length; i++) {
			if ((modifiers & masks[i]) != 0) {
				s.append(s.length() == 0 ? "" : "+").append(names[i]);
			}
		}
		return s.toString();
	}
}
