package java.util.concurrent;
public class CompletableFuture<T> implements Future<T> {
	private T value;
	private boolean done;

	public synchronized boolean complete(T v) {
		boolean first = !done;
		if (first) {
			value = v;
			done = true;
			notifyAll();
		}
		return first;
	}

	@Override
	public boolean cancel(boolean interrupt) {
		return false;
	}

	@Override
	public boolean isCancelled() {
		return false;
	}

	@Override
	public synchronized boolean isDone() {
		return done;
	}

	@Override
	public synchronized T get() throws InterruptedException {
		while (!done) {
			wait();
		}
		return value;
	}

	@Override
	public synchronized T get(long timeout, TimeUnit unit) throws InterruptedException, TimeoutException {
		long end = System.currentTimeMillis() + unit.toMillis(timeout);
		while (!done) {
			long left = end - System.currentTimeMillis();
			if (left <= 0) {
				throw new TimeoutException();
			}
			wait(left);
		}
		return value;
	}
}
