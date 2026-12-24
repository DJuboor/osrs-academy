package java.time.temporal;
import java.time.Duration;
import java.time.Instant;
public enum ChronoUnit implements TemporalUnit {
	NANOS(1), MICROS(1000), MILLIS(1000_000), SECONDS(1000_000_000L), MINUTES(60_000_000_000L), HOURS(3600_000_000_000L), DAYS(86400_000_000_000L);

	private final long nanos;

	ChronoUnit(long nanos) {
		this.nanos = nanos;
	}

	@Override
	public Duration getDuration() {
		return Duration.ofNanos(nanos);
	}

	@Override
	public boolean isDurationEstimated() {
		return this == DAYS;
	}

	@Override
	public boolean isDateBased() {
		return this == DAYS;
	}

	@Override
	public boolean isTimeBased() {
		return this != DAYS;
	}

	@Override
	@SuppressWarnings("unchecked")
	public <R extends Temporal> R addTo(R temporal, long amount) {
		return (R) temporal.plus(amount, this);
	}

	@Override
	public long between(Temporal from, Temporal to) {
		return Duration.between((Instant) from, (Instant) to).toNanos() / nanos;
	}
}
