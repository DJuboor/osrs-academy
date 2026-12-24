package java.util.concurrent;
/** ConcurrentHashMap.newKeySet()'s set. */
public class ConcurrentHashMap$KeySetView<K, V> extends java.util.AbstractSet<K> {
	private final ConcurrentHashMap<K, Boolean> map = new ConcurrentHashMap<>();

	@Override
	public boolean add(K k) {
		return map.put(k, true) == null;
	}

	@Override
	public boolean contains(Object k) {
		return map.containsKey(k);
	}

	@Override
	public boolean remove(Object k) {
		return map.remove(k) != null;
	}

	@Override
	public java.util.Iterator<K> iterator() {
		return map.keySet().iterator();
	}

	@Override
	public int size() {
		return map.size();
	}
}
