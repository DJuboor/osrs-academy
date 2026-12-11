package net.runelite.client.plugins.questing;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * academy: the speedrun panel's lines (mockup d) from the world's view of the run (the server's QuestingStore.panel):
 * one line a guide step, its name, its delta against your best's split and its time (a split passed) or your best's
 * time for it (ahead, grey); the step under way lit; then Time, vs best, vs record and the next trophy. The colours
 * are LiveSplit's default layout's: ahead and gaining, ahead and losing, behind and gaining, behind and losing, and gold
 * for a segment faster than your best's same segment.
 */
public final class QuestingSplits
{
	static final Color AHEAD_GAINING = new Color(0x00cc36), AHEAD_LOSING = new Color(0x52cc73), BEHIND_GAINING = new Color(0xcc5c52),
		BEHIND_LOSING = new Color(0xcc1200), BEST_SEGMENT = new Color(0xd8af1f), AHEAD_GREY = new Color(0x9f9f9f);

	/** A panel line: its name, the delta (empty for none) and its colour, the time and its colour, and whether it is the step under way. */
	static final class Line
	{
		final String name, delta, time;
		final Color deltaColor, timeColor;
		final boolean current;

		Line(String name, String delta, Color deltaColor, String time, Color timeColor, boolean current)
		{
			this.name = name;
			this.delta = delta;
			this.deltaColor = deltaColor;
			this.time = time;
			this.timeColor = timeColor;
			this.current = current;
		}
	}

	private QuestingSplits()
	{
	}

	/** Ticks as the boards write a time: m:ss.t. */
	static String time(int ticks, int tickMs)
	{
		long tenths = (long) ticks * tickMs / 100;
		return String.format("%d:%02d.%d", tenths / 600, tenths / 10 % 60, tenths % 10);
	}

	/** The difference in seconds, signed: "+0.8", "-1.2". */
	static String delta(int ticks, int reference, int tickMs)
	{
		long tenths = (long) (ticks - reference) * tickMs / 100;
		return (tenths >= 0 ? "+" : "-") + Math.abs(tenths) / 10 + "." + Math.abs(tenths) % 10;
	}

	/** A step id as the panel names it: "start" Start, "deliver-cake" Deliver cake. */
	static String name(String id)
	{
		String s = id.replace('-', ' ');
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	/** LiveSplit's colour for a split [ticks] against your best's [best], given the delta at the split before ([before], ticks). */
	static Color colour(int ticks, int best, int segment, Integer bestSegment, int before)
	{
		if (bestSegment != null && segment < bestSegment)
		{
			return BEST_SEGMENT;
		}
		int d = ticks - best;
		if (d <= 0)
		{
			return d <= before ? AHEAD_GAINING : AHEAD_LOSING;
		}
		return d <= before ? BEHIND_GAINING : BEHIND_LOSING;
	}

	@SuppressWarnings("unchecked")
	static Map<String, Number> splits(Object o)
	{
		return o instanceof Map ? (Map<String, Number>) ((Map<String, Object>) o).get("splits") : Collections.emptyMap();
	}

	static int ticks(Object n)
	{
		return n instanceof Number ? ((Number) n).intValue() : 0;
	}

	/** The step lines for [run] at [elapsed] ticks. */
	@SuppressWarnings("unchecked")
	static List<Line> lines(Map<String, Object> run, int elapsed)
	{
		int tickMs = ticks(run.get("tickMs"));
		List<String> steps = (List<String>) run.getOrDefault("steps", Collections.emptyList());
		Map<String, Number> done = (Map<String, Number>) run.getOrDefault("splits", Collections.emptyMap());
		Map<String, Number> best = splits(run.get("best"));
		String current = (String) run.get("step");
		List<Line> out = new ArrayList<>();
		int before = 0, previous = 0, previousBest = 0;
		for (String id : steps)
		{
			Number t = done.get(id), b = best == null ? null : best.get(id);
			if (t != null)
			{
				int ticks = t.intValue();
				String d = b == null ? "" : delta(ticks, b.intValue(), tickMs);
				Color c = b == null ? Color.WHITE : colour(ticks, b.intValue(), ticks - previous, b.intValue() - previousBest, before);
				out.add(new Line(name(id), d, c, time(ticks, tickMs), Color.WHITE, false));
				if (b != null)
				{
					before = ticks - b.intValue();
					previousBest = b.intValue();
				}
				previous = ticks;
			}
			else if (id.equals(current))
			{
				String d = b == null ? "" : delta(elapsed, b.intValue(), tickMs);
				out.add(new Line(name(id), d, b == null || elapsed <= b.intValue() ? AHEAD_GAINING : BEHIND_LOSING, time(elapsed, tickMs), Color.WHITE, true));
			}
			else
			{
				out.add(new Line(name(id), "", AHEAD_GREY, b == null ? "-" : time(b.intValue(), tickMs), AHEAD_GREY, false));
			}
		}
		return out;
	}
}
