package javax.swing.text;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.UndoableEditEvent;
import javax.swing.event.UndoableEditListener;
import javax.swing.undo.UndoableEdit;

/** A text with those who listen to it, and a filter that may change or refuse what is put in. */
public abstract class AbstractDocument implements Document {
	private final StringBuilder text = new StringBuilder();
	private final List<DocumentListener> listeners = new CopyOnWriteArrayList<>();
	private final List<UndoableEditListener> undo = new CopyOnWriteArrayList<>();
	private DocumentFilter filter;
	private final DocumentFilter.FilterBypass bypass = new DocumentFilter.FilterBypass() {
		@Override
		public Document getDocument() {
			return AbstractDocument.this;
		}

		@Override
		public void remove(int offset, int length) {
			change(offset, length, "");
		}

		@Override
		public void insertString(int offset, String s, AttributeSet a) {
			change(offset, 0, s);
		}

		@Override
		public void replace(int offset, int length, String s, AttributeSet a) {
			change(offset, length, s == null ? "" : s);
		}
	};

	public void setDocumentFilter(DocumentFilter filter) {
		this.filter = filter;
	}

	private void change(int offset, int length, String s) {
		String was = text.substring(offset, offset + length);
		if (was.isEmpty() && s.isEmpty()) {
			return;
		}
		put(offset, was, s);
		UndoableEdit edit = new UndoableEdit() {
			@Override
			public void undo() {
				put(offset, s, was);
			}

			@Override
			public void redo() {
				put(offset, was, s);
			}
		};
		for (UndoableEditListener l : undo) {
			l.undoableEditHappened(new UndoableEditEvent(this, edit));
		}
	}

	private void put(int offset, String was, String s) {
		if (!was.isEmpty()) {
			text.delete(offset, offset + was.length());
			tell(offset, was.length(), DocumentEvent.EventType.REMOVE);
		}
		if (!s.isEmpty()) {
			text.insert(offset, s);
			tell(offset, s.length(), DocumentEvent.EventType.INSERT);
		}
	}

	private void tell(int offset, int length, DocumentEvent.EventType type) {
		DocumentEvent e = new DocumentEvent() {
			@Override
			public int getOffset() {
				return offset;
			}

			@Override
			public int getLength() {
				return length;
			}

			@Override
			public Document getDocument() {
				return AbstractDocument.this;
			}

			@Override
			public EventType getType() {
				return type;
			}
		};
		for (DocumentListener l : listeners) {
			if (type == DocumentEvent.EventType.INSERT) {
				l.insertUpdate(e);
			} else {
				l.removeUpdate(e);
			}
		}
	}

	@Override
	public int getLength() {
		return text.length();
	}

	@Override
	public String getText(int offset, int length) throws BadLocationException {
		if (offset < 0 || length < 0 || offset + length > text.length()) {
			throw new BadLocationException("Invalid location", offset);
		}
		return text.substring(offset, offset + length);
	}

	@Override
	public void insertString(int offset, String s, AttributeSet a) throws BadLocationException {
		if (filter != null) {
			filter.insertString(bypass, offset, s, a);
		} else {
			bypass.insertString(offset, s, a);
		}
	}

	@Override
	public void remove(int offset, int length) throws BadLocationException {
		if (filter != null) {
			filter.remove(bypass, offset, length);
		} else {
			bypass.remove(offset, length);
		}
	}

	public void replace(int offset, int length, String s, AttributeSet a) throws BadLocationException {
		if (filter != null) {
			filter.replace(bypass, offset, length, s == null ? "" : s, a);
		} else {
			bypass.replace(offset, length, s, a);
		}
	}

	@Override
	public void addDocumentListener(DocumentListener l) {
		listeners.add(l);
	}

	@Override
	public void removeDocumentListener(DocumentListener l) {
		listeners.remove(l);
	}

	@Override
	public void addUndoableEditListener(UndoableEditListener l) {
		undo.add(l);
	}

	@Override
	public void removeUndoableEditListener(UndoableEditListener l) {
		undo.remove(l);
	}
}
