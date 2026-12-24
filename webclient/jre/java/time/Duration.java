package java.time;
import java.time.temporal.Temporal;
import java.time.temporal.TemporalAmount;
import java.time.temporal.TemporalUnit;
public final class Duration implements TemporalAmount, Comparable<Duration>, java.io.Serializable {
	public static final Duration ZERO = new Duration(0, 0);
	private final long seconds;
	private final int nanos;

	private Duration(long seconds, int nanos) {
		this.seconds = seconds;
		this.nanos = nanos;
	}

	private static Duration make(long seconds, long nanos) {
		return new Duration(Math.addExact(seconds, Math.floorDiv(nanos, 1_000_000_000L)), (int) Math.floorMod(nanos, 1_000_000_000L));
	}

	public static Duration ofNanos(long n) {
		return make(0, n);
	}

	public static Duration ofMillis(long n) {
		return make(Math.floorDiv(n, 1000L), Math.floorMod(n, 1000L) * 1_000_000L);
	}

	public Duration dividedBy(long n) {
		return make(seconds / n, (seconds % n * 1_000_000_000L + nanos) / n);
	}

	public static Duration ofSeconds(long n) {
		return make(n, 0);
	}

	public static Duration ofMinutes(long n) {
		return make(Math.multiplyExact(n, 60L), 0);
	}

	public static Duration ofHours(long n) {
		return make(Math.multiplyExact(n, 3600L), 0);
	}

	public static Duration ofDays(long n) {
		return make(Math.multiplyExact(n, 86400L), 0);
	}

	public static Duration of(long n, TemporalUnit unit) {
		return unit.getDuration().multipliedBy(n);
	}

	public static Duration between(Temporal from, Temporal to) {
		Instant a = (Instant) from, b = (Instant) to;
		return make(b.getEpochSecond() - a.getEpochSecond(), b.getNano() - a.getNano());
	}

	/** PnDTnHnMn.nS, as the JDK reads it; a part may be negative. */
	public static Duration parse(CharSequence text) {
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("P(?:([-+]?[0-9]+)D)?(T(?:([-+]?[0-9]+)H)?(?:([-+]?[0-9]+)M)?(?:([-+]?[0-9]+)(?:[.,]([0-9]{0,9}))?S)?)?",
			java.util.regex.Pattern.CASE_INSENSITIVE).matcher(text);
		if (!m.matches() || "T".equalsIgnoreCase(m.group(2)) || m.group(1) == null && m.group(2) == null) {
			throw new java.time.format.DateTimeParseException("Text cannot be parsed to a Duration", text, 0);
		}
		long s = part(m.group(1)) * 86400 + part(m.group(3)) * 3600 + part(m.group(4)) * 60 + part(m.group(5));
		String f = m.group(6);
		long n = f == null || f.isEmpty() ? 0 : Long.parseLong((f + "000000000").substring(0, 9));
		return make(s, m.group(5) != null && m.group(5).startsWith("-") ? -n : n);
	}

	private static long part(String s) {
		return s == null ? 0 : Long.parseLong(s.startsWith("+") ? s.substring(1) : s);
	}

	public Duration multipliedBy(long n) {
		return make(Math.multiplyExact(seconds, n), 0).plus(make(0, Math.multiplyExact((long) nanos, n)));
	}

	public Duration plus(Duration d) {
		return make(seconds + d.seconds, (long) nanos + d.nanos);
	}

	public Duration minus(Duration d) {
		return make(seconds - d.seconds, (long) nanos - d.nanos);
	}

	public long getSeconds() {
		return seconds;
	}

	public int getNano() {
		return nanos;
	}

	public boolean isNegative() {
		return seconds < 0;
	}

	public boolean isZero() {
		return seconds == 0 && nanos == 0;
	}

	public long toNanos() {
		return seconds * 1_000_000_000L + nanos;
	}

	public long toMillis() {
		return seconds * 1000 + nanos / 1_000_000;
	}

	public long toMinutes() {
		return seconds / 60;
	}

	public long toHours() {
		return seconds / 3600;
	}

	public long toDays() {
		return seconds / 86400;
	}

	@Override
	public int compareTo(Duration d) {
		return seconds != d.seconds ? Long.compare(seconds, d.seconds) : nanos - d.nanos;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof Duration && compareTo((Duration) o) == 0;
	}

	@Override
	public int hashCode() {
		return Long.hashCode(seconds) + 51 * nanos;
	}

	@Override
	public String toString() {
		return "PT" + seconds + (nanos == 0 ? "" : "." + Integer.toString(1_000_000_000 + nanos).substring(1)) + "S";
	}
}
