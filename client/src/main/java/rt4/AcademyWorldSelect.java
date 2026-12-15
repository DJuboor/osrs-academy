package rt4;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * academy: the title screen's world select, drawn as OSRS's login world list (the OSRS wiki's Server_list.png, compared
 * side by side) with OSRS's own sprites from its cache (resources/academy/worldselect: sl_back, sl_flags, sl_stars,
 * sl_arrows). OSRS's layout and arithmetic: the top bar's gradients, "Select a world" in black on the gold one, the stars'
 * legend, World / Players / Location / Type each with its two sort arrows, Cancel in its black box; under it the worlds
 * as pills, column after column, as many rows as the count needs and centred, as OSRS lays them out. The bar is the
 * canvas's top at any size: its gradients the canvas's width, the title at its left and Cancel at its right, the
 * headers over the worlds, which are centred under it.
 *
 * Our pill is OSRS's longer: its gold or coloured end with the number in black, the flag, then the black well, longer
 * to hold the world's activity, its players and the star. The colours are OSRS's world types: members gold (free silver),
 * the speedrun world's teal for the quest speedrun world, the beta worlds' purple for the test worlds (Beta and the
 * unlisted dev world). The star is OSRS's members star in the pill's end: gold for a favourite, silver for any other,
 * a click on it makes one, the World Hopper's favourites (AcademyLogout's). Every world is hosted in the US: OSRS's
 * US flag.
 *
 * The list is the in-game hopper's (AcademyHop: every world's own list, its players and ping), read when it opens and
 * every few seconds while it shows. Picking a world sets the world this login goes to (AcademyHop.hop: on the title
 * screen a hop only changes the world) and the remembered account's character's world (AcademyLogin.select).
 */
public final class AcademyWorldSelect {
	static final int W = 766, H = 503;
	// the top bar (OSRS's: 23 high, the title's gold gradient 125 wide, then the grey one), its headers and Cancel
	static final int BAR_H = 23, TITLE_W = 125, CANCEL_X = 708, CANCEL_W = 50, CANCEL_Y = 4, CANCEL_H = 16;
	static final int[] HEAD_X = {280, 390, 500, 610};
	static final String[] HEADS = {"World", "Players", "Location", "Type"};
	static final int WORLD = 0, PLAYERS = 1, LOCATION = 2, TYPE = 3;
	// the pills: OSRS's 88 x 19 sprite drawn longer; the area under the bar is OSRS's 765 x 480
	static final int PILL_W = 236, PILL_H = 19, AREA_W = 765, AREA_H = 480, SPRITE_W = 88;
	/** The sprite's columns kept at each end: the coloured end with the flag's place, and the star's end. */
	static final int KEEP_LEFT = 50, KEEP_RIGHT = 26;
	/** The pill's types, OSRS's sl_back colours: members gold, free silver, speedrun teal, beta purple. */
	static final int MEMBERS = 0, FREE = 1, SPEEDRUN = 2, BETA = 3;
	private static final String[] BACKS = {"back-members", "back-free", "back-speedrun", "back-beta"};
	private static final int WHITE = 0xffffff;

	/** How far the canvas runs right of the list's 766 px frame, as drawn last: Cancel stands that much further right; and
	 *  how far the worlds sit lower, centred in a canvas taller than the frame. */
	static int right, down;
	/** Whether the list shows (over the title screen). */
	static volatile boolean open;
	/** The column it is sorted by, and which way. */
	static int sortBy = WORLD;
	static boolean ascending = true;
	private static volatile boolean reading;
	private static volatile long readAt;
	private static final long AGAIN_MS = 8000L;

	private static boolean loaded;
	private static SoftwareSprite[] backs, arrows;
	private static SoftwareSprite flag, starOn, starOff;
	/** The pills as drawn, by type, favourite and hover. */
	private static final Map<Integer, SoftwareSprite> pills = new HashMap<>();

	private AcademyWorldSelect() {
	}

	// ---- the arithmetic (unit-tested) ----

