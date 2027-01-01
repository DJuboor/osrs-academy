package net.runelite.client.plugins.xpdrop;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Skill;
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.util.QuantityFormatter;

/**
 * academy: OSRS's XP drops, which 530 lacks: each drop starts low on the right of the game view and rises to its top
 * in DURATION_MS, the amount in the drop's colour with a shadow and the skills' small icons to its left; in resizable,
 * left of the minimap. They are part of the game view, so interfaces cover them.
 *
 * While the XP button (rt4.AcademyXpOrb) shows, OSRS's XP counter sits left of it, as on OSRS's minimap (the wiki's "XP
 * Drops, Jad Pet & Slayer (1).png"): a 112 x 29 box, its right edge 2 left of the button and its top 15 above the
 * button's, with the Stats tab's icon and the total XP. The drops end ORB_GAP left of the button, clear of the orbs'
 * number plates they rise past (the prayer orb's reaches furthest left), and rise to the counter's foot.
 */
class XpDropOverlay extends Overlay
{
	static final long DURATION_MS = 1600;
	private static final int START_Y = 130, END_Y = 20, RIGHT_MARGIN = 8, ICON_GAP = 2;
	private static final int RESIZABLE_MINIMAP = 220; // resizable's minimap and orbs at the canvas's top right
	// OSRS's counter: its box, its two borders and stone, and where it sits against the XP button
	static final int COUNTER_W = 112, COUNTER_H = 29, COUNTER_GAP = 2, COUNTER_ABOVE = 15;
	static final int ORB_GAP = 10; // between a drop's amount and the XP button
	private static final Color COUNTER_EDGE = new Color(0x383023), COUNTER_RIM = new Color(0x5a5245), COUNTER_FILL = new Color(0x2b251f);
	private static BufferedImage statsIcon; // OSRS's Stats tab icon (sprites/academy/xp_counter_icon.png)
	private static boolean statsIconRead;

	private final Client client;
	private final XpDropPlugin plugin;
	private final XpDropConfig config;
	private final SkillIconManager skillIconManager;

	@Inject
	private XpDropOverlay(Client client, XpDropPlugin plugin, XpDropConfig config, SkillIconManager skillIconManager)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		this.skillIconManager = skillIconManager;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.UNDER_WIDGETS);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		Rectangle view = client.getViewportBounds();
		if (view.width <= 0)
		{
			return null;
		}
		long now = System.currentTimeMillis();
		List<XpDropPlugin.Drop> drops;
		synchronized (plugin.getDrops())
		{
			plugin.getDrops().removeIf(d -> now - d.start > DURATION_MS);
			drops = new ArrayList<>(plugin.getDrops());
		}
		graphics.setFont(FontManager.getRunescapeBoldFont());
		FontMetrics fm = graphics.getFontMetrics();
		// fixed: the game view's right edge; resizable (the view is the canvas): left of the minimap, as OSRS's are
		int right = view.x + view.width - RIGHT_MARGIN - (view.width >= client.getCanvasWidth() - 8 ? RESIZABLE_MINIMAP : 0);
		int base = view.y; // a drop's path: from base + START_Y up to base + END_Y
		int[] orb = rt4.AcademyXpOrb.screen();
		int[] counter = null;
		if (orb != null)
		{
			right = orb[0] - ORB_GAP;
			if (config.showCounter())
			{
				int boxY = Math.max(0, orb[1] - COUNTER_ABOVE);
				int boxX = orb[0] - COUNTER_GAP - COUNTER_W;
				drawCounter(graphics, boxX, boxY);
				counter = new int[]{boxX, boxY, COUNTER_W, COUNTER_H};
				graphics.setFont(FontManager.getRunescapeBoldFont());
				base = boxY + COUNTER_H + fm.getAscent() - END_Y; // the drop's top reaches the counter's foot as it goes
			}
		}
		rt4.AcademyXpOrb.counter = counter; // the minigames' overlays keep clear of it
		for (XpDropPlugin.Drop drop : drops)
		{
			int y = base + dropY(now - drop.start);
			String text = QuantityFormatter.formatNumber(drop.amount);
			int x = right - fm.stringWidth(text);
			graphics.setColor(Color.BLACK);
			graphics.drawString(text, x + 1, y + 1);
			graphics.setColor(drop.color);
			graphics.drawString(text, x, y);
			if (!config.hideSkillIcons())
			{
				for (Skill skill : drop.skills)
				{
					BufferedImage icon = skillIconManager.getSkillImage(skill, true);
					x -= icon.getWidth() + ICON_GAP;
					graphics.drawImage(icon, x, y - fm.getAscent() / 2 - icon.getHeight() / 2, null);
				}
			}
		}
		return null;
	}

	/** OSRS's XP counter at x, y: the box, the Stats icon on its left, the total XP on its right. */
	private void drawCounter(Graphics2D g, int x, int y)
	{
		g.setColor(COUNTER_EDGE);
		g.fillRect(x, y, COUNTER_W, COUNTER_H);
		g.setColor(COUNTER_RIM);
		g.fillRect(x + 1, y + 1, COUNTER_W - 2, COUNTER_H - 2);
		g.setColor(COUNTER_FILL);
		g.fillRect(x + 2, y + 2, COUNTER_W - 4, COUNTER_H - 4);
		BufferedImage icon = statsIcon();
		if (icon != null)
		{
			g.drawImage(icon, x + 3, y + 3, null);
		}
		g.setFont(FontManager.getRunescapeFont());
		FontMetrics fm = g.getFontMetrics();
		String text = QuantityFormatter.formatNumber(totalXp());
		int tx = x + COUNTER_W - 5 - fm.stringWidth(text), ty = y + (COUNTER_H + fm.getAscent()) / 2 - 1;
		g.setColor(Color.BLACK);
		g.drawString(text, tx + 1, ty + 1);
		g.setColor(Color.WHITE);
		g.drawString(text, tx, ty);
	}

	/** The account's total XP: every skill's, as OSRS's counter's Total XP. */
	static long totalXp()
	{
		long total = 0;
		for (int xp : rt4.PlayerSkillXpTable.experience)
		{
			total += xp;
		}
		return total;
	}

	private static BufferedImage statsIcon()
	{
		if (!statsIconRead)
		{
			statsIconRead = true;
			try
			{
				statsIcon = rt4.AcademyBundled.image("sprites/academy/xp_counter_icon.png");
			}
			catch (java.io.IOException e)
			{
				statsIcon = null;
			}
		}
		return statsIcon;
	}

	/** A drop's height in the game view after it has been up for this long: straight up at a steady speed. */
	static int dropY(long age)
	{
		long t = Math.max(0, Math.min(age, DURATION_MS));
		return START_Y - (int) ((START_Y - END_Y) * t / DURATION_MS);
	}
}
