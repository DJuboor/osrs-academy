package javax.swing;

import java.util.ArrayList;
import java.util.List;
import javax.swing.event.ListDataEvent;

public class DefaultListModel<T> extends AbstractListModel<T> {
	private final List<T> items = new ArrayList<>();

	@Override
	public int getSize() {
		return items.size();
	}

	public int size() {
		return items.size();
	}

	public boolean isEmpty() {
		return items.isEmpty();
	}

	@Override
	public T getElementAt(int i) {
		return items.get(i);
	}

	public void addElement(T t) {
		items.add(t);
		tell(ListDataEvent.INTERVAL_ADDED, items.size() - 1, items.size() - 1);
	}

	public void clear() {
		int n = items.size();
		items.clear();
		if (n > 0) {
			tell(ListDataEvent.INTERVAL_REMOVED, 0, n - 1);
		}
	}
}
