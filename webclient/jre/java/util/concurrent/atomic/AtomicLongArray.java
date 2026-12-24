package java.util.concurrent.atomic;
public class AtomicLongArray implements java.io.Serializable {
	private final long[] a;

	public AtomicLongArray(int n) {
		a = new long[n];
	}

	public int length() {
		return a.length;
	}

	public long get(int i) {
		return a[i];
	}

	public void set(int i, long v) {
		a[i] = v;
	}

	public void lazySet(int i, long v) {
		a[i] = v;
	}

	public long getAndSet(int i, long v) {
		long old = a[i];
		a[i] = v;
		return old;
	}

	public boolean compareAndSet(int i, long was, long v) {
		if (a[i] != was) {
			return false;
		}
		a[i] = v;
		return true;
	}

	public long addAndGet(int i, long by) {
		return a[i] += by;
	}

	public long getAndAdd(int i, long by) {
		return addAndGet(i, by) - by;
	}

	public long incrementAndGet(int i) {
		return ++a[i];
	}

	public long getAndIncrement(int i) {
		return a[i]++;
	}
}
