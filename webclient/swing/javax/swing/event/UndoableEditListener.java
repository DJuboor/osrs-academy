package javax.swing.event;

public interface UndoableEditListener extends java.util.EventListener {
	void undoableEditHappened(UndoableEditEvent e);
}
