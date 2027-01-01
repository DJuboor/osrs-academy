package net.runelite.client.plugins.aispectator;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import net.runelite.api.Skill;

/**
 * academy: what GET /api/copilot/spectate answers (platform.agent.Spectate on the world), and the plugin's arithmetic
 * on it: the dots of a route, the status, the panel's lines and columns, the stats' rates and numbers, and the
 * inventory's changes.
 */
public final class AiSpectatorView
{
	boolean active;
	String state;
	String goal;
	boolean waiting;
	boolean busy;
	List<Said> said;
	List<Action> actions;
	Route route;
	long now;
	long since;
	long playedMs;
	int clicks;
	int levels;
	Map<String, Long> xp;
	Map<String, Integer> kills;
	Map<String, Long> items;

	static final class Said
	{
		long t;
		String text;
	}

	/** One click the AI made: kind walk, npc, object, ground, player or item; where; the NPC's index or the thing's id. */
	static final class Action
	{
		long seq;
		long t;
		String kind;
		String label;
		int x, y, z;
		int npc = -1;
		int id = -1;
	}

	static final class Route
	{
		int[] dest;
		/** [x, y, z, starts a new piece] */
		List<int[]> path;
		List<Stop> stops;
		String next;
	}

	static final class Stop
	{
		int x, y, z;
		String label;
	}

	static final String RUNNING = "Running", PAUSED = "Paused", WAITING = "Waiting", THINKING = "Thinking";
	static final String ELLIPSIS = "…";
	/** A click within this long, or a walk or an animation under way, is the AI running; longer with none, it is thinking. */
	static final long BUSY_MS = 3000;

	/** The status word: paused; running and waiting in copilot_wait for its player; running and acting; or thinking. */
	static String status(String state, boolean waiting, long sinceClickMs, boolean moving)
	{
		if ("paused".equals(state))
		{
			return PAUSED;
		}
		if (waiting)
		{
			return WAITING;
		}
		return sinceClickMs < BUSY_MS || moving ? RUNNING : THINKING;
	}

	/** The first piece is drawn from the character only while it is this near its line (local units: three tiles). */
	static final int ON_LINE = 3 * 128;
	/** How far along the line the character may have come since the world sent it (a run of a few seconds). */
	static final int WALKED = 16 * 128;

	/**
	 * The dots of a route on the ground, in local units (128 a tile, a tile's centre at +64) of the scene at [baseX],
	 * [baseY]: only the pieces on [plane], and the dots in the scene. Along each piece one every [spacing], measured back
	 * from its end, so they are evenly spaced round its corners and hold still on the ground as the walk eats into its
	 * start. The first piece (the walk under way) starts at [from], the character's own place now (null: as sent): the
	 * part of the line behind it is dropped.
	 */
	public static List<int[]> dots(List<int[]> path, int baseX, int baseY, int plane, int spacing, int sceneSize, int[] from)
	{
		List<int[]> out = new ArrayList<>();
		if (path == null)
		{
			return out;
		}
		// the pieces on the plane shown: a new one past each crossing (no line between two), or where the path changes plane
		List<List<double[]>> pieces = new ArrayList<>();
		List<double[]> piece = null;
		for (int i = 0; i < path.size(); i++)
		{
			int[] p = path.get(i);
			if (p[2] != plane)
			{
				piece = null;
				continue;
			}
			if (piece == null || p[3] == 1)
			{
				pieces.add(piece = new ArrayList<>());
			}
			piece.add(new double[] {((p[0] - baseX) << 7) + 64, ((p[1] - baseY) << 7) + 64});
		}
		if (from != null && !pieces.isEmpty() && path.get(0)[2] == plane)
		{
			pieces.set(0, fromHere(pieces.get(0), from));
		}
		int max = sceneSize << 7;
		for (List<double[]> line : pieces)
		{
			for (double[] d : spaced(line, spacing))
			{
				int x = (int) Math.round(d[0]), y = (int) Math.round(d[1]);
				if (x >= 128 && y >= 128 && x < max - 128 && y < max - 128)
				{
					out.add(new int[] {x, y});
				}
			}
		}
		return out;
	}

