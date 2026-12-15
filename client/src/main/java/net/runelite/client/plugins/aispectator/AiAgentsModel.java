package net.runelite.client.plugins.aispectator;

import java.awt.FontMetrics;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import rt4.AcademyAgents;
import rt4.AcademyCharacters;

/**
 * academy: what the Agents panel (AiAgentsPanel) lists, from the world's answer (rt4.AcademyAgents.View): one row for the
 * player ("You", first, when they have characters of their own) and one per agent. A row is a character by name, its
 * worlds side by side and one of them picked: the player's main is the character this client plays (or the one the title
 * screen is about to log in), an agent's the one it plays now, else its oldest. The row's dropdown holds its other
 * characters, the alts, the same way. Each world of a character carries its status, action line and the buttons that
 * apply to it: Watch, Take over, Pause / Resume and Stop while an AI plays it, else Log in (Hop in the game); Hand over
 * for the player's own, Take back for an agent's. Agents with every character offline come last. Its text arithmetic
 * too: a line cut to a width with "…", an action line wrapped to two.
 */
final class AiAgentsModel
{
	/** One row of the list: "You" or an agent, its main character, and its alts for the dropdown. */
	static final class Entry
	{
		/** The agent's name, or null: the player's own characters. */
		final String agent;
		final String title;
		/** The machine the agent runs on, or null. */
		final String machine;
		/** The row's character, or null: an agent with no characters yet. */
		final Named main;
		final List<Named> alts = new ArrayList<>();

		Entry(String agent, String title, String machine, Named main)
		{
			this.agent = agent;
			this.title = title;
			this.machine = machine;
			this.main = main;
		}

		/** The key its rows are kept by. */
		String key()
		{
			return agent == null ? "" : agent;
		}

		/** Its characters, one row each: its main, then the others. */
		List<Named> rows()
		{
			List<Named> out = new ArrayList<>();
			if (main != null)
			{
				out.add(main);
			}
			out.addAll(alts);
			return out;
		}

		/** Whether none of its characters is in a world. */
		boolean offline()
		{
			if (main != null && !main.offline())
			{
				return false;
			}
			for (Named n : alts)
			{
				if (!n.offline())
				{
					return false;
				}
			}
			return true;
		}
	}

	/** A row's icon buttons, each with its word as the tooltip. */
	enum Act
	{
		WATCH("Watch"), TAKE_OVER("Take over"), PAUSE("Pause"), RESUME("Resume"), STOP("Stop"), LOG_IN("Log in"), HOP("Hop");

		final String word;

		Act(String word)
		{
			this.word = word;
		}
	}

	/** A character by name: the same name on each of its worlds, one of them picked. */
	static final class Named
	{
		final String name, shown;
		final List<Line> worlds = new ArrayList<>();
		/** The world shown until the player picks one: this client's, else the most active. */
		Line pick;

		Named(String name)
		{
			this.name = name;
			this.shown = AcademyCharacters.shownName(name);
		}

		/** Its world [worldId], else the default pick. */
		Line at(int worldId)
		{
			for (Line l : worlds)
			{
				if (l.c.worldId == worldId)
				{
					return l;
				}
			}
			return pick;
		}

		boolean offline()
		{
			for (Line l : worlds)
			{
				if (!"offline".equals(l.c.status))
				{
					return false;
				}
			}
			return true;
		}
	}

	/** What a row says right of the name: one status, the most urgent. */
	enum Kind
	{
		DANGER, DOING, PAUSED, WAITING, ONLINE, LOGGED_OUT, OFFLINE
	}

	static final class Status
	{
		final Kind kind;
		final String text;

		Status(Kind kind, String text)
		{
			this.kind = kind;
			this.text = text;
		}
	}

	/**
	 * [c]'s one status: its hitpoints while in danger (under a third of its most, or under a half in the Wilderness),
	 * else what it is doing (its action line; "Running" without one), Paused, Stopping, Waiting, Online (the person
	 * plays it); offline, "Logged out" for your own and "Offline" for an agent's.
	 */
	static Status status(AcademyAgents.Char c)
	{
		String s = c.status == null ? "offline" : c.status;
		if (!"offline".equals(s) && danger(c))
		{
			return new Status(Kind.DANGER, c.hp + "/" + c.maxHp + " hitpoints");
		}
		switch (s)
		{
			case "running":
				String line = plain(c.line);
				return new Status(Kind.DOING, line.isEmpty() ? "Running" : line);
			case "paused":
				return new Status(Kind.PAUSED, "Paused");
			case "stopping":
				return new Status(Kind.PAUSED, "Stopping");
			case "waiting":
				return new Status(Kind.WAITING, "Waiting");
			case "online":
				return new Status(Kind.ONLINE, "Online");
			default:
				return c.agent == null ? new Status(Kind.LOGGED_OUT, "Logged out") : new Status(Kind.OFFLINE, "Offline");
		}
	}

