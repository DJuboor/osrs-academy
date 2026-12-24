package javax.swing;

import javax.swing.event.ListDataListener;

public interface ListModel<T> {
	int getSize();

	T getElementAt(int i);

	void addListDataListener(ListDataListener l);

	void removeListDataListener(ListDataListener l);
}
