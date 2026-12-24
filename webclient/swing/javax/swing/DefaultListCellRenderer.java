package javax.swing;

import java.awt.Component;
import javax.swing.border.EmptyBorder;

public class DefaultListCellRenderer extends JLabel implements ListCellRenderer<Object> {
	public DefaultListCellRenderer() {
		setBorder(new EmptyBorder(2, 5, 2, 5));
	}

	@Override
	public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focused) {
		setText(value == null ? "" : value.toString());
		setOpaque(selected);
		setBackground(Look.SELECTED);
		setForeground(list == null ? Look.TEXT : list.getForeground());
		setFont(list == null ? Look.font() : list.getFont());
		return this;
	}
}
