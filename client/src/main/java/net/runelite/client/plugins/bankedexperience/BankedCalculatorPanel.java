/*
 * Copyright (c) 2019, TheStonedTurtle <https://github.com/TheStonedTurtle>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.plugins.bankedexperience;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.event.ItemEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.text.DecimalFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.ListCellRenderer;
import javax.swing.SwingConstants;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import net.runelite.api.Constants;
import net.runelite.api.Experience;
import net.runelite.api.Skill;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.FlatTextField;
import net.runelite.client.ui.components.shadowlabel.JShadowedLabel;
import net.runelite.client.util.AsyncBufferedImage;

/**
 * academy: the hub plugin's panel (BankedCalculatorPanel, BankedCalculator, ModifyPanel, SelectionGrid and SecondaryGrid)
 * in one: the skill, the level the bank takes it to, the chosen item with what to make of it, every item, and the
 * secondaries. Built again whenever the bank or a choice changes.
 */
class BankedCalculatorPanel extends PluginPanel
{
	static final DecimalFormat XP_FORMAT_COMMA = new DecimalFormat("#,###.#");
	private static final int ITEMS_PER_ROW = 5;
	private static final int TARGET = 4; // the one box typed in: the others say what the bank comes to
	private static final Color SELECTED_BACKGROUND = new Color(0, 70, 0);
	private static final Color SELECTED_HOVER_BACKGROUND = new Color(0, 100, 0);
	private static final Color IGNORED_BACKGROUND = new Color(90, 0, 0);
	private static final Color IGNORED_HOVER_BACKGROUND = new Color(120, 0, 0);

	private final BankedExperiencePlugin plugin;
	private final ItemManager itemManager;
	private final JPanel calculator = new JPanel(new DynamicGridLayout(0, 1, 0, 5));
	private final FlatTextField[] fields = new FlatTextField[5];
	private final JLabel goal = new JLabel();
	private int selected = -1; // the chosen item's id
	private int endXp; // what the bank takes the skill to

	/** An entry of a drop-down: its picture, its text and what it stands for. */
	private static final class Entry<T>
	{
		private final ImageIcon icon;
		private final String text;
		private final T data;

		private Entry(ImageIcon icon, String text, T data)
		{
			this.icon = icon;
			this.text = text;
			this.data = data;
		}
	}

	BankedCalculatorPanel(BankedExperiencePlugin plugin, ItemManager itemManager, SkillIconManager skillIconManager)
	{
		this.plugin = plugin;
		this.itemManager = itemManager;
		setBorder(new EmptyBorder(10, 10, 10, 10));
		setLayout(new DynamicGridLayout(0, 1, 0, 0));

		JComboBox<Entry<Skill>> dropdown = dropdown("Select a Skill...");
		dropdown.setMaximumRowCount(BankedExperiencePlugin.SKILLS.length);
		for (Skill skill : BankedExperiencePlugin.SKILLS)
		{
			dropdown.addItem(new Entry<>(new ImageIcon(skillIconManager.getSkillImage(skill, true)), skill.getName(), skill));
		}
		dropdown.setSelectedIndex(-1);
		onSelected(dropdown, skill ->
		{
			selected = -1;
			fields[TARGET].setText("");
			plugin.open(skill);
		});
		add(dropdown);

		JPanel inputs = new JPanel(new GridLayout(3, 2, 7, 7));
		inputs.setBorder(new EmptyBorder(15, 0, 15, 0));
		String[] names = {"Current Level", "Current Experience", "Level Banked", "Ending Experience", "Target Level"};
		for (int i = 0; i < names.length; i++)
		{
			fields[i] = new FlatTextField();
			fields[i].setEditable(i == TARGET);
			fields[i].setBackground(ColorScheme.DARKER_GRAY_COLOR);
			fields[i].setBorder(new EmptyBorder(5, 7, 5, 7));
			JLabel label = new JLabel(names[i]);
			label.setFont(FontManager.getRunescapeSmallFont());
			label.setBorder(new EmptyBorder(0, 0, 4, 0));
			label.setForeground(Color.WHITE);
			JPanel container = new JPanel(new BorderLayout());
			container.add(label, BorderLayout.NORTH);
			container.add(fields[i], BorderLayout.CENTER);
			inputs.add(container);
		}
		fields[TARGET].selectOnEntry();
		fields[TARGET].addKeyListener(new KeyAdapter()
		{
			@Override
			public void keyReleased(KeyEvent e)
			{
				goal.setText(goal(fields[TARGET].getText(), endXp));
			}
		});
		add(inputs);
		add(calculator);
	}

