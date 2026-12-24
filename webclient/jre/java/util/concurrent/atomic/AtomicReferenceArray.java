package java.util.concurrent.atomic;
public class AtomicReferenceArray<E> implements java.io.Serializable {
	private final E[] a;

	@SuppressWarnings("unchecked")
	public AtomicReferenceArray(int n) {
		a = (E[]) new Object[n];
	}

	public int length() {
		return a.length;
	}

	public E get(int i) {
		return a[i];
	}

	public void set(int i, E v) {
		a[i] = v;
	}

	public void lazySet(int i, E v) {
		a[i] = v;
	}

	public E getAndSet(int i, E v) {
		E old = a[i];
		a[i] = v;
		return old;
	}

	public boolean compareAndSet(int i, E was, E v) {
		if (a[i] != was) {
			return false;
		}
		a[i] = v;
		return true;
	}
}
