package java.util.concurrent;
/** Without a bound; TeaVM's threads take turns, so a queue is a queue. */
public class LinkedBlockingQueue<E> extends java.util.AbstractQueue<E> implements java.io.Serializable {
	private final java.util.ArrayDeque<E> items = new java.util.ArrayDeque<>();

	@Override
	public synchronized boolean offer(E e) {
		items.add(e);
		notifyAll();
		return true;
	}

	public void put(E e) {
		offer(e);
	}

	public synchronized E take() throws InterruptedException {
		while (items.isEmpty()) {
			wait();
		}
		return items.poll();
	}

	@Override
	public E poll() {
		return items.poll();
	}

	@Override
	public E peek() {
		return items.peek();
	}

	@Override
	public int size() {
		return items.size();
	}

	@Override
	public java.util.Iterator<E> iterator() {
		return new java.util.ArrayList<>(items).iterator();
	}

	public int drainTo(java.util.Collection<? super E> to) {
		return drainTo(to, Integer.MAX_VALUE);
	}

	public int drainTo(java.util.Collection<? super E> to, int most) {
		int n = 0;
		for (; n < most && !items.isEmpty(); n++) {
			to.add(items.poll());
		}
		return n;
	}
}
