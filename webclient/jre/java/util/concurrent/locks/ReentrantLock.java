package java.util.concurrent.locks;
public class ReentrantLock implements java.io.Serializable {
	private Thread owner;
	private int holds;

	public ReentrantLock() {
	}

	public ReentrantLock(boolean fair) {
	}

	public synchronized void lock() {
		while (!tryLock()) {
			try {
				wait();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
	}

	public synchronized boolean tryLock() {
		if (owner != null && owner != Thread.currentThread()) {
			return false;
		}
		owner = Thread.currentThread();
		holds++;
		return true;
	}

	public synchronized void unlock() {
		if (owner != Thread.currentThread()) {
			throw new IllegalMonitorStateException();
		}
		if (--holds == 0) {
			owner = null;
			notify();
		}
	}

	public boolean isHeldByCurrentThread() {
		return owner == Thread.currentThread();
	}

	public boolean isLocked() {
		return owner != null;
	}
}
