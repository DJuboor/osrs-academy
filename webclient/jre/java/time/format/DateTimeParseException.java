package java.time.format;
public class DateTimeParseException extends RuntimeException {
	public DateTimeParseException(String message, CharSequence text, int at) {
		super(message + ": " + text);
	}
}