	/** On the EDT: the calculator for the plugin's skill as things are now. */
	void rebuild()
	{
		calculator.removeAll();
		if (plugin.getSkill() != null)
		{
			String message = plugin.message();
			BankedXp banked = message == null ? plugin.banked() : null;
			int xp = plugin.xp();
			double total = banked == null ? 0 : banked.total();
			endXp = BankedExperiencePlugin.endXp(xp, total);
			int endLevel = Experience.getLevelForXp(endXp);
			int[] values = {plugin.level(), xp, endLevel, endXp};
			for (int i = 0; i < values.length; i++)
			{
				fields[i].setText(String.valueOf(values[i]));
			}
			if (message != null)
			{
				calculator.add(new JLabel("<html><center>" + message + "</center></html>", SwingConstants.CENTER));
			}
			else
			{
				calculator.add(new JLabel("Total Banked: " + XP_FORMAT_COMMA.format(total) + "xp"));
				goal.setText(goal(fields[TARGET].getText(), endXp));
				calculator.add(goal);
				items(banked);
				secondaries(banked);
			}
		}
		revalidate();
		repaint();
	}

	/** What is left to the level typed once the bank is used up; to the next level while none is. */
	static String goal(String typed, int endXp)
	{
		int endLevel = Experience.getLevelForXp(endXp);
		String digits = typed.replaceAll("\\D", "");
		int level = digits.isEmpty() ? endLevel + 1 : digits.length() > 3 ? Experience.MAX_VIRT_LEVEL : Math.max(1, Math.min(Experience.MAX_VIRT_LEVEL, Integer.parseInt(digits)));
		return level > Experience.MAX_VIRT_LEVEL ? " "
			: level <= endLevel ? "Your bank reaches level " + level
			: "Level " + level + " requires: " + XP_FORMAT_COMMA.format(Experience.getXpForLevel(level) - endXp) + "xp";
	}

	private void items(BankedXp banked)
	{
		List<BankedXp.Item> items = banked.shown();
		BankedXp.Item shown = items.stream().filter(i -> i.id == selected).findFirst().orElse(items.get(0));
		selected = shown.id;
		calculator.add(details(banked, shown));

		JPanel grid = grid();
		for (BankedXp.Item item : items)
		{
			BankedXp.Use use = banked.chosen(item);
			boolean ignored = banked.ignored(item);
			JLabel cell = cell(item.id, banked.amount(item));
			cell.setToolTipText("<html>" + item.name
				+ (use == null ? "<br/>Unusable at current level"
				: "<br/>Activity: " + use.name + "<br/>Xp/Action: " + XP_FORMAT_COMMA.format(use.xp) + "<br/>Total Xp: " + XP_FORMAT_COMMA.format(banked.xp(item))) + "</html>");
			Color plain = ignored ? IGNORED_BACKGROUND : item == shown ? SELECTED_BACKGROUND : ColorScheme.DARKER_GRAY_COLOR;
			Color hover = ignored ? IGNORED_HOVER_BACKGROUND : item == shown ? SELECTED_HOVER_BACKGROUND : ColorScheme.DARKER_GRAY_HOVER_COLOR;
			cell.setBackground(plain);
			cell.addMouseListener(new MouseAdapter()
			{
				@Override
				public void mousePressed(MouseEvent e)
				{
					if (e.getButton() == MouseEvent.BUTTON1)
					{
						selected = item.id;
						rebuild();
					}
				}

				@Override
				public void mouseEntered(MouseEvent e)
				{
					cell.setBackground(hover);
				}

				@Override
				public void mouseExited(MouseEvent e)
				{
					cell.setBackground(plain);
				}
			});
			JPopupMenu menu = new JPopupMenu();
			menu.setBorder(new EmptyBorder(5, 5, 5, 5));
			menuItem(menu, ignored ? "Include Item" : "Ignore Item", () -> plugin.ignore(item, !ignored));
			menuItem(menu, "Include All Items", () -> items.forEach(i -> plugin.ignore(i, false)));
			menuItem(menu, "Ignore All Items", () -> items.forEach(i -> plugin.ignore(i, true)));
			cell.setComponentPopupMenu(menu);
			grid.add(cell);
		}
		calculator.add(grid);
	}

