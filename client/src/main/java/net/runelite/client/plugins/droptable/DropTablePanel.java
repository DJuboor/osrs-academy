package net.runelite.client.plugins.droptable;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.IconTextField;
import net.runelite.client.ui.components.shadowlabel.JShadowedLabel;
import net.runelite.client.util.AsyncBufferedImage;

/**
 * The drop table sidebar, in RuneLite's look: a search line for a monster's name, its name and level, then a row per
 * drop (the item's picture, its name, how many and how often, and its value each), and a row per table the monster shares
 * with others, which a click opens on its items.
 */
class DropTablePanel extends PluginPanel
{
	private static final Color ALWAYS = new Color(0x4C, 0xC1, 0x5C);
	private static final Color GOLD = new Color(0xFF, 0xB8, 0x3F);

	private final IconTextField search = new IconTextField();
	private final JLabel title = new JShadowedLabel("Drop table");
	private final JLabel subtitle = new JLabel(" ");
	private final JPanel rows = new JPanel(new DynamicGridLayout(0, 1, 0, 2));
	private final Set<String> open = new HashSet<>(); // the shared tables shown with their items, by name, from one monster to the next

	/** A drop's picture (filled in on the client thread). */
	interface Images
	{
		AsyncBufferedImage image(DropTable.Drop drop);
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
		subtitle.setText(table.note(rt4.AcademyHop.number(world)));
		rows.removeAll();
		List<DropTable.Drop> drops = table.getDrops();
		for (DropTable.Drop drop : drops)
		{
			rows.add(row(drop, null, images));
		}
		for (DropTable.Shared shared : table.getShared())
		{
			if (shared.getDrops().isEmpty())
			{
				rows.add(row(shared.getDrop(), shared.getRing(), images)); // a clue scroll
				continue;
			}
			rows.add(heading(shared, () -> show(table, world, images)));
			if (open.contains(shared.getDrop().getName()))
			{
				for (DropTable.SharedDrop d : shared.getDrops())
				{
					JPanel row = row(d.getDrop(), d.getRing(), images);
					row.setBorder(new CompoundBorder(new MatteBorder(0, 2, 0, 0, ColorScheme.BRAND_ORANGE), row.getBorder()));
					rows.add(row);
				}
			}
		}
		revalidate();
		repaint();
	}

	/** A shared table's row: how often a kill gives something from it; a click shows or hides its items. */
	private JPanel heading(DropTable.Shared shared, Runnable redraw)
	{
		String name = shared.getDrop().getName();
		boolean shown = open.contains(name);
		JPanel row = new JPanel(new BorderLayout(6, 0));
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		row.setBorder(new EmptyBorder(4, 6, 4, 6));
		row.add(lines(line(name, ColorScheme.BRAND_ORANGE), line("Any item: " + DropTable.percent(shared.getDrop().getRate()), Color.LIGHT_GRAY),
			ring(shared.getRing())), BorderLayout.CENTER);
		row.add(line(shown ? "Hide" : "Show " + shared.getDrops().size(), GOLD), BorderLayout.EAST);
		row.setToolTipText("<html>" + name + ": rolled " + DropTable.oneIn(shared.getRolled()) + ", gives an item " + DropTable.oneIn(shared.getDrop().getRate())
			+ (shared.getRing().isEmpty() ? "" : "<br>With a ring of wealth: " + DropTable.oneIn(shared.getRing())) + "</html>");
		row.setCursor(new Cursor(Cursor.HAND_CURSOR));
		row.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				if (!open.remove(name))
				{
					open.add(name);
				}
				redraw.run();
			}
		});
		return row;
	}

	private static JLabel line(String text, Color colour)
	{
		JLabel label = new JLabel(text);
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(colour);
		return label;
	}

	/** The line of a chance with a ring of wealth on, or null where the ring counts nothing. */
	private static JLabel ring(String rate)
	{
		return rate == null || rate.isEmpty() ? null : line("Ring of wealth: " + DropTable.percent(rate), Color.GRAY);
	}

	private static JPanel lines(JComponent... lines)
	{
		JPanel text = new JPanel(new GridLayout(0, 1));
		text.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		for (JComponent l : lines)
		{
			if (l != null)
			{
				text.add(l);
			}
		}
		return text;
	}

	private JPanel row(DropTable.Drop drop, String ring, Images images)
	{
		JPanel row = new JPanel(new BorderLayout(6, 0));
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		row.setBorder(new EmptyBorder(2, 4, 2, 6));

		JLabel icon = new JLabel();
		icon.setPreferredSize(new Dimension(36, 32));
		AsyncBufferedImage image = images.image(drop);
		if (image != null)
		{
			image.addTo(icon);
		}

		boolean ringed = ring != null && !ring.isEmpty();
		JLabel value = line(drop.getValue().isEmpty() ? "" : drop.getValue() + " gp", GOLD);
		value.setToolTipText("Value each");
		JComponent name = line(drop.getName(), Color.WHITE);
		if (ringed) // the value beside the name, so the chances have the row's whole width
		{
			JPanel top = new JPanel(new BorderLayout(6, 0));
			top.setBackground(ColorScheme.DARKER_GRAY_COLOR);
			top.add(name, BorderLayout.CENTER);
			top.add(value, BorderLayout.EAST);
			name = top;
		}
		JPanel text = lines(name,
			line(drop.getQuantity() + "  x  " + DropTable.percent(drop.getRate()), "always".equals(drop.getRate()) ? ALWAYS : Color.LIGHT_GRAY), ring(ring));

		row.add(icon, BorderLayout.WEST);
		row.add(text, BorderLayout.CENTER);
		if (!ringed)
		{
			row.add(value, BorderLayout.EAST);
		}
		row.setToolTipText(drop.getName() + ": " + drop.getQuantity() + ", " + DropTable.oneIn(drop.getRate())
			+ (!ringed ? "" : " (" + DropTable.oneIn(ring) + " with a ring of wealth)"));
		return row;
	}
}
