package javax.swing;

import java.awt.AWTEvent;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.event.ListDataEvent;
import javax.swing.event.ListDataListener;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;

public class JList<T> extends JComponent {
	public static final int VERTICAL = 0, VERTICAL_WRAP = 1, HORIZONTAL_WRAP = 2;
	private final List<ListSelectionListener> listeners = new CopyOnWriteArrayList<>();
	private final TreeSet<Integer> selected = new TreeSet<>();
	private ListModel<T> model;
	private ListCellRenderer<? super T> renderer = new DefaultListCellRenderer();
	private int mode = ListSelectionModel.MULTIPLE_INTERVAL_SELECTION, anchor;
	private int fixedWidth = -1, fixedHeight = -1; // every row's, instead of each being measured
	/** A menu's list: the row under the pointer is the selected one, and a press there is a choice. */
	Runnable chosen;

	public JList() {
		this(new DefaultListModel<>());
	}

	public JList(T[] items) {
		this(of(items));
	}

	public JList(ListModel<T> model) {
		setOpaque(true);
		setModel(model);
	}

	private static <T> ListModel<T> of(T[] items) {
		DefaultListModel<T> m = new DefaultListModel<>();
		for (T t : items) {
			m.addElement(t);
		}
		return m;
	}

	public void setModel(ListModel<T> model) {
		this.model = model;
		selected.clear();
		model.addListDataListener(new ListDataListener() {
			@Override
			public void intervalAdded(ListDataEvent e) {
				revalidate();
			}

			@Override
			public void intervalRemoved(ListDataEvent e) {
				selected.clear();
				revalidate();
			}

			@Override
			public void contentsChanged(ListDataEvent e) {
				revalidate();
			}
		});
		revalidate();
	}

	public ListModel<T> getModel() {
		return model;
	}

	public void setCellRenderer(ListCellRenderer<? super T> renderer) {
		this.renderer = renderer;
		revalidate();
	}

	public void setFixedCellWidth(int width) {
		if (width != fixedWidth) {
			fixedWidth = width;
			revalidate();
		}
	}

	public void setFixedCellHeight(int height) {
		if (height != fixedHeight) {
			fixedHeight = height;
			revalidate();
		}
	}

	public void setSelectionMode(int mode) {
		this.mode = mode;
	}

	public void setLayoutOrientation(int orientation) {
	}

	public void addListSelectionListener(ListSelectionListener l) {
		listeners.add(l);
	}

	public int getSelectedIndex() {
		return selected.isEmpty() ? -1 : selected.first();
	}

	public T getSelectedValue() {
		return selected.isEmpty() ? null : model.getElementAt(selected.first());
	}

	public List<T> getSelectedValuesList() {
		List<T> l = new ArrayList<>();
		for (int i : selected) {
			l.add(model.getElementAt(i));
		}
		return l;
	}

	public void setSelectedIndex(int i) {
		setSelectedIndices(i < 0 ? new int[0] : new int[] {i});
	}

	public void setSelectedIndices(int[] all) {
		TreeSet<Integer> now = new TreeSet<>();
		Arrays.stream(all).filter(i -> i >= 0 && i < model.getSize()).forEach(now::add);
		select(now);
	}

	public void clearSelection() {
		select(new TreeSet<>());
	}

	private void select(TreeSet<Integer> now) {
		if (now.equals(selected)) {
			return;
		}
		selected.clear();
		selected.addAll(now);
		repaint();
		for (ListSelectionListener l : listeners) {
			l.valueChanged(new ListSelectionEvent(this, 0, model.getSize() - 1, false));
		}
	}

	@Override
	protected Color lookBackground() {
		return Look.CONTROL;
	}

	private Component cell(int i) {
		return renderer.getListCellRendererComponent(this, model.getElementAt(i), i, selected.contains(i), false);
	}

	int row() {
		return model.getSize() == 0 ? 0 : fixedHeight >= 0 ? fixedHeight : cell(0).getPreferredSize().height;
	}

	@Override
	protected Dimension wantedSize() {
		Insets in = getInsets();
		int w = Math.max(0, fixedWidth);
		for (int i = 0; fixedWidth < 0 && i < model.getSize(); i++) {
			w = Math.max(w, cell(i).getPreferredSize().width);
		}
		return new Dimension(w + in.left + in.right, model.getSize() * row() + in.top + in.bottom);
	}

	private int at(int y) {
		int row = row(), i = row == 0 ? -1 : (y - getInsets().top) / row;
		return y < getInsets().top || i >= model.getSize() ? -1 : i;
	}

	@Override
	protected boolean takesMouse() {
		return true;
	}

	@Override
	protected void own(AWTEvent e) {
		super.own(e);
		if (e.getID() == MouseEvent.MOUSE_MOVED && chosen != null) {
			setSelectedIndex(at(((MouseEvent) e).getY()));
		} else if (e.getID() == MouseEvent.MOUSE_RELEASED && chosen != null) {
			chosen.run();
		} else if (e.getID() == MouseEvent.MOUSE_PRESSED && ((MouseEvent) e).getButton() == MouseEvent.BUTTON1) {
			requestFocusInWindow();
			pick(at(((MouseEvent) e).getY()), ((MouseEvent) e).getModifiersEx());
		} else if (e.getID() == KeyEvent.KEY_PRESSED && !selected.isEmpty()) {
			int code = ((KeyEvent) e).getKeyCode(), way = code == KeyEvent.VK_DOWN ? 1 : code == KeyEvent.VK_UP ? -1 : 0, to = anchor + way;
			if (way != 0 && to >= 0 && to < model.getSize()) {
				pick(to, 0);
			}
		}
	}

	private void pick(int i, int mods) {
		if (i < 0) {
			return;
		}
		TreeSet<Integer> now = new TreeSet<>();
		if (mode != ListSelectionModel.SINGLE_SELECTION && (mods & (InputEvent.CTRL_DOWN_MASK | InputEvent.META_DOWN_MASK)) != 0) {
			now.addAll(selected);
			if (!now.remove(i)) {
				now.add(i);
			}
			anchor = i;
		} else if (mode != ListSelectionModel.SINGLE_SELECTION && (mods & InputEvent.SHIFT_DOWN_MASK) != 0) {
			for (int k = Math.min(anchor, i); k <= Math.max(anchor, i); k++) {
				now.add(k);
			}
		} else {
			now.add(i);
			anchor = i;
		}
		select(now);
	}

	@Override
	protected void paintComponent(Graphics g) {
		super.paintComponent(g);
		Insets in = getInsets();
		int row = row(), w = getWidth() - in.left - in.right;
		if (row == 0) {
			return;
		}
		Rectangle clip = g.getClipBounds(); // only the rows it shows
		int first = clip == null ? 0 : Math.max(0, (clip.y - in.top) / row);
		int end = clip == null ? model.getSize() : Math.min(model.getSize(), (clip.y + clip.height - in.top + row - 1) / row);
		for (int i = first; i < end; i++) {
			Component c = cell(i);
			c.setBounds(0, 0, w, row);
			Graphics on = g.create(in.left, in.top + i * row, w, row);
			c.paint(on);
			on.dispose();
		}
	}
}
