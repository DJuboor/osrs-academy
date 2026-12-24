package javax.swing;

import java.awt.AWTEvent;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.ItemEvent;
import java.awt.event.ItemListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

public class JComboBox<T> extends JComponent {
	private static final int ARROW = 18;
	private final List<ItemListener> items = new CopyOnWriteArrayList<>();
	private final List<ActionListener> does = new CopyOnWriteArrayList<>();
	private final List<T> all = new ArrayList<>();
	private ListCellRenderer<? super T> renderer = new DefaultListCellRenderer();
	private Object chosen;
	private boolean hot;
	private int rows = 12;
	private final JList<T> list = new JList<>(new DefaultListModel<>()); // what a renderer asks for its colours, as the desktop's

	public JComboBox() {
		setOpaque(true);
	}

	public JComboBox(T[] of) {
		this();
		all.addAll(Arrays.asList(of));
		chosen = of.length == 0 ? null : of[0];
	}

	public void addItem(T t) {
		all.add(t);
		if (all.size() == 1) {
			setSelectedItem(t);
		}
		revalidate();
	}

	public void removeAllItems() {
		all.clear();
		setSelectedItem(null);
	}

	public int getItemCount() {
		return all.size();
	}

	public T getItemAt(int i) {
		return all.get(i);
	}

	public void addItemListener(ItemListener l) {
		items.add(l);
	}

	public void addActionListener(ActionListener l) {
		does.add(l);
	}

	public void setRenderer(ListCellRenderer<? super T> renderer) {
		this.renderer = renderer;
		revalidate();
	}

	public void setMaximumRowCount(int n) {
		rows = n;
	}

	public Object getSelectedItem() {
		return chosen;
	}

	public int getSelectedIndex() {
		return all.indexOf(chosen);
	}

	public void setSelectedIndex(int i) {
		setSelectedItem(i < 0 ? null : all.get(i));
	}

	public void setSelectedItem(Object item) {
		if (item != null && !all.contains(item)) {
			return;
		}
		Object was = chosen;
		if (!Objects.equals(was, item)) {
			chosen = item;
			repaint();
			for (ItemListener l : items) {
				if (was != null) {
					l.itemStateChanged(new ItemEvent(this, ItemEvent.ITEM_STATE_CHANGED, was, ItemEvent.DESELECTED));
				}
				if (item != null) {
					l.itemStateChanged(new ItemEvent(this, ItemEvent.ITEM_STATE_CHANGED, item, ItemEvent.SELECTED));
				}
			}
		}
		for (ActionListener l : does) {
			l.actionPerformed(new ActionEvent(this, ActionEvent.ACTION_PERFORMED, "comboBoxChanged"));
		}
	}

	@Override
	protected Color lookBackground() {
		return Look.CONTROL;
	}

	@Override
	public Insets getInsets() {
		return getBorder() != null ? super.getInsets() : new Insets(1, 1, 1, 1);
	}

	@SuppressWarnings("unchecked")
	private Component cell(Object value) {
		list.setBackground(getBackground());
		list.setForeground(getForeground());
		return renderer.getListCellRendererComponent(list, (T) value, -1, false, false);
	}

	@Override
	protected Dimension wantedSize() {
		Insets in = getInsets();
		int w = 0, h = 0;
		for (T t : all) {
			Dimension d = cell(t).getPreferredSize();
			w = Math.max(w, d.width);
			h = Math.max(h, d.height);
		}
		return new Dimension(w + ARROW + in.left + in.right, Math.max(18, h) + in.top + in.bottom);
	}

	@Override
	protected boolean takesMouse() {
		return true;
	}

	@Override
	protected void own(AWTEvent e) {
		super.own(e);
		if (e.getID() == MouseEvent.MOUSE_PRESSED && ((MouseEvent) e).getButton() == MouseEvent.BUTTON1) {
			requestFocusInWindow();
			open();
		} else if (e.getID() == MouseEvent.MOUSE_ENTERED || e.getID() == MouseEvent.MOUSE_EXITED) {
			hot = e.getID() == MouseEvent.MOUSE_ENTERED;
			repaint();
		} else if (e.getID() == KeyEvent.KEY_PRESSED) {
			int code = ((KeyEvent) e).getKeyCode(), to = getSelectedIndex() + (code == KeyEvent.VK_DOWN ? 1 : code == KeyEvent.VK_UP ? -1 : 0);
			if (to != getSelectedIndex() && to >= 0 && to < all.size()) {
				setSelectedIndex(to);
			}
		}
	}

	private void open() {
		if (all.isEmpty()) {
			return;
		}
		DefaultListModel<T> model = new DefaultListModel<>();
		all.forEach(model::addElement);
		JList<T> list = new JList<>(model);
		list.setCellRenderer(renderer);
		list.setFont(getFont());
		list.setForeground(getForeground());
		list.setFocusable(false);
		list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		list.setSelectedIndex(getSelectedIndex());
		JPopupMenu menu = new JPopupMenu();
		list.chosen = () -> {
			int i = list.getSelectedIndex();
			menu.setVisible(false);
			if (i >= 0) {
				setSelectedItem(all.get(i));
			}
		};
		JScrollPane pane = new JScrollPane(list);
		pane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
		int row = list.row();
		pane.setPreferredSize(new Dimension(Math.max(getWidth() - 2, list.getPreferredSize().width + (all.size() > rows ? 7 : 0)), Math.min(all.size(), rows) * row));
		menu.setLayout(new BorderLayout());
		menu.add(pane, BorderLayout.CENTER);
		menu.show(this, 0, getHeight());
		pane.validate();
		pane.getVerticalScrollBar().setValue((getSelectedIndex() - rows / 2) * row);
	}

	@Override
	protected void paintComponent(Graphics g) {
		g.setColor(hot && isEnabled() ? Look.HOVER : getBackground());
		g.fillRect(0, 0, getWidth(), getHeight());
		Insets in = getInsets();
		int w = getWidth() - in.left - in.right - ARROW, h = getHeight() - in.top - in.bottom;
		if (w > 0) { // nothing chosen too: a renderer may have words for it
			Component c = cell(chosen);
			c.setForeground(isEnabled() ? getForeground() : Look.FAINT);
			c.setFont(getFont());
			c.setBounds(0, 0, w, h);
			Graphics on = g.create(in.left, in.top, w, h);
			c.paint(on);
			on.dispose();
		}
		g.setColor(isEnabled() ? Look.TEXT : Look.FAINT);
		Look.arrow(g, getWidth() - in.right - ARROW / 2 - 1, getHeight() / 2, false);
	}

	@Override
	protected void paintBorder(Graphics g) {
		if (getBorder() == null) {
			g.setColor(hasFocus() ? Look.SELECTED : Look.BORDER);
			g.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
		} else {
			super.paintBorder(g);
		}
	}
}
