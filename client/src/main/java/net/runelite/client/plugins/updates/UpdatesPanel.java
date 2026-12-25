package net.runelite.client.plugins.updates;

import java.awt.BorderLayout;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.shadowlabel.JShadowedLabel;

/** The updates as a list that scrolls, newest first; one that shipped since the player last logged in has an orange edge and title. */
class UpdatesPanel extends PluginPanel
{
	/** Inside a card: its edge and its padding off the panel. */
	private static final int TEXT_WIDTH = PANEL_WIDTH - 2 * BORDER_OFFSET - 3 - 2 * 7;

	private final Callable<List<UpdateList.Update>> source;
	private final JPanel list = new JPanel(new DynamicGridLayout(0, 1, 0, 5));
	final List<JPanel> cards = new ArrayList<>();

	UpdatesPanel(Callable<List<UpdateList.Update>> source)
	{
		this.source = source;
		setLayout(new BorderLayout(0, 8));
		JLabel title = new JShadowedLabel("Updates");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		title.setBorder(new EmptyBorder(4, 4, 0, 4));
		list.setBackground(ColorScheme.DARK_GRAY_COLOR);
		add(title, BorderLayout.NORTH);
		add(list, BorderLayout.CENTER);
		say("Loading...");
	}

	/** Read again each time it is opened. */
	@Override
	public void onActivate()
	{
		Thread t = new Thread(() ->
		{
			List<UpdateList.Update> got = null;
			try
			{
				got = source.call();
			}
			catch (Exception e)
			{
				System.err.println("updates: not read: " + e);
			}
			List<UpdateList.Update> updates = got;
			SwingUtilities.invokeLater(() -> show(updates));
		}, "academy-updates");
		t.setDaemon(true);
		t.start();
	}

	/** null: the world did not answer; what was listed stays. */
	void show(List<UpdateList.Update> updates)
	{
		if (updates == null || updates.isEmpty())
		{
			if (cards.isEmpty())
			{
				say(updates == null ? "The world did not answer. Open this again to retry." : "No updates listed on this world.");
			}
			return;
		}
		list.removeAll();
		cards.clear();
		for (UpdateList.Update u : updates)
		{
			JPanel card = card(u);
			cards.add(card);
			list.add(card);
		}
		list.revalidate();
		list.repaint();
	}

	private void say(String text)
	{
		list.removeAll();
		list.add(label(text, FontManager.getRunescapeSmallFont(), Color.GRAY));
		list.revalidate();
		list.repaint();
	}

	private static JPanel card(UpdateList.Update u)
	{
		JPanel card = new JPanel(new DynamicGridLayout(0, 1, 0, 4));
		card.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		card.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 3, 0, 0, u.fresh ? ColorScheme.BRAND_ORANGE : ColorScheme.DARKER_GRAY_COLOR), new EmptyBorder(7, 7, 7, 7)));
		JPanel top = new JPanel(new BorderLayout());
		top.setOpaque(false);
		top.add(small(u.when(), Color.GRAY), BorderLayout.WEST);
		if (u.fresh)
		{
			top.add(small("New", ColorScheme.BRAND_ORANGE), BorderLayout.EAST);
		}
		card.add(top);
		card.add(label(u.title == null ? "" : u.title, FontManager.getRunescapeFont(), u.fresh ? ColorScheme.BRAND_ORANGE : Color.WHITE));
		for (String note : u.notes)
		{
			card.add(label("- " + note, FontManager.getRunescapeSmallFont(), ColorScheme.TEXT_COLOR));
		}
		return card;
	}

	private static JLabel small(String text, Color color)
	{
		JLabel l = new JLabel(text);
		l.setFont(FontManager.getRunescapeSmallFont());
		l.setForeground(color);
		return l;
	}

	/** Text that wraps in a card's width. */
	private static JTextArea label(String text, java.awt.Font font, Color color)
	{
		JTextArea l = new JTextArea(text)
		{
			@Override
			public void scrollRectToVisible(java.awt.Rectangle caret)
			{
				// it is only read: its caret does not scroll the list away from the newest
			}
		};
		l.setLineWrap(true);
		l.setWrapStyleWord(true);
		l.setEditable(false);
		l.setFocusable(false);
		l.setOpaque(false);
		l.setBorder(null);
		l.setFont(font);
		l.setForeground(color);
		l.setSize(TEXT_WIDTH, Short.MAX_VALUE); // its height is that of this width's lines
		return l;
	}
}
