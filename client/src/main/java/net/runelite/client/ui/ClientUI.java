package net.runelite.client.ui;

import com.formdev.flatlaf.FlatClientProperties;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Rectangle;
import java.util.Iterator;
import java.util.TreeMap;
import java.util.TreeSet;
import javax.swing.ImageIcon;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.SwingUtil;
import rt4.GameShell;

/**
 * academy: RuneLite's sidebar, as its ClientUI builds it (a deselectable tabbed pane on the right, 16 px icons,
 * clicking the open tab closes it), placed beside the game's canvas in the client's own frame. Opening a panel widens
 * the window by the panel, as RuneLite's default "keep game size" does; a maximized window gives the game less
 * instead. GameShell lays the canvas out in the width the sidebar leaves (GameShell.sidebarWidth). A pinned button
 * (NavigationButton.pinned) sits at the bar's bottom, apart from the stacked tabs, where RuneLite keeps its toolbar
 * buttons (the tabbed pane's trailing component); its panel opens between the game and the bar, as a tab's does.
 */
public class ClientUI
{
	private final JTabbedPane sidebar = new JTabbedPane(JTabbedPane.RIGHT);
	private final TreeSet<NavigationButton> entries = new TreeSet<>(NavigationButton.COMPARATOR);
	private NavigationButton selected;
	private int width;
	private boolean adding; // Swing selects the first tab added: not a click
	private int grown; // how much wider the window last grew for the sidebar (the screen can stop it short)
	private final JPanel pinnedBar = new JPanel(new DynamicGridLayout(0, 1, 0, 4));
	private final TreeMap<NavigationButton, JToggleButton> pinned = new TreeMap<>(NavigationButton.COMPARATOR);
	private final JPanel pinnedHolder = new JPanel(new BorderLayout()); // the open pinned panel, left of the bar
	private NavigationButton pinnedOpen;
	private int barWidth; // the tabbed pane's own width: its strip, and a tab's panel when one is open

	public ClientUI()
	{
		sidebar.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		sidebar.setOpaque(true);
		sidebar.putClientProperty(FlatClientProperties.STYLE, "tabInsets: 2,5,2,5; variableSize: true; deselectable: true; tabHeight: 26");
		sidebar.setSelectedIndex(-1);
		sidebar.addChangeListener(e -> onSelected());
		pinnedBar.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		JPanel bottom = new JPanel(new BorderLayout());
		bottom.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		bottom.add(pinnedBar, BorderLayout.SOUTH);
		sidebar.putClientProperty(FlatClientProperties.TABBED_PANE_TRAILING_COMPONENT, bottom);
		pinnedHolder.setBackground(ColorScheme.DARK_GRAY_COLOR);
		pinnedHolder.setVisible(false);
	}

	/** On the EDT: the sidebar joins the frame. */
	public void attach()
	{
		Frame frame = GameShell.frame;
		if (frame == null || rt4.AcademyPhone.on) // academy: the phone has no sidebar
		{
			return;
		}
		frame.setBackground(ColorScheme.DARKER_GRAY_COLOR); // what shows for a moment when the frame is cleared under the sidebar: its own shade, not a black flash
		frame.add(sidebar);
		frame.add(pinnedHolder);
		resized();
	}

	public void addNavigation(NavigationButton button)
	{
		SwingUtilities.invokeLater(() ->
		{
			if (button.isPinned())
			{
				addPinned(button);
				return;
			}
			if (button.getPanel() == null || !entries.add(button))
			{
				return;
			}
			ImageIcon icon = new ImageIcon(ImageUtil.resizeImage(button.getIcon(), 16, 16));
			adding = true;
			sidebar.insertTab(null, icon, button.getPanel().getWrappedPanel(), button.getTooltip(), entries.headSet(button).size());
			if (selected == null)
			{
				sidebar.setSelectedIndex(-1); // as RuneLite's: the sidebar starts closed
			}
			else
			{
				sidebar.setSelectedIndex(indexOf(selected));
			}
			adding = false;
			resized();
		});
	}

	public void removeNavigation(NavigationButton button)
	{
		SwingUtilities.invokeLater(() ->
		{
			JToggleButton pin = pinned.remove(button);
			if (pin != null)
			{
				pinnedBar.remove(pin);
				if (pinnedOpen == button)
				{
					closePinned();
				}
				resized();
				return;
			}
			if (!entries.remove(button))
			{
				return;
			}
			sidebar.remove(button.getPanel().getWrappedPanel());
			if (selected == button)
			{
				selected = null;
				sidebar.setSelectedIndex(-1);
			}
			resized();
		});
	}

	public void openPanel(NavigationButton button)
	{
		SwingUtilities.invokeLater(() ->
		{
			if (pinned.containsKey(button))
			{
				if (pinnedOpen != button)
				{
					togglePinned(button);
				}
				return;
			}
			int i = 0;
			for (Iterator<NavigationButton> it = entries.iterator(); it.hasNext(); i++)
			{
				if (it.next() == button)
				{
					sidebar.setSelectedIndex(i);
					return;
				}
			}
		});
	}

	/** academy: the open panel's button by its tooltip, "" for none: what a client that takes this one's game over opens (rt4.AcademyHandover). */
	public String opened()
	{
		NavigationButton open = pinnedOpen != null ? pinnedOpen : selected;
		return open == null ? "" : open.getTooltip();
	}

