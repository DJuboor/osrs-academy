package net.runelite.client.plugins.questhelper;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicButtonUI;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.SwingUtil;

/**
 * academy: Quest Helper's QuestOverviewPanel on the world's answer for one quest: the name bar with its close button,
 * the overview (general requirements, item requirements, recommended items, notes) and the steps as collapsible
 * sections, the current one in Quest Helper's orange. The world sends the current step, the optional steps passed by and
 * the steps still to come (not the guide's section names), so those are the sections.
 */
class QuestOverviewPanel extends JPanel
{
	// Quest Helper's pass and fail colours; an item the bank makes up is yellow (this port's, Quest Helper's is white)
	static final Color PASS = Color.GREEN, FAIL = Color.RED, BANK = new Color(255, 200, 0);
	private static final Color HEADER = ColorScheme.DARKER_GRAY_COLOR.darker();
	private static final ImageIcon CLOSE_ICON = new ImageIcon(ImageUtil.loadImageResource(QuestOverviewPanel.class, "close.png"));
	private static final ImageIcon INFO_ICON = new ImageIcon(ImageUtil.loadImageResource(QuestOverviewPanel.class, "info_icon.png"));

	private final Runnable close;
	/** Sections the player opened or closed by hand (by title), until another quest is chosen. */
	private final Map<String, Boolean> collapsed = new HashMap<>();
	private String quest;

	QuestOverviewPanel(Runnable close)
	{
		this.close = close;
		setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
		setBorder(new EmptyBorder(6, 6, 6, 6));
	}

	@Override
	public Dimension getPreferredSize()
	{
		return new Dimension(QuestHelperPanel.PANEL_WIDTH, super.getPreferredSize().height);
	}

	/** The quest's view from the world's answer (null: not read yet, with why). */
	@SuppressWarnings("unchecked")
	void show(String name, Map<String, Object> h, String waiting)
	{
		if (!name.equals(quest))
		{
			quest = name;
			collapsed.clear();
		}
		removeAll();
		add(nameBar(name, h));
		if (h == null)
		{
			JPanel intro = group();
			intro.add(text(waiting, Color.GRAY));
			add(intro);
			return;
		}
		JPanel intro = group();
		Map<String, Object> req = (Map<String, Object>) h.get("requirements");
		if (req != null)
		{
			List<Row> general = general(req);
			if (!general.isEmpty())
			{
				intro.add(requirements("General requirements:", general, false));
			}
			if (!"done".equals(h.get("state"))) // the world leaves a finished quest's items out
			{
				intro.add(requirements("Item requirements:", items((List<Map<String, Object>>) req.get("items")), true));
				intro.add(requirements("Recommended items:", items((List<Map<String, Object>>) req.get("recommended")), true));
			}
		}
		String notes = notes(h);
		if (!notes.isEmpty())
		{
			intro.add(requirements("Notes:", List.of(new Row(notes, Color.GRAY, null, false)), false));
		}
		if (intro.getComponentCount() > 0)
		{
			add(intro);
		}
		for (Section s : sections(h))
		{
			add(section(s));
		}
	}

	private JPanel nameBar(String name, Map<String, Object> h)
	{
		JPanel bar = new JPanel(new BorderLayout());
		bar.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		bar.setPreferredSize(new Dimension(0, 30));
		bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
		bar.setBorder(new EmptyBorder(5, 5, 5, 10));
		JLabel title = new JLabel(name);
		title.putClientProperty("html.disable", Boolean.TRUE);
		title.setForeground(Color.WHITE);
		if (h != null && Boolean.TRUE.equals(h.get("verified")))
		{
			title.setToolTipText("This guide has been walked through on this world");
		}
		bar.add(title, BorderLayout.WEST);
		JButton closeBtn = new JButton();
		SwingUtil.removeButtonDecorations(closeBtn);
		closeBtn.setIcon(CLOSE_ICON);
		closeBtn.setToolTipText("Close helper");
		closeBtn.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		closeBtn.setUI(new BasicButtonUI());
		closeBtn.addActionListener(e -> close.run());
		bar.add(closeBtn, BorderLayout.EAST);
		bar.setAlignmentX(LEFT_ALIGNMENT);
		return bar;
	}

