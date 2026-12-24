package net.runelite.client.plugins.zulrah;

import static net.runelite.client.plugins.zulrah.ZulrahHelperPlugin.Phase.*;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Projectile;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.TickPanelPlugin;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.components.LineComponent;

@PluginDescriptor(name = "Zulrah Helper", description = "Marks the tile to stand on now and next, with the prayer to use, and names the phases.",
	tags = {"snake", "pvm", "rotation", "tile", "prayer"}, enabledByDefault = false)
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

		/** The overhead for its first direct attack: 1 missiles, 2 magic (headicons_prayer's order), -1 for none. */
		int prayer()
		{
			if (this == JW || this == END || action.equals("Range")) return 1;
			return this == JE || action.equals("Magic*") ? 2 : -1;
		}

		/** Zulrah's south-west tile from the shrine's middle (ZulrahRotation.Spot). */
		int bossX() { return side.equals("West") ? -12 : side.equals("East") ? 8 : -2; }
		int bossY() { return side.equals("Centre") ? 6 : side.equals("South") ? -5 : 4; }
	}

	/** Where to stand, from the shrine's middle: Devin French's Zulrah plugin's tiles, which it counts from Zulrah's centre as it rises, 8 north of there. */
	enum Stand
	{
		WEST(-5, 8), SOUTH(0, 2), SOUTH_WEST(-4, 4), TOP_EAST(6, 10), TOP_WEST(-4, 11),
		PILLAR_W_IN(-4, 5), PILLAR_W_OUT(-5, 5), PILLAR_E_IN(4, 5), PILLAR_E_OUT(4, 4);

		final int x, y;
		Stand(int x, int y) { this.x = x; this.y = y; }
	}

	private static final String[] NAMES = {"Crimson A", "Crimson B", "Serp", "Tanz"};
	private static final Phase[][] ROTATIONS = {
		{OPEN, RED, BM, GS, RED, BW, CLOUD_S, BS, JW, RED, END},
		{OPEN, RED, BM, CLOUD_W, BS, RED, GE, BS, JW, RED, END},
		{OPEN, GE, RED, BW, GS, BE, CLOUD_M, GW, BM, JE, MINIONS, END},
		{OPEN, BE, GS, BW, RED, GE, SNAKES_S, BW, RANGE_M, BM, JE, MINIONS, END}
	};

	/** The tile for each phase of [ROTATIONS], from the same plugin's patterns A to D. */
	static final Stand[][] STANDS = {
		{Stand.TOP_EAST, Stand.TOP_EAST, Stand.TOP_EAST, Stand.PILLAR_W_IN, Stand.PILLAR_W_IN, Stand.PILLAR_W_IN, Stand.PILLAR_E_OUT, Stand.PILLAR_E_OUT, Stand.TOP_WEST, Stand.TOP_EAST, Stand.TOP_EAST},
		{Stand.TOP_EAST, Stand.TOP_EAST, Stand.TOP_EAST, Stand.SOUTH_WEST, Stand.SOUTH_WEST, Stand.PILLAR_W_IN, Stand.SOUTH, Stand.SOUTH_WEST, Stand.SOUTH_WEST, Stand.TOP_EAST, Stand.TOP_EAST},
		{Stand.TOP_EAST, Stand.TOP_EAST, Stand.TOP_WEST, Stand.WEST, Stand.PILLAR_E_OUT, Stand.PILLAR_E_OUT, Stand.PILLAR_W_OUT, Stand.PILLAR_W_OUT, Stand.TOP_EAST, Stand.TOP_EAST, Stand.TOP_EAST, Stand.TOP_EAST},
		{Stand.TOP_EAST, Stand.TOP_EAST, Stand.PILLAR_W_IN, Stand.PILLAR_W_IN, Stand.PILLAR_E_IN, Stand.PILLAR_E_IN, Stand.PILLAR_E_IN, Stand.PILLAR_W_OUT, Stand.PILLAR_E_IN, Stand.PILLAR_E_IN, Stand.PILLAR_E_IN, Stand.TOP_EAST, Stand.TOP_EAST}
	};

	// Keep every matching position, including when enabled mid-fight. Never infer from time alone.
	private static final class Cursor
	{
		final int rotation, index;
		Cursor(int rotation, int index) { this.rotation = rotation; this.index = index; }
		Phase now() { return ROTATIONS[rotation][index]; }
		Cursor next() { return new Cursor(rotation, index + 1); }
		Stand stand() { return STANDS[rotation][index]; }
	}

	private List<Cursor> options = List.of();
	private NPC boss;
	private volatile List<Mark> marks = List.of();
	private Phase shown;
	private int since;
	private final BufferedImage[] icons = new BufferedImage[3];
	private final ZulrahTiles tiles = new ZulrahTiles(this);
	@Inject private OverlayManager overlayManager;

	/** A tile to draw: [now] or next, in the form's colour ([npc]), with an overhead's icon ([prayer], -1 for none). */
	static final class Mark
	{
		final WorldPoint tile;
		final boolean now;
		final int npc, prayer;
		final String label;
		Mark(WorldPoint tile, boolean now, int npc, int prayer, String label)
		{
			this.tile = tile; this.now = now; this.npc = npc; this.prayer = prayer; this.label = label;
		}
	}

	/** The tiles for the phases still possible: one for now where they agree, and each that can be next. */
	List<Mark> marks(WorldPoint middle, int prayerNow)
	{
		List<Mark> out = new ArrayList<>();
		Set<Stand> at = new LinkedHashSet<>();
		for (Cursor c : options) at.add(c.stand());
		for (Stand s : at)
			out.add(new Mark(middle.dx(s.x).dy(s.y), true, options.get(0).now().npc, prayerNow, options.get(0).now() == RED ? "Dodge" : null));
		Set<Stand> then = new LinkedHashSet<>();
		for (Cursor c : options)
		{
			if (c.now() == END) continue; // the new rotation is not known yet: it starts from this tile
			Cursor n = c.next();
			if (!at.contains(n.stand()) && then.add(n.stand()))
			{
				Phase agreed = agreed(true);
				out.add(new Mark(middle.dx(n.stand().x).dy(n.stand().y), false, n.now().npc, agreed == null ? -1 : agreed.prayer(), "Next"));
			}
		}
		return out;
	}

	/** The overhead for now: the phase's, and in an alternating one the other of the last shot seen ([RANGED_SHOT], [MAGIC_SHOT]). */
	static int prayer(Phase now, int lastShot)
	{
		if (now == null) return -1;
		if (now.alternating() && lastShot != 0) return lastShot == RANGED_SHOT ? 2 : 1;
		return now.prayer();
	}

	private static final int RANGED_SHOT = 2040, MAGIC_SHOT = 2042; // Zulrah.kt's projectiles

	private int lastShot()
	{
		int shot = 0, latest = since;
		for (Projectile p : client.getProjectiles())
			if ((p.getId() == RANGED_SHOT || p.getId() == MAGIC_SHOT) && p.getStartCycle() > latest)
			{
				latest = p.getStartCycle();
				shot = p.getId();
			}
		if (shot != 0) lastShot = shot;
		return lastShot;
	}

	private int lastShot;

	List<Mark> marks() { return marks; }

	Client client() { return client; }

	BufferedImage icon(int prayer) { return prayer < 0 ? null : icons[prayer]; }

	@Override protected void startUp()
	{
		super.startUp();
		overlayManager.add(tiles);
	}

	@Override protected void shutDown()
	{
		overlayManager.remove(tiles);
		super.shutDown();
	}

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
			if (options.isEmpty()) { marks = List.of(); return List.of(); }
			Phase now = agreed(false), next = agreed(true), here = options.get(0).now();
			if (here != shown) { shown = here; since = client.getGameCycle(); lastShot = 0; }
			for (int i = 1; i < icons.length; i++) if (icons[i] == null) icons[i] = rt4.AcademyRuneLiteClient.overhead(i);
			marks = marks(tile.dx(-here.bossX()).dy(-here.bossY()), prayer(now, lastShot()));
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

	@Override protected void resetSession() { boss = null; options = List.of(); marks = List.of(); shown = null; lastShot = 0; }
}
