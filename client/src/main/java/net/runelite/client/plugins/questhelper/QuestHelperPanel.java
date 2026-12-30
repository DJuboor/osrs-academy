package net.runelite.client.plugins.questhelper;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.event.ItemEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.IconTextField;
import net.runelite.client.util.ImageUtil;

/**
 * academy: Quest Helper's sidebar (its QuestHelperPanel and QuestSelectPanel): the title, the Filters and Ordering
 * dropdowns over the search bar, and the quests under section headers, each coloured by its state with a start button;
 * a chosen quest shows in {@link QuestOverviewPanel} until closed (typing a search shows the list again).
 */
class QuestHelperPanel extends PluginPanel
{
	private static final int DROPDOWN_HEIGHT = 26;
	private static final Color IN_PROGRESS = new Color(240, 207, 123); // Quest Helper's quest list colours
	private static final ImageIcon START_ICON = new ImageIcon(ImageUtil.loadImageResource(QuestHelperPanel.class, "start.png"));

	private final QuestHelperPlugin plugin;
	private final ConfigManager configManager;
	private final IconTextField search = new IconTextField();
	private final JTextArea message = QuestOverviewPanel.text("Please log in to see available quests", Color.GRAY);
	private final JPanel dropdowns = new JPanel();
	private final JComboBox<QuestHelperConfig.QuestFilter> filter = new JComboBox<>(QuestHelperConfig.QuestFilter.values());
	private final JComboBox<QuestHelperConfig.QuestOrdering> order = new JComboBox<>(QuestHelperConfig.QuestOrdering.values());
	private final JPanel questList = new JPanel();
	private final QuestOverviewPanel overview;
	private final JPanel view = new JPanel(new BorderLayout());
	private String shown; // what the panel last drew (it redraws only on a change)
	private final JScrollPane scroll;

