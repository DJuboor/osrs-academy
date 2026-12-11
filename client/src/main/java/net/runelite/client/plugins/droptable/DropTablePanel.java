package net.runelite.client.plugins.droptable;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.util.List;
import java.util.function.Consumer;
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
 * The drop table sidebar, in RuneLite's look: a search line for a monster's name, its name and level, then a row per
 * drop (the item's picture, its name, how many and how often, and its value each).
 */
class DropTablePanel extends PluginPanel
{
	private static final Color ALWAYS = new Color(0x4C, 0xC1, 0x5C);
	private static final Color GOLD = new Color(0xFF, 0xB8, 0x3F);

	private final IconTextField search = new IconTextField();
	private final JLabel title = new JShadowedLabel("Drop table");
	private final JLabel subtitle = new JLabel(" ");
	private final JPanel rows = new JPanel(new GridLayout(0, 1, 0, 2));

	/** A drop's picture, by name (filled in on the client thread). */
	interface Images
	{
		AsyncBufferedImage image(String name, String quantity);
	}

	DropTablePanel(Consumer<String> onSearch)
	{
		setBorder(new EmptyBorder(10, 10, 10, 10));
		setLayout(new BorderLayout(0, 8));
		setBackground(ColorScheme.DARK_GRAY_COLOR);

		search.setIcon(IconTextField.Icon.SEARCH);
		search.setPreferredSize(new Dimension(PluginPanel.PANEL_WIDTH - 20, 30));
		search.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		search.setHoverBackgroundColor(ColorScheme.DARK_GRAY_HOVER_COLOR);
		search.addActionListener(e -> onSearch.accept(search.getText()));

		title.setFont(FontManager.getRunescapeBoldFont());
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

		rows.setBackground(ColorScheme.DARK_GRAY_COLOR);
		add(top, BorderLayout.NORTH);
		add(rows, BorderLayout.CENTER);
	}

	/** Looking a name up (on the EDT). */
	void loading(String name)
	{
		search.setIcon(IconTextField.Icon.LOADING_DARKER);
		search.setText(name);
		title.setText(name);
		subtitle.setText("Looking up drops...");
		rows.removeAll();
		revalidate();
		repaint();
	}

	/** A message instead of a table: not found, nothing dropped, the wiki not reachable. */
	void message(String name, String text)
	{
		search.setIcon(IconTextField.Icon.SEARCH);
		title.setText(name);
		subtitle.setText(text);
		rows.removeAll();
		revalidate();
		repaint();
	}

	void show(DropTable table, int world, Images images)
	{
		search.setIcon(IconTextField.Icon.SEARCH);
		title.setText(table.getTitle() + (table.getLevel() > 0 ? " (level " + table.getLevel() + ")" : ""));
		subtitle.setText(table.getDrops().isEmpty() ? "Drops nothing in this world"
			: table.isWorldRates() ? "Rates on world " + rt4.AcademyHop.number(world) : "This variant's base rates");
		rows.removeAll();
		List<DropTable.Drop> drops = table.getDrops();
		for (DropTable.Drop drop : drops)
		{
			rows.add(row(drop, images));
		}
		revalidate();
		repaint();
	}

	private JPanel row(DropTable.Drop drop, Images images)
	{
		JPanel row = new JPanel(new BorderLayout(6, 0));
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		row.setBorder(new EmptyBorder(2, 4, 2, 6));

		JLabel icon = new JLabel();
		icon.setPreferredSize(new Dimension(36, 32));
		AsyncBufferedImage image = images.image(drop.getName(), drop.getQuantity());
		if (image != null)
		{
			image.addTo(icon);
		}

		JLabel name = new JLabel(drop.getName());
		name.setFont(FontManager.getRunescapeSmallFont());
		name.setForeground(Color.WHITE);
		JLabel detail = new JLabel(drop.getQuantity() + "  x  " + drop.getRate());
		detail.setFont(FontManager.getRunescapeSmallFont());
		detail.setForeground("always".equals(drop.getRate()) ? ALWAYS : Color.LIGHT_GRAY);
		JPanel text = new JPanel(new GridLayout(2, 1));
		text.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		text.add(name);
		text.add(detail);

		JLabel value = new JLabel(drop.getValue().isEmpty() ? "" : drop.getValue() + " gp");
		value.setFont(FontManager.getRunescapeSmallFont());
		value.setForeground(GOLD);
		value.setToolTipText("Value each");

		row.add(icon, BorderLayout.WEST);
		row.add(text, BorderLayout.CENTER);
		row.add(value, BorderLayout.EAST);
		row.setToolTipText(drop.getName() + ": " + drop.getQuantity() + " at " + drop.getRate());
		return row;
	}
}
