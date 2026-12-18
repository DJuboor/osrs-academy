package net.runelite.client.plugins.hiscores;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.image.BufferedImage;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.IconTextField;
import net.runelite.client.ui.components.shadowlabel.JShadowedLabel;
import net.runelite.client.util.AsyncBufferedImage;

/**
 * The hiscores sidebar, in RuneLite's look: a search line for a name, then that character's page: the skills as the
 * game's skill tab lays them out (icon and level; rank and XP on hover), its account value with the most valuable
 * stacks, what it wears and its bank's best, its boss kill counts, collection log and quest speedruns.
 */
class HiscoresPanel extends PluginPanel
{
	private static final Color GOLD = new Color(0xFF, 0xB8, 0x3F);
	private static final NumberFormat NUMBER = NumberFormat.getIntegerInstance(Locale.US);
	/** The game's Skills tab read row by row, three to a row; the world sends skills by id. */
	private static final List<String> TAB = Arrays.asList(
		"Attack", "Hitpoints", "Mining",
		"Strength", "Agility", "Smithing",
		"Defence", "Herblore", "Fishing",
		"Ranged", "Thieving", "Cooking",
		"Prayer", "Crafting", "Firemaking",
		"Magic", "Fletching", "Woodcutting",
		"Runecrafting", "Slayer", "Farming",
		"Construction", "Hunter", "Summoning",
		"Dungeoneering");

	/** A stack's picture, drawn by the game (filled in on the client thread). */
	interface Images
	{
		AsyncBufferedImage image(HiscoresProfile.Item item);
	}

	private final IconTextField search = new IconTextField();
	private final JLabel title = new JShadowedLabel("Hiscores");
	private final JLabel subtitle = new JLabel(" ");
	private final JPanel body = new JPanel();
	private final Function<String, BufferedImage> skillIcon;

	HiscoresPanel(Consumer<String> onSearch, Function<String, BufferedImage> skillIcon)
	{
		this.skillIcon = skillIcon;
		setBorder(new EmptyBorder(10, 10, 10, 10));
		setLayout(new BorderLayout(0, 8));
		setBackground(ColorScheme.DARK_GRAY_COLOR);

		search.setIcon(IconTextField.Icon.SEARCH);
		search.setPreferredSize(new Dimension(PluginPanel.PANEL_WIDTH - 20, 30));
		search.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		search.setHoverBackgroundColor(ColorScheme.DARK_GRAY_HOVER_COLOR);
		search.addActionListener(e -> onSearch.accept(search.getText()));

		title.setFont(FontManager.getRunescapeBoldFont());
		title.putClientProperty("html.disable", Boolean.TRUE); // the world's names are text, never Swing HTML
		subtitle.putClientProperty("html.disable", Boolean.TRUE);
		title.setForeground(Color.WHITE);
		subtitle.setFont(FontManager.getRunescapeSmallFont());
		subtitle.setForeground(Color.GRAY);

		JPanel header = new JPanel(new GridLayout(2, 1));
		header.setBackground(ColorScheme.DARK_GRAY_COLOR);
		header.add(title);
		header.add(subtitle);

		JPanel top = new JPanel(new BorderLayout(0, 8));
		top.setBackground(ColorScheme.DARK_GRAY_COLOR);
		top.add(search, BorderLayout.NORTH);
		top.add(header, BorderLayout.CENTER);

		body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
		body.setBackground(ColorScheme.DARK_GRAY_COLOR);
		add(top, BorderLayout.NORTH);
		add(body, BorderLayout.CENTER);
	}

	void loading(String name)
	{
		search.setIcon(IconTextField.Icon.LOADING_DARKER);
		search.setText(name);
		message(HiscoresProfile.shown(name), "Looking up...");
		search.setIcon(IconTextField.Icon.LOADING_DARKER);
	}

	/** A message instead of a page: not ranked, the world not answering. */
	void message(String name, String text)
	{
		search.setIcon(IconTextField.Icon.SEARCH);
		title.setText(name);
		subtitle.setText(text);
		body.removeAll();
		revalidate();
		repaint();
	}