	/**
	 * [line] from [from] on: [from], then the line's points past its stretch nearest [from], among the stretches that
	 * begin within [WALKED] of its start (what the character has walked since the world sent it; a route that later comes
	 * back past it is not cut there). [line] itself when [from] is farther than that from all of them.
	 */
	static List<double[]> fromHere(List<double[]> line, int[] from)
	{
		int best = -1;
		double bestDistance = ON_LINE, along = 0;
		for (int i = 0; i + 1 < line.size() && along <= WALKED; i++)
		{
			double[] a = line.get(i), b = line.get(i + 1);
			double d = toSegment(from[0], from[1], a, b);
			if (d <= bestDistance)
			{
				best = i;
				bestDistance = d;
			}
			along += Math.hypot(b[0] - a[0], b[1] - a[1]);
		}
		if (best < 0)
		{
			return line;
		}
		List<double[]> out = new ArrayList<>();
		out.add(new double[] {from[0], from[1]});
		out.addAll(line.subList(best + 1, line.size()));
		return out;
	}

	/** How far ([x], [y]) is from the stretch [a] to [b]. */
	private static double toSegment(double x, double y, double[] a, double[] b)
	{
		double dx = b[0] - a[0], dy = b[1] - a[1], length2 = dx * dx + dy * dy;
		double t = length2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * dx + (y - a[1]) * dy) / length2));
		return Math.hypot(x - (a[0] + t * dx), y - (a[1] + t * dy));
	}

	/**
	 * Points along [line] one every [spacing], measured back from its end (the end itself left to its circle): even round
	 * the corners, and each where it was as the line's start is cut shorter.
	 */
	static List<double[]> spaced(List<double[]> line, int spacing)
	{
		List<double[]> out = new ArrayList<>();
		double next = spacing; // from the stretch's far end back to the next dot
		for (int k = line.size() - 1; k > 0; k--)
		{
			double[] a = line.get(k - 1), b = line.get(k);
			double length = Math.hypot(b[0] - a[0], b[1] - a[1]);
			for (; next <= length; next += spacing)
			{
				out.add(new double[] {b[0] + (a[0] - b[0]) * next / length, b[1] + (a[1] - b[1]) * next / length});
			}
			next -= length;
		}
		return out;
	}

	/** XP an hour from [xp] in [ms] of play; 0 before half a minute, too short a time to say. */
	static long perHour(long xp, long ms)
	{
		return ms < 30_000 ? 0 : Math.round(xp * 3_600_000.0 / ms);
	}

	/** 950, 1.2k, 99.9k, 171k, 1.7m: one decimal under 100 of a unit, none from 100. */
	static String shortNumber(long n)
	{
		long a = Math.abs(n);
		String s = Long.toString(a);
		double scale = 1;
		String[] units = {"k", "m", "b"};
		for (int i = 0; a >= 1000 && i < units.length; i++)
		{
			scale *= 1000;
			double v = a / scale;
			if (Math.round(v * 10) < 1000)
			{
				s = String.format(Locale.ROOT, "%.1f", Math.round(v * 10) / 10.0) + units[i];
				break;
			}
			if (Math.round(v) < 1000 || i == units.length - 1)
			{
				s = Math.round(v) + units[i];
				break;
			}
		}
		return n < 0 ? "-" + s : s;
	}

	/** 4:05, 1:02:03. */
	static String duration(long ms)
	{
		long s = ms / 1000, h = s / 3600, m = s / 60 % 60;
		return h > 0 ? String.format("%d:%02d:%02d", h, m, s % 60) : String.format("%d:%02d", m, s % 60);
	}

	/** [text] on one line at most [width] wide as [measure] measures it: whole, or cut after a word with an ellipsis. */
	static String fit(String text, int width, ToIntFunction<String> measure)
	{
		String s = text == null ? "" : text.trim().replaceAll("\\s+", " ");
		if (measure.applyAsInt(s) <= width)
		{
			return s;
		}
		String[] words = s.split(" ");
		String line = "";
		for (String word : words)
		{
			String next = line.isEmpty() ? word : line + " " + word;
			if (measure.applyAsInt(trimEnd(next) + ELLIPSIS) > width)
			{
				break;
			}
			line = next;
		}
		if (line.isEmpty()) // one word too long for the line: cut inside it
		{
			int n = words[0].length();
			while (n > 0 && measure.applyAsInt(words[0].substring(0, n) + ELLIPSIS) > width)
			{
				n--;
			}
			return words[0].substring(0, n) + ELLIPSIS;
		}
		return trimEnd(line) + ELLIPSIS;
	}

	/**
	 * The one line over the character's head, as the game's overhead chat is one: the AI's newest [said] line, whole or
	 * cut at a word to [width]; none while the game shows the character's own overhead chat ([gameChat]) there.
	 */
	static String overhead(String said, boolean gameChat, int width, ToIntFunction<String> measure)
	{
		return said == null || gameChat ? null : fit(said, width, measure);
	}

	private static String trimEnd(String s)
	{
		return s.replaceAll("[\\s,;:.\\-]+$", "");
	}

	/**
	 * The stats table's right edges in a panel [width] wide with [pad] each side: the gained XP's, then the XP an
	 * hour's, a column [rateWidth] wide (its widest value) at the panel's edge with [gap] before it. Fixed for the
	 * panel, so the columns line up row to row and stay put as the numbers change.
	 */
	static int[] columns(int width, int pad, int rateWidth, int gap)
	{
		int rate = width - pad;
		return new int[] {rate - rateWidth - gap, rate};
	}

	/** Pause / Resume and Stop show only while the mouse is over the panel or set to always show; never in streamer mode. */
	static boolean showControls(boolean streamer, boolean always, boolean hovered)
	{
		return !streamer && (always || hovered);
	}

	/** The client's skill of the world's skill name (530's Runecrafting is RuneLite's Runecraft); null: none. */
	static Skill skill(String name)
	{
		for (Skill s : Skill.values())
		{
			if (name.startsWith(s.getName()))
			{
				return s;
			}
		}
		return null;
	}

	/** The kills as their total and the most-killed with its count ("11", "Brawler 4"); its name alone when the only one. */
	static String[] kills(Map<String, Integer> kills)
	{
		if (kills == null || kills.isEmpty())
		{
			return null;
		}
		int total = kills.values().stream().mapToInt(Integer::intValue).sum();
		Map.Entry<String, Integer> top = kills.entrySet().stream()
			.min(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()).thenComparing(Map.Entry.comparingByKey())).get();
		return new String[] {Integer.toString(total), kills.size() == 1 ? top.getKey() : top.getKey() + " " + top.getValue()};
	}

	/** The [n] skills with the most XP gained, the most first. */
	static List<Map.Entry<String, Long>> topSkills(Map<String, Long> xp, int n)
	{
		if (xp == null)
		{
			return new ArrayList<>();
		}
		return xp.entrySet().stream().filter(e -> e.getValue() > 0)
			.sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder()).thenComparing(Map.Entry.comparingByKey()))
			.limit(n).collect(Collectors.toList());
	}

	/** What the items changed by are worth at [price] (an item's id to its guide price): gains less losses. */
	static long lootValue(Map<String, Long> items, IntUnaryOperator price)
	{
		long sum = 0;
		if (items != null)
		{
			for (Map.Entry<String, Long> e : items.entrySet())
			{
				sum += e.getValue() * price.applyAsInt(Integer.parseInt(e.getKey()));
			}
		}
		return sum;
	}

	/** Each item whose count changed from [before] to [after] (item id to count), by how much. */
	static Map<Integer, Integer> diff(Map<Integer, Integer> before, Map<Integer, Integer> after)
	{
		Map<Integer, Integer> out = new HashMap<>();
		Set<Integer> ids = new HashSet<>(before.keySet());
		ids.addAll(after.keySet());
		for (int id : ids)
		{
			int d = after.getOrDefault(id, 0) - before.getOrDefault(id, 0);
			if (d != 0)
			{
				out.put(id, d);
			}
		}
		return out;
	}

	/** Hitpoints under [percent] of the most: the AI may need its player. */
	static boolean danger(int hp, int max, int percent)
	{
		return max > 0 && hp > 0 && hp * 100 < max * percent;
	}

	/** [text] in lines of at most [width] characters, broken between words, at most [lines] of them (the last cut with ...). */
	static List<String> wrap(String text, int width, int lines)
	{
		List<String> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.trim().split("\\s+"))
		{
			if (line.length() > 0 && line.length() + 1 + word.length() > width)
			{
				out.add(line.toString());
				line.setLength(0);
			}
			line.append(line.length() > 0 ? " " : "").append(word);
		}
		if (line.length() > 0)
		{
			out.add(line.toString());
		}
		if (out.size() > lines)
		{
			List<String> cut = new ArrayList<>(out.subList(0, lines));
			String last = cut.get(lines - 1);
			cut.set(lines - 1, (last.length() > width - 3 ? last.substring(0, width - 3) : last) + "...");
			return cut;
		}
		return out;
	}
}
