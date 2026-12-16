package rt4;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * academy: the Fleet view's Quests, the quest journal across the account's characters in this world (the world's
 * /api/agents/mine/quests: each online character's stages as the game holds them now, the others' from their saves).
 * Drawn in the world map's area in the Bank's stone window (AcademyFleetBank.window), laid out as OSRS's Collection log:
 * the quests on the left, each named in the quest list's colours (green: every character finished it, yellow: one has
 * begun or finished it, red: none has) with a square per character in its own colour and how many finished it; on the
 * right the picked quest's characters, each finished, at its stage or not started (none picked: each one's quest
 * points). The bar's sorts: Most done, Least done (then the most under way), Name. The wheel scrolls the list.
 */
public final class AcademyFleetQuests {
	/** The world's answer. */
	static final class Journal {
		String world;
		List<Char> characters = Collections.emptyList();
		List<Quest> quests = Collections.emptyList();
	}

	static final class Char {
		String character, name;
		boolean live;
		int points;
	}

	static final class Quest {
		String quest;
		int done, started;
		/** Each character's stage, in the characters' order. */
		List<Integer> stages = Collections.emptyList();
	}

	static final int DONE = 0, FEWEST = 1, NAME = 2;
	static final String[] SORTS = {"Most done", "Least done", "Name"};
	/** The quest list's colours (OSRS's): finished, begun, not started. */
	static final int GREEN = 0x0dc10d, YELLOW = 0xffff00, RED = 0xff0000;
	private static final int WHITE = 0xffffff, ORANGE = 0xff981f;
	private static final int ROW_H = 18, DETAIL_W = 210, PIP = 7, SORT_W = 70, MOST_W = 640;
	private static final long POLL_MS = 5000;

	static volatile Journal journal;
	static int sort;
	/** The quest picked, by name; null: none. */
	private static String picked;
	private static int scroll;
	private static boolean asking;
	private static long askedAt;
	private static String failed;
	private static int listX, listY, listW, listH, contentH;
	private static final List<int[]> boxes = new ArrayList<>();
	private static final List<Runnable> acts = new ArrayList<>();

	/** Back to its first look when the Quests are opened. */
	static void reset() {
		picked = null;
		scroll = 0;
		askedAt = 0;
	}

	// ---- what the window shows ----

	/** [j]'s quests in sort [by]'s order: Most done the most finished first, Least done the fewest finished first and
	 *  then the most under way, Name A to Z; ties by name. */
	static List<Quest> sorted(Journal j, int by) {
		List<Quest> out = new ArrayList<>(j.quests);
		Comparator<Quest> name = Comparator.comparing(q -> q.quest == null ? "" : q.quest.toLowerCase(Locale.ROOT));
		if (by == FEWEST) {
			out.sort(Comparator.<Quest>comparingInt(q -> q.done).thenComparingInt(q -> -q.started).thenComparing(name));
		} else if (by == NAME) {
			out.sort(name);
		} else {
			out.sort(Comparator.<Quest>comparingInt(q -> -q.done).thenComparingInt(q -> -q.started).thenComparing(name));
		}
		return out;
	}

	/** The quest's colour in the list for [n] characters: green when all finished it, yellow when any has begun it, else red. */
	static int colour(Quest q, int n) {
		return n > 0 && q.done >= n ? GREEN : q.done + q.started > 0 ? YELLOW : RED;
	}

	/** How many of the [n] characters finished it: "2/4". */
	static String count(Quest q, int n) {
		return q.done + "/" + n;
	}

	/** A character's state in a quest at [stage]. */
	static String state(int stage) {
		return stage >= 100 ? "Finished" : stage > 0 ? "Stage " + stage : "Not started";
	}

	static int stageColour(int stage) {
		return stage >= 100 ? GREEN : stage > 0 ? YELLOW : RED;
	}

	// ---- the world map's area ----

