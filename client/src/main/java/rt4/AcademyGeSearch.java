package rt4;

/**
 * academy: OSRS's Grand Exchange item search in the chat box (its chat box 162's search panel, OSRS scripts 752, 753 and
 * 3362) over 530's (389), while the world handles OSRS's Grand Exchange window (AcademyExchange). The question with what
 * has been typed after it in blue; under it the results panel: the matches three to a row, each its item and name, a
 * row lit under the mouse, Select sending the item as 530's search does; OSRS's scrollbar; "No matches found." or "Too
 * many matches found. Please refine your search."; before anything is typed, the previous search and OSRS's hint.
 *
 * 530's own search keeps running underneath: its box takes the typing (389:9) and Find holds its matches, sorted by
 * name as OSRS's are; this window draws those the exchange lists (the world's list, AcademyExchange.listed) OSRS's way.
 */
public final class AcademyGeSearch {
	public static final int IFACE = 389;
	private static final int OLD = 16, QUESTION = 6, TYPED = 9; // 530's components: its prompt and the typed text
	private static final int W = 506, H = 130, PANEL_Y = 20, VIEW_X = 2, VIEW_Y = PANEL_Y + 2, VIEW_W = W - 20, VIEW_H = H - PANEL_Y - 4;
	private static final int ROW = 32, MAX = 250, CELL_W = VIEW_W / 3, BAR_X = W - 18;
	private static final int PANEL = 0x463214, TYPED_COLOUR = 0x000080;
	private static final int UP = 773, DOWN = 788, THUMB_TOP = 789, THUMB_MIDDLE = 790, THUMB_BOTTOM = 791, TRACK = 792;
	private static final int PREVIOUS = OLD, CELL = OLD + 1, START = CELL + MAX; // our clicks: the previous search, the results

