package rt4;

import com.google.gson.Gson;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * academy: the Fleet view's Command page, for more characters than its tiles hold: the surface map with a dot a
 * character, coloured by how it is (the world's /api/agents/mine/fleet), what needs its player on the left grouped by
 * cause with a button each, and every character by group on the right. The map is dragged (or the arrows move it) and
 * the wheel or its buttons zoom it, out to the whole surface; All shows every character on it, and those in a place it
 * does not have (an instance, another realm) stand in a strip in its corner. A dot, a name, a group or a box dragged with Shift
 * selects (Shift adds; 1-9 a group); the bar's orders go to the selected (/api/agents/mine/order). Nothing moves a
 * character but its player's order.
 */
public final class AcademyFleetCommand {
	/** One character as the feed gives it. */
	static final class Char {
		String name, need, line, question, place, foe, skill;
		/** Why its last action failed; null: it did not. */
		String fault;
		/** Whether what the player types is read: by an AI, or a script that listens. */
		boolean hears = true;
		boolean here, ai, held;
		Integer x, y, z, hp, maxHp;
		long idleNow, silent;
	}

	/** Characters under one name: the player's own ([saved]), or those doing the same thing. */
	static final class Group {
		String name, skill;
		boolean saved;
		List<Char> characters = new ArrayList<>();
	}

	static final class Saved {
		String name;
		List<String> characters = Collections.emptyList();
	}

	private static final class Feed {
		List<Char> characters;
		List<Saved> groups;
	}

	/** Characters that need their player for one reason: its words, and its button. */
	static final class Cause {
		String need, title, about, button;
		List<Char> characters = new ArrayList<>();
	}

	private static final int ORANGE = 0xff981f, YELLOW = 0xffff00, WHITE = 0xffffff, RED = 0xff0000, SOFT_RED = 0xff7a66, GREEN = 0x00ff00,
		CYAN = 0x00ffff, GREY = 0x9f9f9f, DIM = 0xbfb8a6, LINE = 0x312a1b, LIGHT = 0x756b59;
	/** What each need is worth: the first is the most urgent. */
	private static final List<String> NEEDS = Arrays.asList("danger", "ask", "idle", "quiet");
	/** The map's zooms: the world map's own from 3 in, further out the whole of it made smaller (AcademyFleetOverview). */
	static final float[] ZOOMS = {0.5F, 0.75F, 1F, 1.5F, 2F, 3F, 4F, 6F, 8F};
	/** The zoom it opens at with no one on it, and the closest a press on a name goes in by itself. */
	private static final int OPENS = 6, LOOKS = 7;
	private static final String OTHERS = "Others";
	private static final Map<String, String> KINDS = new HashMap<>();
	private static final long POLL_MS = 1000, SAID_MS = 6000;
	private static final int DOT = 8, TEXT_MAX = 200, GROUP_MAX = 14;

	static {
		for (String s : new String[] {"Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Magic", "Slayer"}) {
			KINDS.put(s, "Fighters");
		}
		String[] rest = {"Fishing", "Fishers", "Mining", "Miners", "Woodcutting", "Woodcutters", "Smithing", "Smiths", "Cooking", "Cooks",
			"Firemaking", "Firemakers", "Runecrafting", "Runecrafters", "Agility", "Runners", "Herblore", "Herbalists", "Thieving", "Thieves",
			"Crafting", "Crafters", "Fletching", "Fletchers", "Hunter", "Hunters", "Farming", "Farmers", "Construction", "Builders",
			"Prayer", "Prayer", "Summoning", "Summoners", "Dungeoneering", "Dungeoneers"};
		for (int i = 0; i < rest.length; i += 2) {
			KINDS.put(rest[i], rest[i + 1]);
		}
	}

	private static volatile List<Char> fleet = Collections.emptyList();
	private static volatile List<Saved> saved = Collections.emptyList();
	private static volatile boolean read, pinned;
	private static volatile String failed;
	private static boolean asking;
	private static long askedAt;
	/** What each character last trained and the order the groups first came in, so neither jumps as they work. */
	private static final Map<String, String> trained = new HashMap<>();
	private static final List<String> seenKinds = new ArrayList<>();
	private static final Set<String> selected = new LinkedHashSet<>();
	private static final Set<String> shut = new HashSet<>();
	private static boolean doing;
	/** Whether "Needs you" lists its rows; null: as the window's width has it. */
	private static Boolean needsOpen;
	private static int scroll, contentH, rosterX, rosterY, rosterW, rosterH;
	/** The map's part of the area, its middle in the map's units and its zoom's place in ZOOMS. */
	private static int[] map = new int[4];
	private static double viewX, viewY;
	private static int zoom = OPENS;
	private static boolean placed;
	private static final List<Group> groups = new ArrayList<>();
	/** The dots as drawn: {x, y} of each one's middle. */
	private static final Map<String, int[]> dots = new LinkedHashMap<>();
	/** A box's corner; where the button that moves the map was last; where the left one went down, until it has moved. */
	private static int[] drag, pan, press;
	private static boolean sending;
	/** What the text box is for: "tell", "group", or null (shut); whom it goes to and its words over the field. */
	private static String entry, entryHead;
	private static List<String> entryTo = Collections.emptyList();
	private static final StringBuilder text = new StringBuilder();
	private static volatile String said;
	private static volatile long saidAt;
	private static final List<int[]> boxes = new ArrayList<>();
	private static final List<Runnable> acts = new ArrayList<>();
	/** The bar's own buttons, kept apart: they are drawn after the area. */
	private static final List<int[]> barBoxes = new ArrayList<>();
	private static final List<Runnable> barActs = new ArrayList<>();
	/** Where the orders go when the bar has no room for them: a band over it, as drawn last. */
	private static int bandY = -1;

	/** Its first look when opened: the map placed over the fleet again. */
	static void reset() {
		placed = false;
		askedAt = 0;
		letGo();
	}

	/** The keyboard and a Send to let go. */
	static void letGo() {
		entry = null;
		text.setLength(0);
		sending = false;
		drag = pan = press = null;
	}

	/** The driver's feed as given; null: the world's again. */
	static void pin(String json) {
		pinned = json != null;
		if (pinned) {
			take(json);
		}
	}

	// ---- what the page shows ----

	/** The colour a character is shown in: danger red, a question cyan, idle yellow, not heard from white, paused grey, else green. */
	static int colour(Char c) {
		int need = NEEDS.indexOf(c.need == null ? "" : c.need);
		return need == 0 ? RED : need == 1 ? CYAN : need == 2 ? YELLOW : need == 3 ? WHITE : c.held ? GREY : GREEN;
	}

	/** Whether its AI is at work: it plays, is not held, and needs nothing. */
	static boolean working(Char c) {
		return c.ai && c.here && !c.held && c.need == null;
	}

	/** What a character does, or what is wrong. */
	static String line(Char c) {
		String need = c.need == null ? "" : c.need;
		switch (need) {
			case "danger":
				return (c.hp == null || c.maxHp == null || c.maxHp <= 0 ? "In danger" : c.hp * 100 / c.maxHp + "% health") + (c.foe == null ? "" : ": " + c.foe);
			case "ask":
				return "Asks: " + c.question;
			case "quiet":
				return "Not heard from for " + AcademyFleet.duration(c.silent);
			case "idle":
				String why = c.fault != null ? c.fault : c.line;
				return "Idle " + AcademyFleet.duration(c.idleNow) + (why == null ? "" : ": " + why);
			default:
				return c.line != null ? c.line : c.ai ? "No word from its AI yet" : "Played by you";
		}
	}

	/**
	 * The groups in order: the player's own as [saved], then the rest by what each trains, or last trained ([trained]
	 * remembers), in the order [seen] has them, the largest first when new; those doing nothing yet last.
	 */
	static List<Group> groups(List<Char> all, List<Saved> saved, Map<String, String> trained, List<String> seen) {
		Map<String, Char> left = new LinkedHashMap<>();
		for (Char c : all) {
			left.put(c.name, c);
			if (c.skill != null) {
				trained.put(c.name, c.skill);
			}
		}
		List<Group> out = new ArrayList<>();
		for (Saved s : saved) {
			Group g = new Group();
			g.name = s.name;
			g.saved = true;
			for (String n : s.characters) {
				Char c = left.remove(n);
				if (c != null) {
					g.characters.add(c);
				}
			}
			out.add(g);
		}
		Map<String, Group> kinds = new LinkedHashMap<>();
		for (Char c : left.values()) {
			String kind = KINDS.getOrDefault(trained.getOrDefault(c.name, ""), OTHERS);
			Group g = kinds.computeIfAbsent(kind, k -> new Group());
			g.name = kind;
			g.characters.add(c);
		}
		List<Group> fresh = new ArrayList<>(kinds.values());
		fresh.sort(Comparator.<Group>comparingInt(g -> -g.characters.size()).thenComparing(g -> g.name));
		for (Group g : fresh) {
			if (!seen.contains(g.name)) {
				seen.add(g.name);
			}
		}
		fresh.sort(Comparator.comparingInt(g -> g.name.equals(OTHERS) ? Integer.MAX_VALUE : seen.indexOf(g.name)));
		out.addAll(fresh);
		out.removeIf(g -> g.characters.isEmpty());
		for (Group g : out) {
			Map<String, Integer> count = new HashMap<>();
			for (Char c : g.characters) {
				String skill = trained.get(c.name);
				if (skill != null && count.merge(skill, 1, Integer::sum) > count.getOrDefault(g.skill, 0)) {
					g.skill = skill;
				}
			}
			g.characters.sort(Comparator.comparing(c -> c.name));
		}
		return out;
	}

	/** What needs the player, the most urgent first and the most characters first within that: one row a cause and place, a question each its own. */
	static List<Cause> causes(List<Char> all) {
		Map<String, Cause> by = new LinkedHashMap<>();
		for (Char c : all) {
			if (c.need == null || !NEEDS.contains(c.need)) {
				continue;
			}
			String where = c.place == null ? "" : c.place;
			String key = c.need + "|" + (c.need.equals("ask") ? c.name : where) + "|" + (c.need.equals("danger") ? c.foe : c.need.equals("idle") ? c.fault + c.hears : c.here);
			Cause k = by.computeIfAbsent(key, x -> new Cause());
			k.need = c.need;
			k.characters.add(c);
		}
		List<Cause> out = new ArrayList<>(by.values());
		out.sort(Comparator.<Cause>comparingInt(k -> NEEDS.indexOf(k.need)).thenComparingInt(k -> -k.characters.size()));
		for (Cause k : out) {
			Char c = k.characters.get(0);
			int n = k.characters.size();
			String who = n == 1 ? AcademyCharacters.shownName(c.name) + ", " : "";
			String place = c.place == null ? "somewhere unnamed" : c.place;
			switch (k.need) {
				case "danger":
					k.title = n + " in danger";
					k.about = who + (c.foe == null ? "" : c.foe + ", ") + place;
					k.button = "Retreat";
					break;
				case "ask":
					k.title = "1 has a question";
					k.about = AcademyCharacters.shownName(c.name) + ": " + c.question;
					k.button = "Answer";
					break;
				case "idle":
					k.title = n + " idle for " + AcademyFleet.duration(k.characters.stream().mapToLong(i -> i.idleNow).max().orElse(0));
					k.about = who + place + (c.fault == null ? "" : ". " + c.fault);
					k.button = c.hears ? "Tell..." : "Look";
					break;
				default:
					k.title = n + " not heard from";
					k.about = who + (c.here ? place : "last seen at " + place) + ", " + AcademyFleet.duration(k.characters.stream().mapToLong(i -> i.silent).max().orElse(0)) + " ago";
					k.button = c.here ? "Look" : "Dismiss";
			}
		}
		return out;
	}

	/** "38 working", "10 need you". */
	static int[] counts(List<Char> all) {
		int working = 0, need = 0;
		for (Char c : all) {
			working += working(c) ? 1 : 0;
			need += c.need != null ? 1 : 0;
		}
		return new int[] {working, need};
	}

	/** The answer to an order as the bar says it: "Sent 12", "Paused 5, 1 refused: no AI plays it now". */
	static String answer(String order, int done, Collection<String> refused) {
		String verb = order.equals("pause") ? "Paused " : order.equals("resume") ? "Resumed " : order.equals("stop") ? "Stopped " : order.equals("tell") ? "Told "
			: order.equals("retreat") ? "Retreating: " : "Sent ";
		return (done > 0 || refused.isEmpty() ? verb + done : "") + (refused.isEmpty() ? "" : (done > 0 ? ", " : "") + refused.size() + " refused: " + refused.iterator().next());
	}

	/** [at]'s points, in turn, each moved to the nearest free place a [step] apart, so characters on one tile are all seen. */
	static List<int[]> spread(List<int[]> at, int step) {
		List<int[]> out = new ArrayList<>();
		for (int[] p : at) {
			int[] best = null;
			for (int ring = 0; best == null; ring++) {
				int near = Integer.MAX_VALUE;
				for (int dy = -ring; dy <= ring; dy++) {
					for (int dx = -ring; dx <= ring; dx++) {
						if (Math.max(Math.abs(dx), Math.abs(dy)) != ring) {
							continue;
						}
						int x = p[0] + dx * step, y = p[1] + dy * step;
						if (dx * dx + dy * dy < near && out.stream().noneMatch(o -> Math.abs(o[0] - x) < step && Math.abs(o[1] - y) < step)) {
							near = dx * dx + dy * dy;
							best = new int[] {x, y};
						}
					}
				}
			}
			out.add(best);
		}
		return out;
	}

	/** Those of [dots] in the box between two corners. */
	static List<String> inBox(Map<String, int[]> dots, int x1, int y1, int x2, int y2) {
		List<String> out = new ArrayList<>();
		dots.forEach((n, p) -> {
			if (p[0] >= Math.min(x1, x2) && p[0] <= Math.max(x1, x2) && p[1] >= Math.min(y1, y2) && p[1] <= Math.max(y1, y2)) {
				out.add(n);
			}
		});
		return out;
	}

	/** Where map unit mx, my is on the canvas, in map area [m] centred on vx, vy at zoom z: the middle of its square, as the renderer draws it. */
	static int[] screen(int[] m, double vx, double vy, float z, double mx, double my) {
		int hw = (int) (m[2] / z), hh = (int) (m[3] / z);
		return new int[] {m[0] + (int) ((mx - ((int) vx - hw) + 0.5) * m[2] / (2 * hw)), m[1] + (int) ((my - ((int) vy - hh) + 0.5) * m[3] / (2 * hh))};
	}

	/** The map unit under a point of the canvas: [screen]'s other way. */
	static int[] unit(int[] m, double vx, double vy, float z, int x, int y) {
		int hw = (int) (m[2] / z), hh = (int) (m[3] / z);
		return new int[] {(int) vx - hw + ((x - m[0]) * 2 + 1) * hw / m[2], (int) vy - hh + ((y - m[1]) * 2 + 1) * hh / m[3]};
	}

	/** A character's place on the surface map in its units; underground, by the surface above; null: not on it. */
	private static int[] onMap(Char c) {
		if (c.x == null || c.y == null) {
			return null;
		}
		int y = c.y >= 6400 ? c.y - 6400 : c.y;
		return AcademyFleet.onMap(c.x, y, WorldMap.originX, WorldMap.originY, WorldMap.width, WorldMap.length) && WorldMap.currentMap.containsDisplayCoordinate(y, c.x)
			? new int[] {c.x - WorldMap.originX, WorldMap.originY + WorldMap.length - y - 1} : null;
	}

	// ---- the world map's area ----

	/** In the map's area x, y, w, h; [title]: on the title screen, where the window has no Close of its own in the corner. */
	static void render(int x, int y, int w, int h, boolean title) {
		poll();
		boxes.clear();
		acts.clear();
		List<Char> all = fleet;
		selected.removeIf(n -> all.stream().noneMatch(c -> c.name.equals(n)));
		groups.clear();
		groups.addAll(groups(all, saved, trained, seenKinds));
		boolean narrow = w < 900;
		rosterW = narrow ? 200 : 256;
		rosterX = x + w - rosterW;
		int[] m = map = new int[] {x, y, rosterW > w ? w : w - rosterW, h};
		place(all);
		AcademyFleet.clip(m[0], m[1], m[0] + m[2], m[1] + m[3]);
		AcademyFleet.map(m, (int) viewX, (int) viewY, ZOOMS[zoom], true);
		dots(all);
		labels();
		away(all);
		zooms(all);
		if (drag != null) {
			int mx = Mouse.lastMouseX, my = Mouse.lastMouseY, l = Math.min(drag[0], mx), t = Math.min(drag[1], my);
			AcademyFleet.alpha(l, t, Math.abs(mx - drag[0]), Math.abs(my - drag[1]), WHITE, 50);
			AcademyFleet.rect(l, t, Math.abs(mx - drag[0]) + 1, Math.abs(my - drag[1]) + 1, WHITE);
		} else {
			hover(all);
		}
		if (Fonts.p11Full != null && Fonts.p12Full != null && Fonts.b12Full != null) {
			needs(all, narrow);
			closeUp(narrow);
			if (all.isEmpty()) {
				Fonts.b12Full.renderCenter(JagString.of(failed != null ? failed : read ? "None of your characters is in this world." : "Reading your characters..."), m[0] + m[2] / 2, m[1] + m[3] / 2, WHITE, 0);
			}
			entry();
			AcademyFleet.clip(x, y, x + w, y + h);
			roster(x + w, y, h, title);
			band(all);
		}
		AcademyFleet.clip(x, y, x + w, y + h);
	}

	/** The map set over the fleet at the closest zoom that shows all of it, once its first feed is in. */
	private static void place(List<Char> all) {
		if (placed) {
			return;
		}
		List<int[]> at = all.stream().map(AcademyFleetCommand::onMap).filter(p -> p != null).collect(Collectors.toList());
		if (at.isEmpty()) {
			viewX = 3222 - WorldMap.originX;
			viewY = WorldMap.originY + WorldMap.length - 3218 - 1;
			placed = !all.isEmpty();
			return;
		}
		over(at);
		placed = true;
	}

	/** The furthest zoom worth having in map area [m]: the first that shows all of a map w by h. */
	static int least(int[] m, int w, int h) {
		for (int i = ZOOMS.length - 1; i > 0; i--) {
			if (w * ZOOMS[i] / 2 <= m[2] && h * ZOOMS[i] / 2 <= m[3]) {
				return i;
			}
		}
		return 0;
	}

	/** The map centred over points [at] (map units), as close as shows them all; too far apart, over their middle one. */
	private static void over(List<int[]> at) {
		int covered = needsShown(map[2] + rosterW < 900) ? NEEDS_W + 8 : 0, room = map[2] - covered; // "Needs you" lies over the left
		int l = at.stream().mapToInt(p -> p[0]).min().getAsInt(), r = at.stream().mapToInt(p -> p[0]).max().getAsInt();
		int t = at.stream().mapToInt(p -> p[1]).min().getAsInt(), b = at.stream().mapToInt(p -> p[1]).max().getAsInt();
		int least = least(map, WorldMap.width, WorldMap.length);
		zoom = least;
		for (int i = ZOOMS.length - 1; i > least; i--) {
			if ((r - l + 40) * ZOOMS[i] / 2 + 30 <= room && (b - t + 40) * ZOOMS[i] / 2 + 30 <= map[3]) {
				zoom = i;
				break;
			}
		}
		boolean fits = (r - l) * ZOOMS[zoom] / 2 <= room && (b - t) * ZOOMS[zoom] / 2 <= map[3];
		viewX = fits ? (l + r) / 2.0 : at.stream().mapToInt(p -> p[0]).sorted().skip(at.size() / 2).findFirst().getAsInt();
		viewX -= covered / ZOOMS[zoom];
		viewY = fits ? (t + b) / 2.0 : at.stream().mapToInt(p -> p[1]).sorted().skip(at.size() / 2).findFirst().getAsInt();
	}

	private static void dots(List<Char> all) {
		dots.clear();
		List<Char> on = new ArrayList<>();
		List<int[]> at = new ArrayList<>();
		for (Char c : all) {
			int[] p = onMap(c);
			if (p != null) {
				on.add(c);
				at.add(screen(map, viewX, viewY, ZOOMS[zoom], p[0], p[1]));
			}
		}
		List<int[]> spots = spread(at, DOT + 3);
		for (int i = 0; i < on.size(); i++) {
			int[] p = spots.get(i);
			Char c = on.get(i);
			if (p[0] < map[0] || p[0] >= map[0] + map[2] || p[1] < map[1] || p[1] >= map[1] + map[3]) {
				continue; // off the map as it stands: no box catches it
			}
			dot(c, p);
		}
	}

	private static void dot(Char c, int[] p) {
		dots.put(c.name, p);
		boolean lit = selected.contains(c.name);
		AcademyFleet.fill(p[0] - DOT / 2 - 1, p[1] - DOT / 2 - 1, DOT + 2, DOT + 2, lit ? WHITE : 0);
		AcademyFleet.fill(p[0] - DOT / 2, p[1] - DOT / 2, DOT, DOT, colour(c));
		if (lit) {
			AcademyFleet.rect(p[0] - DOT / 2 - 2, p[1] - DOT / 2 - 2, DOT + 4, DOT + 4, WHITE);
		}
	}

	private static final int ZOOM_W = 34, AWAY_ROW = 12;

	/** Those in a place the map does not have, in its corner: their dots under a line that selects them all. */
	private static void away(List<Char> all) {
		List<Char> off = all.stream().filter(c -> onMap(c) == null).collect(Collectors.toList());
		Font f = Fonts.p12Full;
		if (off.isEmpty() || f == null) {
			return;
		}
		String title = "Not on the map: " + off.size();
		int w = f.getStringWidth(JagString.of(title)) + 16, across = (w - 12) / (DOT + 4), rows = (off.size() + across - 1) / across, h = 24 + rows * AWAY_ROW + 4;
		int x = map[0] + map[2] - w - 8, y = map[1] + map[3] - h - 8 - (bandY >= 0 ? 34 : 0);
		int[] head = {x, y, w, 20};
		AcademyFleet.alpha(x, y, w, h, 0, 170);
		AcademyFleet.rect(x, y, w, h, over(head) ? WHITE : LIGHT);
		f.renderLeft(JagString.of(title), x + 8, y + 15, WHITE, 0);
		hit(head, () -> select(names(off)));
		for (int i = 0; i < off.size(); i++) {
			dot(off.get(i), new int[] {x + 12 + i % across * (DOT + 4), y + 28 + i / across * AWAY_ROW});
		}
	}

	/** In, out and all of them, in the map's upper right corner. */
	private static void zooms(List<Char> all) {
		String[] names = {"+", "-", "All"};
		for (int i = 0; i < names.length; i++) {
			int k = i;
			int[] r = {map[0] + map[2] - ZOOM_W - 8, map[1] + 8 + i * 28, ZOOM_W, 24};
			button(r, names[i], false);
			hit(r, () -> {
				if (k < 2) {
					zoomTo(zoom + (k == 0 ? 1 : -1), map[0] + map[2] / 2, map[1] + map[3] / 2);
				} else {
					placed = false;
				}
			});
		}
	}

	/** Each group's name over where most of it stands; a click selects it. */
	private static void labels() {
		Font f = Fonts.p12Full;
		if (f == null) {
			return;
		}
		List<int[]> taken = new ArrayList<>();
		for (Group g : groups) {
			List<int[]> at = g.characters.stream().map(c -> dots.get(c.name)).filter(p -> p != null).collect(Collectors.toList());
			if (at.size() < 2) {
				continue;
			}
			int cx = at.stream().mapToInt(p -> p[0]).sorted().skip(at.size() / 2).findFirst().getAsInt();
			int cy = at.stream().mapToInt(p -> p[1]).sorted().skip(at.size() / 2).findFirst().getAsInt();
			int top = at.stream().filter(p -> Math.abs(p[0] - cx) < 60 && Math.abs(p[1] - cy) < 60).mapToInt(p -> p[1]).min().orElse(cy);
			Sprite icon = AcademyFleet.skill(g.skill);
			int iw = icon == null ? 0 : 20, w = f.getStringWidth(JagString.of(g.name + " " + g.characters.size())) + iw + 12, h = 20;
			int[] r = {cx - w / 2, top - h - 9, w, h};
			for (int i = 0; i < taken.size(); i++) {
				int[] o = taken.get(i);
				if (r[0] < o[0] + o[2] && o[0] < r[0] + r[2] && r[1] < o[1] + o[3] && o[1] < r[1] + r[3]) {
					r[1] = o[1] - h - 2;
					i = -1;
				}
			}
			taken.add(r);
			AcademyFleet.alpha(r[0], r[1], w, h, 0, 170);
			AcademyFleet.rect(r[0], r[1], w, h, over(r) ? WHITE : LIGHT);
			icon(icon, r[0] + 4, r[1] + 2, 16);
			f.renderLeft(JagString.of(g.name), r[0] + 6 + iw, r[1] + 15, WHITE, 0);
			f.renderRight(JagString.of(String.valueOf(g.characters.size())), r[0] + w - 5, r[1] + 15, ORANGE, 0);
			hit(r, () -> select(names(g.characters)));
		}
	}

	/** The dot under the mouse: its name and what it does. */
	private static void hover(List<Char> all) {
		String n = dotAt(Mouse.lastMouseX, Mouse.lastMouseY);
		Font f = Fonts.p12Full;
		if (n == null || f == null || box(Mouse.lastMouseX, Mouse.lastMouseY) >= 0) {
			return;
		}
		for (Char c : all) {
			if (c.name.equals(n)) {
				String name = AcademyCharacters.shownName(n), line = fit(f, line(c), 260);
				int w = Math.max(f.getStringWidth(JagString.of(name)), f.getStringWidth(JagString.of(line))) + 10;
				int x = Math.min(Mouse.lastMouseX + 12, map[0] + map[2] - w), y = Math.min(Mouse.lastMouseY + 12, map[1] + map[3] - 34);
				AcademyFleet.alpha(x, y, w, 34, 0, 200);
				AcademyFleet.rect(x, y, w, 34, LIGHT);
				f.renderLeft(JagString.of(name), x + 5, y + 14, ORANGE, 0);
				f.renderLeft(JagString.of(line), x + 5, y + 29, text(c), 0);
			}
		}
	}

	/** A character's colour in words: red softened, to be read on stone. */
	private static int text(Char c) {
		int k = colour(c);
		return k == RED ? SOFT_RED : k == GREEN ? WHITE : k;
	}

	// ---- "Needs you" ----

	private static final int NEEDS_W = 290;

	/** Whether the panel lists its rows now. */
	private static boolean needsShown(boolean narrow) {
		return (needsOpen != null ? needsOpen : !narrow) && counts(fleet)[1] > 0;
	}

	/** What the rows of "Needs you" are, in order, and when they last changed: a press within SETTLE_MS was meant for the button before. */
	private static String needsRows = "";
	private static long needsMovedAt;
	private static final long SETTLE_MS = 500;

	private static void needs(List<Char> all, boolean narrow) {
		List<Cause> causes = causes(all);
		String was = needsRows;
		needsRows = causes.stream().map(c -> c.need + c.characters.get(0).name).collect(java.util.stream.Collectors.joining());
		if (!was.equals(needsRows)) {
			needsMovedAt = System.currentTimeMillis();
		}
		if (causes.isEmpty()) {
			return;
		}
		boolean open = needsShown(narrow);
		int x = map[0] + 8, y = map[1] + 8, w = Math.min(NEEDS_W, map[2] - 16);
		Font p = Fonts.p12Full, b = Fonts.b12Full;
		int bottom = map[1] + map[3] - (selected.size() == 1 ? closeH(narrow) + 24 : 8) - (bandY >= 0 ? 34 : 0);
		int rows = 0, h = 32;
		List<List<String>> abouts = new ArrayList<>();
		if (open) {
			for (Cause c : causes) {
				abouts.add(wrap(p, c.about, w - p.getStringWidth(JagString.of(c.button)) - 46, 3));
			}
			while (rows < causes.size() && y + h + rowH(abouts.get(rows)) + (rows + 1 < causes.size() ? 18 : 0) <= bottom) {
				h += rowH(abouts.get(rows));
				rows++;
			}
			h += rows < causes.size() ? 18 : 0;
		}
		int need = counts(all)[1];
		if (!open) {
			w = 160;
			h = 26;
		}
		panel(x, y, w, h);
		b.renderLeft(JagString.of("Needs you"), x + 10, y + (open ? 21 : 18), ORANGE, 0);
		p.renderRight(JagString.of(open ? "Hide" : need + "  Show"), x + w - 10, y + (open ? 21 : 18), YELLOW, 0);
		hit(new int[] {x, y, w, h}, () -> { }); // nothing behind it takes the click
		hit(new int[] {x, y, w, open ? 28 : h}, () -> needsOpen = !open);
		int ry = y + 32;
		for (int i = 0; i < rows; i++) {
			Cause c = causes.get(i);
			int rh = rowH(abouts.get(i)), bw = p.getStringWidth(JagString.of(c.button)) + 18;
			AcademyFleet.fill(x + 6, ry - 2, w - 12, 1, LINE);
			AcademyFleet.fill(x + 6, ry - 1, w - 12, 1, LIGHT);
			int[] act = {x + w - bw - 10, ry + (rh - 4 - 24) / 2, bw, 24}, row = {x, ry, w - bw - 12, rh - 2};
			boolean hover = over(row);
			p.renderLeft(JagString.of(fit(p, c.title, w - bw - 28)), x + 10, ry + 16, hover ? WHITE : text(c.characters.get(0)), 0);
			for (int k = 0; k < abouts.get(i).size(); k++) {
				p.renderLeft(JagString.of(abouts.get(i).get(k)), x + 10, ry + 32 + k * 15, hover ? WHITE : DIM, 0);
			}
			List<String> who = names(c.characters);
			hit(row, () -> look(c.characters));
			button(act, c.button, false);
			hit(act, () -> {
				if (System.currentTimeMillis() - needsMovedAt < SETTLE_MS) {
					return;
				}
				switch (c.need) {
					case "danger":
						order("retreat", who, null);
						break;
					case "ask":
						selected.clear();
						selected.addAll(who);
						open("tell", who, AcademyCharacters.shownName(who.get(0)) + " asks: " + c.characters.get(0).question);
						break;
					case "idle":
						if (!c.characters.get(0).hears) {
							look(c.characters);
							break;
						}
						selected.clear();
						selected.addAll(who);
						open("tell", who, "Tell " + whom(who) + ":");
						break;
					default:
						if (c.characters.get(0).here) {
							look(c.characters);
						} else {
							order("stop", who, null);
						}
				}
			});
			ry += rh;
		}
		if (open && rows < causes.size()) {
			p.renderLeft(JagString.of("+" + (causes.size() - rows) + " more"), x + 10, y + h - 6, DIM, 0);
		}
	}

	private static int rowH(List<String> about) {
		return 29 + about.size() * 15;
	}

	/** Those characters selected and the map moved over them. */
	private static void look(List<Char> who) {
		select(names(who));
		List<int[]> at = who.stream().map(AcademyFleetCommand::onMap).filter(p -> p != null).collect(Collectors.toList());
		if (!at.isEmpty()) {
			int was = zoom;
			over(at);
			zoom = Math.min(zoom, Math.max(was, LOOKS)); // close enough to see them, not onto one tile
		}
	}

	// ---- the close-up ----

	private static int closeH(boolean narrow) {
		return narrow ? 150 : 250;
	}

	/** The one selected character's tile, as the tiles draw it; a click watches it. */
	private static void closeUp(boolean narrow) {
		if (selected.size() != 1 || narrow && entry != null) { // a small window has room for one: the text box
			return;
		}
		String n = selected.iterator().next();
		int w = narrow ? 200 : 290, h = closeH(narrow), x = map[0] + 8, y = map[1] + map[3] - h - 8 - (bandY >= 0 ? 34 : 0);
		int[] t = {x + 2, y + 2, w - 4, h - 4};
		int[] clip = AcademyFleet.saveClip();
		AcademyFleet.fill(x, y, w, h, LINE);
		AcademyFleet.rect(x + 1, y + 1, w - 2, h - 2, LIGHT);
		AcademyFleet.clip(t[0], t[1], t[0] + t[2], t[1] + t[3]);
		AcademyFleet.fill(t[0], t[1], t[2], t[3], 0);
		boolean drawn = AcademyFleet.closeUp(n, t);
		AcademyFleet.restoreClip(clip);
		hit(new int[] {x, y, w, h}, () -> { });
		if (!drawn) {
			Fonts.p12Full.renderCenter(JagString.of(fleet.stream().anyMatch(c -> c.here && c.name.equals(n)) ? "Loading..." : AcademyCharacters.shownName(n) + " is not in the world."), x + w / 2, y + h / 2, DIM, 0);
			return;
		}
		int[] watch = {x + w - 64, y + h - 30, 56, 22};
		button(watch, "Watch", false);
		hit(watch, () -> AcademyFleet.watch(n));
	}

	// ---- the characters ----

	private static void roster(int right, int y, int h, boolean title) {
		Font p = Fonts.p12Full, b = Fonts.b12Full;
		int x = rosterX, w = rosterW;
		AcademyFleet.clip(x, y, right, y + h);
		AcademyFleetBank.ground(x, y, w, h);
		AcademyFleet.fill(x, y, 1, h, LINE);
		AcademyFleet.fill(x + 1, y, 1, h, LIGHT);
		hit(new int[] {x, y, w, h}, () -> { });
		int edge = right - (title ? 8 : 30); // the map's Close is in the corner
		int[] by = {edge - 48, y + 6, 48, 22}, bn = {edge - 100, y + 6, 50, 22};
		if (w > 220) {
			b.renderLeft(JagString.of("Characters"), x + 10, y + 21, ORANGE, 0);
		}
		button(bn, "Names", !doing);
		button(by, "Doing", doing);
		hit(bn, () -> {
			doing = false;
			scroll = 0;
		});
		hit(by, () -> {
			doing = true;
			scroll = 0;
		});
		rosterY = y + 34;
		rosterH = h - 34;
		boolean bar = contentH > rosterH;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - rosterH)));
		AcademyFleet.clip(x + 2, rosterY, right, rosterY + rosterH);
		int left = x + 8, inner = w - 14 - (bar ? 16 : 0), at = rosterY - scroll;
		int wide = 0;
		for (Group g : groups) {
			for (Char c : g.characters) {
				wide = Math.max(wide, p.getStringWidth(JagString.of(AcademyCharacters.shownName(c.name))));
			}
		}
		int cols = Math.max(2, Math.min(4, inner / (wide + 12))), pitch = h < 600 ? 22 : 26, cell = inner / cols;
		for (int i = 0; i < groups.size(); i++) {
			Group g = groups.get(i);
			AcademyFleet.fill(x + 6, at, w - 12, 1, LINE);
			AcademyFleet.fill(x + 6, at + 1, w - 12, 1, LIGHT);
			at += 4;
			boolean closed = doing && shut.contains(g.name);
			int[] head = {x + 2, at, inner + 6, 22};
			boolean hover = over(head) && Mouse.lastMouseY >= rosterY;
			if (i < 9) {
				p.renderLeft(JagString.of(String.valueOf(i + 1)), left, at + 16, YELLOW, 0);
			}
			icon(AcademyFleet.skill(g.skill), left + 12, at + 2, 18);
			String name = fit(b, g.name, inner - (rosterW > 220 ? 120 : 84));
			b.renderLeft(JagString.of(name), left + 36, at + 16, hover ? WHITE : ORANGE, 0);
			p.renderLeft(JagString.of(String.valueOf(g.characters.size())), left + 42 + b.getStringWidth(JagString.of(name)), at + 16, WHITE, 0);
			int need = counts(g.characters)[1];
			int nr = left + inner - (doing ? 24 : 0);
			if (need > 0) {
				p.renderRight(JagString.of(rosterW > 220 ? need + (need == 1 ? " needs you" : " need you") : need + "!"), nr, at + 16, ORANGE, 0);
			}
			listed(head, () -> select(names(g.characters)));
			if (doing) {
				int[] fold = {left + inner - 18, at + 2, 18, 18};
				button(fold, closed ? "+" : "-", false);
				listed(fold, () -> {
					if (!shut.remove(g.name)) {
						shut.add(g.name);
					}
				});
			}
			at += 24;
			for (int k = 0; !closed && k < g.characters.size(); k++) {
				Char c = g.characters.get(k);
				String shown = AcademyCharacters.shownName(c.name);
				boolean lit = selected.contains(c.name);
				int[] r = doing ? new int[] {x + 4, at + k * 18, inner + 4, 18} : new int[] {left + k % cols * cell, at + k / cols * pitch, cell - 4, pitch - 4};
				if (r[1] + r[3] >= rosterY && r[1] < rosterY + rosterH) {
					boolean on = over(r) && Mouse.lastMouseY >= rosterY;
					if (doing) {
						if (lit) {
							AcademyFleet.alpha(r[0], r[1], r[2], r[3], WHITE, 50);
						}
						AcademyFleet.fill(left, r[1] + 5, DOT + 1, DOT + 1, 0);
						AcademyFleet.fill(left, r[1] + 5, DOT, DOT, colour(c));
						int nw = Math.min(wide, inner / 2);
						p.renderLeft(JagString.of(fit(p, shown, nw)), left + 14, r[1] + 14, on ? ORANGE : WHITE, 0);
						p.renderLeft(JagString.of(fit(p, line(c), inner - nw - 24)), left + nw + 24, r[1] + 14, c.need == null ? DIM : text(c), 0);
					} else {
						AcademyFleet.fill(r[0], r[1], r[2], r[3], ground(c));
						AcademyFleet.rect(r[0], r[1], r[2], r[3], lit || on ? WHITE : LINE);
						p.renderCenter(JagString.of(fit(p, shown, r[2] - 4)), r[0] + r[2] / 2, r[1] + r[3] / 2 + 5, text(c), 0);
					}
					listed(r, () -> pick(c.name));
				}
			}
			at += closed ? 4 : (doing ? g.characters.size() * 18 : (g.characters.size() + cols - 1) / cols * pitch) + 6;
		}
		contentH = at + scroll - rosterY;
		if (contentH > rosterH) {
			AcademyScrollbar.render(scroll, contentH, right - 18, rosterY + 2, rosterH - 4);
		}
	}

	/** A name's ground in the list: its state's colour, dark. */
	private static int ground(Char c) {
		int k = colour(c);
		return k == RED ? 0x7a1512 : k == CYAN ? 0x145a66 : k == YELLOW ? 0x5c5610 : k == WHITE ? 0x1f1b17 : k == GREY ? 0x3a352d : 0x22412a;
	}

	/** A box of the list: only where the list shows. */
	private static void listed(int[] r, Runnable act) {
		int top = Math.max(r[1], rosterY), bottom = Math.min(r[1] + r[3], rosterY + rosterH);
		if (bottom > top) {
			hit(new int[] {r[0], top, r[2], bottom - top}, act);
		}
	}

	// ---- the text box ----

	private static void open(String what, List<String> to, String head) {
		entry = what;
		entryTo = new ArrayList<>(to);
		entryHead = head;
		text.setLength(0);
		sending = false;
	}

	private static void entry() {
		if (entry == null) {
			return;
		}
		Font p = Fonts.p12Full;
		int left = map[0] + (selected.size() == 1 && map[2] > 700 ? NEEDS_W + 8 : 0), room = map[0] + map[2] - left; // clear of the close-up
		int w = Math.min(460, room - 16), x = left + (room - w) / 2;
		List<String> head = wrap(p, entryHead, w - 20, 5);
		int more = (head.size() - 1) * 15, h = 86 + more, y = map[1] + map[3] - h - 44;
		panel(x, y, w, h);
		hit(new int[] {x, y, w, h}, () -> { });
		for (int i = 0; i < head.size(); i++) {
			p.renderLeft(JagString.of(head.get(i)), x + 10, y + 19 + i * 15, ORANGE, 0);
		}
		y += more;
		AcademyFleet.fill(x + 10, y + 27, w - 20, 22, 0x1f1b17);
		AcademyFleet.rect(x + 10, y + 27, w - 20, 22, LIGHT);
		String t = safe(text.toString());
		while (p.getStringWidth(JagString.of(t)) > w - 40) {
			t = t.substring(1); // its end, where the typing is
		}
		p.renderLeft(JagString.of(t + (System.currentTimeMillis() / 500 % 2 == 0 ? "*" : "")), x + 16, y + 43, WHITE, 0);
		int[] ok = {x + w - 124, y + 56, 56, 22}, no = {x + w - 64, y + 56, 54, 22};
		button(ok, entry.equals("group") ? "Save" : "Send", false);
		button(no, "Cancel", false);
		hit(ok, AcademyFleetCommand::send);
		hit(no, () -> entry = null);
		if (entry.equals("group")) {
			Fonts.p11Full.renderLeft(JagString.of(fit(Fonts.p11Full, "Empty: out of their groups", w - 150)), x + 10, y + 71, DIM, 0);
		}
	}

	/** The text box's words sent: told to its characters, or the group they are put in. */
	private static void send() {
		String t = text.toString().trim();
		if (entry.equals("group")) {
			keep(regroup(saved, entryTo, t));
		} else if (t.isEmpty()) {
			return;
		} else {
			order("tell", entryTo, body -> body.put("text", t));
		}
		entry = null;
	}

	/** [groups] with [who] out of whatever group each is in and in the one named [name], made if there is none; empty: in none. */
	static List<Saved> regroup(List<Saved> groups, List<String> who, String name) {
		List<Saved> out = new ArrayList<>();
		boolean found = name.isEmpty();
		for (Saved g : groups) {
			Saved s = new Saved();
			s.name = g.name;
			s.characters = new ArrayList<>(g.characters);
			s.characters.removeAll(who);
			if (g.name.equalsIgnoreCase(name)) {
				s.characters.addAll(who);
				found = true;
			}
			if (!s.characters.isEmpty()) {
				out.add(s);
			}
		}
		if (!found) {
			Saved s = new Saved();
			s.name = name;
			s.characters = new ArrayList<>(who);
			out.add(s);
		}
		return out;
	}

	/** The frame's keys while Command shows: the text box's while it is open, a number for its group, Esc a step back. True: they were taken. */
	public static boolean keys() {
		if (!AcademyFleet.commandOn()) {
			return false;
		}
		if (entry != null) {
			for (int i = 0; i < InterfaceList.keyQueueSize && entry != null; i++) {
				int code = InterfaceList.keyCodes[i], c = InterfaceList.keyChars[i];
				if (code == 13) {
					entry = null;
				} else if (code == Keyboard.KEY_ENTER) {
					send();
				} else if (code == Keyboard.KEY_BACK_SPACE) {
					text.setLength(Math.max(0, text.length() - 1));
				} else if (c >= 32 && c < 127 && text.length() < (entry.equals("group") ? GROUP_MAX : TEXT_MAX)) {
					text.append((char) c);
				}
			}
			InterfaceList.keyQueueSize = 0;
			return true;
		}
		int kept = 0;
		for (int i = 0; i < InterfaceList.keyQueueSize; i++) {
			int code = InterfaceList.keyCodes[i], c = InterfaceList.keyChars[i];
			if (c >= '1' && c <= '9') {
				if (c - '1' < groups.size()) {
					select(names(groups.get(c - '1').characters));
				}
			} else if (code == 13 && (sending || !selected.isEmpty())) {
				if (!sending) {
					selected.clear();
				}
				sending = false;
			} else {
				InterfaceList.keyCodes[kept] = code;
				InterfaceList.keyChars[kept++] = c;
			}
		}
		InterfaceList.keyQueueSize = kept;
		return false;
	}

	// ---- the bar ----

	/** The counts from x on the view's bar and, where there is room before [right], what is selected and its orders. */
	static void bar(int x, int by, int right) {
		Font f = Fonts.p12Full;
		List<Char> all = fleet;
		int[] n = counts(all);
		String count = AcademyFleet.summary(all.size(), 0), working = n[0] + " working", need = n[1] + " need" + (n[1] == 1 ? "s" : "") + " you";
		int w = f.getStringWidth(JagString.of(count)) + 8;
		int end = x + w + f.getStringWidth(JagString.of(working)) + 8 + f.getStringWidth(JagString.of(need));
		if (end > right) {
			count = String.valueOf(all.size());
			w = f.getStringWidth(JagString.of(count)) + 8;
		}
		f.renderLeft(JagString.of(count), x, by + 21, WHITE, 0);
		f.renderLeft(JagString.of(working), x + w, by + 21, GREEN, 0);
		if (n[1] > 0) {
			f.renderLeft(JagString.of(need), x + w + f.getStringWidth(JagString.of(working)) + 8, by + 21, ORANGE, 0);
		}
		banded = right - end < ORDERS_W;
		if (!banded) { // else the band, drawn before the bar, has them
			barBoxes.clear();
			barActs.clear();
			orders(right, by + 3, end + 12);
		} else if (selected.isEmpty() && right - end > 280) {
			f.renderRight(JagString.of(HINT), right - 10, by + 21, DIM, 0);
		}
	}

	private static final String[] ORDERS = {"Pause", "Resume", "Stop", "Send to...", "Tell...", "Group...", "Clear"};
	private static final int[] ORDER_WS = {50, 58, 44, 70, 50, 62, 48};
	private static final String HINT = "Click a name or a dot, or Shift+drag a box";
	/** The orders and "50 selected" before them. */
	private static final int ORDERS_W = 382 + 6 * 5 + 130;
	/** The bar had no room for the orders when last drawn. */
	private static boolean banded;

	/** The orders on a band over the bar, while something is selected and the bar has no room. */
	private static void band(List<Char> all) {
		barBoxes.clear();
		barActs.clear();
		boolean on = banded && (!selected.isEmpty() || System.currentTimeMillis() - saidAt < SAID_MS);
		bandY = on ? map[1] + map[3] - 34 : -1;
		if (!on) {
			return;
		}
		AcademyFleet.clip(map[0], bandY, map[0] + map[2], bandY + 34);
		AcademyFleetBank.ground(map[0], bandY, map[2], 34);
		AcademyFleet.fill(map[0], bandY, map[2], 1, LIGHT);
		hit(new int[] {map[0], bandY, map[2], 34}, () -> { });
		orders(map[0] + map[2] - 4, bandY + 4, map[0] + 6);
	}

	/** What is selected and its orders, ending at [right], nothing before [left]. */
	private static void orders(int right, int y, int left) {
		Font f = Fonts.p12Full;
		String t = said;
		boolean news = t != null && System.currentTimeMillis() - saidAt < SAID_MS;
		if (selected.isEmpty()) {
			f.renderRight(JagString.of(fit(f, news ? t : HINT, right - left - 10)), right - 10, y + 18, news ? WHITE : DIM, 0);
			return;
		}
		int gap = 5, total = Arrays.stream(ORDER_WS).sum() + gap * (ORDERS.length - 1);
		if (total > right - left) {
			gap = 1;
			total = Arrays.stream(ORDER_WS).sum() + ORDERS.length - 1;
		}
		int x = Math.max(left, right - total);
		if (x - left > 24) {
			String what = sending ? "Click the map" : news ? t : selected.size() == 1 ? AcademyCharacters.shownName(selected.iterator().next()) : selected.size() + " selected";
			f.renderRight(JagString.of(fit(f, what, x - left - 10)), x - 8, y + 18, sending ? YELLOW : WHITE, 0);
		}
		List<String> who = new ArrayList<>(selected);
		for (int i = 0; i < ORDERS.length; i++) {
			int k = i;
			int[] r = {x, y, ORDER_WS[i], 26};
			button(r, ORDERS[i], i == 3 && sending);
			barBoxes.add(r);
			barActs.add(() -> {
				switch (k) {
					case 3:
						sending = !sending;
						entry = null;
						break;
					case 4:
						if (fleet.stream().noneMatch(c -> c.hears && selected.contains(c.name))) {
							say(who.size() == 1 ? "Its script reads no messages" : "Their scripts read no messages");
							break;
						}
						open("tell", who, "Tell " + whom(who) + ":");
						break;
					case 5:
						open("group", who, "Group name for " + whom(who) + ":");
						break;
					case 6:
						selected.clear();
						letGo();
						break;
					default:
						order(ORDERS[k].toLowerCase(java.util.Locale.ROOT), who, null);
				}
			});
			x += ORDER_WS[i] + gap;
		}
	}

	private static String whom(List<String> who) {
		return who.size() == 1 ? AcademyCharacters.shownName(who.get(0)) : who.size() + " characters";
	}

	// ---- the mouse ----

	private static boolean shift() {
		return Keyboard.pressedKeys[Keyboard.KEY_SHIFT];
	}

	/** [names] selected; with Shift, added to what is. */
	private static void select(Collection<String> names) {
		if (!shift()) {
			selected.clear();
		}
		selected.addAll(names);
	}

	/** One name: with Shift, added or taken out. */
	private static void pick(String name) {
		if (shift() && selected.remove(name)) {
			return;
		}
		select(Collections.singleton(name));
	}

	private static List<String> names(List<Char> of) {
		return of.stream().map(c -> c.name).collect(Collectors.toList());
	}

	private static String dotAt(int x, int y) {
		String best = null;
		for (Map.Entry<String, int[]> d : dots.entrySet()) {
			if (Math.abs(d.getValue()[0] - x) <= DOT / 2 + 2 && Math.abs(d.getValue()[1] - y) <= DOT / 2 + 2) {
				best = d.getKey();
			}
		}
		return best;
	}

	private static int box(int x, int y) {
		for (int i = boxes.size() - 1; i >= 0; i--) {
			if (in(boxes.get(i), x, y)) {
				return i;
			}
		}
		return -1;
	}

	/** A left press: a button, else on the map a box begun (Shift), or what its letting go says ([drag]): the map moved, a dot, where to send. */
	static void click(int x, int y) {
		for (int i = 0; i < barBoxes.size(); i++) {
			if (in(barBoxes.get(i), x, y)) {
				barActs.get(i).run();
				return;
			}
		}
		int b = box(x, y);
		if (b >= 0) {
			acts.get(b).run();
			return;
		}
		if (!in(map, x, y)) {
			return;
		}
		if (shift() && !sending) {
			drag = new int[] {x, y};
		} else {
			press = new int[] {x, y};
		}
	}

	/** The left button went down and up on one place of the map. */
	private static void pressed(int x, int y) {
		if (sending) {
			sending = false;
			int[] u = unit(map, viewX, viewY, ZOOMS[zoom], x, y);
			order("send", new ArrayList<>(selected), body -> {
				body.put("x", WorldMap.originX + u[0]);
				body.put("y", WorldMap.originY + WorldMap.length - u[1] - 1);
			});
			return;
		}
		String n = dotAt(x, y);
		if (n != null) {
			pick(n);
		} else if (!shift()) {
			selected.clear();
		}
	}

	/** Whether the right button over x, y moves the map, not opens the game's menu. */
	static boolean pans(int x, int y) {
		return AcademyFleet.commandOn() && in(map, x, y);
	}

	/** The buttons held or let go since the last frame: the box, the map moved; the arrows move it too. */
	static void drag() {
		int mx = Mouse.lastMouseX, my = Mouse.lastMouseY;
		if (drag != null && Mouse.pressedButton != 1) {
			int[] d = drag;
			drag = null;
			if (Math.abs(mx - d[0]) < 4 && Math.abs(my - d[1]) < 4) {
				pressed(d[0], d[1]);
			} else {
				select(inBox(dots, d[0], d[1], mx, my));
			}
		}
		if (press != null) {
			if (Math.abs(mx - press[0]) >= 4 || Math.abs(my - press[1]) >= 4) {
				pan = press;
				press = null;
			} else if (Mouse.pressedButton != 1) {
				int[] p = press;
				press = null;
				pressed(p[0], p[1]);
			}
		}
		if (pan != null && Mouse.pressedButton != 0 || Mouse.pressedButton == 2 && in(map, mx, my) && box(mx, my) < 0) {
			if (pan != null) {
				move((pan[0] - mx) * 2 / ZOOMS[zoom], (pan[1] - my) * 2 / ZOOMS[zoom]);
			}
			pan = new int[] {mx, my};
		} else {
			pan = null;
		}
		if (entry == null) {
			boolean[] k = Keyboard.pressedKeys; // left, right, up, down
			double step = 16 / ZOOMS[zoom];
			move((k[97] ? step : 0) - (k[96] ? step : 0), (k[99] ? step : 0) - (k[98] ? step : 0));
		}
	}

	private static void move(double dx, double dy) {
		viewX = Math.max(0, Math.min(WorldMap.width, viewX + dx));
		viewY = Math.max(0, Math.min(WorldMap.length, viewY + dy));
	}

	/** The map at ZOOMS[next], or as near it as there is, about the point x, y of the canvas. */
	private static void zoomTo(int next, int x, int y) {
		next = Math.max(least(map, WorldMap.width, WorldMap.length), Math.min(ZOOMS.length - 1, next));
		double ox = (x - map[0] - map[2] / 2.0) * 2, oy = (y - map[1] - map[3] / 2.0) * 2;
		move(ox / ZOOMS[zoom] - ox / ZOOMS[next], oy / ZOOMS[zoom] - oy / ZOOMS[next]);
		zoom = next;
	}

	/** Over the list it scrolls; over the map it zooms about the mouse. */
	static void wheel(int rotation) {
		int mx = Mouse.lastMouseX, my = Mouse.lastMouseY;
		if (rotation == 0) {
			return;
		}
		if (mx >= rosterX && my >= rosterY && my < rosterY + rosterH) {
			scroll = Math.max(0, Math.min(Math.max(0, contentH - rosterH), scroll + rotation * 40));
		} else if (in(map, mx, my)) {
			zoomTo(zoom - Integer.signum(rotation), mx, my);
		} else {
			return;
		}
		AcademyZoom.consumed = true;
	}

	// ---- the world ----

	private static void poll() {
		long now = System.currentTimeMillis();
		if (pinned || asking || now - askedAt < POLL_MS) {
			return;
		}
		asking = true;
		askedAt = now;
		AcademyFleet.ask("/api/agents/mine/fleet", t -> {
			if (!pinned && !take(t) && !read) {
				failed = "The world did not answer; trying again.";
			}
			asking = false;
		});
	}

	private static boolean take(String json) {
		try {
			Feed f = json == null ? null : new Gson().fromJson(json, Feed.class);
			if (f == null || f.characters == null) {
				return false; // the last feed stays
			}
			fleet = f.characters;
			saved = f.groups == null ? Collections.emptyList() : f.groups;
			read = true;
			failed = null;
			return true;
		} catch (RuntimeException e) {
			return false;
		}
	}

	private static void order(String what, List<String> who, java.util.function.Consumer<Map<String, Object>> more) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("order", what);
		body.put("characters", who);
		if (more != null) {
			more.accept(body);
		}
		post("/api/agents/mine/order", body, m -> {
			Object done = m.get("done"), refused = m.get("refused");
			say(answer(what, done instanceof List ? ((List<?>) done).size() : 0,
				refused instanceof Map ? ((Map<?, ?>) refused).values().stream().map(String::valueOf).collect(Collectors.toList()) : Collections.emptyList()));
		});
	}

	private static void keep(List<Saved> all) {
		saved = all;
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("groups", all);
		post("/api/agents/mine/groups", body, m -> say("Groups saved"));
	}

	private static void say(String line) {
		said = line;
		saidAt = System.currentTimeMillis();
		askedAt = 0; // the list as the order left it, at once
	}

	/** Posts [body] as the account, on a thread of its own; [then] gets a 200's answer, a refusal is said on the bar. */
	private static void post(String path, Map<String, Object> body, java.util.function.Consumer<Map<?, ?>> then) {
		boolean inGame = client.gameState == 30 && PlayerList.self != null && PlayerList.self.username != null;
		String[] who = AcademyFleet.auth(inGame, AcademyWatch.on(), inGame ? PlayerList.self.username.toString() : null, AcademyLogin.remembered());
		if (who == null) {
			say("Log in once with Remember me ticked to give orders.");
			return;
		}
		body.put("player", who[0]);
		if (who[1] != null) {
			body.put("token", who[1]);
		}
		String base = GlobalJsonConfig.agentUrl(), json = new Gson().toJson(body);
		Thread t = new Thread(() -> {
			try {
				HttpURLConnection c = (HttpURLConnection) new URL(base + path).openConnection();
				c.setConnectTimeout(3000);
				c.setReadTimeout(20000);
				c.setRequestMethod("POST");
				if (who[1] == null) {
					AcademySession.signLogin(c);
				}
				c.setDoOutput(true);
				c.setRequestProperty("Content-Type", "application/json");
				try (OutputStream out = c.getOutputStream()) {
					out.write(json.getBytes(StandardCharsets.UTF_8));
				}
				int code = c.getResponseCode();
				try (InputStream in = code == 200 ? c.getInputStream() : c.getErrorStream()) {
					Map<?, ?> m = in == null ? null : new Gson().fromJson(AcademyHttp.text(in), Map.class);
					if (code == 200 && m != null) {
						then.accept(m);
					} else {
						say(m != null && m.get("error") != null ? String.valueOf(m.get("error")) : "Refused (" + code + ")");
					}
				}
			} catch (Exception e) {
				say("The world didn't answer: try again.");
			}
		}, "academy-fleet-order");
		t.setDaemon(true);
		t.start();
	}

	// ---- drawing ----

	private static void panel(int x, int y, int w, int h) {
		AcademyFleetBank.ground(x, y, w, h);
		AcademyFleet.rect(x, y, w, h, LINE);
		AcademyFleet.rect(x + 1, y + 1, w - 2, h - 2, LIGHT);
	}

	private static void button(int[] r, String label, boolean lit) {
		AcademyFleet.fill(r[0], r[1], r[2], r[3], lit ? 0x2a251c : 0x4e4836);
		AcademyFleet.fill(r[0], r[1], r[2], 1, LIGHT);
		AcademyFleet.fill(r[0], r[1], 1, r[3], LIGHT);
		AcademyFleet.fill(r[0], r[1] + r[3] - 1, r[2], 1, LINE);
		AcademyFleet.fill(r[0] + r[2] - 1, r[1], 1, r[3], LINE);
		Fonts.p12Full.renderCenter(JagString.of(label), r[0] + r[2] / 2, r[1] + r[3] / 2 + 5, lit || over(r) ? WHITE : YELLOW, 0);
	}

	private static void icon(Sprite s, int x, int y, int most) {
		if (s != null) {
			int h = Math.min(most, s.height), w = s.width * h / Math.max(1, s.height);
			s.renderResized(x, y + (most - h) / 2, w, h);
		}
	}

	/** What an AI wrote never reads as the game's own markup. */
	private static String safe(String t) {
		return t.replace('<', '(').replace('>', ')');
	}

	/** [t] in [f] within w px, its end cut to "..." when it is longer. */
	private static String fit(Font f, String t, int w) {
		t = safe(t);
		if (f.getStringWidth(JagString.of(t)) <= w) {
			return t;
		}
		while (!t.isEmpty() && f.getStringWidth(JagString.of(t + "...")) > w) {
			t = t.substring(0, t.length() - 1);
		}
		return t + "...";
	}

	/** [t] in lines at most w px wide, broken between words; the [most]th takes what is left, cut to fit. */
	private static List<String> wrap(Font f, String t, int w, int most) {
		List<String> out = new ArrayList<>();
		String line = "", rest = safe(t);
		while (!rest.isEmpty() && out.size() < most - 1) {
			int space = rest.indexOf(' ');
			String word = space < 0 ? rest : rest.substring(0, space), next = line.isEmpty() ? word : line + " " + word;
			if (!line.isEmpty() && f.getStringWidth(JagString.of(next)) > w) {
				out.add(line);
				line = "";
				continue;
			}
			line = next;
			rest = space < 0 ? "" : rest.substring(space + 1);
		}
		String last = (line + " " + rest).trim();
		if (!last.isEmpty() || out.isEmpty()) {
			out.add(fit(f, last, w));
		}
		return out;
	}

	private static boolean over(int[] r) {
		return !Cs1ScriptRunner.isMenuOpen && in(r, Mouse.lastMouseX, Mouse.lastMouseY);
	}

	private static boolean in(int[] r, int x, int y) {
		return x >= r[0] && y >= r[1] && x < r[0] + r[2] && y < r[1] + r[3];
	}

	private static void hit(int[] r, Runnable act) {
		boxes.add(r);
		acts.add(act);
	}

	private AcademyFleetCommand() {
	}
}