	/** The worlds a player may pick: listed ones and this one, sorted by [by] ([up]: ascending), number breaking ties. */
	static List<AcademyHop.HopWorld> listed(List<AcademyHop.HopWorld> all, int current, int by, boolean up) {
		List<AcademyHop.HopWorld> out = new ArrayList<>();
		for (AcademyHop.HopWorld w : all) {
			if (!w.unlisted() || w.id == current) {
				out.add(w);
			}
		}
		Comparator<AcademyHop.HopWorld> c = by == PLAYERS ? Comparator.comparingInt(w -> w.players)
			: by == TYPE ? Comparator.comparingInt(AcademyWorldSelect::type)
			: by == LOCATION ? Comparator.comparingInt(w -> 0) // every world is in the US
			: Comparator.comparingInt(w -> w.number);
		if (!up) {
			c = c.reversed();
		}
		out.sort(c.thenComparingInt(w -> w.number));
		return out;
	}

	/** A world's pill type: the speedrun teal, the test worlds' purple, else members gold or free silver. */
	static int type(AcademyHop.HopWorld w) {
		if (w.questing()) {
			return SPEEDRUN;
		}
		if (w.unlisted() || "beta".equalsIgnoreCase(w.name)) {
			return BETA;
		}
		return w.members() ? MEMBERS : FREE;
	}

	/** What a pill says of its world: its activity, else its name. */
	static String activity(AcademyHop.HopWorld w) {
		return w.activity != null && !w.activity.isEmpty() ? w.activity : w.name == null ? "" : w.name;
	}

	/**
	 * OSRS's grid for [count] pills: {columns, rows, gap across, gap down, left margin, top margin under the bar}. It
	 * starts from as many as fit, takes a column away while the others still hold the list and a row away while the
	 * columns do, and centres the block, its gaps at most 5.
	 */
	static int[] grid(int count) {
		int cols = AREA_W / (PILL_W + 1), rows = AREA_H / (PILL_H + 1);
		while (true) {
			int c = cols, r = rows;
			if (rows * (cols - 1) >= count) {
				cols--;
			}
			if (cols * (rows - 1) >= count) {
				rows--;
			}
			if (cols * (rows - 1) >= count) {
				rows--;
			}
			if (c == cols && r == rows) {
				break;
			}
		}
		int gx = Math.min(5, (AREA_W - cols * PILL_W) / (cols + 1)), gy = Math.min(5, (AREA_H - rows * PILL_H) / (rows + 1));
		int left = (AREA_W - PILL_W * cols - gx * (cols - 1)) / 2, top = (AREA_H - rows * PILL_H - gy * (rows - 1)) / 2;
		return new int[] {cols, rows, gx, gy, left, top};
	}

	/** The pill [i]'s top left in grid [g]: columns fill top to bottom, as OSRS's. */
	static int pillX(int i, int[] g) {
		return g[4] + i / g[1] * (PILL_W + g[2]);
	}

	static int pillY(int i, int[] g) {
		return BAR_H + g[5] + i % g[1] * (PILL_H + g[3]);
	}

	/** The pill at (x, y) among [count], or -1. */
	static int pillAt(int x, int y, int count) {
		int[] g = grid(count);
		for (int i = 0; i < count && i < g[0] * g[1]; i++) {
			if (x >= pillX(i, g) && x < pillX(i, g) + PILL_W && y >= pillY(i, g) && y < pillY(i, g) + PILL_H) {
				return i;
			}
		}
		return -1;
	}

	/** Whether (x, y) is on pill [i]'s star (its right end) among [count]. */
	static boolean onStar(int i, int x, int y, int count) {
		int[] g = grid(count);
		return x >= pillX(i, g) + PILL_W - KEEP_RIGHT && x < pillX(i, g) + PILL_W && y >= pillY(i, g) && y < pillY(i, g) + PILL_H;
	}

	/** The header (column) whose arrows or label are at (x, y), or -1. */
	static int headerAt(int x, int y) {
		if (y < 0 || y >= BAR_H) {
			return -1;
		}
		for (int i = 0; i < HEAD_X.length; i++) {
			if (x >= HEAD_X[i] && x < HEAD_X[i] + 100) {
				return i;
			}
		}
		return -1;
	}

	/** A header's click: that column, or the other way round when it is the column already. */
	static void sortClick(int column) {
		if (sortBy == column) {
			ascending = !ascending;
		} else {
			sortBy = column;
			ascending = column != PLAYERS; // the busiest first, as OSRS's players arrow does
		}
	}

