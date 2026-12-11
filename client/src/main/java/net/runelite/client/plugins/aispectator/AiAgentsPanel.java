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
import net.runelite.client.plugins.worldhopper.WorldHopperPlugin;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.util.ImageUtil;
import rt4.AcademyAgents;

/**
 * academy: the AI Spectator's side panel (its icon on the plugin bar while the plugin is on): the account's agents on
 * every world, in groups: "You" first, then each agent under its name as a quiet header, those with nobody in a world
 * last. A group is its main character's row (yours: the character you play, or the one the title screen logs in; an
 * agent's: the one it plays now, else its oldest); the header's arrow opens its other characters, the alts. A row is
 * one line: the status dot, the name, its world (with ▾ when it has several: a click picks another) and, at the right,
 * icon buttons, each with its word as the tooltip: Watch, Take over, Pause / Resume and Stop while an AI plays it, else
 * Log in (Hop in the game). The action line sits under the name in small grey text, two lines at most and ended "…",
 * the whole of it in the tooltip. A right-click hands one of yours to an agent or takes an agent's back. Every width is
 * measured with the panel's own fonts, so nothing is clipped at RuneLite's panel width. RuneLite's dark side-panel look,
 * as the Loot Tracker's and XP Tracker's boxes. The spectator's switches are the plugin's own config.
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
	}

	static final Color RUNNING = new Color(55, 240, 70), PAUSED = new Color(230, 150, 30), WAITING = new Color(235, 205, 50),
		ONLINE = new Color(90, 170, 255), OFFLINE = new Color(110, 110, 110);

	/** The list's width: the panel's less its border. */
	static final int WIDTH = PANEL_WIDTH - 2 * BORDER_OFFSET;
	private static final int PAD_L = 6, PAD_R = 4, DOT = 7, DOT_GAP = 5, WORLD_GAP = 6, ICON = 16, ICON_GAP = 2, ICONS_GAP = 6;
	/** Where a row's name and action line start: past its dot. */
	private static final int TEXT_X = PAD_L + DOT + DOT_GAP;

	private static final Map<AiAgentsModel.Act, ImageIcon> ICONS = new EnumMap<>(AiAgentsModel.Act.class), HOVER = new EnumMap<>(AiAgentsModel.Act.class);
	private static final ImageIcon WORLD_ARROW;

	static
	{
		for (AiAgentsModel.Act a : AiAgentsModel.Act.values())
		{
			BufferedImage img = glyph(a);
			ICONS.put(a, new ImageIcon(ImageUtil.recolorImage(img, ColorScheme.LIGHT_GRAY_COLOR)));
			HOVER.put(a, new ImageIcon(img));
		}
		BufferedImage down = ImageUtil.loadImageResource(WorldHopperPlugin.class, "arrow_down.png").getSubimage(5, 8, 8, 4);
		WORLD_ARROW = new ImageIcon(ImageUtil.recolorImage(down, ColorScheme.LIGHT_GRAY_COLOR));
	}

	private final Actions actions;
	private final JLabel message = new JLabel();
	private final JPanel list = new JPanel();
	private final Set<String> open = new HashSet<>();
	/** The world picked in a row (its entry's key | the character's name), by world id. */
	private final Map<String, Integer> picked = new HashMap<>();
	private final Font nameFont = FontManager.getRunescapeFont(), smallFont = FontManager.getRunescapeSmallFont();
	private List<AiAgentsModel.Entry> shown;
	private String shownKey = "";

	AiAgentsPanel(Actions actions)
	{
		this.actions = actions;

		JLabel title = new JLabel("Your agents");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		title.setBorder(new EmptyBorder(0, 0, 2, 0));
		add(title);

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
	 * The world's answer: the list redrawn when it changed (an open group stays open); none, the last list stays. [me] is
	 * the character this client plays ([inGame]) or is about to log in, on world id [meWorld] (0: any). On the EDT.
	 */
	void show(AcademyAgents.View v, String why, String me, int meWorld, boolean inGame)
	{
		if (v == null)
		{
			say(why);
			return;
		}
		List<AiAgentsModel.Entry> entries = AiAgentsModel.entries(v, me, meWorld, inGame);
		String key = signature(entries);
		say(entries.isEmpty() ? "No agents yet: a machine signed in to run agents (the agent CLI) registers them." : why);
		if (key.equals(shownKey))
		{
			return;
		}
		shownKey = key;
		shown = entries;
		rebuild();
	}

	/** Opens (or shuts) the group of agent [agent] (null: yours). */
	void toggle(String agent)
	{
		String key = agent == null ? "" : agent;
		if (!open.remove(key))
		{
			open.add(key);
		}
		rebuild();
	}

	private void rebuild()
	{
		list.removeAll();
		for (AiAgentsModel.Entry e : shown)
		{
			boolean expanded = !e.alts.isEmpty() && open.contains(e.key());
			list.add(header(e, list.getComponentCount() == 0, expanded));
			if (e.main != null)
			{
				list.add(row(e, e.main));
			}
			if (expanded)
			{
				for (AiAgentsModel.Named n : e.alts)
				{
					list.add(Box.createVerticalStrut(1)); // the row separator: the panel's own grey between boxes
					list.add(row(e, n));
				}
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
			if (e.main != null)
			{
				sign(b, e.main);
			}
			for (AiAgentsModel.Named n : e.alts)
			{
				sign(b, n);
			}
			b.append('/');
		}
		return b.toString();
	}

	private static void sign(StringBuilder b, AiAgentsModel.Named n)
	{
		for (AiAgentsModel.Line l : n.worlds)
		{
			b.append(l.c.character).append('|').append(l.c.status).append('|').append(l.line).append('|').append(l.logIn).append('|').append(l.watch).append(';');
		}
	}

	// ---- a group's header: "You" or the agent, and the arrow that opens its other characters ----

	private JComponent header(AiAgentsModel.Entry e, boolean first, boolean expanded)
	{
		JPanel h = new JPanel(new BorderLayout(6, 0));
		h.setOpaque(false);
		h.setBorder(new EmptyBorder(first ? 2 : 10, 2, 3, PAD_R));
		FontMetrics fm = getFontMetrics(smallFont);
		int room = WIDTH - 2 - PAD_R;
		if (!e.alts.isEmpty())
		{
			JLabel more = small(e.alts.size() + " more", ColorScheme.LIGHT_GRAY_COLOR);
			more.setIcon(new Arrow(expanded));
			more.setIconTextGap(3);
			more.setToolTipText(expanded ? "Hide the other characters" : e.alts.size() == 1 ? "Show the other character" : "Show the other " + e.alts.size() + " characters");
			more.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			more.addMouseListener(click(() -> toggle(e.agent)));
			h.add(more, BorderLayout.EAST);
			room -= more.getPreferredSize().width + 6;
		}
		String text = e.main == null ? e.title + " · no characters yet" : e.title;
		JLabel who = small(AiAgentsModel.fit(text, fm, room), e.agent == null ? ColorScheme.BRAND_ORANGE : ColorScheme.LIGHT_GRAY_COLOR);
		if (e.main == null)
		{
			who.setForeground(OFFLINE.brighter());
		}
		who.setToolTipText(e.machine == null ? (text.equals(who.getText()) ? null : text) : "Runs on " + e.machine);
		h.add(who, BorderLayout.CENTER);
		return h;
	}

	// ---- a row: one character ----

	/** [n] of [e] in one line (its dot, name, world and icon buttons), its action line under the name. */
	private JComponent row(AiAgentsModel.Entry e, AiAgentsModel.Named n)
	{
		String key = e.key() + "|" + n.name;
		AiAgentsModel.Line l = n.at(picked.getOrDefault(key, -1));
		JPanel row = new JPanel(new BorderLayout());
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		row.setBorder(new EmptyBorder(4, PAD_L, 4, PAD_R));

		JPanel top = new JPanel(new BorderLayout(ICONS_GAP, 0));
		top.setOpaque(false);
		List<AiAgentsModel.Act> acts = l.acts();
		int iconsWidth = 0;
		if (!acts.isEmpty())
		{
			JPanel icons = new JPanel(new GridLayout(1, acts.size(), ICON_GAP, 0));
			icons.setOpaque(false);
			for (AiAgentsModel.Act a : acts)
			{
				icons.add(button(a, l));
			}
			top.add(icons, BorderLayout.EAST);
			iconsWidth = icons.getPreferredSize().width + ICONS_GAP;
		}

		JPanel left = new JPanel();
		left.setLayout(new BoxLayout(left, BoxLayout.X_AXIS));
		left.setOpaque(false);
		String where = AcademyAgents.worldLong(l.c.worldName, l.c.number);
		JLabel dot = new JLabel(new Dot(color(l.c.status)));
		dot.setBorder(new EmptyBorder(0, 0, 0, DOT_GAP));
		dot.setToolTipText(l.status + " on " + where);
		left.add(dot);
		JLabel world = world(n, l, key);
		int room = WIDTH - TEXT_X - PAD_R - iconsWidth - WORLD_GAP - world.getPreferredSize().width;
		JLabel name = new JLabel(AiAgentsModel.fit(n.shown, getFontMetrics(nameFont), room));
		name.setFont(nameFont);
		name.setForeground(Color.WHITE);
		name.setToolTipText(n.shown + ": " + l.status.toLowerCase() + " on " + where);
		left.add(name);
		left.add(Box.createHorizontalStrut(WORLD_GAP));
		left.add(world);
		top.add(left, BorderLayout.CENTER);
		row.add(top, BorderLayout.NORTH);

		if (!l.line.isEmpty())
		{
			JPanel lines = new JPanel();
			lines.setLayout(new BoxLayout(lines, BoxLayout.Y_AXIS));
			lines.setOpaque(false);
			lines.setBorder(new EmptyBorder(0, TEXT_X - PAD_L, 0, 0));
			for (String s : AiAgentsModel.wrap(l.line, getFontMetrics(smallFont), WIDTH - TEXT_X - PAD_R, 2))
			{
				JLabel doing = small(s, ColorScheme.LIGHT_GRAY_COLOR);
				doing.setToolTipText(l.line);
				lines.add(doing);
			}
			row.add(lines, BorderLayout.CENTER);
		}

		row.setComponentPopupMenu(owner(l));
		hover(row, row);
		return row;
	}

	/** [n]'s world, short ("Express"); with several, ▾ beside it and a click picks another. */
	private JLabel world(AiAgentsModel.Named n, AiAgentsModel.Line at, String key)
	{
		JLabel w = small(at.world, ColorScheme.LIGHT_GRAY_COLOR);
		if (n.worlds.size() < 2)
		{
			w.setToolTipText(AcademyAgents.worldLong(at.c.worldName, at.c.number));
			return w;
		}
		w.setIcon(WORLD_ARROW);
		w.setHorizontalTextPosition(SwingConstants.LEFT);
		w.setIconTextGap(3);
		w.setToolTipText("On " + n.worlds.size() + " worlds: pick one");
		w.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		w.addMouseListener(click(() ->
		{
			JPopupMenu menu = new JPopupMenu();
			for (AiAgentsModel.Line l : n.worlds)
			{
				JMenuItem item = new JMenuItem(l.world + " · " + l.status, new Dot(color(l.c.status)));
				item.addActionListener(a ->
				{
					picked.put(key, l.c.worldId);
					rebuild();
				});
				menu.add(item);
			}
			menu.show(w, 0, w.getHeight());
		}));
		return w;
	}

	/** An icon button: its word the tooltip, white under the mouse. */
	private JLabel button(AiAgentsModel.Act a, AiAgentsModel.Line l)
	{
		JLabel b = new JLabel(ICONS.get(a));
		b.setPreferredSize(new Dimension(ICON, ICON));
		b.setToolTipText(a.word);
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

	/** A character's right-click: hand one of yours to an agent, or take an agent's back; null when neither applies. */
	private JPopupMenu owner(AiAgentsModel.Line l)
	{
		JPopupMenu menu = new JPopupMenu();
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

	/** [row] lit while the mouse is over it or anything in it ([c] and down), which take its right-click too. */
	private static void hover(JComponent row, JComponent c)
	{
		c.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseEntered(MouseEvent ev)
			{
				row.setBackground(ColorScheme.DARKER_GRAY_HOVER_COLOR);
			}

			@Override
			public void mouseExited(MouseEvent ev)
			{
				Point p = SwingUtilities.convertPoint(ev.getComponent(), ev.getPoint(), row);
				if (!row.contains(p))
				{
					row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
				}
			}
		});
		for (Component k : c.getComponents())
		{
			if (k instanceof JComponent)
			{
				((JComponent) k).setInheritsPopupMenu(true);
				hover(row, (JComponent) k);
			}
		}
	}

	private static MouseAdapter click(Runnable r)
	{
		return new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent ev)
			{
				if (SwingUtilities.isLeftMouseButton(ev))
				{
					r.run();
				}
			}
		};
	}

	static Color color(String raw)
	{
		if ("running".equals(raw))
		{
			return RUNNING;
		}
		if ("waiting".equals(raw))
		{
			return WAITING;
		}
		if ("paused".equals(raw) || "stopping".equals(raw))
		{
			return PAUSED;
		}
		return "online".equals(raw) ? ONLINE : OFFLINE;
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

	// ---- icons ----

	/** The plugin bar's icon: an eye, the spectator's. */
	static BufferedImage icon()
	{
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(new Color(220, 220, 220));
		g.setStroke(new BasicStroke(1.6f));
		Path2D eye = new Path2D.Double();
		eye.moveTo(1, 8);
		eye.quadTo(8, 0, 15, 8);
		eye.quadTo(8, 16, 1, 8);
		g.draw(eye);
		g.setColor(ColorScheme.BRAND_ORANGE);
		g.fillOval(5, 5, 6, 6);
		g.setColor(new Color(30, 30, 30));
		g.fillOval(7, 7, 2, 2);
		g.dispose();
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

	/** A group's open / shut arrow, ▸ or ▾. */
	private static final class Arrow implements Icon
	{
		private final boolean down;

		Arrow(boolean down)
		{
			this.down = down;
		}

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y)
		{
			g.setColor(ColorScheme.LIGHT_GRAY_COLOR);
			int[] xs = down ? new int[]{x, x + 7, x + 3} : new int[]{x + 1, x + 5, x + 1};
			int[] ys = down ? new int[]{y + 3, y + 3, y + 7} : new int[]{y + 1, y + 5, y + 9};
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
			return 10;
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
