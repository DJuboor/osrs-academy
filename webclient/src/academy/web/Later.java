package academy.web;

/** What a callback of the page brings, waited for. */
final class Later<T> {
	private T value;
	private boolean done;

	synchronized void set(T v) {
		value = v;
		done = true;
		notifyAll();
	}

	synchronized T get() {
		while (!done) {
			try {
				wait();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
		return value;
	}
}
