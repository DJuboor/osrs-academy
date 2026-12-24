package java.time.format;
/** The two patterns the client's panels use: HH:mm and h:mm a. */
public final class DateTimeFormatter {
	private final boolean noon;

	private DateTimeFormatter(boolean noon) {
		this.noon = noon;
	}

	public static DateTimeFormatter ofPattern(String pattern) {
		if (!pattern.equals("HH:mm") && !pattern.equals("h:mm a")) {
			throw new IllegalArgumentException(pattern);
		}
		return new DateTimeFormatter(pattern.endsWith("a"));
	}

	public String format(java.time.LocalDateTime t) {
		int h = t.getHour(), m = t.getMinute();
		String minutes = (m < 10 ? ":0" : ":") + m;
		return noon ? (h + 11) % 12 + 1 + minutes + (h < 12 ? " AM" : " PM") : (h < 10 ? "0" : "") + h + minutes;
	}
}
