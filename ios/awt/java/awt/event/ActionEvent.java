package java.awt.event;

import java.awt.AWTEvent;

public class ActionEvent extends AWTEvent {
	public static final int ACTION_PERFORMED = 1001;
	private final String command;

	public ActionEvent(Object source, int id, String command) {
		super(source, id);
		this.command = command;
	}

	public String getActionCommand() {
		return command;
	}
}
