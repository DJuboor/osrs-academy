package net.runelite.client.plugins.aispectator;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.ImageIcon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import net.runelite.client.plugins.loottracker.LootTrackerPlugin;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.util.ImageUtil;
import rt4.AcademyAgents;

/**
 * academy: the AI Spectator's side panel (its icon on the plugin bar while the plugin is on): the account's characters
 * on every world, one line each, in groups: "You" first, then each agent under its name, those with nobody in a world
 * last. A row is the skill it trains now (the skills tab's icon), its name and, at the right, one status: its hitpoints
 * in red while in danger, else what it is doing in green, Paused or Waiting in yellow, Online, Logged out (yours) or
 * Offline (an agent's) in red, as the friends list colours them. Under the mouse its icon buttons take the status's
 * place, each with its word as the tooltip: Watch, Take over, Pause / Resume and Stop while an AI plays it, else Log in
 * (Hop in the game); a click elsewhere on a row an AI plays watches it. The one on the game's stones is lit, its
 * name orange, with its total level, its overall rank and the places climbed since yesterday under it. A right-click
 * picks another world of a character on several, hands one of yours to an agent or takes an agent's back. Every width is measured with the panel's own fonts, so nothing is
 * clipped at RuneLite's panel width. RuneLite's dark side-panel look; the spectator's switches are the plugin's config.
 */
class AiAgentsPanel extends PluginPanel
{
	/** What the buttons do (the plugin's). */
	interface Actions
	{
		void watch(AcademyAgents.Char c);

		void takeOver(AcademyAgents.Char c);

		/** Log in as it from the title screen, or hop to it in the game. */
		void logIn(AcademyAgents.Char c);

		/** pause, resume or stop */
		void command(AcademyAgents.Char c, String cmd);

		void handOver(AcademyAgents.Char c, String agent);

		void takeBack(AcademyAgents.Char c);

		/** The Fleet view: every character in this world at once, on the world map. */
		void fleet();

		/** The Fleet view's Bank: every bank of the characters in this world as one. */
		void bank();
	}

	/** The friends list's green and red, the game's yellow; a danger red and a fall's red; the lit row's ground. */
	static final Color DOING = new Color(0, 255, 0), WAITING = new Color(255, 255, 0), GONE = new Color(255, 0, 0),
		DANGER = new Color(255, 48, 48), OFFLINE = new Color(120, 120, 120), RUNNING = new Color(55, 240, 70),
		FELL = new Color(230, 30, 30), LIT = new Color(50, 50, 50);

	/** The list's width: the panel's less its border. */
	static final int WIDTH = PANEL_WIDTH - 2 * BORDER_OFFSET;
	private static final int PAD_L = 3, PAD_R = 4, ROW_PAD = 3, SKILL = 22, SKILL_H = 18, SKILL_GAP = 5, GAP = 6, ICON = 16, ICON_GAP = 1,
		MIN_STATUS = 40, DOT = 7;

	private static final Map<AiAgentsModel.Act, ImageIcon> ICONS = new EnumMap<>(AiAgentsModel.Act.class), HOVER = new EnumMap<>(AiAgentsModel.Act.class);

	static
	{
		for (AiAgentsModel.Act a : AiAgentsModel.Act.values())
		{
			BufferedImage img = glyph(a);
			ICONS.put(a, new ImageIcon(ImageUtil.recolorImage(img, ColorScheme.LIGHT_GRAY_COLOR)));
			HOVER.put(a, new ImageIcon(img));
		}
	}

	private final Actions actions;
	private final JLabel message = new JLabel();
	private final JPanel list = new JPanel();
	private final Font nameFont = FontManager.getRunescapeFont(), smallFont = FontManager.getRunescapeSmallFont();
	/** The world picked in a row (its entry's key | the character's name), by world id. */
	private final Map<String, Integer> picked = new HashMap<>();
	private List<AiAgentsModel.Entry> shown;
	private String shownKey = "";
	/** The character on the game's stones (the one watched, else the one this client plays) and its world; null: none. */
	private String lit;
	private int litWorld;

