package javax.swing;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.event.ListDataEvent;
import javax.swing.event.ListDataListener;

public abstract class AbstractListModel<T> implements ListModel<T> {
	private final List<ListDataListener> listeners = new CopyOnWriteArrayList<>();

	@Override
	public void addListDataListener(ListDataListener l) {
		listeners.add(l);
	}

	@Override
	public void removeListDataListener(ListDataListener l) {
		listeners.remove(l);
	}

	protected void tell(int type, int from, int to) {
		ListDataEvent e = new ListDataEvent(this, type, from, to);
		for (ListDataListener l : listeners) {
			if (type == ListDataEvent.INTERVAL_ADDED) {
				l.intervalAdded(e);
			} else if (type == ListDataEvent.INTERVAL_REMOVED) {
				l.intervalRemoved(e);
			} else {
				l.contentsChanged(e);
			}
		}
	}
}