	/** In the map's area x, y, w, h, in place of the Fleet's tiles. */
	static void render(int x, int y, int w, int h) {
		poll();
		boxes.clear();
		acts.clear();
		AcademyFleet.fill(x, y, w, h, 0);
		int ww = Math.min(w - 8, MOST_W), wh = Math.max(AcademyFleetBank.MIN_H, h - 8);
		int wx = x + (w - ww) / 2, wy = y + Math.max(0, (h - wh) / 2);
		AcademyFleetBank.window(wx, wy, ww, wh);
		int mx = Mouse.lastMouseX, my = Mouse.lastMouseY;
		Font p11 = Fonts.p11Full, p12 = Fonts.p12Full, b12 = Fonts.b12Full;
		if (p11 == null || p12 == null || b12 == null) {
			return;
		}
		b12.renderCenter(JagString.of("Your characters' quests"), wx + ww / 2, wy + 35, AcademyFleetBank.TITLE, 0);
		AcademyFleetBank.sprite(AcademyFleetBank.CLOSE, false, wx + ww - 35, wy + 23);
		hit(wx + ww - 35, wy + 23, 16, 16, AcademyFleet::closeQuests);
		Journal j = journal;
		if (j == null) {
			p12.renderCenter(JagString.of(failed != null ? failed : "Reading your quests..."), wx + ww / 2, wy + wh / 2, ORANGE, 0);
			return;
		}
		int n = j.characters.size();
		List<Quest> quests = sorted(j, sort);
		int all = 0;
		for (Quest q : quests) {
			if (n > 0 && q.done >= n) {
				all++;
			}
		}
		p11.renderLeft(JagString.of(quests.size() + (quests.size() == 1 ? " quest" : " quests")), wx + 22, wy + 34, AcademyFleetBank.COUNT, 0);
		// the tab row: the characters, and how many quests every one of them finished
		int cy = wy + 41;
		p12.renderLeft(JagString.of(n + (n == 1 ? " character" : " characters")), wx + 26, cy + 20, ORANGE, 0);
		p12.renderRight(JagString.of("Finished by all: " + all), wx + ww - 24, cy + 20, ORANGE, 0);
		// the list, left; the picked quest, right
		int gx = wx + AcademyFleetBank.GRID_X, gy = wy + AcademyFleetBank.GRID_Y, gw = ww - AcademyFleetBank.FRAME_W, gh = wh - 137;
		listX = gx;
		listY = gy;
		listW = gw - DETAIL_W - 8;
		listH = gh;
		contentH = quests.size() * ROW_H;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - listH)));
		boolean bar = contentH > listH;
		int rowW = listW - (bar ? 17 : 0);
		int[] clip = AcademyFleet.saveClip();
		AcademyFleet.clip(listX, listY, listX + rowW, listY + listH);
		Quest over = null;
		for (int i = 0; i < quests.size(); i++) {
			int ry = listY + i * ROW_H - scroll;
			if (ry + ROW_H < listY || ry > listY + listH) {
				continue;
			}
			Quest q = quests.get(i);
			boolean lit = q.quest != null && q.quest.equals(picked);
			boolean hover = in(mx, my, listX, ry, rowW, ROW_H) && in(mx, my, listX, listY, rowW, listH);
			if (lit) {
				AcademyFleet.alpha(listX, ry, rowW, ROW_H, WHITE, 40);
			} else if (i % 2 == 1) {
				AcademyFleet.alpha(listX, ry, rowW, ROW_H, 0, 40);
			}
			if (hover) {
				over = q;
				AcademyFleet.alpha(listX, ry, rowW, ROW_H, WHITE, 20);
			}
			String c = count(q, n);
			int cw = p11.getStringWidth(JagString.of("00/00"));
			p11.renderRight(JagString.of(c), listX + rowW - 4, ry + 13, colour(q, n), 0);
			int px = listX + rowW - 8 - cw - n * (PIP + 2);
			if (n <= 12) {
				for (int k = 0; k < n && k < q.stages.size(); k++) {
					int s = q.stages.get(k) == null ? 0 : q.stages.get(k);
					AcademyFleet.fill(px + k * (PIP + 2), ry + 5, PIP, PIP, 0);
					AcademyFleet.fill(px + k * (PIP + 2) + 1, ry + 6, PIP - 2, PIP - 2, stageColour(s));
				}
			} else {
				px = listX + rowW - 8 - cw;
			}
			int[] inner = AcademyFleet.saveClip();
			AcademyFleet.clip(Math.max(inner[0], listX), inner[1], Math.min(inner[2], px - 4), inner[3]);
			p12.renderLeft(JagString.of(q.quest), listX + 4, ry + 14, colour(q, n), 0);
			AcademyFleet.restoreClip(inner);
			String name = q.quest;
			hit(listX, Math.max(ry, listY), rowW, Math.min(ry + ROW_H, listY + listH) - Math.max(ry, listY),
				() -> picked = name != null && name.equals(picked) ? null : name);
		}
		AcademyFleet.restoreClip(clip);
		if (bar) {
			AcademyScrollbar.render(scroll, contentH, listX + listW - 16, listY, listH);
		}
		detail(j, gx + gw - DETAIL_W, gy, DETAIL_W, gh, p12, b12);
		// the bar: the sorts, and the quest under the mouse
		int by = wy + wh - 47;
		p11.renderLeft(JagString.of("Sort"), wx + 26, by + 23, AcademyFleetBank.COUNT, 0);
		int sx = wx + 26 + p11.getStringWidth(JagString.of("Sort")) + 6;
		for (int i = 0; i < SORTS.length; i++) {
			int k = i, bx = sx + i * (SORT_W + 1);
			boolean on = sort == i, hover = in(mx, my, bx, by, SORT_W, AcademyFleetBank.BUTTON);
			Sprite f = AcademyFleetBank.face(SORT_W, AcademyFleetBank.BUTTON, on);
			if (f != null) {
				f.render(bx, by);
			}
			p11.renderCenter(JagString.of(SORTS[i]), bx + SORT_W / 2, by + 22, hover && !on ? WHITE : ORANGE, 0);
			hit(bx, by, SORT_W, AcademyFleetBank.BUTTON, () -> {
				sort = k;
				scroll = 0;
			});
		}
		int hx = sx + SORTS.length * (SORT_W + 1) + 6;
		if (over != null && wx + ww - 22 - hx >= 110) {
			AcademyFleet.fill(hx - 3, by + 4, 1, 28, AcademyFleetBank.LINE);
			p11.renderLeft(JagString.of(over.quest), hx + 4, by + 15, ORANGE, 0);
			p11.renderLeft(JagString.of("Finished " + count(over, n) + (over.started > 0 ? " · begun " + over.started : "")), hx + 4, by + 29, WHITE, 0);
		}
	}

	/** The right pane: the picked quest's characters and their states; none picked, each character's quest points. */
	private static void detail(Journal j, int x, int y, int w, int h, Font p12, Font b12) {
		AcademyFleet.alpha(x, y, w, h, 0, 60);
		AcademyFleet.rect(x, y, w, h, AcademyFleetBank.LINE);
		Quest q = null;
		for (Quest k : j.quests) {
			if (k.quest != null && k.quest.equals(picked)) {
				q = k;
			}
		}
		int[] clip = AcademyFleet.saveClip();
		AcademyFleet.clip(Math.max(clip[0], x), Math.max(clip[1], y), Math.min(clip[2], x + w), Math.min(clip[3], y + h));
		b12.renderLeft(JagString.of(q == null ? "Quest points" : q.quest), x + 6, y + 17, ORANGE, 0);
		AcademyFleet.fill(x + 4, y + 23, w - 8, 1, AcademyFleetBank.LINE);
		for (int i = 0; i < j.characters.size(); i++) {
			Char c = j.characters.get(i);
			int ly = y + 40 + i * 16;
			p12.renderLeft(JagString.of(AcademyCharacters.shownName(c.name)), x + 6, ly, WHITE, 0);
			if (q == null) {
				p12.renderRight(JagString.of(String.valueOf(c.points)), x + w - 6, ly, YELLOW, 0);
			} else {
				int s = i < q.stages.size() && q.stages.get(i) != null ? q.stages.get(i) : 0;
				p12.renderRight(JagString.of(state(s)), x + w - 6, ly, stageColour(s), 0);
			}
		}
		AcademyFleet.restoreClip(clip);
	}

	// ---- clicks and the wheel ----

	/** A left click in the area: the act of the box under it, the last drawn first. True: one was hit. */
	static boolean click(int x, int y) {
		for (int i = boxes.size() - 1; i >= 0; i--) {
			int[] r = boxes.get(i);
			if (in(x, y, r[0], r[1], r[2], r[3])) {
				acts.get(i).run();
				return true;
			}
		}
		return false;
	}

	/** The wheel over the list scrolls it three rows a notch. */
	static void wheel(int rotation) {
		if (rotation != 0 && in(Mouse.lastMouseX, Mouse.lastMouseY, listX, listY, listW, listH)) {
			scroll = Math.max(0, Math.min(Math.max(0, contentH - listH), scroll + rotation * ROW_H * 3));
			AcademyZoom.consumed = true;
		}
	}

	// ---- the world's answer ----

	private static void poll() {
		long now = System.currentTimeMillis();
		if (asking || now - askedAt < POLL_MS) {
			return;
		}
		asking = true;
		askedAt = now;
		AcademyFleet.ask("/api/agents/mine/quests", text -> {
			try {
				Journal j = text == null ? null : new com.google.gson.Gson().fromJson(text, Journal.class);
				if (j != null && j.quests != null && j.characters != null) {
					journal = j;
					failed = null;
				} else if (journal == null) {
					failed = "The world did not answer; trying again.";
				}
			} catch (RuntimeException e) {
				failed = "The world did not answer; trying again.";
			} finally {
				asking = false;
			}
		});
	}

	private static boolean in(int mx, int my, int x, int y, int w, int h) {
		return mx >= x && my >= y && mx < x + w && my < y + h;
	}

	private static void hit(int x, int y, int w, int h, Runnable act) {
		boxes.add(new int[] {x, y, w, h});
		acts.add(act);
	}

	private AcademyFleetQuests() {
	}
}