	AiAgentsPanel(Actions actions)
	{
		this.actions = actions;

		JLabel title = new JLabel("Agents");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		JButton fleet = new JButton("Fleet view");
		fleet.setFont(smallFont);
		fleet.setFocusable(false);
		fleet.setMargin(new Insets(2, 6, 2, 6));
		fleet.setToolTipText("Every character in this world at once, on the world map");
		fleet.addActionListener(e -> actions.fleet());
		JButton bank = new JButton("Bank");
		bank.setFont(smallFont);
		bank.setFocusable(false);
		bank.setMargin(new Insets(2, 6, 2, 6));
		bank.setToolTipText("Every bank of your characters in this world as one");
		bank.addActionListener(e -> actions.bank());
		JPanel buttons = new JPanel(new GridLayout(1, 2, 2, 0));
		buttons.setOpaque(false);
		buttons.add(fleet);
		buttons.add(bank);
		JPanel top = new JPanel(new BorderLayout(GAP, 0)); // the title and the buttons side by side, a gap between
		top.setName("header");
		top.setOpaque(false);
		top.setBorder(new EmptyBorder(0, 0, 2, 0));
		top.add(title, BorderLayout.WEST);
		top.add(buttons, BorderLayout.EAST);
		add(top);

		message.setFont(smallFont);
		message.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		add(message);

		list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
		list.setBackground(ColorScheme.DARK_GRAY_COLOR);
		add(list);
		say("Loading your agents...");
	}

	/** A line over the list ("" hides it). */
	void say(String text)
	{
		message.setText(text == null || text.isEmpty() ? "" : "<html><body style='width:" + (PANEL_WIDTH - 55) + "px'>" + escape(text) + "</body></html>");
		message.setVisible(text != null && !text.isEmpty());
	}

	/**
	 * The world's answer: the list redrawn when it changed; none, the last list stays. [me] is the character this client
	 * plays ([inGame]) or is about to log in, on world id [meWorld] (0: any); [lit] the one on the game's stones (watched,
	 * else played) on world [litWorld], null for none. On the EDT.
	 */
	void show(AcademyAgents.View v, String why, String me, int meWorld, boolean inGame, String lit, int litWorld)
	{
		if (v == null)
		{
			say(why);
			return;
		}
		List<AiAgentsModel.Entry> entries = AiAgentsModel.entries(v, me, meWorld, inGame);
		String key = signature(entries) + "#" + lit + "@" + litWorld;
		say(entries.isEmpty() ? "No agents yet: a machine signed in to run agents (the agent CLI) registers them." : why);
		if (key.equals(shownKey))
		{
			return;
		}
		shownKey = key;
		shown = entries;
		this.lit = lit;
		this.litWorld = litWorld;
		rebuild();
	}

	private void rebuild()
	{
		list.removeAll();
		for (AiAgentsModel.Entry e : shown)
		{
			list.add(header(e, list.getComponentCount() == 0));
			for (AiAgentsModel.Named n : e.rows())
			{
				list.add(row(e, n));
			}
		}
		for (Component c : list.getComponents())
		{
			((JComponent) c).setAlignmentX(Component.LEFT_ALIGNMENT);
		}
		list.revalidate();
		list.repaint();
	}

	private static String signature(List<AiAgentsModel.Entry> entries)
	{
		StringBuilder b = new StringBuilder();
		for (AiAgentsModel.Entry e : entries)
		{
			b.append(e.title).append('|').append(e.machine).append(';');
			for (AiAgentsModel.Named n : e.rows())
			{
				AiAgentsModel.Line l = n.pick;
				AcademyAgents.Char c = l.c;
				b.append(c.character).append('|').append(c.status).append('|').append(l.line).append('|').append(l.logIn).append('|').append(l.watch)
					.append('|').append(c.skill).append('|').append(c.hp).append('/').append(c.maxHp).append('|').append(c.wilderness)
					.append('|').append(c.total).append('|').append(c.rank).append('|').append(c.rankYesterday).append(';');
			}
			b.append('/');
		}
		return b.toString();
	}

