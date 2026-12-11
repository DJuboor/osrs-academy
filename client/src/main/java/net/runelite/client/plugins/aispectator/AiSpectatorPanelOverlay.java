package net.runelite.client.plugins.aispectator;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Skill;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.components.BackgroundComponent;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;

/**
 * academy: the AI Spectator's panel, in the game's overlay look and a fixed width so it holds still on a stream: a
 * header with the status (a dot and a word) and the time played, where Pause or Resume and Stop (the co-pilot's own
 * commands) show as small buttons only while the mouse is over the panel; the AI's newest line, cut at a word to fit,
 * with the goal under the mouse; and the session's stats in columns: each top skill's icon, XP gained and XP an hour,
 * then the kills and the loot's worth. Streamer mode keeps the status, time and stats only. Low hitpoints flash it red
 * with what the AI last did, so the watcher can take over.
 */
class AiSpectatorPanelOverlay extends Overlay
{
	private static final int W = 200, PAD = 6, ROW = 14, HEADER = 20, SKILL_ROW = 17, BUTTON = 14, GAP = 8;
	private static final Color TEXT = Color.WHITE, DIM = new Color(0xb8b0a0), GAIN = new Color(0x30d030), LOSS = new Color(0xe83030);
	private static final Color RUNNING = new Color(0x30d030), PAUSED = new Color(0xffb020), WAITING = new Color(0x5aa0ff);
	private static final Color BUTTON_FILL = new Color(0x554c41), BUTTON_EDGE = new Color(0x726451), DANGER = new Color(0xd02020);

	private final Client client;
	private final AiSpectatorPlugin plugin;
	private final AiSpectatorConfig config;
	private final ItemManager itemManager;
	private final SkillIconManager skillIcons;
	private final TooltipManager tooltipManager;
	/** The buttons as last drawn, in the panel's own coordinates, and their ::copilot command. */
	private volatile List<Object[]> buttons = new ArrayList<>();

	@Inject
	AiSpectatorPanelOverlay(Client client, AiSpectatorPlugin plugin, AiSpectatorConfig config, ItemManager itemManager,
		SkillIconManager skillIcons, TooltipManager tooltipManager)
	{
		super(plugin);
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		this.itemManager = itemManager;
		this.skillIcons = skillIcons;
		this.tooltipManager = tooltipManager;
	}

