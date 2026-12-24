package java.util.concurrent;
public class CopyOnWriteArraySet<E> extends java.util.AbstractSet<E> {
	private final CopyOnWriteArrayList<E> list = new CopyOnWriteArrayList<>();

	@Override
	public boolean add(E e) {
		return !list.contains(e) && list.add(e);
	}

	@Override
	public boolean remove(Object o) {
		return list.remove(o);
	}

	@Override
	public boolean contains(Object o) {
		return list.contains(o);
	}

	@Override
	public void clear() {
		list.clear();
	}

	@Override
	public java.util.Iterator<E> iterator() {
		return list.iterator();
	}

	@Override
	public int size() {
		return list.size();
	}
}
