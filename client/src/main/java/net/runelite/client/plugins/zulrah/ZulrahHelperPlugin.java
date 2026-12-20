package net.runelite.client.plugins.zulrah;

import static net.runelite.client.plugins.zulrah.ZulrahHelperPlugin.Phase.*;

import java.util.ArrayList;
import java.util.List;
import net.runelite.api.NPC;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.TickPanelPlugin;
import net.runelite.client.ui.overlay.components.LineComponent;

@PluginDescriptor(name = "Zulrah Helper", description = "Track visible forms and shrine positions. Preview the next phase, prayer and attack style.",
	tags = {"snake", "pvm", "rotation"}, enabledByDefault = false)
public class ZulrahHelperPlugin extends TickPanelPlugin
{
	// ZulrahRotation.kt. A green snake at the same spot can be ordinary or alternating.
	enum Phase
	{
		OPEN("Centre", "Clouds", 8720, 26, 1),
		END("Centre", "Range", 8720, 26, 1),
		RED("Centre", "Dodge whip", 8721, 26, 1),
		BM("Centre", "Magic*", 8722, 26, 1),
		BS("South", "Magic*", 8722, 26, 54),
		BW("West", "Magic*", 8722, 16, 63),
		BE("East", "Magic*", 8722, 36, 63),
		GS("South", "Range", 8720, 26, 54),
		GW("West", "Range", 8720, 16, 63),
		GE("East", "Range", 8720, 36, 63),
		CLOUD_S("South", "Clouds", 8720, 26, 54),
		SNAKES_S("South", "Snakes", 8720, 26, 54),
		CLOUD_W("West", "Clouds", 8720, 16, 63),
		CLOUD_M("Centre", "Clouds", 8720, 26, 1),
		RANGE_M("Centre", "Range", 8720, 26, 1),
		MINIONS("Centre", "Snakes", 8722, 26, 1),
		JW("West", "Range first", 8720, 16, 63),
		JE("East", "Magic first", 8720, 36, 63);

		final String side, action;
		final int npc, x, y;
		Phase(String side, String action, int npc, int x, int y)
		{
			this.side = side;
			this.action = action;
			this.npc = npc;
			this.x = x;
			this.y = y;
		}

		boolean matches(int id, int dx, int dy) { return npc == id && x == dx && y == dy; }
		boolean alternating() { return this == JW || this == JE; }
	}

	private static final String[] NAMES = {"Crimson A", "Crimson B", "Serp", "Tanz"};
	private static final Phase[][] ROTATIONS = {
		{OPEN, RED, BM, GS, RED, BW, CLOUD_S, BS, JW, RED, END},
		{OPEN, RED, BM, CLOUD_W, BS, RED, GE, BS, JW, RED, END},
		{OPEN, GE, RED, BW, GS, BE, CLOUD_M, GW, BM, JE, MINIONS, END},
		{OPEN, BE, GS, BW, RED, GE, SNAKES_S, BW, RANGE_M, BM, JE, MINIONS, END}
	};

	// Keep every matching position, including when enabled mid-fight. Never infer from time alone.
	private static final class Cursor
	{
		final int rotation, index;
		Cursor(int rotation, int index) { this.rotation = rotation; this.index = index; }
		Phase now() { return ROTATIONS[rotation][index]; }
		Cursor next() { return new Cursor(rotation, index + 1); }
	}

	private List<Cursor> options = List.of();
	private NPC boss;

	void observe(int id, int x, int y)
	{
		if (!options.isEmpty() && options.get(0).now().matches(id, x, y)) return;
		List<Cursor> matches = new ArrayList<>();
		for (Cursor c : options)
		{
			if (c.now() == END)
			{
				for (int r = 0; r < ROTATIONS.length; r++)
					if (ROTATIONS[r][1].matches(id, x, y)) matches.add(new Cursor(r, 1));
				continue;
			}
			Cursor next = c.next();
			if (next.now().matches(id, x, y)) matches.add(next);
		}
		if (matches.isEmpty())
		{
			for (int r = 0; r < ROTATIONS.length; r++)
				for (int i = 0; i < ROTATIONS[r].length; i++)
					if (ROTATIONS[r][i].matches(id, x, y)) matches.add(new Cursor(r, i));
		}
		options = matches;
	}

	Phase agreed(boolean next)
	{
		Phase answer = null;
		for (Cursor c : options)
		{
			if (next && c.now() == END) return null;
			Phase phase = next ? c.next().now() : c.now();
			if (answer != null && answer != phase) return null;
			answer = phase;
		}
		return answer;
	}

	private static final int VARP_PHASE = 3993;

	// A player who turns the panel on halfway through a fight sees the same possibilities as a spectator from the start.
	void sync(int state)
	{
		int phase = state >>> 4;
		List<Cursor> visible = new ArrayList<>();
		for (int r = 0; r < ROTATIONS.length; r++)
			if ((state & (1 << r)) != 0 && phase < ROTATIONS[r].length) visible.add(new Cursor(r, phase));
		options = visible;
	}

	String nextChoices()
	{
		if (options.isEmpty()) return "";
		Phase now = options.get(0).now();
		if (now == END || now == OPEN) return "Red mid / green or blue east";
		return options.stream().map(c -> c.next().now().side).distinct().collect(java.util.stream.Collectors.joining(" or "));
	}

	@Override protected List<LineComponent> snapshot()
	{
		for (NPC npc : client.getNpcs())
		{
			int id = npc.getId();
			if (id < 8720 || id > 8722) continue;
			if (boss != npc) resetSession();
			boss = npc;
			WorldPoint tile = npc.getWorldLocation();
			int state = client.getVarpValue(VARP_PHASE);
			if (state != 0) sync(state);
			else observe(id, tile.getRegionX(), tile.getRegionY());
			if (options.isEmpty()) return List.of();
			Phase now = agreed(false), next = agreed(true);
			List<LineComponent> lines = new ArrayList<>();
			lines.add(line("Zulrah", options.size() == 1 ? NAMES[options.get(0).rotation] : "Tracking"));
			lines.add(line(options.get(0).now().side, id == 8722 ? "Use ranged" : "Use magic"));
			if (now != null)
			{
				if (now == END) lines.add(line("Then", "Clouds"));
				lines.add(line(now.alternating() ? "Alternate" : "Defence", now.action));
				if (now.npc == 8722 && now != Phase.MINIONS) lines.add(line("*Can also range", ""));
			}
			if (next == null) lines.add(line("Next", nextChoices()));
			else
			{
				lines.add(line("Next", next.side + (next.alternating() ? " (Jad)" : "")));
				lines.add(line(next.npc == 8722 ? "Ranged" : "Magic", next.action));
			}
			return lines;
		}
		resetSession();
		return List.of();
	}

	@Override protected void resetSession() { boss = null; options = List.of(); }
}
