package java.time.temporal;
public interface TemporalUnit {
	java.time.Duration getDuration();
	boolean isDurationEstimated();
	boolean isDateBased();
	boolean isTimeBased();
	default boolean isSupportedBy(Temporal temporal) {
		return temporal.isSupported(this);
	}
	<R extends Temporal> R addTo(R temporal, long amount);
	long between(Temporal from, Temporal to);
}