	QuestHelperPanel(QuestHelperPlugin plugin, ConfigManager configManager)
	{
		super(false);
		this.plugin = plugin;
		this.configManager = configManager;
		overview = new QuestOverviewPanel(() ->
		{
			plugin.select(null);
			rebuild();
		});
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		setLayout(new BorderLayout());

		JPanel titlePanel = new JPanel(new BorderLayout());
		titlePanel.setBorder(new EmptyBorder(10, 10, 10, 10));
		JTextArea title = QuestOverviewPanel.text("Quest Helper", Color.WHITE);
		titlePanel.add(title, BorderLayout.WEST);

		search.setIcon(IconTextField.Icon.SEARCH);
		search.setPreferredSize(new Dimension(PANEL_WIDTH - 20, 30));
		search.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		search.setHoverBackgroundColor(ColorScheme.DARK_GRAY_HOVER_COLOR);
		search.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				rebuild();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				rebuild();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				rebuild();
			}
		});

		filter.setSelectedItem(plugin.config().filterListBy());
		order.setSelectedItem(plugin.config().orderListBy());
		dropdowns.setLayout(new BoxLayout(dropdowns, BoxLayout.Y_AXIS));
		dropdowns.setBorder(new EmptyBorder(0, 0, 10, 0));
		dropdowns.add(dropdown(filter, "Filters", "filterListBy"));
		dropdowns.add(dropdown(order, "Ordering", "orderListBy"));
		JPanel filterStack = new JPanel();
		filterStack.setLayout(new BoxLayout(filterStack, BoxLayout.Y_AXIS));
		filterStack.setOpaque(false);
		filterStack.add(Box.createVerticalStrut(8));
		filterStack.add(dropdowns);

		JPanel searchPanel = new JPanel(new BorderLayout(0, BORDER_OFFSET));
		searchPanel.setBorder(new EmptyBorder(10, 10, 10, 10));
		searchPanel.add(filterStack, BorderLayout.NORTH);
		searchPanel.add(search, BorderLayout.CENTER);
		searchPanel.add(message, BorderLayout.SOUTH);

		JPanel intro = new JPanel(new BorderLayout());
		intro.add(titlePanel, BorderLayout.NORTH);
		intro.add(searchPanel, BorderLayout.SOUTH);
		add(intro, BorderLayout.NORTH);

		questList.setLayout(new BoxLayout(questList, BoxLayout.Y_AXIS));
		questList.setBorder(new EmptyBorder(8, 10, 0, 10));
		JPanel north = new JPanel(new BorderLayout());
		north.add(view, BorderLayout.NORTH);
		scroll = new JScrollPane(north);
		scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		add(scroll, BorderLayout.CENTER);
	}

	/** Quest Helper's makeDropdownPanel: the name on the left, the dropdown on the right, saved to the plugin's config. */
	private <T extends Enum<T>> JPanel dropdown(JComboBox<T> box, String name, String key)
	{
		box.setFocusable(false);
		box.setForeground(Color.WHITE);
		box.addItemListener(e ->
		{
			if (e.getStateChange() == ItemEvent.SELECTED)
			{
				configManager.setConfiguration(QuestHelperConfig.GROUP, key, e.getItem());
				rebuild();
			}
		});
		JPanel p = new JPanel(new BorderLayout());
		p.setBorder(new EmptyBorder(0, 0, BORDER_OFFSET, 0));
		p.setMinimumSize(new Dimension(PANEL_WIDTH, BORDER_OFFSET));
		p.setPreferredSize(new Dimension(PANEL_WIDTH, DROPDOWN_HEIGHT));
		p.add(QuestOverviewPanel.text(name, Color.WHITE), BorderLayout.CENTER);
		p.add(box, BorderLayout.EAST);
		return p;
	}

	@Override
	public void onActivate()
	{
		plugin.refreshList();
	}

	/** On the EDT: the list, or the chosen quest (the list again while a search is typed). */
	void rebuild()
	{
		String quest = plugin.getSelectedQuest();
		boolean list = quest == null || !search.getText().isEmpty();
		QuestHelperConfig config = plugin.config();
		String key = list
			? "list|" + search.getText() + "|" + config.filterListBy() + config.orderListBy() + config.showCompletedQuests() + "|" + plugin.getQuests() + "|" + (plugin.getUnreachable() != null)
			: "quest|" + quest + "|" + QuestOverviewPanel.shownPart(plugin.getHelper()) + "|" + (plugin.getUnreachable() != null);
		if (Objects.equals(key, shown))
		{
			return;
		}
		// the same view drawn again (a new step, an item picked up) stays where it was scrolled to
		String mode = list ? "list|" : "quest|" + quest + "|";
		boolean same = shown != null && shown.startsWith(mode);
		int at = scroll.getVerticalScrollBar().getValue();
		shown = key;
		dropdowns.setVisible(list);
		view.removeAll();
		if (list)
		{
			questList();
			view.add(questList);
			message.setVisible(questList.getComponentCount() == 0);
		}
		else
		{
			message.setVisible(false);
			overview.show(quest, plugin.getHelper(), plugin.getUnreachable() != null ? "This world doesn't serve quest steps yet." : "Loading...");
			view.add(overview);
		}
		revalidate();
		repaint();
		SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(same ? at : 0)); // after the layout this revalidate queued
	}

	private void questList()
	{
		questList.removeAll();
		QuestHelperConfig config = plugin.config();
		Map<String, List<Map<String, Object>>> sections = sections(plugin.getQuests(), search.getText(), config.filterListBy(), config.orderListBy(), config.showCompletedQuests());
		message.setText(plugin.getQuests().isEmpty()
			? plugin.getUnreachable() != null ? "This world doesn't serve quest steps yet." : "Please log in to see available quests"
			: "There are no quests available that match your current filters");
		for (Map.Entry<String, List<Map<String, Object>>> s : sections.entrySet())
		{
			if (questList.getComponentCount() > 0)
			{
				questList.add(Box.createVerticalStrut(5));
			}
			questList.add(header(s.getKey()));
			for (Map<String, Object> q : s.getValue())
			{
				questList.add(Box.createVerticalStrut(5));
				questList.add(row(q));
			}
		}
	}

	/** Quest Helper's section row: the section's name on the darker grey, 30 high. */
	private static JPanel header(String text)
	{
		JPanel p = new JPanel(new BorderLayout(3, 3));
		p.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		p.setPreferredSize(new Dimension(PANEL_WIDTH, 30));
		p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
		JLabel name = new JLabel(text);
		name.putClientProperty("html.disable", Boolean.TRUE);
		name.setForeground(Color.WHITE);
		p.add(name, BorderLayout.CENTER);
		p.setAlignmentX(LEFT_ALIGNMENT);
		return p;
	}

	/** Quest Helper's QuestSelectPanel: the quest's name in its state's colour, the start button on the right. */
	private JPanel row(Map<String, Object> q)
	{
		String quest = String.valueOf(q.get("quest"));
		String state = String.valueOf(q.get("state"));
		JPanel p = new JPanel(new BorderLayout(3, 0));
		p.setPreferredSize(new Dimension(PANEL_WIDTH, 20));
		p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 20));
		JLabel name = new JLabel(quest);
		name.putClientProperty("html.disable", Boolean.TRUE);
		name.setForeground("done".equals(state) ? QuestOverviewPanel.PASS : "in progress".equals(state) ? IN_PROGRESS : Color.WHITE);
		name.setToolTipText(!Boolean.TRUE.equals(q.get("implemented")) ? "Not implemented on this world"
			: q.get("helper") == null ? "No step guide yet: shows the quest journal"
			: q.get("of") != null ? "Part of " + q.get("of") : null);
		p.add(name, BorderLayout.CENTER);
		Runnable open = () ->
		{
			plugin.select(quest);
			search.setText("");
			rebuild();
		};
		name.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				open.run(); // the name opens the quest too, as Quest Helper's row does
			}
		});
		JButton start = new JButton(START_ICON);
		start.setToolTipText("Open the helper");
		start.addActionListener(e -> open.run());
		p.add(start, BorderLayout.LINE_END);
		p.setAlignmentX(LEFT_ALIGNMENT);
		return p;
	}

	/**
	 * The list's sections, in order: the quests the filter, Show Completed Quests and the search (every word in the name)
	 * keep; a quest the world lists part by part stands at its own name's place, its parts in play order. They are
	 * ordered A - Z or Z - A under "Quests", or by state under In progress, Not started and Completed.
	 */
	static Map<String, List<Map<String, Object>>> sections(List<Map<String, Object>> quests, String search,
		QuestHelperConfig.QuestFilter filter, QuestHelperConfig.QuestOrdering ordering, boolean showCompleted)
	{
		String[] words = search.trim().toLowerCase().split("\\s+");
		List<Map<String, Object>> kept = new ArrayList<>();
		for (Map<String, Object> q : quests)
		{
			String name = (q.get("quest") + " " + q.getOrDefault("of", "")).toLowerCase();
			boolean done = "done".equals(q.get("state"));
			boolean match = true;
			for (String w : words)
			{
				match &= name.contains(w);
			}
			if (match && (showCompleted || !done)
				&& (filter != QuestHelperConfig.QuestFilter.WITH_GUIDE || q.get("helper") != null)
				&& (filter != QuestHelperConfig.QuestFilter.IMPLEMENTED || Boolean.TRUE.equals(q.get("implemented"))))
			{
				kept.add(q);
			}
		}
		Comparator<Map<String, Object>> byName = Comparator.comparing(q -> String.valueOf(q.getOrDefault("of", q.get("quest"))).replaceFirst("^The ", ""), String.CASE_INSENSITIVE_ORDER);
		kept.sort((ordering == QuestHelperConfig.QuestOrdering.Z_TO_A ? byName.reversed() : byName)
			.thenComparingDouble(q -> q.get("n") instanceof Number ? ((Number) q.get("n")).doubleValue() : 0));
		Map<String, List<Map<String, Object>>> out = new LinkedHashMap<>();
		if (ordering != QuestHelperConfig.QuestOrdering.BY_STATE)
		{
			if (!kept.isEmpty())
			{
				out.put("Quests", kept);
			}
			return out;
		}
		for (String[] s : new String[][] {{"in progress", "In progress"}, {"not started", "Not started"}, {"done", "Completed"}})
		{
			List<Map<String, Object>> in = new ArrayList<>();
			for (Map<String, Object> q : kept)
			{
				if (s[0].equals(q.get("state")))
				{
					in.add(q);
				}
			}
			if (!in.isEmpty())
			{
				out.put(s[1], in);
			}
		}
		return out;
	}
}
