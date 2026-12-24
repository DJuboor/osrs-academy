package javax.swing.event;

import javax.swing.undo.UndoableEdit;

public class UndoableEditEvent extends java.util.EventObject {
	private final UndoableEdit edit;

	public UndoableEditEvent(Object source, UndoableEdit edit) {
		super(source);
		this.edit = edit;
	}

	public UndoableEdit getEdit() {
		return edit;
	}
}