	/** Whether [c]'s hitpoints are under a third of its most, or under a half in the Wilderness. */
	static boolean danger(AcademyAgents.Char c)
	{
		if (c.hp == null || c.maxHp == null || c.maxHp <= 0)
		{
			return false;
		}
		boolean wild = c.wilderness != null && c.wilderness > 0;
		return wild ? c.hp * 2 < c.maxHp : c.hp * 3 < c.maxHp;
	}

	/** The watched row's second line: "Total 1,273   Rank 1,204", or null when neither is known. */
	static String standing(AcademyAgents.Char c)
	{
		List<String> parts = new ArrayList<>();
		if (c.total != null && c.total > 0)
		{
			parts.add(String.format("Total %,d", c.total));
		}
		if (c.rank != null)
		{
			parts.add(String.format("Rank %,d", c.rank));
		}
		return parts.isEmpty() ? null : String.join("   ", parts);
	}

	/** Places [c] climbed since yesterday ended (negative: fell); 0 when not known. */
	static int climbed(AcademyAgents.Char c)
	{
		return c.rank == null || c.rankYesterday == null ? 0 : c.rankYesterday - c.rank;
	}

	/** One character on one world, and what may be done with it. */
	static final class Line
	{
		final AcademyAgents.Char c;
		final String status, world;
		/** What its row says right of the name. */
		final Status one;
		/** Its action line, or "": what the AI last said or did, else its goal. */
		final String line;
		final boolean watch, takeOver, pause, resume, stop, handOver, takeBack;
		/** Log in (on the title screen) or Hop (in the game), or null: an AI plays it, or this client is on it. */
		final String logIn;

		/**
		 * [c], with [agents]: whether the account has an agent to hand it to; [inGame]: whether this client is in the game;
		 * [here]: whether it is the character this client plays.
		 */
		Line(AcademyAgents.Char c, boolean agents, boolean inGame, boolean here)
		{
			this.c = c;
			this.status = AcademyAgents.word(c.status);
			this.world = c.worldName == null || c.worldName.isEmpty() ? "World " + c.number : c.worldName;
			this.line = plain(c.line);
			this.one = AiAgentsModel.status(c);
			boolean ai = AcademyAgents.ai(c.status);
			watch = ai && !here;
			takeOver = ai && !here;
			pause = ai && !"paused".equals(c.status) && !"stopping".equals(c.status);
			resume = "paused".equals(c.status);
			stop = ai && !"stopping".equals(c.status);
			logIn = ai || here ? null : inGame ? "Hop" : "Log in";
			handOver = c.agent == null && agents;
			takeBack = c.agent != null;
		}

		/** Its icon buttons, left to right: what an AI on it allows, else Log in or Hop. */
		List<Act> acts()
		{
			List<Act> out = new ArrayList<>();
			if (watch)
			{
				out.add(Act.WATCH);
			}
			if (takeOver)
			{
				out.add(Act.TAKE_OVER);
			}
			if (pause)
			{
				out.add(Act.PAUSE);
			}
			if (resume)
			{
				out.add(Act.RESUME);
			}
			if (stop)
			{
				out.add(Act.STOP);
			}
			if (logIn != null)
			{
				out.add("Hop".equals(logIn) ? Act.HOP : Act.LOG_IN);
			}
			return out;
		}
	}

	private AiAgentsModel()
	{
	}

	/**
	 * The entries of [v]: the player's own first (when there are any), then each agent as the world lists them, those with
	 * every character offline (or none) last. [me] is
	 * the character this client plays ([inGame]) or is about to log in (the world's key, or null), on world id [meWorld]
	 * (0: any).
	 */
	static List<Entry> entries(AcademyAgents.View v, String me, int meWorld, boolean inGame)
	{
		List<Entry> out = new ArrayList<>();
		if (v == null)
		{
			return out;
		}
		boolean agents = v.agents != null && !v.agents.isEmpty();
		if (v.own != null && !v.own.isEmpty())
		{
			out.add(entry(null, "You", null, mine(v.own, me, meWorld), v.own, agents, inGame, me, meWorld));
		}
		if (agents)
		{
			List<Entry> idle = new ArrayList<>();
			for (AcademyAgents.Agent a : v.agents)
			{
				Entry e = entry(a.name, a.name, a.machine, best(a.characters), a.characters, true, inGame, me, meWorld);
				(e.offline() ? idle : out).add(e);
			}
			out.addAll(idle);
		}
		return out;
	}

	/** An entry: [all] by name, the name of [main] its row and its world picked, the other names its alts. */
	private static Entry entry(String agent, String title, String machine, AcademyAgents.Char main, List<AcademyAgents.Char> all,
		boolean agents, boolean inGame, String me, int meWorld)
	{
		Map<String, Named> byName = new LinkedHashMap<>();
		for (AcademyAgents.Char c : all)
		{
			byName.computeIfAbsent(c.name, Named::new).worlds.add(new Line(c, agents, inGame, inGame && is(c, me, meWorld)));
		}
		Entry e = new Entry(agent, title, machine, main == null ? null : byName.get(main.name));
		for (Named n : byName.values())
		{
			n.pick = pick(n, main, me, meWorld);
			if (n != e.main)
			{
				e.alts.add(n);
			}
		}
		return e;
	}

