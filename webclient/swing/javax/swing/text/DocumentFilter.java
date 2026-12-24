package javax.swing.text;

public class DocumentFilter {
	public abstract static class FilterBypass {
		public abstract Document getDocument();

		public abstract void remove(int offset, int length) throws BadLocationException;

		public abstract void insertString(int offset, String s, AttributeSet a) throws BadLocationException;

		public abstract void replace(int offset, int length, String s, AttributeSet a) throws BadLocationException;
	}

	public void remove(FilterBypass fb, int offset, int length) throws BadLocationException {
		fb.remove(offset, length);
	}

	public void insertString(FilterBypass fb, int offset, String s, AttributeSet a) throws BadLocationException {
		fb.insertString(offset, s, a);
	}

	public void replace(FilterBypass fb, int offset, int length, String s, AttributeSet a) throws BadLocationException {
		fb.replace(offset, length, s, a);
	}
}
