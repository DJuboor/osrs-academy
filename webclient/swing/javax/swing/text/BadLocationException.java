package javax.swing.text;

public class BadLocationException extends Exception {
	private final int offset;

	public BadLocationException(String s, int offset) {
		super(s);
		this.offset = offset;
	}

	public int offsetRequested() {
		return offset;
	}
}
