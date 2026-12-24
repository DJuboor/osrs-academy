package java.util.concurrent;
public final class Executors {
	public static ExecutorService newSingleThreadExecutor() {
		return new Executor2(Thread::new);
	}

	public static ExecutorService newSingleThreadExecutor(ThreadFactory f) {
		return new Executor2(f);
	}

	public static ExecutorService newFixedThreadPool(int n) {
		return new Executor2(Thread::new);
	}

	public static ExecutorService newCachedThreadPool() {
		return new Executor2(Thread::new);
	}

	public static ScheduledExecutorService newSingleThreadScheduledExecutor() {
		return new Executor2(Thread::new);
	}

	public static ScheduledExecutorService newSingleThreadScheduledExecutor(ThreadFactory f) {
		return new Executor2(f);
	}

	private Executors() {
	}
}
