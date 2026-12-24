package java.time.temporal;
public interface Temporal {
	boolean isSupported(TemporalUnit unit);
	Temporal plus(TemporalAmount amount);
	Temporal plus(long amount, TemporalUnit unit);
}