	private static void menuItem(JPopupMenu menu, String text, Runnable action)
	{
		JMenuItem item = new JMenuItem(text);
		item.addActionListener(e -> action.run());
		menu.add(item);
	}

	/** The chosen item: its count's XP, what to make of it, and what that comes to. */
	private JPanel details(BankedXp banked, BankedXp.Item item)
	{
		BankedXp.Use use = banked.chosen(item);
		JPanel out = new JPanel(new DynamicGridLayout(0, 1, 0, 0));
		out.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		out.setBorder(new EmptyBorder(3, 0, 3, 0));
		out.add(row(item.id, banked.amount(item), item.name, XP_FORMAT_COMMA.format(banked.xp(item)) + "xp"));
		if (use == null)
		{
			out.add(heading("Unusable at current level"));
			return out;
		}
		out.add(heading(plugin.getSkill() == Skill.PRAYER ? "Activity for all bones:" : "Activity:"));
		List<BankedXp.Use> uses = banked.uses(item);
		if (uses.size() == 1)
		{
			out.add(row(use.makes == null ? item.id : use.makes.id, use.makes == null ? 1 : use.makes.amount, use.name, XP_FORMAT_COMMA.format(use.xp) + "xp"));
		}
		else
		{
			JComboBox<Entry<BankedXp.Use>> dropdown = dropdown("");
			dropdown.setPreferredSize(new Dimension(PANEL_WIDTH - 25, 40));
			for (BankedXp.Use u : uses)
			{
				AsyncBufferedImage image = itemManager.getImage(u.makes == null ? item.id : u.makes.id, u.makes == null ? 1 : u.makes.amount, u.makes != null && u.makes.amount > 1);
				Entry<BankedXp.Use> entry = new Entry<>(new ImageIcon(image), u.name + " (" + XP_FORMAT_COMMA.format(u.xp) + "xp)", u);
				image.onLoaded(dropdown::repaint);
				dropdown.addItem(entry);
				if (u == use)
				{
					dropdown.setSelectedItem(entry);
				}
			}
			onSelected(dropdown, u -> plugin.pick(item, u));
			out.add(dropdown);
		}
		if (use.makes != null && (use.makes.amount != 1 || use.take != 1))
		{
			int made = banked.amount(item) / use.take * use.makes.amount;
			out.add(heading("Outputs:"));
			out.add(row(use.makes.id, made, use.makes.name, "from " + use.take + " x " + item.name + " each"));
		}
		return out;
	}

	private void secondaries(BankedXp banked)
	{
		Map<Integer, BankedXp.Need> needs = banked.secondaries();
		if (needs.isEmpty())
		{
			return;
		}
		JLabel header = new JLabel("Secondaries");
		header.setForeground(ColorScheme.BRAND_ORANGE);
		header.setFont(FontManager.getRunescapeBoldFont());
		header.setToolTipText("Shows a breakdown of how many secondaries are required for all enabled activities");
		header.setBorder(new CompoundBorder(new MatteBorder(0, 0, 1, 0, ColorScheme.MEDIUM_GRAY_COLOR), new EmptyBorder(5, 0, 3, 0)));
		calculator.add(header);
		JPanel grid = grid();
		needs.forEach((id, need) ->
		{
			int result = need.banked - need.needed;
			JLabel cell = cell(id, need.needed);
			cell.setBackground(result >= 0 ? SELECTED_BACKGROUND : IGNORED_BACKGROUND);
			cell.setToolTipText("<html>" + need.name + "<br/>Banked: " + XP_FORMAT_COMMA.format(need.banked) + "<br/>Needed: " + XP_FORMAT_COMMA.format(need.needed)
				+ "<br/>Result: " + (result > 0 ? "+" : "") + XP_FORMAT_COMMA.format(result) + "</html>");
			grid.add(cell);
		});
		calculator.add(grid);
	}

