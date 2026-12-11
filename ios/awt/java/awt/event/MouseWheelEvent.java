package java.awt.event;

import java.awt.Component;

public class MouseWheelEvent extends MouseEvent {
	public static final int WHEEL_UNIT_SCROLL = 0, WHEEL_BLOCK_SCROLL = 1;
	private final int scrollType, scrollAmount, wheelRotation;

	public MouseWheelEvent(Component source, int id, long when, int modifiers, int x, int y, int clickCount, boolean popupTrigger, int scrollType, int scrollAmount, int wheelRotation) {
		super(source, id, when, modifiers, x, y, clickCount, popupTrigger);
		this.scrollType = scrollType;
		this.scrollAmount = scrollAmount;
		this.wheelRotation = wheelRotation;
	}

	public int getScrollType() {
		return scrollType;
	}

	public int getScrollAmount() {
		return scrollAmount;
	}

	public int getWheelRotation() {
		return wheelRotation;
	}

	public double getPreciseWheelRotation() {
		return wheelRotation;
	}
}
