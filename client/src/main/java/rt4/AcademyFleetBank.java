package rt4;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * academy: the Fleet view's Bank, every bank of the account's characters in this world as one (the world's
 * /api/agents/mine/bank: each online character's bank as the game holds it now, the others' from their saves). It is
 * drawn in the world map's area as the game's own bank window (interface 762) is built: its stone frame, backing, tab
 * row and button bar from the same cache sprites, the item grid 52 by 44 apart with the game's item icons and counts
 * (Inv.getObjectSprite: yellow, white 100K, green 10M), OSRS's scrollbar, and the bar's square faces (OSRS's 170, 179
 * lit). The kinds where the bank counts its items, at the top left. On the tab row the character chooser, All characters
 * or one alone (its arrows step through them, a click on it lists them), and what the shown banks are worth at the
 * exchange's guide prices, with how many kinds the exchange does not price. On the bar a search ("Find an item...",
 * which has the keyboard while it is lit) and the sorts as chips: Value, Count (all the banks' together), Name, Stack (the
 * largest one stack) and Bank (where the items sit in the bank in the game: its tabs, then slots; for all characters the
 * bank of the character played first, then what it lacks in the next one's order, and so on). A click on an item lists
 * which characters hold it, in the game's right-click menu look.
 */
public final class AcademyFleetBank {
	/** The world's answer. */
	static final class Bank {
		String world;
		int kinds, unpriced;
		long value;
		List<Char> characters = Collections.emptyList();
		List<Item> items = Collections.emptyList();
	}

	static final class Char {
		String character, name;
		boolean live;
		int kinds;
		long value;
	}

	static final class Item {
		int id;
		String name;
		long total, value;
		List<Held> holders = Collections.emptyList();
	}

	static final class Held {
		String character;
		long count;
		/** Where the item sits in this character's bank: its tab (1-9, 10 the main tab) and slot; null when not said. */
		Integer tab, slot;
	}

	static final String[] SORTS = {"Value", "Count", "Name", "Stack", "Bank"};
	private static final int VALUE = 0, COUNT_SORT = 1, NAME = 2, STACK = 3, BANK_ORDER = 4;
	/** The bank's grid: a slot every 52 px across and 44 down, the icon 36 x 32; from eight columns to the wide bank's ten. */
	private static final int COL = 52, ROW = 44, MIN_COLS = 8, MAX_COLS = 10;
	/** 762's frame around its grid: the grid's width plus this, the grid from GRID_X, GRID_Y. */
	static final int FRAME_W = 66, GRID_X = 26, GRID_Y = 83, MIN_H = 334;
	/** The bank's colours: the title, the item count's, the button text, the bar's lines. */
	static final int TITLE = 0xf2aa3e, COUNT = 0xb4965a, ORANGE = 0xff981f, WHITE = 0xffffff, YELLOW = 0xffff00, LINE = 0x2e2b23;
	/** The game's right-click menu: its ground, and its title row's text. */
	static final int MENU = 0x5d5447;
	// the cache's sprites of 762: the backing, the frame's sides and corners, the tab row's and the bar's rules, Close
	private static final int BACKING = 297, LEFT_SIDE = 821, RIGHT_SIDE = 823, TOP = 1124, BOTTOM = 822;
	private static final int TOP_LEFT = 1123, TOP_RIGHT = 1125, BOTTOM_LEFT = 826, BOTTOM_RIGHT = 827, TAB_RULE = 851, BAR_RULE = 1074;
	static final int CLOSE = 831;
	// OSRS's (sprites/osrs): the square face and lit, the search icon, the arrows, the dropdown's arrow
	private static final int FACE = 170, FACE_ON = 179, SEARCH_ICON = 1043, LEFT = 2852, RIGHT = 2857, DOWN = 788;
	static final int BUTTON = 36, SORT_W = 40, FIELD_W = 140, CHOOSER_W = 210;
	private static final long POLL_MS = 3000;

	static volatile Bank bank;
	/** The driver's answer stands in for the world's (AcademyDriver `bank`). */
	static volatile boolean pinned;
	/** The character shown: -1 all, else its index in bank.characters. */
	static int who = -1;
	static int sort;
	static final StringBuilder query = new StringBuilder();
	/** The search box has the keyboard. */
	static boolean typing;
	private static boolean listing;
	private static Item picked;
	private static int pickedX, pickedY, scroll;
	private static boolean asking;
	private static long askedAt;
	private static String failed;
	/** The window and its grid as drawn last (screen), and this frame's click boxes. */
	private static int wx, wy, ww, wh, gridX, gridY, gridW, gridH, cols, contentH;
	private static final List<int[]> boxes = new ArrayList<>();
	private static final List<Runnable> acts = new ArrayList<>();
	private static final Map<String, Sprite> faces = new HashMap<>();
	private static boolean facesGl;

	/** Back to its first look when the Bank is opened. */
	static void reset() {
		who = -1;
		query.setLength(0);
		typing = listing = false;
		picked = null;
		scroll = 0;
		askedAt = 0;
	}

	/** The search has the keyboard (AcademyChat.filterKeys). */
	public static boolean typing() {
		return typing && AcademyFleet.bankOn();
	}

	/** The frame's key queue while the search is lit: typing goes to it; Enter or Esc lets the keyboard go. */
	public static void keys() {
		for (int i = 0; i < InterfaceList.keyQueueSize; i++) {
			int code = InterfaceList.keyCodes[i], c = InterfaceList.keyChars[i];
			if (code == 13 || code == Keyboard.KEY_ENTER) {
				typing = false;
			} else if (code == Keyboard.KEY_BACK_SPACE) {
				if (query.length() > 0) {
					query.setLength(query.length() - 1);
				}
			} else if (c >= 32 && c < 127 && query.length() < 30) {
				query.append((char) c);
			}
			scroll = 0;
			picked = null;
		}
		InterfaceList.keyQueueSize = 0;
	}

	// ---- what the window shows ----

	/** [b]'s items held by [character] (null: all, with their totals; else with its own count and worth) whose names
	 *  hold [q], in sort [by]'s order: Value, Count and Stack the most first, Name A to Z, Bank as the bank lays them out,
	 *  for all characters [first]'s bank first (a name; null: the world's order of characters). */
	static List<Item> shown(Bank b, String character, String q, int by, String first) {
		String lower = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
		List<Item> out = new ArrayList<>();
		for (Item i : b.items) {
			if (!lower.isEmpty() && (i.name == null || !i.name.toLowerCase(Locale.ROOT).contains(lower))) {
				continue;
			}
			if (character == null) {
				out.add(i);
				continue;
			}
			for (Held h : i.holders) {
				if (character.equals(h.character)) {
					Item one = new Item();
					one.id = i.id;
					one.name = i.name;
					one.total = h.count;
					one.value = i.total == 0 ? 0 : i.value / i.total * h.count;
					one.holders = i.holders;
					out.add(one);
				}
			}
		}
		Comparator<Item> name = Comparator.comparing(i -> i.name == null ? "" : i.name.toLowerCase(Locale.ROOT));
		Comparator<Item> order;
		if (by == COUNT_SORT) {
			order = Comparator.<Item>comparingLong(i -> -i.total).thenComparing(name);
		} else if (by == NAME) {
			order = name;
		} else if (by == STACK) {
			order = Comparator.<Item>comparingLong(i -> -stack(i, character)).thenComparing(name);
		} else if (by == BANK_ORDER) {
			List<String> banks = order(b, character, first);
			order = Comparator.<Item, long[]>comparing(i -> place(i, banks), (x, y) -> {
				for (int k = 0; k < x.length; k++) {
					if (x[k] != y[k]) {
						return Long.compare(x[k], y[k]);
					}
				}
				return 0;
			}).thenComparing(name);
		} else {
			order = Comparator.<Item>comparingLong(i -> -i.value).thenComparing(name);
		}
		out.sort(order);
		return out;
	}

	/** The item's largest one stack: [character]'s own, else the largest any character holds. */
	private static long stack(Item i, String character) {
		long most = 0;
		for (Held h : i.holders) {
			if (character == null || character.equals(h.character)) {
				most = Math.max(most, h.count);
			}
		}
		return most;
	}

	/** The banks Bank goes through, in turn: [character]'s alone, else [first]'s (a name) and then the world's order. */
	private static List<String> order(Bank b, String character, String first) {
		List<String> out = new ArrayList<>();
		if (character != null) {
			out.add(character);
			return out;
		}
		for (Char c : b.characters) {
			if (first != null && first.equals(c.name)) {
				out.add(0, c.character);
			} else {
				out.add(c.character);
			}
		}
		return out;
	}

	/** Where [i] sits for Bank: the first of [banks] that holds it, then its tab and slot there; unplaced last. */
	private static long[] place(Item i, List<String> banks) {
		for (int k = 0; k < banks.size(); k++) {
			for (Held h : i.holders) {
				if (banks.get(k).equals(h.character) && h.tab != null && h.slot != null) {
					return new long[] {k, h.tab, h.slot};
				}
			}
		}
		return new long[] {Long.MAX_VALUE, 0, 0};
	}

	/** The character played first in Bank's order: in the game the one on the stones, else the one the title screen plays. */
	private static String me() {
		if (client.gameState == 30 && PlayerList.self != null && PlayerList.self.username != null) {
			return AcademyAccounts.key(PlayerList.self.username.toString());
		}
		return AcademyLogin.selected();
	}

	static long worth(List<Item> items) {
		long v = 0;
		for (Item i : items) {
			v += i.value;
		}
		return v;
	}

	/** Kinds the exchange does not price (worth 0; coins are worth their count). */
	static int unpriced(List<Item> items) {
		int n = 0;
		for (Item i : items) {
			if (i.value == 0) {
				n++;
			}
		}
		return n;
	}

	/** The top right: "14,568 gp + 29 unpriced". */
	static String worthLine(long value, int unpriced) {
		return String.format(Locale.US, "%,d gp", value) + (unpriced > 0 ? " + " + unpriced + " unpriced" : "");
	}

	/** The chooser's words: "All characters (4 banks)", or one character's shown name. */
	static String title(Bank b, int who) {
		if (who < 0 || who >= b.characters.size()) {
			int n = b.characters.size();
			return "All characters (" + n + (n == 1 ? " bank)" : " banks)");
		}
		return AcademyCharacters.shownName(b.characters.get(who).name);
	}

	/** The arrows: [who] stepped by [step] through All (-1) and the [n] characters, round. */
	static int step(int who, int n, int step) {
		return Math.floorMod(who + 1 + step, n + 1) - 1;
	}

	/** A holder's line: "Woody Alt: 1,234". */
	static String holder(Held h) {
		return AcademyCharacters.shownName(h.character.contains("@") ? h.character.substring(0, h.character.indexOf('@')) : h.character)
			+ ": " + String.format(Locale.US, "%,d", h.count);
	}

	/** Columns of the grid in an area w wide: as many as fit, from eight up to the wide bank's ten. */
	static int columns(int w) {
		return Math.max(MIN_COLS, Math.min(MAX_COLS, (w - 8 - FRAME_W) / COL));
	}

	// ---- the world map's area ----

	/** In the map's area x, y, w, h, in place of the Fleet's tiles. */
	static void render(int x, int y, int w, int h) {
		poll();
		boxes.clear();
		acts.clear();
		AcademyFleet.fill(x, y, w, h, 0);
		cols = columns(w);
		ww = cols * COL + FRAME_W;
		wh = Math.max(MIN_H, h - 8);
		wx = x + (w - ww) / 2;
		wy = y + Math.max(0, (h - wh) / 2);
		window(wx, wy, ww, wh);
		int mx = Mouse.lastMouseX, my = Mouse.lastMouseY;
		Font p11 = Fonts.p11Full, p12 = Fonts.p12Full, b12 = Fonts.b12Full;
		if (p11 == null || p12 == null || b12 == null) {
			return;
		}
		b12.renderCenter(JagString.of("Your characters' banks"), wx + ww / 2, wy + 35, TITLE, 0);
		// Close: the Fleet's tiles again
		sprite(CLOSE, false, wx + ww - 35, wy + 23);
		hit(wx + ww - 35, wy + 23, 16, 16, AcademyFleet::closeBank);
		Bank b = bank;
		if (b == null) {
			p12.renderCenter(JagString.of(failed != null ? failed : "Reading your banks..."), wx + ww / 2, wy + wh / 2, ORANGE, 0);
			return;
		}
		if (who >= b.characters.size()) {
			who = -1;
		}
		String character = who < 0 ? null : b.characters.get(who).character;
		String first = me();
		List<Item> items = shown(b, character, query.toString(), sort, first);
		List<Item> all = query.length() == 0 ? items : shown(b, character, "", sort, first);
		// the kinds where the bank counts its items
		p11.renderLeft(JagString.of(String.format(Locale.US, "%,d", all.size()) + (all.size() == 1 ? " kind" : " kinds")), wx + 22, wy + 34, COUNT, 0);
		// the tab row: the chooser and its arrows, and the worth
		int n = b.characters.size(), cy = wy + 41, cx = wx + 44;
		sprite(LEFT, true, wx + 24, cy + 7);
		hit(wx + 22, cy, 20, BUTTON - 6, () -> choose(step(who, n, -1)));
		Sprite field = face(CHOOSER_W, BUTTON - 6, listing);
		if (field != null) {
			field.render(cx, cy);
		}
		boolean overChooser = in(mx, my, cx, cy, CHOOSER_W, BUTTON - 6);
		p12.renderLeft(JagString.of(title(b, who)), cx + 8, cy + 20, overChooser || listing ? WHITE : ORANGE, 0);
		sprite(DOWN, true, cx + CHOOSER_W - 21, cy + 7);
		hit(cx, cy, CHOOSER_W, BUTTON - 6, () -> listing = !listing);
		sprite(RIGHT, true, cx + CHOOSER_W + 4, cy + 7);
		hit(cx + CHOOSER_W + 2, cy, 20, BUTTON - 6, () -> choose(step(who, n, 1)));
		p12.renderRight(JagString.of(worthLine(worth(all), unpriced(all))), wx + ww - 24, cy + 20, ORANGE, 0);
		// the grid
		gridX = wx + GRID_X;
		gridY = wy + GRID_Y;
		gridW = cols * COL;
		gridH = wh - 137;
		int rows = (items.size() + cols - 1) / cols;
		contentH = rows * ROW;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - gridH)));
		int[] clip = AcademyFleet.saveClip();
		AcademyFleet.clip(gridX, gridY, gridX + gridW, gridY + gridH);
		Item over = null;
		for (int i = 0; i < items.size(); i++) {
			int sx = gridX + (i % cols) * COL, sy = gridY + (i / cols) * ROW - scroll;
			if (sy + ROW < gridY || sy > gridY + gridH) {
				continue;
			}
			Item it = items.get(i);
			boolean lit = picked != null && picked.id == it.id;
			Sprite s = Inv.getObjectSprite(lit ? 2 : 0, it.id, true, (int) Math.min(Integer.MAX_VALUE, it.total), 3153952);
			if (s != null) {
				s.render(sx, sy);
			}
			if (!listing && in(mx, my, sx, sy, 36, 32) && in(mx, my, gridX, gridY, gridW, gridH)) {
				over = it;
			}
			int px = sx, py = sy;
			hit(sx, Math.max(sy, gridY), 36, Math.min(sy + 32, gridY + gridH) - Math.max(sy, gridY), () -> {
				picked = picked != null && picked.id == it.id ? null : it;
				pickedX = px + 36;
				pickedY = py;
				listing = false;
			});
		}
		AcademyFleet.restoreClip(clip);
		if (items.isEmpty()) {
			p12.renderCenter(JagString.of(query.length() > 0 ? "No matches found!" : "Nothing banked."), gridX + gridW / 2, gridY + 80, 0x999999, 0);
		}
		if (contentH > gridH) {
			AcademyScrollbar.render(scroll, contentH, wx + ww - 35, wy + 81, wh - 134);
		}
		// the bar: the search's button and box, Sort, and the item under the mouse (else what a click does)
		int by = wy + wh - 47;
		Sprite searchFace = face(BUTTON, BUTTON, typing);
		if (searchFace != null) {
			searchFace.render(wx + 21, by);
		}
		sprite(SEARCH_ICON, true, wx + 25, by + 7);
		int fx = wx + 61;
		AcademyFleet.fill(fx, by + 4, FIELD_W, BUTTON - 8, typing ? 0x4a4333 : 0x3a342c);
		AcademyFleet.rect(fx, by + 4, FIELD_W, BUTTON - 8, LINE);
		boolean blink = System.currentTimeMillis() / 500 % 2 == 0;
		String q = query.toString().replace('<', '(').replace('>', ')');
		if (q.isEmpty() && !typing) {
			p12.renderLeft(JagString.of("Find an item..."), fx + 6, by + 23, COUNT, 0);
		} else {
			p12.renderLeft(JagString.of(q + (typing && blink ? "*" : "")), fx + 6, by + 23, WHITE, 0);
		}
		hit(wx + 21, by, FIELD_W + 40, BUTTON, () -> {
			typing = !typing;
			listing = false;
		});
		int sx = fx + FIELD_W + 8;
		AcademyFleet.fill(sx, by + 4, 1, 28, LINE);
		p11.renderLeft(JagString.of("Sort"), sx + 7, by + 23, COUNT, 0);
		sx += 8 + p11.getStringWidth(JagString.of("Sort")) + 5;
		for (int i = 0; i < SORTS.length; i++) {
			int k = i, bx = sx + i * (SORT_W + 1);
			boolean on = sort == i, hover = in(mx, my, bx, by, SORT_W, BUTTON);
			Sprite f = face(SORT_W, BUTTON, on);
			if (f != null) {
				f.render(bx, by);
			}
			p11.renderCenter(JagString.of(SORTS[i]), bx + SORT_W / 2, by + 22, hover && !on ? WHITE : ORANGE, 0);
			hit(bx, by, SORT_W, BUTTON, () -> {
				sort = k;
				scroll = 0;
			});
		}
		int hx = sx + SORTS.length * (SORT_W + 1) + 6;
		if (wx + ww - 22 - hx >= 110) {
			AcademyFleet.fill(hx - 3, by + 4, 1, 28, LINE);
			String[] hint = over == null ? new String[] {"Click an item to see", "which characters hold it."}
				: new String[] {over.name, String.format(Locale.US, "%,d", over.total) + (over.value > 0 && over.value != over.total ? ": " + worthLine(over.value, 0) : "")};
			p11.renderLeft(JagString.of(hint[0]), hx + 4, by + 15, over == null ? COUNT : ORANGE, 0);
			p11.renderLeft(JagString.of(hint[1]), hx + 4, by + 29, over == null ? COUNT : WHITE, 0);
		}
		// over everything: the chooser's list, else the picked item's holders
		if (listing) {
			hit(wx, wy, ww, wh, () -> listing = false); // a click off the list closes it
			List<String> lines = new ArrayList<>();
			lines.add(title(b, -1));
			for (int i = 0; i < n; i++) {
				Char c = b.characters.get(i);
				lines.add(title(b, i) + ": " + String.format(Locale.US, "%,d", c.kinds) + (c.kinds == 1 ? " kind" : " kinds"));
			}
			int[] r = menu("Choose a bank", lines, who + 1, cx, cy + BUTTON - 4, true, mx, my);
			for (int i = 0; i < lines.size(); i++) {
				int k = i - 1;
				hit(r[0], r[1] + 19 + i * 15, r[2], 15, () -> choose(k));
			}
		} else if (picked != null) {
			Item p = picked;
			List<String> lines = new ArrayList<>();
			for (Held held : p.holders) {
				lines.add(holder(held));
			}
			menu(p.name + (p.value > 0 ? ": " + worthLine(p.value, 0) : ""), lines, -1, pickedX, pickedY, false, mx, my);
		}
	}

	private static void choose(int k) {
		who = k;
		listing = false;
		picked = null;
		scroll = 0;
	}

	/**
	 * The game's right-click menu look: its ground, the title row in black with its words in the ground's colour, the
	 * lines in white. A chooser ([pick]) has its line [lit] orange and the one under the mouse yellow. From x, below y,
	 * kept on the window. {x, y, w, h}.
	 */
	private static int[] menu(String head, List<String> lines, int lit, int x, int y, boolean pick, int mx, int my) {
		Font f = Fonts.b12Full;
		int w = f.getStringWidth(JagString.of(head));
		for (String l : lines) {
			w = Math.max(w, f.getStringWidth(JagString.of(l)));
		}
		w += 8;
		int h = 22 + lines.size() * 15;
		int left = Math.max(wx + 4, Math.min(x, wx + ww - w - 4));
		int top = Math.max(wy + 4, Math.min(y, wy + wh - h - 4));
		AcademyFleet.fill(left, top, w, h, MENU);
		AcademyFleet.fill(left + 1, top + 1, w - 2, 16, 0);
		AcademyFleet.rect(left + 1, top + 18, w - 2, h - 19, 0);
		f.renderLeft(JagString.of(head), left + 3, top + 14, MENU, 0);
		for (int i = 0; i < lines.size(); i++) {
			int ly = top + 31 + i * 15;
			boolean hover = in(mx, my, left, ly - 12, w, 15);
			f.renderLeft(JagString.of(lines.get(i)), left + 3, ly, pick && hover ? YELLOW : i == lit ? ORANGE : WHITE, 0);
		}
		hit(left, top, w, h, () -> { });
		return new int[] {left, top, w, h};
	}

	// ---- clicks and the wheel ----

	/** A left click in the area: the act of the box under it, the last drawn (on top) first; a click on nothing closes the
	 *  holders and lets the keyboard go. True: it was on the window. */
	static boolean click(int x, int y) {
		for (int i = boxes.size() - 1; i >= 0; i--) {
			int[] r = boxes.get(i);
			if (in(x, y, r[0], r[1], r[2], r[3])) {
				acts.get(i).run();
				return true;
			}
		}
		listing = false;
		picked = null;
		typing = false;
		return in(x, y, wx, wy, ww, wh);
	}

	/** The wheel over the grid scrolls it a row a notch. */
	static void wheel(int rotation) {
		if (rotation != 0 && in(Mouse.lastMouseX, Mouse.lastMouseY, gridX, gridY, gridW + 20, gridH)) {
			scroll = Math.max(0, Math.min(Math.max(0, contentH - gridH), scroll + rotation * ROW));
			AcademyZoom.consumed = true;
		}
	}

	// ---- the world's answer ----

	private static void poll() {
		long now = System.currentTimeMillis();
		if (pinned || asking || now - askedAt < POLL_MS) {
			return;
		}
		asking = true;
		askedAt = now;
		AcademyFleet.ask("/api/agents/mine/bank", text -> {
			try {
				Bank b = text == null ? null : new com.google.gson.Gson().fromJson(text, Bank.class);
				if (b != null && b.items != null && b.characters != null) {
					bank = b;
					failed = null;
				} else if (bank == null) {
					failed = "The world did not answer; trying again.";
				}
			} catch (RuntimeException e) {
				failed = "The world did not answer; trying again.";
			} finally {
				asking = false;
			}
		});
	}

	// ---- drawing ----

	private static boolean in(int mx, int my, int x, int y, int w, int h) {
		return mx >= x && my >= y && mx < x + w && my < y + h;
	}

	private static void hit(int x, int y, int w, int h, Runnable act) {
		boxes.add(new int[] {x, y, w, h});
		acts.add(act);
	}

	private static Sprite cached(String key, int w, int h, java.util.function.Consumer<SoftwareSprite> paint) {
		if (facesGl != GlRenderer.enabled) {
			faces.clear();
			facesGl = GlRenderer.enabled;
		}
		Sprite out = faces.get(key);
		if (out != null) {
			return out;
		}
		try {
			SoftwareSprite s = new SoftwareSprite(w, h);
			paint.accept(s);
			out = GlRenderer.enabled ? new GlSprite(s) : s;
		} catch (RuntimeException missing) {
			return null; // a piece not fetched yet, or not in sprites/osrs: nothing drawn, asked for again next frame
		}
		faces.put(key, out);
		return out;
	}

	/** A sprite of the cache, or OSRS's ([osrs]: sprites/osrs). */
	private static SoftwareSprite piece(int id, boolean osrs) {
		return SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, osrs ? SpriteLoader.OSRS_BASE + id : id);
	}

	/**
	 * The bank's window at x, y, w x h, as 762 lays its frame out at 586 x 334 and stretched with it: the backing, the
	 * grid's darker ground and its shaded left edge (rectangles with 530's alpha), the stone sides and corners, the tab
	 * row's rule, the bar's rule and line.
	 */
	static void window(int x, int y, int w, int h) {
		AcademyFleet.alpha(x + 17, y + 25, w - 24, h - 29, 0, 55);
		tile(BACKING, x + 14, y + 25, w - 27, h - 34);
		AcademyFleet.alpha(x + 19, y + 79, w - 37, h - 124, 0x1f1b20, 95);
		AcademyFleet.alpha(x + 19, y + 79, 3, h - 124, 0x1f1b20, 85);
		tile(LEFT_SIDE, x, y + 52, 32, h - 92);
		tile(RIGHT_SIDE, x + w - 32, y + 51, 32, h - 91);
		tile(TOP, x + 44, y + 20, w - 88, 32);
		tile(BOTTOM, x + 45, y + h - 28, w - 89, 32);
		tile(TOP_LEFT, x + 13, y + 20, 32, 32);
		tile(TOP_RIGHT, x + w - 44, y + 20, 32, 32);
		tile(BOTTOM_LEFT, x + 13, y + h - 40, 32, 32);
		tile(BOTTOM_RIGHT, x + w - 44, y + h - 40, 32, 32);
		tile(TAB_RULE, x + 19, y + 65, w - 38, 32);
		tile(BAR_RULE, x + 20, y + h - 62, w - 39, 32);
		AcademyFleet.fill(x + 19, y + h - 51, w - 38, 1, LINE);
	}

	/** The window's stone ground over x, y, w, h (Command's panels). */
	static void ground(int x, int y, int w, int h) {
		AcademyFleet.fill(x, y, w, h, 0x3e3529);
		tile(BACKING, x, y, w, h);
	}

	/** A sprite of the cache as 762's components draw it (Component.getSprite: an alpha sprite where it has alpha), or
	 *  OSRS's ([osrs]); one the cache has not fetched yet is asked for again next frame, as a component's is. */
	private static Sprite load(int id, boolean osrs) {
		String key = (osrs ? "o" : "c") + id;
		if (facesGl != GlRenderer.enabled) {
			faces.clear();
			facesGl = GlRenderer.enabled;
		}
		Sprite s = faces.get(key);
		if (s == null) {
			SoftwareSprite soft = piece(id, osrs);
			if (soft == null && !osrs) {
				soft = SoftwareSprite.loadSoftwareAlphaSprite(InterfaceList.spriteProvider, id);
			}
			s = soft == null || !GlRenderer.enabled ? soft : soft instanceof SoftwareAlphaSprite ? new GlAlphaSprite(soft) : new GlSprite(soft);
			if (s != null) {
				faces.put(key, s);
			}
		}
		return s;
	}

	/** A sprite of the cache repeated over x, y, w, h at its canvas's size, as a tiled component is. */
	private static void tile(int id, int x, int y, int w, int h) {
		Sprite s = load(id, false);
		if (s == null || s.innerWidth <= 0 || s.innerHeight <= 0) {
			return;
		}
		int[] clip = AcademyFleet.saveClip();
		AcademyFleet.clip(Math.max(clip[0], x), Math.max(clip[1], y), Math.min(clip[2], x + w), Math.min(clip[3], y + h));
		for (int ty = y; ty < y + h; ty += s.innerHeight) {
			for (int tx = x; tx < x + w; tx += s.innerWidth) {
				s.render(tx, ty);
			}
		}
		AcademyFleet.restoreClip(clip);
	}

	/** OSRS's square face (170; 179 lit) stretched to w x h from its 6 px edges, as the bank's bar has it. */
	static Sprite face(int w, int h, boolean lit) {
		return cached((lit ? "F" : "f") + w + "x" + h, w, h, s -> AcademyQuesting.nine(s, piece(lit ? FACE_ON : FACE, true), 6));
	}

	static void sprite(int id, boolean osrs, int x, int y) {
		Sprite s = load(id, osrs);
		if (s != null) {
			s.render(x, y);
		}
	}

	private AcademyFleetBank() {
	}
}