	private static JPanel grid()
	{
		return new JPanel(new GridLayout(0, ITEMS_PER_ROW, 1, 1));
	}

	private JLabel cell(int id, int amount)
	{
		JLabel cell = new JLabel();
		cell.setOpaque(true);
		cell.setBorder(BorderFactory.createEmptyBorder(5, 0, 2, 0));
		cell.setHorizontalAlignment(SwingConstants.CENTER);
		itemManager.getImage(id, amount, amount > 1).addTo(cell);
		return cell;
	}

	private static JLabel heading(String text)
	{
		JLabel label = new JLabel(text, SwingConstants.CENTER);
		label.setBorder(new EmptyBorder(3, 0, 3, 0));
		return label;
	}

	/** An item's picture with its name over a value. */
	private JPanel row(int id, int amount, String name, String value)
	{
		JLabel image = new JLabel();
		image.setPreferredSize(new Dimension(Constants.ITEM_SPRITE_WIDTH + 12, Constants.ITEM_SPRITE_HEIGHT));
		image.setHorizontalAlignment(SwingConstants.CENTER);
		image.setBorder(new EmptyBorder(0, 8, 0, 0));
		itemManager.getImage(id, amount, amount > 1).addTo(image);

		JShadowedLabel nameLabel = new JShadowedLabel(name);
		nameLabel.setForeground(Color.WHITE);
		nameLabel.setVerticalAlignment(SwingConstants.BOTTOM);
		JShadowedLabel valueLabel = new JShadowedLabel(value);
		valueLabel.setFont(FontManager.getRunescapeSmallFont());
		valueLabel.setVerticalAlignment(SwingConstants.TOP);
		JPanel text = new JPanel(new GridLayout(2, 1));
		text.setBorder(new EmptyBorder(0, 5, 0, 0));
		text.setOpaque(false);
		text.add(nameLabel);
		text.add(valueLabel);

		JPanel out = new JPanel(new BorderLayout());
		out.setOpaque(false);
		out.setBorder(new EmptyBorder(5, 0, 5, 0));
		out.add(image, BorderLayout.LINE_START);
		out.add(text, BorderLayout.CENTER);
		return out;
	}

	private static <T> JComboBox<Entry<T>> dropdown(String none)
	{
		JComboBox<Entry<T>> out = new JComboBox<>();
		out.setFocusable(false); // To prevent an annoying "focus paint" effect
		out.setForeground(Color.WHITE);
		JLabel label = new JLabel();
		label.setOpaque(true);
		label.setBorder(new EmptyBorder(5, 5, 5, 0));
		out.setRenderer(new ListCellRenderer<Entry<T>>()
		{
			@Override
			public Component getListCellRendererComponent(JList<? extends Entry<T>> list, Entry<T> entry, int index, boolean isSelected, boolean cellHasFocus)
			{
				label.setBackground(isSelected ? ColorScheme.DARK_GRAY_COLOR : list.getBackground());
				label.setForeground(isSelected ? Color.WHITE : ColorScheme.LIGHT_GRAY_COLOR);
				label.setText(entry == null ? none : entry.text);
				label.setIcon(entry == null ? null : entry.icon);
				return label;
			}
		});
		return out;
	}

	@SuppressWarnings("unchecked")
	private static <T> void onSelected(JComboBox<Entry<T>> dropdown, Consumer<T> to)
	{
		dropdown.addItemListener(e ->
		{
			if (e.getStateChange() == ItemEvent.SELECTED)
			{
				to.accept(((Entry<T>) e.getItem()).data);
			}
		});
	}
}