	/**
	 * A sprite's pixels ([src], [sw] wide) drawn [w] wide: its first [left] columns and last [right] kept, the column at
	 * [left] repeated between them (the well's black between its rims).
	 */
	static int[] stretch(int[] src, int sw, int h, int w, int left, int right) {
		int[] out = new int[w * h];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int sx = x < left ? x : x >= w - right ? x - (w - sw) : left;
				out[y * w + x] = src[y * sw + sx];
			}
		}
		return out;
	}

	// ---- opening, drawing, clicks ----

	/** Opens the list and reads the worlds again. */
	static void show() {
		open = true;
		read();
	}

	private static void read() {
		if (reading) {
			return;
		}
		reading = true;
		Thread t = new Thread(() -> {
			try {
				AcademyHop.refresh();
			} finally {
				readAt = System.currentTimeMillis();
				reading = false;
			}
		}, "academy-worlds");
		t.setDaemon(true);
		t.start();
	}

	private static void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		backs = new SoftwareSprite[BACKS.length];
		for (int i = 0; i < BACKS.length; i++) {
			backs[i] = AcademyLogin.resource("/academy/worldselect/" + BACKS[i] + ".png");
		}
		arrows = new SoftwareSprite[4];
		for (int i = 0; i < 4; i++) {
			arrows[i] = AcademyLogin.resource("/academy/worldselect/arrow-" + i + ".png");
		}
		flag = AcademyLogin.resource("/academy/worldselect/flag-us.png");
		starOn = AcademyLogin.resource("/academy/worldselect/star-members.png");
		starOff = AcademyLogin.resource("/academy/worldselect/star-free.png");
	}

	/** The pill of [type], its star gold ([favourite]) or silver, lit by the mouse ([hot]) as OSRS lights one. */
	private static SoftwareSprite pill(int type, boolean favourite, boolean hot) {
		int key = type * 4 + (favourite ? 2 : 0) + (hot ? 1 : 0);
		SoftwareSprite s = pills.get(key);
		if (s == null) {
			SoftwareSprite back = backs[type], star = backs[favourite ? MEMBERS : FREE];
			int[] px = stretch(back.pixels, SPRITE_W, PILL_H, PILL_W, KEEP_LEFT, KEEP_RIGHT);
			// the star's end of the well from the plain pill: OSRS's members (gold) or free (silver) star
			for (int y = 2; y < PILL_H - 2; y++) {
				for (int x = 64; x < SPRITE_W - 2; x++) {
					px[y * PILL_W + x + PILL_W - SPRITE_W] = star.pixels[y * SPRITE_W + x];
				}
			}
			if (hot) {
				for (int i = 0; i < px.length; i++) {
					if (px[i] != 0) {
						px[i] = ((px[i] & 0xfefefe) >> 1) + 0x7f7f7f; // half white, as OSRS's hover
					}
				}
			}
			s = new SoftwareSprite(PILL_W, PILL_H);
			System.arraycopy(px, 0, s.pixels, 0, px.length);
			pills.put(key, s);
		}
		return s;
	}

	private static JagString text(String s) {
		return JagString.of(s);
	}

	/** A top-to-bottom gradient, as OSRS's bar: [top] at the first row, toward [bottom] past the last. */
	private static void gradient(int x, int y, int w, int h, int top, int bottom) {
		for (int r = 0; r < h; r++) {
			int c = 0;
			for (int shift = 0; shift <= 16; shift += 8) {
				int a = top >> shift & 0xff, b = bottom >> shift & 0xff;
				c |= (a + (b - a) * r / h) << shift;
			}
			SoftwareRaster.drawHorizontalLine(x, y + r, w, c);
		}
	}

	/**
	 * The list over the whole canvas, its 766x503 layout at (ox, 0): the bar along the canvas's top whatever its size,
	 * the title at its left edge and Cancel at its right; [mx], [my] the mouse in that frame.
	 */
	static void draw(int ox, int mx, int my) {
		if (!reading && System.currentTimeMillis() - readAt > AGAIN_MS) {
			read();
		}
		load();
		SoftwareRaster.clear();
		int oy = 0;
		right = Math.max(0, SoftwareRaster.width - ox - W);
		down = Math.max(0, (SoftwareRaster.height - H) / 2);
		// the top bar, as OSRS's, the canvas's width
		gradient(0, oy, TITLE_W, BAR_H, 0xbd9839, 0x8b6608);
		gradient(TITLE_W, oy, Math.max(W, SoftwareRaster.width) - TITLE_W, BAR_H, 0x4f4f4f, 0x292929);
		Fonts.b12Full.renderCenter(text("Select a world"), 62, oy + 15, 0x000000, -1);
		starOn.render(140, oy + 1);
		Fonts.p11Full.renderLeft(text("Favourite world"), 152, oy + 10, WHITE, -1);
		starOff.render(140, oy + 12);
		Fonts.p11Full.renderLeft(text("Click a star to favourite"), 152, oy + 21, WHITE, -1);
		for (int i = 0; i < HEADS.length; i++) {
			int hx = ox + HEAD_X[i];
			// OSRS lights the down arrow for a column sorted ascending (the numbers grow down the list), the up one descending
			arrows[sortBy == i && !ascending ? 2 : 0].render(hx, oy + 4);
			arrows[sortBy == i && ascending ? 3 : 1].render(hx + 15, oy + 4);
			Fonts.b12Full.renderLeft(text(HEADS[i]), hx + 32, oy + 17, WHITE, -1);
		}
		int cx = ox + CANCEL_X + right;
		SoftwareRaster.fillRect(cx, oy + CANCEL_Y, CANCEL_W, CANCEL_H, 0x000000);
		Fonts.p11Full.renderCenter(text("Cancel"), cx + CANCEL_W / 2, oy + 16, WHITE, -1);
		// the worlds
		List<AcademyHop.HopWorld> list = listed(AcademyHop.worlds(), AcademyHop.currentWorld(), sortBy, ascending);
		if (list.isEmpty()) {
			Fonts.b12Full.renderCenter(text(reading ? "Reading the world list..." : "The world list didn't answer."), ox + W / 2, oy + down + H / 2, WHITE, -1);
			return;
		}
		int[] g = grid(list.size());
		int hover = pillAt(mx, my - down, list.size());
		for (int i = 0; i < list.size() && i < g[0] * g[1]; i++) {
			AcademyHop.HopWorld w = list.get(i);
			drawPill(w, ox + pillX(i, g), oy + down + pillY(i, g), i == hover && w.players >= 0);
		}
	}

	/** One world's pill: its number on the coloured end, the flag, its activity and players in the well, its star. */
	private static void drawPill(AcademyHop.HopWorld w, int x, int y, boolean hot) {
		pill(type(w), AcademyLogout.favourite(w.id), hot).render(x, y);
		flag.render(x + 29, y);
		Fonts.b12Full.renderCenter(text(String.valueOf(w.number)), x + 15, y + PILL_H / 2 + 5, 0x000000, -1);
		Fonts.p11Full.renderLeft(text(activity(w)), x + 50, y + PILL_H / 2 + 5, WHITE, -1);
		Fonts.p11Full.renderRight(text(w.players >= 0 ? String.valueOf(w.players) : "OFF"), x + PILL_W - 30, y + PILL_H / 2 + 5, WHITE, -1);
	}

	/**
	 * A click at (x, y) in the list's frame: Cancel shuts it, a header sorts, a star favourites, a world is picked
	 * (returned, by id; 0 for anything else). A world not answering is not picked.
	 */
	static int click(int x, int y) {
		if (x >= CANCEL_X + right && x < CANCEL_X + right + CANCEL_W && y >= CANCEL_Y && y < CANCEL_Y + CANCEL_H) {
			open = false;
			return 0;
		}
		int head = headerAt(x, y);
		if (head >= 0) {
			sortClick(head);
			return 0;
		}
		List<AcademyHop.HopWorld> list = listed(AcademyHop.worlds(), AcademyHop.currentWorld(), sortBy, ascending);
		int i = pillAt(x, y - down, list.size());
		if (i < 0) {
			return 0;
		}
		AcademyHop.HopWorld w = list.get(i);
		if (onStar(i, x, y - down, list.size())) {
			AcademyLogout.setFavourite(w.id, !AcademyLogout.favourite(w.id));
			return 0;
		}
		if (w.players < 0) {
			return 0;
		}
		open = false;
		return w.id;
	}
}