	private static Component[] all, own;
	private static int next;
	private static Component root, title, view, message, prevLight, prevLabel, prevName, prevItem, prevHint;
	private static final Component[] light = new Component[MAX], names = new Component[MAX], items = new Component[MAX];
	private static Component[] bar;
	private static int[] shown = new int[0];
	private static int previous = -1, scroll, drag = -1, originX = -1, originY, drawnAt = -1000, frame;
	private static long handledClick;
	private static String lastTyped;
	private static int[] boxAt; // 530's typing box as 530 placed it: x, y, w, h, font, colour

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != IFACE || System.getProperty("academy.noge") != null) {
			return;
		}
		Component[] old = InterfaceList.components[IFACE];
		if (old == null || old.length != OLD) {
			return; // not the 389 this was laid out against
		}
		own = old;
		all = java.util.Arrays.copyOf(old, START + 4 * MAX + 40);
		next = START;
		build();
		all = java.util.Arrays.copyOf(all, next);
		InterfaceList.components[IFACE] = all;
		lastTyped = null;
		boxAt = null;
	}

	private static void build() {
		root = layer(null, 0, 0, W, H);
		title = text(root, 0, -8, W, 40, Sprites.b12FullId, 0, 0);
		rect(root, 0, PANEL_Y, W, H - PANEL_Y, true).alpha = 200;
		rect(root, 0, PANEL_Y, W, H - PANEL_Y, false);
		rect(root, 1, PANEL_Y + 1, W - 2, H - PANEL_Y - 2, false).alpha = 150;
		view = layer(root, VIEW_X, VIEW_Y, VIEW_W, VIEW_H);
		message = text(view, 0, 0, VIEW_W, VIEW_H, Sprites.p12FullId, 0, 1);
		int pw = VIEW_W / 3 + 95, px = VIEW_W / 2 - pw / 2; // 3362: the previous search, centred
		prevLight = rect(view, px, 0, pw, ROW, true);
		prevLight.color = 0xffffff;
		prevLight.alpha = 255;
		prevLabel = text(view, px, 0, 95, ROW, Sprites.p12FullId, 0, 0);
		prevLabel.text = JagString.of("Previous search:");
		prevName = text(view, px + 100 + 40, 0, pw - 100 - 40, ROW, Sprites.p12FullId, 0, 0);
		prevItem = item(view, px + 100, 0);
		hit(PREVIOUS, view, px, 0, pw, ROW);
		prevHint = text(view, 0, VIEW_H - VIEW_H / 2, VIEW_W, VIEW_H / 2, Sprites.p12FullId, 0, 1);
		prevHint.valign = 0;
		prevHint.text = JagString.of("Start typing the name of an item to search for it. You can press enter to select the last item you searched for.");
		for (int i = 0; i < MAX; i++) { // 752: three to a row, each its lit row, name and item
			int x = VIEW_W - (3 - i % 3) * CELL_W, y = i / 3 * ROW;
			light[i] = rect(view, x, y, CELL_W, ROW, true);
			light[i].color = 0xffffff;
			light[i].alpha = 255;
			names[i] = text(view, x + 40, y, CELL_W - 40, ROW, Sprites.p12FullId, 0, 0);
			items[i] = item(view, x, y);
			hit(CELL + i, view, x, y, CELL_W, ROW);
		}
		bar = new Component[6];
		bar[0] = sprite(root, TRACK, BAR_X, VIEW_Y + 16, 16, VIEW_H - 32);
		bar[0].spriteTiling = true;
		bar[1] = sprite(root, THUMB_MIDDLE, BAR_X, VIEW_Y + 16, 16, VIEW_H - 32);
		bar[1].spriteTiling = true;
		bar[2] = sprite(root, THUMB_TOP, BAR_X, VIEW_Y + 16, 16, 5);
		bar[3] = sprite(root, THUMB_BOTTOM, BAR_X, VIEW_Y + VIEW_H - 21, 16, 5);
		bar[4] = sprite(root, UP, BAR_X, VIEW_Y, 16, 16);
		bar[5] = sprite(root, DOWN, BAR_X, VIEW_Y + VIEW_H - 16, 16, 16);
	}

	/** Every frame: OSRS's panel over 530's while the world handles OSRS's Grand Exchange window, the results as Find has them. */
	public static void update() {
		frame++;
		if (all == null || InterfaceList.components[IFACE] != all) {
			return;
		}
		boolean on = (VarpDomain.varp[3425] & 1) != 0; // AcademyExchange's VARP_ACADEMY: the world handles OSRS's window
		root.hidden = !on;
		for (int i = 1; i < OLD; i++) {
			if (own[i] != null && own[i].overlayer == -1 && i != TYPED) { // 530's box keeps its key handler, so stays shown
				own[i].hidden = on;
			}
		}
		Component box = own[TYPED];
		if (!on) {
			if (boxAt != null) { // back where 530 put it
				box.x = box.baseX = boxAt[0];
				box.y = box.baseY = boxAt[1];
				box.width = box.baseWidth = boxAt[2];
				box.height = box.baseHeight = boxAt[3];
				box.font = boxAt[4];
				box.color = boxAt[5];
				box.shadowed = true;
				boxAt = null;
			}
			return;
		}
		if (boxAt == null) {
			boxAt = new int[] {box.baseX, box.baseY, box.baseWidth, box.baseHeight, box.font, box.color};
		}
		JagString typedText = box.text;
		String typed = typedText == null ? "" : typedText.toString();
		JagString question = all[QUESTION].text;
		// OSRS's title: the question and, after it in blue, what has been typed, centred together; 530's box draws the typing
		String q = (question == null ? "" : question.toString()) + " ";
		Font font = Fonts.b12Full;
		int qw = font == null ? 0 : font.getStringWidth(JagString.of(q)), tw = font == null ? 0 : font.getStringWidth(JagString.of(typed));
		int x0 = (W - qw - tw) / 2;
		title.text = JagString.of(q);
		title.x = title.baseX = x0;
		title.width = title.baseWidth = qw + 4;
		box.x = box.baseX = x0 + qw;
		box.y = box.baseY = title.y;
		box.width = box.baseWidth = Math.max(1, tw + 4);
		box.height = box.baseHeight = title.height;
		box.font = Sprites.b12FullId;
		box.color = TYPED_COLOUR;
		box.shadowed = false;
		box.halign = 0;
		box.valign = 1;
		String query = typed.endsWith("*") ? typed.substring(0, typed.length() - 1) : typed;
		if (!query.equals(lastTyped)) {
			lastTyped = query;
			scroll = 0;
		}
		boolean blank = query.trim().isEmpty();
		int count = blank ? 0 : Find.index;
		shown = !blank && count > 0 && Find.results != null ? listedOnly(java.util.Arrays.copyOf(toInts(Find.results), Math.min(count, MAX))) : new int[0];
		message.hidden = !blank ? shown.length > 0 : previous >= 0;
		message.text = JagString.of(results(blank, count > 0 ? shown.length : count));
		boolean prev = blank && previous >= 0;
		prevLight.hidden = prevLabel.hidden = prevName.hidden = prevItem.hidden = prevHint.hidden = all[PREVIOUS].hidden = !prev;
		if (prev) {
			prevName.text = ObjTypeList.get(previous).name;
			show(prevItem, previous);
			prevLight.alpha = over(all[PREVIOUS]) ? 200 : 255;
			setOps(all[PREVIOUS], previous);
		}
		for (int i = 0; i < MAX; i++) {
			boolean has = i < shown.length;
			light[i].hidden = names[i].hidden = items[i].hidden = all[CELL + i].hidden = !has;
			if (has) {
				names[i].text = ObjTypeList.get(shown[i]).name;
				show(items[i], shown[i]);
				light[i].alpha = over(all[CELL + i]) ? 200 : 255;
				setOps(all[CELL + i], shown[i]);
			}
		}
		int content = (shown.length + 2) / 3 * ROW;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, content - VIEW_H)));
		view.scrollY = scroll;
		view.scrollMaxV = Math.max(content, VIEW_H);
		int track = VIEW_H - 32, y0 = VIEW_Y + 16;
		int th = content <= VIEW_H ? track : Math.max(10, track * VIEW_H / content);
		int ty = content <= VIEW_H ? y0 : y0 + scroll * (track - th) / (content - VIEW_H);
		bar[1].y = bar[1].baseY = ty;
		bar[1].height = bar[1].baseHeight = th;
		bar[2].y = bar[2].baseY = ty;
		bar[3].y = bar[3].baseY = ty + th - 5;
	}

	/** The panel's message (752, 753): OSRS's hint before anything is typed, else none, no matches or too many. */
	static String results(boolean blank, int count) {
		if (blank) {
			return "Start typing the name of an item to search for it.";
		}
		return count < 0 ? "Too many matches found. Please refine your search." : count == 0 ? "No matches found." : "";
	}

	/** What the exchange lists of Find's matches (AcademyExchange.listed): 530's flag lets broken and untradeable variants through. */
	static int[] listedOnly(int[] ids) {
		return java.util.Arrays.stream(ids).filter(AcademyExchange::listed).toArray();
	}

	private static int[] toInts(short[] ids) {
		int[] out = new int[ids.length];
		for (int i = 0; i < ids.length; i++) {
			out[i] = ids[i] & 0xFFFF;
		}
		return out;
	}

	/** An item in the results as 752 shows one: a stack drawn as a stack, never a number. */
	private static void show(Component c, int obj) {
		c.objId = obj;
		c.objCount = ObjTypeList.get(obj).stackable == 1 ? 100 : 1;
	}

	private static void setOps(Component c, int obj) {
		if (c.ops == null) {
			AcademyExchange.setOps(c, "Select");
		}
		c.optionBase = JagString.of("<col=ff9040>" + ObjTypeList.get(obj).name + "</col>");
	}

	/** A result's Select (or the previous search's): the item to the world as 530's search sends it; true if it was ours. */
	public static boolean doAction(int i) {
		int component = MiniMenu.intArgs2[i];
		if (all == null || component >>> 16 != IFACE) {
			return false;
		}
		int child = component & 0xFFFF;
		int obj = child == PREVIOUS ? previous : child >= CELL && child < CELL + shown.length ? shown[child - CELL] : -1;
		if (child < PREVIOUS || child >= CELL + MAX) {
			return false;
		}
		if (obj >= 0) {
			previous = obj;
			Protocol.outboundBuffer.p1isaac(111); // 530's search's choice (ScriptRunner op 3110): the world's GE_SET_OFFER_ITEM
			Protocol.outboundBuffer.p2(obj);
		}
		return true;
	}

	/** In the game loop, before the wheel can zoom: the wheel, the arrows, the track and the thumb scroll the results. */
	public static void click() {
		if (all == null || InterfaceList.components[IFACE] != all || root.hidden || originX < 0 || drawnAt < frame - 1) {
			return;
		}
		int mx = Mouse.lastMouseX - originX, my = Mouse.lastMouseY - originY;
		if (MouseWheel.wheelRotation != 0 && mx >= 0 && my >= PANEL_Y && mx < W && my < H) {
			scroll += MouseWheel.wheelRotation * ROW;
			AcademyZoom.consumed = true;
		}
		if (drag >= 0) {
			if (Mouse.pressedButton == 0) {
				drag = -1;
			} else {
				int free = bar[0].height - bar[1].height, content = view.scrollMaxV;
				if (free > 0 && content > VIEW_H) {
					scroll = Math.max(0, Math.min(content - VIEW_H, (my - drag - bar[0].y) * (content - VIEW_H) / free));
				}
			}
		}
		if (Mouse.clickButton != 1 || Mouse.clickTime == handledClick || Cs1ScriptRunner.isMenuOpen) {
			return;
		}
		int cx = Mouse.clickX - originX, cy = Mouse.clickY - originY;
		if (inside(bar[4], cx, cy)) {
			scroll -= ROW;
		} else if (inside(bar[5], cx, cy)) {
			scroll += ROW;
		} else if (inside(bar[1], cx, cy)) {
			drag = cy - bar[1].y;
		} else if (inside(bar[0], cx, cy)) {
			scroll += cy < bar[1].y ? -VIEW_H : VIEW_H;
		} else {
			return;
		}
		handledClick = Mouse.clickTime;
	}

	private static boolean inside(Component c, int x, int y) {
		return x >= c.x && y >= c.y && x < c.x + c.width && y < c.y + c.height;
	}

	/** Whether the mouse is over c, in the scrolled results (no menu open). */
	private static boolean over(Component c) {
		if (originX < 0 || drawnAt < frame - 1 || Cs1ScriptRunner.isMenuOpen) {
			return false;
		}
		int mx = Mouse.lastMouseX - originX - VIEW_X, my = Mouse.lastMouseY - originY - VIEW_Y;
		return my >= 0 && my < VIEW_H && mx >= c.x && mx < c.x + c.width && my + scroll >= c.y && my + scroll < c.y + c.height;
	}

	/** A component was drawn at x, y: the root says where the panel is on screen. */
	public static void drawn(Component c, int x, int y) {
		if (c == title) {
			originX = x - c.x;
			originY = y - c.y;
			drawnAt = frame;
		}
	}

	// ---- component makers ----

	private static Component make(int at, Component parent, int type, int x, int y, int w, int h) {
		Component c = new Component();
		c.if3 = true;
		c.type = type;
		c.id = IFACE << 16 | at;
		c.overlayer = parent == null ? -1 : parent.id;
		c.baseX = c.x = x;
		c.baseY = c.y = y;
		c.baseWidth = c.width = w;
		c.baseHeight = c.height = h;
		all[at] = c;
		return c;
	}

	private static Component layer(Component parent, int x, int y, int w, int h) {
		return make(next++, parent, 0, x, y, w, h);
	}

	private static Component hit(int id, Component parent, int x, int y, int w, int h) {
		Component c = make(id, parent, 0, x, y, w, h);
		AcademyExchange.setOps(c, "Select");
		return c;
	}

	private static Component sprite(Component parent, int osrs, int x, int y, int w, int h) {
		Component c = make(next++, parent, 5, x, y, w, h);
		c.spriteId = AcademyExchange.osrs(osrs);
		return c;
	}

	private static Component item(Component parent, int x, int y) {
		Component c = make(next++, parent, 5, x, y, 36, 32);
		c.outlineThickness = 1;
		c.shadowColor = 0x555555;
		c.objDrawText = false;
		return c;
	}

	private static Component text(Component parent, int x, int y, int w, int h, int font, int color, int halign) {
		Component c = make(next++, parent, 4, x, y, w, h);
		c.font = font;
		c.color = color;
		c.halign = halign;
		c.valign = 1;
		return c;
	}

	private static Component rect(Component parent, int x, int y, int w, int h, boolean filled) {
		Component c = make(next++, parent, 3, x, y, w, h);
		c.color = PANEL;
		c.filled = filled;
		return c;
	}

	private AcademyGeSearch() {
	}
}