	/** academy: opens the panel that [opened] named, if this client has it. */
	public void open(String tooltip)
	{
		SwingUtilities.invokeLater(() ->
		{
			for (NavigationButton b : pinned.keySet())
			{
				if (tooltip.equals(b.getTooltip()))
				{
					openPanel(b);
					return;
				}
			}
			for (NavigationButton b : entries)
			{
				if (tooltip.equals(b.getTooltip()))
				{
					openPanel(b);
					return;
				}
			}
		});
	}

	private void addPinned(NavigationButton button)
	{
		if (button.getPanel() == null || pinned.containsKey(button))
		{
			return;
		}
		JToggleButton pin = new JToggleButton(new ImageIcon(ImageUtil.resizeImage(button.getIcon(), 16, 16)));
		SwingUtil.removeButtonDecorations(pin);
		pin.setToolTipText(button.getTooltip());
		pin.setFocusable(false);
		pin.setPreferredSize(new Dimension(23, 23));
		pin.addActionListener(e -> togglePinned(button));
		pinned.put(button, pin);
		pinnedBar.add(pin, pinned.headMap(button).size());
		pinnedBar.revalidate();
		resized();
	}

	/** A pinned button pressed: its panel opens (a tab's closes), or closes when it was open. */
	private void togglePinned(NavigationButton button)
	{
		if (pinnedOpen == button)
		{
			closePinned();
		}
		else
		{
			if (sidebar.getSelectedIndex() >= 0)
			{
				sidebar.setSelectedIndex(-1); // onSelected lets the tab's panel go
			}
			closePinned();
			pinnedOpen = button;
			pinnedHolder.add(button.getPanel().getWrappedPanel(), BorderLayout.CENTER);
			pinnedHolder.setVisible(true);
			SwingUtil.activate(button.getPanel());
		}
		pinned.forEach((b, pin) -> pin.setSelected(b == pinnedOpen));
		resized();
	}

	private void closePinned()
	{
		if (pinnedOpen == null)
		{
			return;
		}
		SwingUtil.deactivate(pinnedOpen.getPanel());
		pinnedHolder.removeAll();
		pinnedHolder.setVisible(false);
		pinnedOpen = null;
		pinned.values().forEach(pin -> pin.setSelected(false));
	}

	private int indexOf(NavigationButton button)
	{
		return entries.headSet(button).size();
	}

	private void onSelected()
	{
		if (adding)
		{
			return;
		}
		int index = sidebar.getSelectedIndex();
		NavigationButton now = null;
		int i = 0;
		for (NavigationButton b : entries)
		{
			if (i++ == index)
			{
				now = b;
			}
		}
		if (now == selected)
		{
			return;
		}
		if (selected != null)
		{
			SwingUtil.deactivate(selected.getPanel());
		}
		if (now != null)
		{
			closePinned(); // a tab's panel takes the pinned one's place
			SwingUtil.activate(now.getPanel());
		}
		selected = now;
		resized();
	}

	/** The sidebar's width changed (a tab added, a panel opened or closed): the window or the game makes room. */
	/** The game's least size beside the sidebar. */
	public static final int GAME_MIN_WIDTH = 765, GAME_MIN_HEIGHT = 534;

	private void resized()
	{
		Frame frame = GameShell.frame;
		if (frame == null || rt4.AcademyPhone.on)
		{
			return;
		}
		sidebar.setPreferredSize(null);
		boolean shown = (!entries.isEmpty() || !pinned.isEmpty()) && GameShell.fullScreenFrame == null;
		barWidth = shown ? sidebar.getPreferredSize().width : 0;
		int now = barWidth + (shown && pinnedOpen != null ? pinnedOpen.getPanel().getWrappedPanel().getPreferredSize().width : 0);
		int delta = now - width;
		width = now;
		// the smallest window whose panels stand clear of each other: the chat box beside the tabs (OSRS's 765), and
		// the side panel under the minimap and its orbs
		Insets insets = frame.getInsets();
		int least = GAME_MIN_WIDTH + now + insets.left + insets.right;
		frame.setMinimumSize(new Dimension(least, GAME_MIN_HEIGHT + insets.top + insets.bottom));
		if (delta != 0 && (frame.getExtendedState() & Frame.MAXIMIZED_BOTH) == 0)
		{
			Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
			int w = delta > 0
				? Math.max(least, Math.min(frame.getWidth() + delta, screen.width))
				: Math.max(least, frame.getWidth() - Math.min(-delta, grown)); // give back what was taken, no more
			grown = Math.max(0, w - frame.getWidth());
			frame.setSize(w, frame.getHeight());
		}
		GameShell.sidebarWidth = width; // the game's loop sees the size change and lays the canvas out again
		layout();
	}

	/** The sidebar along the frame's right edge, beside the canvas (after each canvas layout). */
	public void layout()
	{
		SwingUtilities.invokeLater(() ->
		{
			Frame frame = GameShell.frame;
			if (frame == null || rt4.AcademyPhone.on)
			{
				return;
			}
			Insets insets = frame.getInsets();
			int inner = frame.getWidth() - insets.left - insets.right;
			int height = frame.getHeight() - insets.top - insets.bottom;
			sidebar.setVisible(width > 0);
			sidebar.setBounds(insets.left + inner - barWidth, insets.top, barWidth, height);
			sidebar.setPreferredSize(new Dimension(barWidth, height));
			pinnedHolder.setVisible(width > 0 && pinnedOpen != null);
			pinnedHolder.setBounds(insets.left + inner - width, insets.top, width - barWidth, height);
			pinnedHolder.revalidate();
			pinnedHolder.repaint();
			sidebar.revalidate();
			sidebar.repaint();
		});
	}
}