	/** [n]'s world shown first: the row's main or [me] on [world], else its most active. */
	private static Line pick(Named n, AcademyAgents.Char main, String me, int world)
	{
		Line top = null;
		for (Line l : n.worlds)
		{
			if (l.c == main || is(l.c, me, world))
			{
				return l;
			}
			if (top == null || rank(l.c.status) < rank(top.c.status))
			{
				top = l;
			}
		}
		return top;
	}

	/** Whether [c] is [me] on world [world] (0: any). */
	private static boolean is(AcademyAgents.Char c, String me, int world)
	{
		return me != null && me.equals(c.name) && (world == 0 || world == c.worldId);
	}

	/** The player's main: [me] on [world], else [me] on any world, else the most active of [own]. */
	static AcademyAgents.Char mine(List<AcademyAgents.Char> own, String me, int world)
	{
		for (AcademyAgents.Char c : own)
		{
			if (is(c, me, world))
			{
				return c;
			}
		}
		for (AcademyAgents.Char c : own)
		{
			if (is(c, me, 0))
			{
				return c;
			}
		}
		return best(own);
	}

	/**
	 * The hotkeys' next (+1) or previous (-1) of [playing] (rt4.AcademyAgents.playing: the characters an AI plays, in the
	 * panel's order) after the one [watched] on world [world], round the ends; this client's own character ([self] on
	 * [world]) is skipped. Null when there is no other.
	 */
	static AcademyAgents.Char next(List<AcademyAgents.Char> playing, String watched, String self, int world, int dir)
	{
		List<AcademyAgents.Char> rows = new ArrayList<>();
		int at = -1;
		for (AcademyAgents.Char c : playing)
		{
			if (!is(c, self, world))
			{
				if (is(c, watched, world))
				{
					at = rows.size();
				}
				rows.add(c);
			}
		}
		if (rows.isEmpty() || at >= 0 && rows.size() == 1)
		{
			return null;
		}
		return at < 0 ? rows.get(dir > 0 ? 0 : rows.size() - 1) : rows.get(Math.floorMod(at + dir, rows.size()));
	}

	private static final List<String> RANK = java.util.Arrays.asList("running", "waiting", "paused", "stopping", "online", "offline");

	/** The most active of [chars] (an AI's before the person's, the person's before nobody's; the oldest of equals), or null. */
	static AcademyAgents.Char best(List<AcademyAgents.Char> chars)
	{
		AcademyAgents.Char top = null;
		for (AcademyAgents.Char c : chars)
		{
			if (top == null || rank(c.status) < rank(top.status))
			{
				top = c;
			}
		}
		return top;
	}

	private static int rank(String status)
	{
		int i = RANK.indexOf(status);
		return i < 0 ? RANK.size() : i;
	}

	// ---- text to a width ----

	static final String ELLIPSIS = "…";

	/** [text] without the game's tags (<col=ff0000>, </col>, <img=1>, <br> ...), trimmed; null as "". */
	static String plain(String text)
	{
		return text == null ? "" : text.replaceAll("<[^>]*>", "").trim();
	}

	/**
	 * [text] in at most [max] lines no wider than [width] px by [fm], broken between words; what does not fit ends the last
	 * line with "…".
	 */
	static List<String> wrap(String text, FontMetrics fm, int width, int max)
	{
		List<String> lines = new ArrayList<>();
		String rest = text.trim().replaceAll("\\s+", " ");
		while (!rest.isEmpty())
		{
			if (lines.size() == max - 1 || fm.stringWidth(rest) <= width)
			{
				lines.add(fit(rest, fm, width));
				break;
			}
			int end = 0; // the longest run of whole words that fits
			for (int sp = rest.indexOf(' '); sp > 0 && fm.stringWidth(rest.substring(0, sp)) <= width; sp = rest.indexOf(' ', sp + 1))
			{
				end = sp;
			}
			if (end == 0)
			{
				lines.add(fit(rest, fm, width)); // its first word is wider than the line
				break;
			}
			lines.add(rest.substring(0, end));
			rest = rest.substring(end + 1);
		}
		return lines;
	}

	/** [text] when it is no wider than [width] px by [fm], else cut (after a whole word, where one fits) and ended "…". */
	static String fit(String text, FontMetrics fm, int width)
	{
		if (fm.stringWidth(text) <= width)
		{
			return text;
		}
		int n = text.length();
		while (n > 0 && fm.stringWidth(text.substring(0, n).trim() + ELLIPSIS) > width)
		{
			n--;
		}
		int sp = text.lastIndexOf(' ', n);
		if (sp > 0 && text.charAt(n) != ' ')
		{
			n = sp; // the word it would cut goes whole
		}
		return text.substring(0, n).trim() + ELLIPSIS;
	}
}
