package java.time;
import java.time.temporal.ChronoUnit;
import java.time.temporal.Temporal;
import java.time.temporal.TemporalAmount;
import java.time.temporal.TemporalUnit;
public final class Instant implements Temporal, Comparable<Instant>, java.io.Serializable {
	public static final Instant EPOCH = new Instant(Duration.ZERO);
	private final Duration since;

	private Instant(Duration since) {
		this.since = since;
	}

	public static Instant now() {
		return ofEpochMilli(System.currentTimeMillis());
	}

	public static Instant ofEpochMilli(long ms) {
		return new Instant(Duration.ofMillis(ms));
	}

	public static Instant ofEpochSecond(long s) {
		return new Instant(Duration.ofSeconds(s));
	}

	/** 2026-12-24T10:15:30.123Z, the one form toString writes. */
	public static Instant parse(CharSequence text) {
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{4})-(\\d\\d)-(\\d\\d)T(\\d\\d):(\\d\\d)(?::(\\d\\d)(?:\\.(\\d{1,9}))?)?Z").matcher(text);
		if (!m.matches()) {
			throw new java.time.format.DateTimeParseException("Text cannot be parsed to an Instant", text, 0);
		}
		long y = Integer.parseInt(m.group(1)), mo = Integer.parseInt(m.group(2)), d = Integer.parseInt(m.group(3));
		y -= mo <= 2 ? 1 : 0; // days from civil
		long era = Math.floorDiv(y, 400L), yoe = y - era * 400, doy = (153 * (mo + (mo > 2 ? -3 : 9)) + 2) / 5 + d - 1;
		long days = era * 146097 + yoe * 365 + yoe / 4 - yoe / 100 + doy - 719468;
		long s = days * 86400 + Integer.parseInt(m.group(4)) * 3600 + Integer.parseInt(m.group(5)) * 60 + (m.group(6) == null ? 0 : Integer.parseInt(m.group(6)));
		String f = m.group(7);
		return new Instant(Duration.ofSeconds(s).plus(Duration.ofNanos(f == null ? 0 : Long.parseLong((f + "000000000").substring(0, 9)))));
	}

	public long getEpochSecond() {
		return since.getSeconds();
	}

	public int getNano() {
		return since.getNano();
	}

	public long toEpochMilli() {
		return Math.floorDiv(since.getSeconds() * 1000 + since.getNano() / 1_000_000, 1L);
	}

	public boolean isAfter(Instant o) {
		return compareTo(o) > 0;
	}

	public boolean isBefore(Instant o) {
		return compareTo(o) < 0;
	}

	public Instant plusMillis(long n) {
		return new Instant(since.plus(Duration.ofMillis(n)));
	}

	public Instant plusSeconds(long n) {
		return new Instant(since.plus(Duration.ofSeconds(n)));
	}

	public Instant minusMillis(long n) {
		return plusMillis(-n);
	}

	public Instant minusSeconds(long n) {
		return plusSeconds(-n);
	}

	@Override
	public Instant plus(TemporalAmount d) {
		return new Instant(since.plus((Duration) d));
	}

	public Instant minus(TemporalAmount d) {
		return new Instant(since.minus((Duration) d));
	}

	@Override
	public Instant plus(long n, TemporalUnit unit) {
		return unit instanceof ChronoUnit ? plus(Duration.of(n, unit)) : unit.addTo(this, n);
	}

	public Instant minus(long n, TemporalUnit unit) {
		return plus(-n, unit);
	}

	@Override
	public boolean isSupported(TemporalUnit unit) {
		return unit instanceof ChronoUnit || unit != null && unit.isSupportedBy(this);
	}

	@Override
	public int compareTo(Instant o) {
		return since.compareTo(o.since);
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof Instant && since.equals(((Instant) o).since);
	}

	@Override
	public int hashCode() {
		return since.hashCode();
	}

	@Override
	public String toString() {
		long days = Math.floorDiv(getEpochSecond(), 86400L), s = Math.floorMod(getEpochSecond(), 86400L);
		long z = days + 719468, era = Math.floorDiv(z, 146097L), doe = z - era * 146097; // civil from days
		long yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365, doy = doe - (365 * yoe + yoe / 4 - yoe / 100), mp = (5 * doy + 2) / 153;
		long d = doy - (153 * mp + 2) / 5 + 1, mo = mp + (mp < 10 ? 3 : -9), y = yoe + era * 400 + (mo <= 2 ? 1 : 0);
		int ms = getNano() / 1_000_000;
		return two(y / 100) + two(y % 100) + "-" + two(mo) + "-" + two(d) + "T" + two(s / 3600) + ":" + two(s / 60 % 60) + ":" + two(s % 60)
			+ (ms == 0 ? "" : "." + Integer.toString(1000 + ms).substring(1)) + "Z";
	}

	private static String two(long n) {
		return n < 10 ? "0" + n : Long.toString(n);
	}
}
