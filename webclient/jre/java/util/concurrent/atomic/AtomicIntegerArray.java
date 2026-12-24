package java.util.concurrent.atomic;
public class AtomicIntegerArray implements java.io.Serializable {
	private final int[] a;

	public AtomicIntegerArray(int n) {
		a = new int[n];
	}

	public int length() {
		return a.length;
	}

	public int get(int i) {
		return a[i];
	}

	public void set(int i, int v) {
		a[i] = v;
	}

	public void lazySet(int i, int v) {
		a[i] = v;
	}

	public int getAndSet(int i, int v) {
		int old = a[i];
		a[i] = v;
		return old;
	}

	public boolean compareAndSet(int i, int was, int v) {
		if (a[i] != was) {
			return false;
		}
		a[i] = v;
		return true;
	}

	public int addAndGet(int i, int by) {
		return a[i] += by;
	}

	public int getAndAdd(int i, int by) {
		return addAndGet(i, by) - by;
	}

	public int incrementAndGet(int i) {
		return ++a[i];
	}

	public int getAndIncrement(int i) {
		return a[i]++;
	}
}