	/** The overview's box: a 5px gap above it, its sections on the darker grey. */
	private static JPanel group()
	{
		JPanel p = new JPanel();
		p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
		p.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		p.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(5, 0, 0, 0, ColorScheme.DARK_GRAY_COLOR),
			BorderFactory.createEmptyBorder(5, 5, 5, 5)));
		p.setAlignmentX(LEFT_ALIGNMENT);
		return p;
	}

	/** Quest Helper's QuestRequirementsPanel: a white header, then a row per requirement in its colour (info icon: its tooltip). */
	private static JPanel requirements(String header, List<Row> rows, boolean noneIfEmpty)
	{
		JPanel p = new JPanel(new BorderLayout());
		p.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		p.setBorder(new EmptyBorder(0, 0, 10, 0));
		JPanel head = new JPanel(new BorderLayout());
		head.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		head.setBorder(new EmptyBorder(5, 5, 5, 5));
		head.add(text(header, Color.WHITE), BorderLayout.NORTH);
		p.add(head, BorderLayout.NORTH);
		JPanel list = new JPanel(new GridLayout(0, 1, 0, 1));
		list.setOpaque(false);
		list.setBorder(new EmptyBorder(5, 5, 5, 5));
		if (rows.isEmpty() && noneIfEmpty)
		{
			list.add(text("None", Color.GRAY));
		}
		for (Row r : rows)
		{
			JPanel row = new JPanel(new BorderLayout());
			row.setOpaque(false);
			JTextArea label = text(r.text, r.colour);
			label.setToolTipText(r.tip);
			row.add(label, BorderLayout.CENTER);
			if (r.info)
			{
				JButton info = new JButton(INFO_ICON);
				info.setToolTipText(r.tip);
				info.setBorderPainted(false);
				info.setFocusPainted(false);
				info.setContentAreaFilled(false);
				info.setMargin(new Insets(0, 0, 0, 0));
				info.setPreferredSize(new Dimension(15, 15));
				JPanel east = new JPanel(new BorderLayout());
				east.setOpaque(false);
				east.add(info, BorderLayout.NORTH);
				row.add(east, BorderLayout.EAST);
			}
			list.add(row);
		}
		p.add(list, BorderLayout.CENTER);
		p.setAlignmentX(LEFT_ALIGNMENT);
		return p;
	}

	/** Quest Helper's QuestStepPanel: a header (orange while it holds the current step) over the steps, click to fold. */
	private JPanel section(Section s)
	{
		JPanel panel = new JPanel(new BorderLayout(0, 1));
		panel.setBorder(new EmptyBorder(5, 0, 0, 0));
		panel.setOpaque(false);
		panel.setAlignmentX(LEFT_ALIGNMENT);
		boolean active = s.current >= 0;

		JPanel header = new JPanel(new BorderLayout());
		header.setBorder(new EmptyBorder(7, 12, 3, 7));
		header.setBackground(active ? ColorScheme.BRAND_ORANGE : HEADER);
		JLabel title = new JLabel(s.title);
		title.putClientProperty("html.disable", Boolean.TRUE);
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(active ? Color.BLACK : Color.WHITE);
		header.add(title, BorderLayout.CENTER);
		panel.add(header, BorderLayout.NORTH);

		JPanel body = new JPanel(new BorderLayout());
		body.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		body.setBorder(new EmptyBorder(10, 5, 10, 5));
		if (!s.items.isEmpty())
		{
			body.add(requirements("Bring the following items:", items(s.items), false), BorderLayout.NORTH);
		}
		JPanel steps = new JPanel();
		steps.setLayout(new BoxLayout(steps, BoxLayout.Y_AXIS));
		steps.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		for (int i = 0; i < s.rows.size(); i++)
		{
			JTextArea step = text(s.rows.get(i), i == s.current ? ColorScheme.BRAND_ORANGE : Color.LIGHT_GRAY);
			step.setOpaque(true);
			step.setBackground(ColorScheme.DARKER_GRAY_COLOR);
			step.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createMatteBorder(1, 0, 1, 0, ColorScheme.DARK_GRAY_COLOR.brighter()),
				BorderFactory.createEmptyBorder(5, 5, 10, 0)));
			step.setAlignmentX(LEFT_ALIGNMENT);
			steps.add(step);
		}
		body.add(steps, BorderLayout.SOUTH);
		panel.add(body, BorderLayout.CENTER);

		boolean fold = collapsed.getOrDefault(s.title, !active && !s.open);
		body.setVisible(!fold);
		if (fold)
		{
			title.setForeground(title.getForeground().darker());
		}
		MouseAdapter toggle = new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				if (e.getButton() != MouseEvent.BUTTON1)
				{
					return;
				}
				boolean nowFolded = body.isVisible();
				body.setVisible(!nowFolded);
				collapsed.put(s.title, nowFolded);
				title.setForeground(nowFolded ? title.getForeground().darker() : title.getForeground().brighter());
				revalidate();
				repaint();
			}
		};
		header.addMouseListener(toggle);
		return panel;
	}

	/** Quest Helper's JGenerator.makeJTextArea: wrapping, see-through, not editable. */
	static JTextArea text(String s, Color colour)
	{
		JTextArea t = new JTextArea(s);
		t.setLineWrap(true);
		t.setWrapStyleWord(true);
		t.setOpaque(false);
		t.setEditable(false);
		t.setFocusable(false);
		t.setBorder(new EmptyBorder(0, 0, 0, 0));
		t.setForeground(colour);
		t.setAlignmentX(Component.LEFT_ALIGNMENT);
		return t;
	}

	// ---- the world's answer, as Quest Helper's rows and sections ----

	static final class Row
	{
		final String text;
		final Color colour;
		final String tip;
		final boolean info;

		Row(String text, Color colour, String tip, boolean info)
		{
			this.text = text;
			this.colour = colour;
			this.tip = tip;
			this.info = info;
		}
	}

	static final class Section
	{
		final String title;
		final List<String> rows;
		final int current; // the highlighted row, -1: none
		final List<Map<String, Object>> items;
		final boolean open; // shown open though nothing in it is current

		Section(String title, List<String> rows, int current, List<Map<String, Object>> items, boolean open)
		{
			this.title = title;
			this.rows = rows;
			this.current = current;
			this.items = items;
			this.open = open;
		}
	}

	/** Quest points, then the quests, then the skills (Quest Helper's aggregated order), each green when met. */
	@SuppressWarnings("unchecked")
	static List<Row> general(Map<String, Object> req)
	{
		List<Row> out = new ArrayList<>();
		Map<String, Object> qp = (Map<String, Object>) req.get("questPoints");
		if (qp != null)
		{
			out.add(new Row(count(qp.get("need")) + " Quest Points", Boolean.TRUE.equals(qp.get("ok")) ? PASS : FAIL, "You have " + count(qp.get("have")), false));
		}
		for (Map<String, Object> q : (List<Map<String, Object>>) req.getOrDefault("quests", List.of()))
		{
			boolean started = "started".equals(q.get("need")); // it only has to be under way
			out.add(new Row((started ? "Started " : "Finished ") + q.get("quest"), started ? Boolean.TRUE.equals(q.get("ok")) ? PASS : FAIL
				: "done".equals(q.get("state")) ? PASS : FAIL, null, false));
		}
		for (Map<String, Object> s : (List<Map<String, Object>>) req.getOrDefault("skills", List.of()))
		{
			out.add(new Row(count(s.get("level")) + " " + s.get("skill"), Boolean.TRUE.equals(s.get("ok")) ? PASS : FAIL, "You have " + count(s.get("have")), false));
		}
		return out;
	}

	static List<Row> items(List<Map<String, Object>> items)
	{
		List<Row> out = new ArrayList<>();
		if (items == null)
		{
			return out;
		}
		for (Map<String, Object> item : items)
		{
			String status = status(item);
			Color colour = "carried".equals(status) ? PASS : "bank".equals(status) ? BANK : FAIL;
			out.add(new Row(itemText(item), colour, itemTip(item), item.get("note") != null || item.get("from") != null));
		}
		return out;
	}

	/**
	 * What of the world's answer the panel shows: all but the targets and their distances, which change as the player
	 * walks (the overlays use them). The panel is drawn again only when this changes: drawn every second while walking,
	 * it jumped back to the top and flickered.
	 */
	@SuppressWarnings("unchecked")
	static Object shownPart(Object answer)
	{
		if (answer instanceof Map)
		{
			Map<String, Object> out = new java.util.LinkedHashMap<>();
			for (Map.Entry<String, Object> e : ((Map<String, Object>) answer).entrySet())
			{
				if (!"distance".equals(e.getKey()) && !"target".equals(e.getKey()))
				{
					out.put(e.getKey(), shownPart(e.getValue()));
				}
			}
			return out;
		}
		if (answer instanceof List)
		{
			List<Object> out = new ArrayList<>();
			for (Object o : (List<Object>) answer)
			{
				out.add(shownPart(o));
			}
			return out;
		}
		return answer;
	}

	/**
	 * The guide's notes for the player. The guide's "differences" (how this world's quest differs from the wiki's, and
	 * what the guide can't see) are the guide author's and the co-pilot's, not the player's: not shown.
	 */
	@SuppressWarnings("unchecked")
	static String notes(Map<String, Object> h)
	{
		Map<String, Object> req = (Map<String, Object>) h.get("requirements");
		return req != null && req.get("notes") != null ? String.valueOf(req.get("notes")) : "";
	}

	/**
	 * The step sections: the current step (its items, the route leg under way, its note and dialogue), the optional steps
	 * passed by, and the steps still to come; a quest without a guide gets its journal, a finished one a line saying so.
	 */
	@SuppressWarnings("unchecked")
	static List<Section> sections(Map<String, Object> h)
	{
		List<Section> out = new ArrayList<>();
		Map<String, Object> step = (Map<String, Object>) h.get("step");
		if (step != null)
		{
			List<String> rows = new ArrayList<>();
			StringBuilder text = new StringBuilder(String.valueOf(step.get("text")));
			Map<String, Object> next = (Map<String, Object>) step.get("next");
			if (next != null && next.get("text") != null)
			{
				text.append("\n\nOn the way (").append(count(next.get("leg"))).append(" of ").append(count(next.get("of"))).append("): ").append(next.get("text"));
			}
			for (Object note : new Object[] {next == null ? null : next.get("note"), step.get("note"), step.get("approximate")})
			{
				if (note != null)
				{
					text.append("\n\n").append(note);
				}
			}
			Object dialogue = next != null && next.get("dialogue") != null ? next.get("dialogue") : step.get("dialogue");
			if (dialogue instanceof List && !((List<?>) dialogue).isEmpty())
			{
				text.append("\n\nChat options:");
				for (Object d : (List<?>) dialogue)
				{
					text.append("\n- ").append(d);
				}
			}
			rows.add(text.toString());
			List<Map<String, Object>> items = (List<Map<String, Object>>) step.get("items");
			out.add(new Section("Step " + count(step.get("n")) + " of " + count(step.get("of")), rows, 0, items == null ? List.of() : items, true));
		}
		else
		{
			boolean done = "done".equals(h.get("state"));
			String journal = String.valueOf(h.getOrDefault("journal", ""));
			List<String> rows = new ArrayList<>();
			if (done)
			{
				rows.add("You have completed this quest."); // a finished quest's journal is its whole log
			}
			else if (!journal.isEmpty())
			{
				rows.add(journal);
			}
			if (!done && h.get("note") != null)
			{
				rows.add(capital(String.valueOf(h.get("note"))) + ".");
			}
			out.add(new Section(done ? "Quest complete" : "Quest journal", rows.isEmpty() ? List.of("Not started.") : rows, -1, List.of(), true));
		}
		List<String> optional = lines((List<Object>) h.get("optional"));
		if (!optional.isEmpty())
		{
			out.add(new Section("Optional steps", optional, -1, List.of(), false));
		}
		List<String> later = lines((List<Object>) h.get("remaining"));
		if (!later.isEmpty())
		{
			out.add(new Section("Later steps", later, -1, List.of(), false));
		}
		return out;
	}

	/** The world's step lines end " @ <target> x,y,z" (for the agents): the panel shows the step. */
	private static List<String> lines(List<Object> lines)
	{
		List<String> out = new ArrayList<>();
		if (lines != null)
		{
			for (Object l : lines)
			{
				out.add(String.valueOf(l).replaceAll(" @ [^@]*$", ""));
			}
		}
		return out;
	}

	/** carried, bank or missing: the world's own word, else worked out from its counts (a world from before it sent one). */
	static String status(Map<String, Object> item)
	{
		if (item.get("status") instanceof String)
		{
			return (String) item.get("status");
		}
		int need = count(item.get("need")), have = count(item.get("have")), bank = count(item.get("bank"));
		return have >= need ? "carried" : have + bank >= need ? "bank" : "missing";
	}

	/** Quest Helper's ItemRequirement text: "N x item" (the count when over one). */
	static String itemText(Map<String, Object> item)
	{
		int need = count(item.get("need"));
		StringBuilder s = new StringBuilder(need > 1 ? need + " x " : "").append(item.get("item"));
		if (item.get("or") instanceof List)
		{
			for (Object alt : (List<?>) item.get("or"))
			{
				s.append(" or ").append(alt);
			}
		}
		if (Boolean.TRUE.equals(item.get("worn")))
		{
			s.append(" (worn)");
		}
		return s.toString();
	}

	private static String itemTip(Map<String, Object> item)
	{
		StringBuilder s = new StringBuilder("Carried: " + count(item.get("have")) + ", in the bank: " + count(item.get("bank")));
		if (item.get("note") != null)
		{
			s.append("; ").append(item.get("note"));
		}
		if (item.get("from") != null)
		{
			s.append("; from ").append(item.get("from"));
		}
		return s.toString();
	}

	private static String capital(String s)
	{
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	static int count(Object o)
	{
		return o instanceof Number ? ((Number) o).intValue() : 0;
	}
}
