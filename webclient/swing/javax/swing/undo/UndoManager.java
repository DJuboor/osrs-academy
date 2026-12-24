package javax.swing.undo;

import java.util.ArrayList;
import java.util.List;
import javax.swing.event.UndoableEditEvent;
import javax.swing.event.UndoableEditListener;

public class UndoManager implements UndoableEditListener {
	private final List<UndoableEdit> edits = new ArrayList<>();
	private int limit = 100, next;

	public synchronized boolean addEdit(UndoableEdit e) {
		edits.subList(next, edits.size()).clear();
		edits.add(e);
		if (edits.size() > limit) {
			edits.remove(0);
		}
		next = edits.size();
		return true;
	}

	public synchronized void setLimit(int limit) {
		this.limit = limit;
	}

	public synchronized boolean canUndo() {
		return next > 0;
	}

	public synchronized boolean canRedo() {
		return next < edits.size();
	}

	public synchronized void undo() {
		if (!canUndo()) {
			throw new CannotUndoException();
		}
		edits.get(--next).undo();
	}

	public synchronized void redo() {
		if (!canRedo()) {
			throw new CannotRedoException();
		}
		edits.get(next++).redo();
	}

	public synchronized void discardAllEdits() {
		edits.clear();
		next = 0;
	}

	@Override
	public void undoableEditHappened(UndoableEditEvent e) {
		addEdit(e.getEdit());
	}
}
