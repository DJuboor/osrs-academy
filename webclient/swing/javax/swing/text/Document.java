package javax.swing.text;

import javax.swing.event.DocumentListener;
import javax.swing.event.UndoableEditListener;

public interface Document {
	int getLength();

	String getText(int offset, int length) throws BadLocationException;

	void insertString(int offset, String s, AttributeSet a) throws BadLocationException;

	void remove(int offset, int length) throws BadLocationException;

	void addDocumentListener(DocumentListener l);

	void removeDocumentListener(DocumentListener l);

	void addUndoableEditListener(UndoableEditListener l);

	void removeUndoableEditListener(UndoableEditListener l);
}
