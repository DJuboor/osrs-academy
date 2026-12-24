package javax.swing;

import java.awt.Component;

public interface ListCellRenderer<T> {
	Component getListCellRendererComponent(JList<? extends T> list, T value, int index, boolean selected, boolean focused);
}