	// ---- a group's header: "You" or the agent ----

	private JComponent header(AiAgentsModel.Entry e, boolean first)
	{
		JPanel h = new JPanel(new BorderLayout());
		h.setOpaque(false);
		h.setBorder(new EmptyBorder(first ? 2 : 10, 2, 3, PAD_R));
		String text = e.main == null ? e.title + " · no characters yet" : e.title;
		JLabel who = small(AiAgentsModel.fit(text, getFontMetrics(smallFont), WIDTH - 2 - PAD_R), e.main == null ? OFFLINE.brighter() : ColorScheme.BRAND_ORANGE);
		who.setToolTipText(e.machine == null ? (text.equals(who.getText()) ? null : text) : "Runs on " + e.machine);
		h.add(who, BorderLayout.CENTER);
		return h;
	}

	// ---- a row: one character ----

	/**
	 * [n] in one line: what it trains (the skill's icon), its name, and one status at the right, which its buttons
	 * replace under the mouse. The one on the stones is lit, its name orange, with its total level and rank under it.
	 */
	private JComponent row(AiAgentsModel.Entry e, AiAgentsModel.Named n)
	{
		String key = e.key() + "|" + n.name;
		AiAgentsModel.Line l = n.at(picked.getOrDefault(key, -1));
		AcademyAgents.Char c = l.c;
		boolean on = lit != null && lit.equals(c.name) && (litWorld == 0 || litWorld == c.worldId);
		Color ground = on ? LIT : ColorScheme.DARK_GRAY_COLOR;
		JPanel row = new JPanel(new BorderLayout());
		row.setBackground(ground);
		row.setBorder(new EmptyBorder(ROW_PAD, PAD_L, ROW_PAD, PAD_R));

		JLabel skill = new JLabel(skillIcon(c.skill, l.one.kind == AiAgentsModel.Kind.PAUSED));
		skill.setPreferredSize(new Dimension(SKILL, SKILL_H));
		skill.setToolTipText(c.skill == null ? null : c.skill);
		row.add(skill, BorderLayout.WEST);

		JPanel line = new JPanel(new BorderLayout(GAP, 0));
		line.setOpaque(false);
		List<AiAgentsModel.Act> acts = l.acts();
		JPanel icons = new JPanel(new GridLayout(1, Math.max(1, acts.size()), ICON_GAP, 0));
		icons.setOpaque(false);
		for (AiAgentsModel.Act a : acts)
		{
			icons.add(button(a, l));
		}
		icons.setVisible(false);
		int iconsWidth = acts.isEmpty() ? 0 : icons.getPreferredSize().width;
		FontMetrics nameFm = getFontMetrics(nameFont), smallFm = getFontMetrics(smallFont);
		int room = WIDTH - PAD_L - SKILL - SKILL_GAP - PAD_R - GAP;
		JLabel name = new JLabel(AiAgentsModel.fit(n.shown, nameFm, room - Math.max(iconsWidth, MIN_STATUS)));
		name.setFont(nameFont);
		name.setForeground(on ? ColorScheme.BRAND_ORANGE : Color.WHITE);
		line.add(name, BorderLayout.CENTER);
		// the status beside the name when it fits; a longer one whole under the name, wrapped
		boolean beside = smallFm.stringWidth(l.one.text) <= room - name.getPreferredSize().width;
		JLabel status = small(l.one.text, color(l.one.kind));
		JPanel right = new JPanel();
		right.setLayout(new BoxLayout(right, BoxLayout.X_AXIS));
		right.setOpaque(false);
		if (beside)
		{
			right.add(status);
		}
		right.add(icons);
		line.add(right, BorderLayout.EAST);
		// the name, its status and the lit row's second line start past the skill's icon
		JPanel body = new JPanel();
		body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
		body.setOpaque(false);
		body.setBorder(new EmptyBorder(0, SKILL_GAP, 0, 0));
		line.setAlignmentX(Component.LEFT_ALIGNMENT);
		body.add(line);
		if (!beside)
		{
			JLabel under = small("<html>" + String.join("<br>", escaped(AiAgentsModel.wrap(l.one.text, smallFm, room, 4))) + "</html>", color(l.one.kind));
			under.setAlignmentX(Component.LEFT_ALIGNMENT);
			body.add(under);
		}
		row.add(body, BorderLayout.CENTER);

		if (on)
		{
			String standing = AiAgentsModel.standing(c);
			if (standing != null)
			{
				JPanel second = new JPanel();
				second.setLayout(new BoxLayout(second, BoxLayout.X_AXIS));
				second.setOpaque(false);
				second.add(small(standing, ColorScheme.LIGHT_GRAY_COLOR));
				int climbed = AiAgentsModel.climbed(c);
				if (climbed != 0)
				{
					JLabel change = small(String.valueOf(Math.abs(climbed)), climbed > 0 ? RUNNING : FELL);
					change.setIcon(new Climb(climbed > 0));
					change.setIconTextGap(3);
					change.setToolTipText(climbed > 0 ? "Up " + climbed + " since yesterday" : "Down " + -climbed + " since yesterday");
					second.add(Box.createHorizontalStrut(6));
					second.add(change);
				}
				second.setAlignmentX(Component.LEFT_ALIGNMENT);
				body.add(second);
			}
		}

		String where = AcademyAgents.worldLong(l.c.worldName, l.c.number);
		row.setToolTipText(n.shown + " on " + where + (l.line.isEmpty() ? "" : ": " + l.line));
		row.setComponentPopupMenu(menu(n, l, key));
		row.setName("row");
		boolean swap = !acts.isEmpty();
		hover(row, row, on2 ->
		{
			row.setBackground(on2 ? ColorScheme.DARKER_GRAY_HOVER_COLOR : ground);
			if (swap)
			{
				status.setVisible(!on2);
				icons.setVisible(on2);
				right.revalidate();
			}
		});
		if (l.watch)
		{
			// a click anywhere but its buttons watches it
			row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			clicks(row, () -> actions.watch(c));
		}
		return row;
	}