	/** The ::copilot command of the button under [p] (canvas coordinates), or null. */
	String button(java.awt.Point p)
	{
		if (plugin.view() == null || !config.showPanel())
		{
			return null;
		}
		Rectangle at = getBounds();
		for (Object[] b : buttons)
		{
			Rectangle r = (Rectangle) b[0];
			if (r.contains(p.x - at.x, p.y - at.y))
			{
				return (String) b[1];
			}
		}
		return null;
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		AiSpectatorView v = plugin.view();
		if (v == null || !config.showPanel())
		{
			buttons = new ArrayList<>();
			return null;
		}
		Font small = FontManager.getRunescapeSmallFont(), bold = FontManager.getRunescapeBoldFont();
		g.setFont(small);
		FontMetrics fm = g.getFontMetrics();
		boolean streamer = config.streamerMode();
		Point mouse = mouse();
		// laid out first (its height is the background's), then drawn; the tooltips are [area, text], the first match shows
		List<Runnable> draw = new ArrayList<>();
		List<Object[]> hits = new ArrayList<>(), tips = new ArrayList<>();

		// the header: [AI] (dot) Status ... [pause][stop] 18:06
		String status = plugin.status(), time = AiSpectatorView.duration(v.playedMs);
		int title = config.showTitle() ? g.getFontMetrics(bold).stringWidth("AI") + 5 : 0;
		draw.add(() -> {
			if (title > 0)
			{
				g.setFont(bold);
				text(g, "AI", PAD, 14, TEXT);
				g.setFont(small);
			}
			if (status != null)
			{
				g.setColor(Color.BLACK);
				g.fillOval(PAD + title, 7, 8, 8);
				g.setColor(statusColor(status));
				g.fillOval(PAD + title, 6, 7, 7);
				text(g, status, PAD + title + 11, 14, TEXT);
			}
			text(g, time, W - PAD - g.getFontMetrics().stringWidth(time), 14, TEXT);
		});
		if (AiSpectatorView.showControls(streamer, config.alwaysShowControls(), mouse != null))
		{
			boolean paused = "paused".equals(v.state);
			int stopX = W - PAD - fm.stringWidth("0:00:00") - 6 - BUTTON; // clear of the time as it grows
			Rectangle pause = new Rectangle(stopX - 3 - BUTTON, 3, BUTTON, BUTTON), stop = new Rectangle(stopX, 3, BUTTON, BUTTON);
			hits.add(new Object[] {pause, paused ? "resume" : "pause"});
			hits.add(new Object[] {stop, "stop"});
			tips.add(new Object[] {pause, paused ? "Resume" : "Pause"});
			tips.add(new Object[] {stop, "Stop: end the session"});
			draw.add(() -> {
				iconButton(g, pause, paused ? "resume" : "pause");
				iconButton(g, stop, "stop");
			});
		}
		tips.add(new Object[] {new Rectangle(0, 0, W, HEADER), "Played " + time + "</br>" + v.clicks + (v.clicks == 1 ? " click" : " clicks")
			+ (v.levels > 0 ? ", " + v.levels + (v.levels == 1 ? " level" : " levels") + " gained" : "")});
		int y = HEADER;

		int hp = client.getBoostedSkillLevel(Skill.HITPOINTS), max = client.getRealSkillLevel(Skill.HITPOINTS);
		boolean danger = config.dangerAlert() && "running".equals(v.state) && AiSpectatorView.danger(hp, max, config.dangerPercent());
		boolean flash = danger && (System.currentTimeMillis() / 400) % 2 == 0;
		if (danger)
		{
			AiSpectatorView.Action last = plugin.lastAction();
			String what = AiSpectatorView.fit("Low HP " + hp + "/" + max + (last != null && last.label != null ? ": last " + last.label : ""), W - 2 * PAD - 4, fm::stringWidth);
			int top = y;
			draw.add(() -> {
				g.setColor(new Color(DANGER.getRed(), DANGER.getGreen(), DANGER.getBlue(), flash ? 230 : 150));
				g.fillRect(3, top, W - 6, 2 * ROW + 4);
				text(g, what, PAD + 2, top + 12, TEXT);
				text(g, "Click to take over.", PAD + 2, top + 12 + ROW, TEXT);
			});
			y += 2 * ROW + 8;
		}

		// what it is doing: its newest lines, one each, the newest first; the goal under the mouse
		int lines = streamer || v.said == null ? 0 : Math.min(config.narrationLines(), v.said.size());
		if (lines > 0)
		{
			int top = y;
			for (int i = 0; i < lines; i++)
			{
				String line = AiSpectatorView.fit(v.said.get(v.said.size() - 1 - i).text, W - 2 * PAD, fm::stringWidth);
				Color c = i == 0 ? TEXT : DIM;
				int at = y + 11;
				draw.add(() -> text(g, line, PAD, at, c));
				y += ROW;
			}
			if (v.goal != null && !v.goal.isEmpty())
			{
				tips.add(new Object[] {new Rectangle(0, top, W, y - top), "Goal: " + String.join("</br>", AiSpectatorView.wrap(v.goal, 44, 4))});
			}
		}

		if (config.showStats())
		{
			y += 3;
			int[] col = AiSpectatorView.columns(W, PAD, fm.stringWidth("99.9m/h"), GAP);
			for (Map.Entry<String, Long> e : AiSpectatorView.topSkills(v.xp, config.topSkills()))
			{
				Skill skill = AiSpectatorView.skill(e.getKey());
				BufferedImage icon = skill == null ? null : skillIcons.getSkillImage(skill, true);
				long rate = AiSpectatorView.perHour(e.getValue(), v.playedMs);
				String name = e.getKey(), gained = "+" + AiSpectatorView.shortNumber(e.getValue()), perHour = rate > 0 ? AiSpectatorView.shortNumber(rate) + "/h" : "";
				int top = y;
				draw.add(() -> {
					if (icon != null)
					{
						g.drawImage(icon, PAD, top + (SKILL_ROW - icon.getHeight()) / 2, null);
					}
					else
					{
						text(g, name.substring(0, Math.min(3, name.length())), PAD, top + 12, DIM);
					}
					text(g, gained, col[0] - g.getFontMetrics().stringWidth(gained), top + 12, GAIN);
					text(g, perHour, col[1] - g.getFontMetrics().stringWidth(perHour), top + 12, TEXT);
				});
				tips.add(new Object[] {new Rectangle(0, top, W, SKILL_ROW), name + ": " + String.format("%,d", e.getValue()) + " xp"
					+ (rate > 0 ? ", " + String.format("%,d", rate) + " an hour" : "")});
				y += SKILL_ROW;
			}
			String[] kills = AiSpectatorView.kills(v.kills);
			if (kills != null)
			{
				String left = "Kills " + kills[0];
				String right = AiSpectatorView.fit(kills[1], W - 2 * PAD - fm.stringWidth(left) - GAP, fm::stringWidth);
				row(g, draw, y, left, right, TEXT, DIM);
				y += ROW + 1;
			}
			if (!config.hideLootValue() && v.items != null && !v.items.isEmpty())
			{
				long loot = AiSpectatorView.lootValue(v.items, itemManager::getItemPrice);
				row(g, draw, y, "Loot", (loot > 0 ? "+" : "") + AiSpectatorView.shortNumber(loot) + " gp", TEXT, loot > 0 ? GAIN : loot < 0 ? LOSS : TEXT);
				y += ROW + 1;
			}
		}
		int h = y + (y > HEADER ? 4 : 0);

		new BackgroundComponent(new Color(70, 61, 50, config.panelOpacity()), new Rectangle(0, 0, W, h), true).render(g);
		if (flash)
		{
			g.setColor(DANGER);
			g.setStroke(new BasicStroke(2f));
			g.drawRect(1, 1, W - 2, h - 2);
			g.setStroke(new BasicStroke(1f));
		}
		for (Runnable r : draw)
		{
			r.run();
		}
		buttons = hits;
		if (mouse != null)
		{
			tips.stream().filter(t -> ((Rectangle) t[0]).contains(mouse)).findFirst()
				.ifPresent(t -> tooltipManager.add(new Tooltip((String) t[1])));
		}
		return new Dimension(W, h);
	}