	void show(HiscoresProfile p, Images images)
	{
		search.setIcon(IconTextField.Icon.SEARCH);
		title.setText(HiscoresProfile.shown(p.name));
		subtitle.setText("resident".equals(p.who) ? (rt4.AcademyAiPlay.on() ? "AI resident" : "Resident bot") : "bot".equals(p.who) ? "Bot" : " ");
		body.removeAll();

		JPanel skills = new JPanel(new GridLayout(0, 3, 2, 2));
		skills.setBackground(ColorScheme.DARK_GRAY_COLOR);
		HiscoresProfile.Skill overall = null;
		for (HiscoresProfile.Skill s : inTabOrder(p.skills))
		{
			if ("Overall".equals(s.skill))
			{
				overall = s;
				continue;
			}
			skills.add(cell(s.skill, NUMBER.format(s.level), s.skill + ": level " + s.level + ", " + NUMBER.format(s.xp) + " XP" + (s.rank != null ? ", rank " + NUMBER.format(s.rank) : "")));
		}
		// RuneLite's last row: the combat level and the total, after the skills tab's own order
		if (p.combat != null)
		{
			skills.add(cell("Combat", String.valueOf(p.combat), "Combat level " + p.combat));
		}
		if (overall != null)
		{
			skills.add(cell("Overall", NUMBER.format(overall.level), "Total level " + NUMBER.format(overall.level) + ", " + NUMBER.format(overall.xp) + " XP" + (overall.rank != null ? ", rank " + NUMBER.format(overall.rank) : "")));
		}
		put(skills);

		HiscoresProfile.Wealth w = p.wealth;
		section("Account value");
		line(NUMBER.format(w.value) + " gp", w.rank != null ? "rank " + NUMBER.format(w.rank) : "", GOLD);
		if (w.exchange > 0)
		{
			line("On the Grand Exchange", NUMBER.format(w.exchange) + " gp", null);
		}
		items("Most valuable", w.top, images);
		items("Worn", w.worn, images);
		if (w.bankPrivate)
		{
			line("This player keeps their bank private", "", Color.GRAY);
		}
		else
		{
			items("Bank's best", w.bank, images);
		}

		section("Boss kills");
		if (p.kills.isEmpty())
		{
			line("No boss kills yet", "", Color.GRAY);
		}
		for (HiscoresProfile.Kill k : p.kills)
		{
			line(k.boss, NUMBER.format(k.count), null);
		}

		section("Collection log  " + NUMBER.format(p.log.have) + " / " + NUMBER.format(p.log.of));
		if (p.log.categories != null)
		{
			for (HiscoresProfile.Category c : p.log.categories)
			{
				items(c.name + "  " + c.have + " / " + c.of, c.items, images);
			}
		}

		section("Quest speedruns");
		if (p.speedruns.isEmpty())
		{
			line("No speedruns yet", "", Color.GRAY);
		}
		for (HiscoresProfile.Run r : p.speedruns)
		{
			line(r.quest, p.time(r.ticks) + (r.rank != null ? "  #" + r.rank : ""), null);
		}
		revalidate();
		repaint();
	}

	/** [skills] in the Skills tab's order; one the tab does not name keeps the world's order after the others. */
	private static List<HiscoresProfile.Skill> inTabOrder(List<HiscoresProfile.Skill> skills)
	{
		List<HiscoresProfile.Skill> out = new ArrayList<>(skills);
		// the world names Runecrafting "Runecraft", as the client's Skill does
		out.sort(Comparator.comparingInt(s -> {
			int i = TAB.indexOf("Runecraft".equals(s.skill) ? "Runecrafting" : s.skill);
			return i >= 0 ? i : TAB.size();
		}));
		return out;
	}

	/** A skill's cell as RuneLite's hiscore panel has it: its icon and level, rank and XP on hover. */
	private JLabel cell(String skill, String level, String tip)
	{
		JLabel l = new JLabel(level);
		BufferedImage icon = skillIcon.apply(skill);
		if (icon != null)
		{
			l.setIcon(new ImageIcon(icon));
		}
		l.setFont(FontManager.getRunescapeSmallFont());
		l.setForeground(Color.WHITE);
		l.setToolTipText(tip);
		l.setBorder(new EmptyBorder(2, 4, 2, 4));
		l.setOpaque(true);
		l.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		return l;
	}

	private void section(String text)
	{
		JLabel l = new JShadowedLabel(text);
		l.setFont(FontManager.getRunescapeBoldFont());
		l.setForeground(GOLD);
		l.setBorder(new EmptyBorder(10, 0, 4, 0));
		put(l);
	}

	private void line(String left, String right, Color colour)
	{
		JPanel row = new JPanel(new BorderLayout(6, 0));
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		row.setBorder(new EmptyBorder(3, 6, 3, 6));
		JLabel l = new JLabel(left), r = new JLabel(right);
		l.setFont(FontManager.getRunescapeSmallFont());
		r.setFont(FontManager.getRunescapeSmallFont());
		l.setForeground(colour != null ? colour : Color.WHITE);
		r.setForeground(Color.LIGHT_GRAY);
		row.add(l, BorderLayout.CENTER);
		row.add(r, BorderLayout.EAST);
		put(row);
	}

	private void items(String heading, List<HiscoresProfile.Item> list, Images images)
	{
		if (list == null || list.isEmpty())
		{
			return;
		}
		JLabel h = new JLabel(heading);
		h.setFont(FontManager.getRunescapeSmallFont());
		h.setForeground(Color.LIGHT_GRAY);
		h.setBorder(new EmptyBorder(4, 0, 0, 0));
		put(h);
		JPanel grid = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 2));
		grid.setBackground(ColorScheme.DARK_GRAY_COLOR);
		for (HiscoresProfile.Item it : list)
		{
			JLabel icon = new JLabel();
			icon.setPreferredSize(new Dimension(36, 32));
			AsyncBufferedImage image = images.image(it);
			if (image != null)
			{
				image.addTo(icon);
			}
			icon.setToolTipText(it.name + (it.count > 1 ? " x " + NUMBER.format(it.count) : "") + (it.value > 0 ? ": " + NUMBER.format(it.value) + " gp" : ""));
			grid.add(icon);
		}
		// a FlowLayout reports one row's height: the grid says how many rows its icons fill at the panel's width
		int perRow = Math.max(1, (PluginPanel.PANEL_WIDTH - 20) / 38);
		grid.setPreferredSize(new Dimension(PluginPanel.PANEL_WIDTH - 20, 36 * ((list.size() + perRow - 1) / perRow) + 2));
		put(grid);
	}

	private void put(JComponent c)
	{
		c.setAlignmentX(LEFT_ALIGNMENT);
		c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
		body.add(c);
	}
}