	/** The skills tab's icon of [skill] (RuneLite's, as its XP Tracker shows it), faint for a paused one; none, null. */
	private static Icon skillIcon(String skill, boolean faint)
	{
		if (skill != null)
		{
			try
			{
				BufferedImage img = ImageUtil.loadImageResource(AiAgentsPanel.class, "/skill_icons/" + skill.toLowerCase() + ".png");
				return new ImageIcon(faint ? ImageUtil.alphaOffset(img, 0.45f) : img);
			}
			catch (RuntimeException e)
			{
				// a skill with no icon: none shown
			}
		}
		return null;
	}

	static Color color(AiAgentsModel.Kind k)
	{
		switch (k)
		{
			case DANGER:
				return DANGER;
			case DOING:
			case ONLINE:
				return DOING;
			case PAUSED:
			case WAITING:
				return WAITING;
			case LOGGED_OUT:
				return OFFLINE;
			default:
				return GONE;
		}
	}

	/** An icon button: its word the tooltip, white under the mouse. */
	private JLabel button(AiAgentsModel.Act a, AiAgentsModel.Line l)
	{
		JLabel b = new JLabel(ICONS.get(a));
		b.setPreferredSize(new Dimension(ICON, ICON));
		b.setToolTipText(a.word);
		b.setName("button");
		b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		b.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent ev)
			{
				if (SwingUtilities.isLeftMouseButton(ev))
				{
					act(a, l.c);
				}
			}

			@Override
			public void mouseEntered(MouseEvent ev)
			{
				b.setIcon(HOVER.get(a));
			}

