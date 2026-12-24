package java.util.concurrent.locks;
/** A park may end for no reason (its contract), so it is a short wait: everyone who parks looks again. */
public class LockSupport {
	public static void park(Object blocker) {
		parkNanos(blocker, 5_000_000);
	}

	public static void park() {
		park(null);
	}

	public static void parkNanos(Object blocker, long nanos) {
		try {
			Thread.sleep(Math.max(1, Math.min(5, nanos / 1_000_000)));
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	public static void unpark(Thread t) {
	}
}
