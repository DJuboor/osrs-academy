package java.time.format;
/** The three patterns the client's panels use: HH:mm, h:mm a and HH:mm:ss, d MMM uuuu. */
public final class DateTimeFormatter {
	private static final String FULL = "HH:mm:ss, d MMM uuuu";
	private static final String[] MONTHS = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};
	private final boolean noon, full;

	private DateTimeFormatter(boolean noon, boolean full) {
		this.noon = noon;
		this.full = full;
	}

	public static DateTimeFormatter ofPattern(String pattern) {
		if (!pattern.equals("HH:mm") && !pattern.equals("h:mm a") && !pattern.equals(FULL)) {
			throw new IllegalArgumentException(pattern);
		}
		return new DateTimeFormatter(pattern.endsWith("a"), pattern.equals(FULL));
	}

	private static String two(int n) {
		return (n < 10 ? "0" : "") + n;
	}

	public String format(java.time.temporal.TemporalAccessor time) {
		java.time.LocalDateTime t = (java.time.LocalDateTime) time;
		int h = t.getHour();
		String minutes = ":" + two(t.getMinute());
		if (full) {
			return two(h) + minutes + ":" + two(t.getSecond()) + ", " + t.getDayOfMonth() + " " + MONTHS[t.getMonthValue() - 1] + " " + t.getYear();
		}
		return noon ? (h + 11) % 12 + 1 + minutes + (h < 12 ? " AM" : " PM") : two(h) + minutes;
	}
}
