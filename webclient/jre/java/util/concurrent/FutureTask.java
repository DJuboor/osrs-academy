package java.util.concurrent;
public class FutureTask<V> implements Future<V>, Runnable {
	private final Callable<V> what;
	private V value;
	private Throwable failed;
	private boolean done, cancelled;

	public FutureTask(Callable<V> what) {
		this.what = what;
	}

	@Override
	public void run() {
		if (isDone()) {
			return;
		}
		V v = null;
		Throwable f = null;
		try {
			v = what.call();
		} catch (Throwable t) {
			f = t;
		}
		end(v, f);
	}

	/** One run of a repeated task: whether it runs again (as the JDK's, not after an exception or a cancel). */
	boolean runAgain() {
		try {
			what.call();
			return !isCancelled();
		} catch (Throwable t) {
			end(null, t);
			return false;
		}
	}

	private synchronized void end(V v, Throwable f) {
		if (!done) {
			value = v;
			failed = f;
			done = true;
			notifyAll();
		}
	}

	@Override
	public synchronized boolean cancel(boolean interrupt) {
		if (done) {
			return false;
		}
		done = cancelled = true;
		notifyAll();
		return true;
	}

	@Override
	public synchronized boolean isCancelled() {
		return cancelled;
	}

	@Override
	public synchronized boolean isDone() {
		return done;
	}

	private V result() throws ExecutionException {
		if (cancelled) {
			throw new CancellationException();
		}
		if (failed != null) {
			throw new ExecutionException(failed);
		}
		return value;
	}

	@Override
	public synchronized V get() throws InterruptedException, ExecutionException {
		while (!done) {
			wait();
		}
		return result();
	}

	@Override
	public synchronized V get(long timeout, TimeUnit unit) throws InterruptedException, ExecutionException, TimeoutException {
		long end = System.currentTimeMillis() + unit.toMillis(timeout);
		while (!done) {
			long left = end - System.currentTimeMillis();
			if (left <= 0) {
				throw new TimeoutException();
			}
			wait(left);
		}
		return result();
	}
}