	/** The mouse in the panel's own coordinates while it is over the panel (as last drawn), else null. */
	private Point mouse()
	{
		net.runelite.api.Point m = client.getMouseCanvasPosition();
		Rectangle at = getBounds();
		return m == null || !at.contains(m.getX(), m.getY()) ? null : new Point(m.getX() - at.x, m.getY() - at.y);
	}

	private static Color statusColor(String status)
	{
		return AiSpectatorView.PAUSED.equals(status) ? PAUSED : AiSpectatorView.RUNNING.equals(status) ? RUNNING : WAITING;
	}

	private static void row(Graphics2D g, List<Runnable> draw, int y, String left, String right, Color lc, Color rc)
	{
		int at = y + 12;
		draw.add(() -> {
			text(g, left, PAD, at, lc);
			text(g, right, W - PAD - g.getFontMetrics().stringWidth(right), at, rc);
		});
	}

	/** A small game-style button with a pause, play or stop sign. */
	private static void iconButton(Graphics2D g, Rectangle r, String sign)
	{
		g.setColor(BUTTON_FILL);
		g.fillRect(r.x, r.y, r.width, r.height);
		g.setColor(BUTTON_EDGE);
		g.drawRect(r.x, r.y, r.width - 1, r.height - 1);
		g.setColor(TEXT);
		int x = r.x, y = r.y;
		switch (sign)
		{
			case "pause":
				g.fillRect(x + 4, y + 4, 2, 6);
				g.fillRect(x + 8, y + 4, 2, 6);
				break;
			case "resume":
				g.fillPolygon(new int[] {x + 5, x + 5, x + 10}, new int[] {y + 3, y + 11, y + 7}, 3);
				break;
			default:
				g.fillRect(x + 4, y + 4, 6, 6);
		}
	}

	private static void text(Graphics2D g, String s, int x, int y, Color c)
	{
		g.setColor(Color.BLACK);
		g.drawString(s, x + 1, y + 1);
		g.setColor(c);
		g.drawString(s, x, y);
	}
}
