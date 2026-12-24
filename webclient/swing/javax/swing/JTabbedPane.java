package javax.swing;

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;

/**
 * The client's one tabbed pane, its sidebar: a strip of icons down the right, in as many columns as they need, the chosen
 * one's panel left of it, a component of its own at the strip's foot. A press on the open tab closes it.
 */
public class JTabbedPane extends JComponent implements SwingConstants {
	public static final int WRAP_TAB_LAYOUT = 0, SCROLL_TAB_LAYOUT = 1;
	private static final int TALL = 26;

	private static final class Tab {
		Icon icon;
		Component component;
		String tip;
	}

	private final List<Tab> tabs = new ArrayList<>();
	private final List<ChangeListener> listeners = new CopyOnWriteArrayList<>();
	private int chosen = -1, hot = -1;
	private Component foot;

	public JTabbedPane() {
		this(TOP);
	}

	public JTabbedPane(int placement) {
	}

	public void insertTab(String title, Icon icon, Component c, String tip, int index) {
		Tab t = new Tab();
		t.icon = icon;
		t.component = c;
		t.tip = tip;
		tabs.add(index, t);
		c.setVisible(false);
		add(c);
		if (chosen >= index) {
			chosen++;
		}
		revalidate();
	}

	public void addTab(String title, Icon icon, Component c, String tip) {
		insertTab(title, icon, c, tip, tabs.size());
	}

	@Override
	public void remove(Component c) {
		for (int i = 0; i < tabs.size(); i++) {
			if (tabs.get(i).component == c) {
				tabs.remove(i);
				chosen = chosen == i ? -1 : chosen > i ? chosen - 1 : chosen;
				break;
			}
		}
		super.remove(c);
	}

	public int getTabCount() {
		return tabs.size();
	}

	public int getSelectedIndex() {
		return chosen;
	}

	public Component getSelectedComponent() {
		return chosen < 0 ? null : tabs.get(chosen).component;
	}

	public void setSelectedIndex(int index) {
		if (index == chosen) {
			return;
		}
		Component was = getSelectedComponent();
		chosen = index;
		if (was != null) {
			was.setVisible(false);
		}
		if (index >= 0) {
			getSelectedComponent().setVisible(true);
		}
		revalidate();
		for (ChangeListener l : listeners) {
			l.stateChanged(new ChangeEvent(this));
		}
	}

	public void addChangeListener(ChangeListener l) {
		listeners.add(l);
	}

	@Override
	protected void propertySet(Object key, Object value) {
		if ("JTabbedPane.trailingComponent".equals(key)) {
			if (foot != null) {
				super.remove(foot);
			}
			foot = (Component) value;
			if (foot != null) {
				add(foot);
			}
		}
	}

	/** Tabs to a column. */
	private int column() {
		int room = getHeight() - (foot == null ? 0 : foot.getPreferredSize().height + 4), n = tabs.size();
		int fits = Math.max(1, room / TALL), columns = getHeight() == 0 ? 1 : (n + fits - 1) / fits;
		return columns < 2 ? Math.max(1, n) : (n + columns - 1) / columns;
	}

	private int strip() {
		return Math.max(1, (tabs.size() + column() - 1) / column()) * TALL + 1;
	}

	@Override
	protected Dimension wantedSize() {
		Insets in = getInsets();
		Component c = getSelectedComponent();
		Dimension d = c == null ? new Dimension() : c.getPreferredSize();
		return new Dimension(d.width + strip() + in.left + in.right, Math.max(d.height, tabs.size() * TALL) + in.top + in.bottom);
	}

	@Override
	public void doLayout() {
		int left = getWidth() - strip();
		if (chosen >= 0) {
			getSelectedComponent().setBounds(0, 0, left, getHeight());
		}
		if (foot != null) {
			int h = foot.getPreferredSize().height;
			foot.setBounds(left + 1, getHeight() - h - 2, getWidth() - left - 1, h);
		}
	}

	private int at(int x, int y) {
		int in = x - (getWidth() - strip()) - 1;
		if (in < 0 || y < 0 || y >= column() * TALL) {
			return -1;
		}
		int i = in / TALL * column() + y / TALL;
		return i < tabs.size() ? i : -1;
	}

	@Override
	public String getToolTipText(MouseEvent e) {
		int i = at(e.getX(), e.getY());
		return i < 0 ? null : tabs.get(i).tip;
	}

	@Override
	protected boolean takesMouse() {
		return true;
	}

	@Override
	protected void own(AWTEvent e) {
		super.own(e);
		if (e instanceof MouseEvent) {
			MouseEvent m = (MouseEvent) e;
			int i = m.getID() == MouseEvent.MOUSE_EXITED ? -1 : at(m.getX(), m.getY());
			if (i != hot) {
				hot = i;
				repaint();
			}
			if (m.getID() == MouseEvent.MOUSE_PRESSED && m.getButton() == MouseEvent.BUTTON1 && i >= 0) {
				setSelectedIndex(i == chosen ? -1 : i);
			}
		}
	}

	@Override
	protected void paintComponent(Graphics g) {
		super.paintComponent(g);
		int left = getWidth() - strip();
		g.setColor(Look.BORDER);
		g.fillRect(left, 0, 1, getHeight());
		for (int i = 0; i < tabs.size(); i++) {
			int x = left + 1 + i / column() * TALL, y = i % column() * TALL;
			if (i == chosen || i == hot) {
				g.setColor(i == chosen ? Look.BACKGROUND : Look.HOVER);
				g.fillRect(x, y, TALL, TALL);
			}
			if (i == chosen) {
				g.setColor(Look.ACCENT);
				g.fillRect(x, y, 2, TALL);
			}
			Icon icon = tabs.get(i).icon;
			icon.paintIcon(this, g, x + (TALL - icon.getIconWidth()) / 2, y + (TALL - icon.getIconHeight()) / 2);
		}
	}
}
