package java.time;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAccessor;
import java.time.temporal.TemporalUnit;
/** The browser's local time: as much as a clock on a panel asks. */
public final class LocalDateTime implements TemporalAccessor {
	private final long at;

	private LocalDateTime(long at) {
		this.at = at;
	}

	public static LocalDateTime now() {
		return new LocalDateTime(System.currentTimeMillis());
	}

	public LocalDateTime plus(long n, TemporalUnit unit) {
		return new LocalDateTime(at + Duration.of(n, unit).toMillis());
	}

	private int get(int field) {
		java.util.Calendar c = java.util.Calendar.getInstance();
		c.setTimeInMillis(at);
		return c.get(field);
	}

	public int getHour() {
		return get(java.util.Calendar.HOUR_OF_DAY);
	}

	public int getMinute() {
		return get(java.util.Calendar.MINUTE);
	}

	public int getSecond() {
		return get(java.util.Calendar.SECOND);
	}

	public int getDayOfMonth() {
		return get(java.util.Calendar.DAY_OF_MONTH);
	}

	public int getMonthValue() {
		return get(java.util.Calendar.MONTH) + 1;
	}

	public int getYear() {
		return get(java.util.Calendar.YEAR);
	}

	public DayOfWeek getDayOfWeek() {
		return DayOfWeek.values()[(get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7];
	}
}