			@Override
			public void mouseExited(MouseEvent ev)
			{
				b.setIcon(ICONS.get(a));
			}
		});
		return b;
	}

	private void act(AiAgentsModel.Act a, AcademyAgents.Char c)
	{
		switch (a)
		{
			case WATCH:
				actions.watch(c);
				break;
			case TAKE_OVER:
				actions.takeOver(c);
				break;
			case PAUSE:
			case RESUME:
			case STOP:
				actions.command(c, a.name().toLowerCase());
				break;
			default:
				actions.logIn(c);
		}
	}

	/**
	 * A character's right-click: its other worlds when it is on several, hand one of yours to an agent, or take an
	 * agent's back; null when none applies.
	 */
	private JPopupMenu menu(AiAgentsModel.Named n, AiAgentsModel.Line l, String key)
	{
		JPopupMenu menu = new JPopupMenu();
		if (n.worlds.size() > 1)
		{
			for (AiAgentsModel.Line w : n.worlds)
			{
				if (w != l)
				{
					JMenuItem item = new JMenuItem("On " + w.world + " · " + w.one.text, new Dot(color(w.one.kind)));
					item.addActionListener(a ->
					{
						picked.put(key, w.c.worldId);
						rebuild();
					});
					menu.add(item);
				}
			}
		}
		if (l.handOver)
		{
			for (AiAgentsModel.Entry e : shown)
			{
				if (e.agent != null)
				{
					JMenuItem item = new JMenuItem("Hand over to " + e.agent);
					item.addActionListener(a -> actions.handOver(l.c, e.agent));
					menu.add(item);
				}
			}
		}
		if (l.takeBack)
		{
			JMenuItem item = new JMenuItem("Take back");
			item.addActionListener(a -> actions.takeBack(l.c));
			menu.add(item);
		}
		return menu.getComponentCount() == 0 ? null : menu;
	}

	/** [lit] told true while the mouse is over [row] or anything in it ([c] and down), which take its right-click too. */
	private static void hover(JComponent row, JComponent c, Consumer<Boolean> lit)
	{
		c.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseEntered(MouseEvent ev)
			{
				lit.accept(true);
			}

			@Override
			public void mouseExited(MouseEvent ev)
			{
				Point p = SwingUtilities.convertPoint(ev.getComponent(), ev.getPoint(), row);
				if (!row.contains(p))
				{
					lit.accept(false);
				}
			}
		});
		for (Component k : c.getComponents())
		{
			if (k instanceof JComponent)
			{
				((JComponent) k).setInheritsPopupMenu(true);
				hover(row, (JComponent) k, lit);
			}
		}
	}

	/** [r] run by a left click on [c] or anything in it but a button. */
	private static void clicks(JComponent c, Runnable r)
	{
		if ("button".equals(c.getName()))
		{
			return;
		}
		c.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent ev)
			{
				if (SwingUtilities.isLeftMouseButton(ev))
				{
					r.run();
				}
			}
		});
		for (Component k : c.getComponents())
		{
			if (k instanceof JComponent)
			{
				clicks((JComponent) k, r);
			}
		}
	}

	private JLabel small(String text, Color color)
	{
		JLabel l = new JLabel(text);
		l.setFont(smallFont);
		l.setForeground(color);
		return l;
	}

	private static String escape(String s)
	{
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	private static List<String> escaped(List<String> lines)
	{
		lines.replaceAll(AiAgentsPanel::escape);
		return lines;
	}

	// ---- icons ----

	/** The plugin bar's icon: an eye, the spectator's. */
	/** The plugin bar's icon: the residents' "AI" chip (sprites/academy/name_icons/resident.png), centred at its own size. */
	static BufferedImage icon()
	{
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		try
		{
			BufferedImage chip = rt4.AcademyBundled.image("sprites/academy/name_icons/resident.png");
			if (chip != null)
			{
				Graphics2D g = img.createGraphics();
				g.drawImage(chip, (16 - chip.getWidth()) / 2, (16 - chip.getHeight()) / 2, null);
				g.dispose();
			}
		}
		catch (java.io.IOException e)
		{
			// a blank icon: the panel still opens from its tooltip
		}
		return img;
	}

	/**
	 * A button's 16 px glyph in white: Watch is the Loot Tracker's eye; the rest are drawn in its flat style (Take over a
	 * game pad, Pause, Resume, Stop, and Log in / Hop an arrow into a door).
	 */
	static BufferedImage glyph(AiAgentsModel.Act a)
	{
		switch (a)
		{
			case WATCH:
				BufferedImage eye = ImageUtil.loadImageResource(LootTrackerPlugin.class, "visible_icon.png").getSubimage(0, 3, 18, 12);
				return draw(g ->
				{
					g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
					g.drawImage(eye, 0, 3, 16, 11, null);
				});
			case TAKE_OVER:
				return draw(g ->
				{
					g.fill(new RoundRectangle2D.Double(0.5, 3.5, 15, 9, 7, 7));
					g.setComposite(AlphaComposite.Clear); // the pad's cross and two buttons cut out
					g.fill(new Rectangle2D.Double(2.5, 7.25, 5, 1.5));
					g.fill(new Rectangle2D.Double(4.25, 5.5, 1.5, 5));
					g.fill(new Ellipse2D.Double(10, 5.5, 2, 2));
					g.fill(new Ellipse2D.Double(11.5, 8.25, 2, 2));
				});
			case PAUSE:
				return draw(g ->
				{
					g.fillRect(4, 3, 3, 10);
					g.fillRect(9, 3, 3, 10);
				});
			case RESUME:
				return draw(g -> g.fill(triangle(5, 3, 13, 8, 5, 13)));
			case STOP:
				return draw(g -> g.fill(new RoundRectangle2D.Double(3.5, 3.5, 9, 9, 2, 2)));
			default: // LOG_IN, HOP
				return draw(g ->
				{
					g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
					Path2D door = new Path2D.Double();
					door.moveTo(9, 2);
					door.lineTo(14, 2);
					door.lineTo(14, 14);
					door.lineTo(9, 14);
					g.draw(door);
					g.draw(new Line2D.Double(1.5, 8, 8, 8));
					g.fill(triangle(6.5, 4.5, 11, 8, 6.5, 11.5));
				});
		}
	}

	private static Path2D triangle(double x1, double y1, double x2, double y2, double x3, double y3)
	{
		Path2D p = new Path2D.Double();
		p.moveTo(x1, y1);
		p.lineTo(x2, y2);
		p.lineTo(x3, y3);
		p.closePath();
		return p;
	}

	private static BufferedImage draw(Consumer<Graphics2D> d)
	{
		BufferedImage img = new BufferedImage(ICON, ICON, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setColor(Color.WHITE);
		d.accept(g);
		g.dispose();
		return img;
	}

	/** A rank's change: a small triangle, up in green or down in red. */
	private static final class Climb implements Icon
	{
		private final boolean up;

		Climb(boolean up)
		{
			this.up = up;
		}

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y)
		{
			g.setColor(up ? RUNNING : FELL);
			int t = y + (getIconHeight() - 5) / 2;
			int[] xs = {x, x + 6, x + 3};
			int[] ys = up ? new int[]{t + 5, t + 5, t} : new int[]{t, t, t + 5};
			g.fillPolygon(xs, ys, 3);
		}

		@Override
		public int getIconWidth()
		{
			return 7;
		}

		@Override
		public int getIconHeight()
		{
			return 11;
		}
	}

	/** A status's dot. */
	private static final class Dot implements Icon
	{
		private final Color color;

		Dot(Color color)
		{
			this.color = color;
		}

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y)
		{
			Graphics2D g2 = (Graphics2D) g;
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g2.setColor(color);
			g2.fillOval(x, y + (getIconHeight() - DOT) / 2, DOT, DOT);
		}

		@Override
		public int getIconWidth()
		{
			return DOT;
		}

		@Override
		public int getIconHeight()
		{
			return 11;
		}
	}
}
