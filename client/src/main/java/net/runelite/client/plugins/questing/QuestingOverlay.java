package net.runelite.client.plugins.questing;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.BackgroundComponent;
import net.runelite.client.ui.overlay.components.ComponentConstants;

/**
 * academy: the speedrun panel at the top left (mockup d): the quest and its category, a line a guide step (name,
 * delta against your best, time), the step under way lit, then Time, vs best, vs record and the next trophy, on
 * RuneLite's panel background. Three columns, which RuneLite's line component (two) can't hold, so it draws its own.
 */
class QuestingOverlay extends Overlay
{
	private static final int W = 214, ROW = 14, PAD = 7;
	private static final Color GREY = new Color(0x9f9f9f), CURRENT = new Color(0x2a, 0x4a, 0x7a, 170), RULE = new Color(0x8a7a64);

	private final QuestingPlugin plugin;
	private final BackgroundComponent background = new BackgroundComponent();

	@Inject
	QuestingOverlay(QuestingPlugin plugin)
	{
		super(plugin);
		this.plugin = plugin;
		setPosition(OverlayPosition.TOP_LEFT);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		Map<String, Object> run = plugin.getRun();
		if (run == null)
		{
			return null;
		}
		int elapsed = plugin.elapsed(), tickMs = QuestingSplits.ticks(run.get("tickMs"));
		List<QuestingSplits.Line> lines = QuestingSplits.lines(run, elapsed);
		int h = 22 + lines.size() * ROW + 8 + 62;
		background.setBackgroundColor(ComponentConstants.STANDARD_BACKGROUND_COLOR);
		background.setRectangle(new Rectangle(0, 0, W, h));
		background.render(g);
		text(g, String.valueOf(run.get("quest")), PAD, 15, Color.WHITE, false);
		text(g, String.valueOf(run.get("category")), W - 6, 15, GREY, true);
		int y = 30;
		for (QuestingSplits.Line l : lines)
		{
			if (l.current)
			{
				g.setColor(CURRENT);
				g.fillRect(3, y - 10, W - 7, 13);
			}
			text(g, l.name, PAD, y, l.timeColor.equals(QuestingSplits.AHEAD_GREY) ? GREY : Color.WHITE, false);
			if (!l.delta.isEmpty())
			{
				text(g, l.delta, W - 60, y, l.deltaColor, true);
			}
			text(g, l.time, W - PAD, y, l.timeColor, true);
			y += ROW;
		}
		g.setColor(RULE);
		g.fillRect(4, y - 8, W - 8, 1);
		y += 18;
		Map<?, ?> best = (Map<?, ?>) run.get("best"), record = (Map<?, ?>) run.get("record"), next = (Map<?, ?>) run.get("nextTrophy");
		int bestTicks = best == null ? -1 : QuestingSplits.ticks(best.get("ticks"));
		text(g, "Time", PAD, y, Color.WHITE, false);
		text(g, QuestingSplits.time(elapsed, tickMs), W - PAD, y, bestTicks < 0 || elapsed <= bestTicks ? QuestingSplits.AHEAD_GAINING : QuestingSplits.BEHIND_LOSING, true);
		y += ROW;
		if (best != null)
		{
			line(g, "vs best (" + QuestingSplits.time(bestTicks, tickMs) + ")", here(run, best, elapsed, tickMs), y);
			y += ROW;
		}
		if (record != null)
		{
			line(g, "vs record (" + QuestingSplits.time(QuestingSplits.ticks(record.get("ticks")), tickMs) + ", " + record.get("by") + ")", here(run, record, elapsed, tickMs), y);
			y += ROW;
		}
		if (next != null)
		{
			String tier = String.valueOf(next.get("tier"));
			text(g, "Next trophy: " + Character.toUpperCase(tier.charAt(0)) + tier.substring(1), PAD, y, Color.WHITE, false);
			text(g, QuestingSplits.time(QuestingSplits.ticks(next.get("ticks")), tickMs), W - PAD, y, Color.WHITE, true);
		}
		return new Dimension(W, h);
	}

	/** The delta now against a reference run: at the last split passed, against that run's same split. */
	private static String[] here(Map<String, Object> run, Map<?, ?> ref, int elapsed, int tickMs)
	{
		@SuppressWarnings("unchecked")
		Map<String, Number> done = (Map<String, Number>) run.get("splits");
		Map<String, Number> theirs = QuestingSplits.splits(ref);
		String last = null;
		@SuppressWarnings("unchecked")
		List<String> steps = (List<String>) run.get("steps");
		for (String id : steps)
		{
			if (done != null && done.containsKey(id) && theirs != null && theirs.containsKey(id))
			{
				last = id;
			}
		}
		if (last == null)
		{
			return new String[] {"", ""};
		}
		String d = QuestingSplits.delta(done.get(last).intValue(), theirs.get(last).intValue(), tickMs);
		return new String[] {d, d.startsWith("-") ? "ahead" : "behind"};
	}

	private void line(Graphics2D g, String left, String[] delta, int y)
	{
		text(g, left, PAD, y, Color.WHITE, false);
		if (!delta[0].isEmpty())
		{
			text(g, delta[0], W - PAD, y, delta[1].equals("ahead") ? QuestingSplits.AHEAD_GAINING : QuestingSplits.BEHIND_LOSING, true);
		}
	}

	private static void text(Graphics2D g, String s, int x, int y, Color c, boolean right)
	{
		int at = right ? x - g.getFontMetrics().stringWidth(s) : x;
		g.setColor(Color.BLACK);
		g.drawString(s, at + 1, y + 1);
		g.setColor(c);
		g.drawString(s, at, y);
	}
}
