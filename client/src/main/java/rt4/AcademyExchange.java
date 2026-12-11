package rt4;

/**
 * academy: OSRS's Grand Exchange window (interface 465, and 383's trade history) over 530's (105). When 105 loads, the client
 * adds OSRS's window as components of its own after 530's 214, and while the world says it handles them (VARP_ACADEMY,
 * the server's OsrsExchange) 530's own are hidden.
 *
 * Every screen is laid out as OSRS's own scripts lay it out (the OSRS cache's GE scripts: 793 and 796 the band, 794
 * and 798 a slot, 773 and 807 the setup, 819 and 816 the offer status, 1645 and 1646 the history), with OSRS's
 * sprites: the band over the slots (Repeat Offer, the hint, Collect); eight slots, an empty one with Buy and Sell, one
 * with an offer showing its item, a progress bar (orange while trading, green when done, red when aborted) and its
 * price; the setup screen's panels (the side and the item, its guide price and examine text; the quantity with -, +,
 * +1, +10, +100, +1K (All when selling) and a custom amount; the price with -, +, -X%, -5%, the guide price, a custom
 * price, +5% and +X%; the total) and Confirm; the offer screen's panels, what has traded so far over the progress bar,
 * Modify and Abort, and the two collect boxes; and the Grand Exchange Trade History (the last 40 trades, Buy-offer and
 * Examine on each).
 *
 * The clickable parts are invisible layers whose ids the world knows (BOX..HISTORY_ROW); everything drawn is a
 * component past them. What is shown comes from 530's own state: the offers (StockMarketManager, eight now), the varps
 * 530 keeps for the offer being set up (1109-1114), the collect inventories 523+slot, the item's examine text the world
 * puts in 105:142, the last offer and X% (VARP_LAST..) and the history rows (HISTORY_DATA, as the world sends them).
 * The world also sends what the exchange lists (LISTED), which the item search (AcademyGeSearch) keeps to.
 * The inventory beside the window (107) dims what the Grand Exchange doesn't trade.
 */
public final class AcademyExchange {
	public static final int GE = 105, SIDE = 107;
	private static final int OLD = 214; // 530's components
	private static final int VARP_ACADEMY = 3425; // bit 1: the world handles OSRS's window; 2: a live offer is being modified; 4: the history shows
	private static final int HANDLED = 1, MODIFYING = 2, HISTORY_SHOWN = 4;
	private static final int VARP_ITEM = 1109, VARP_QTY = 1110, VARP_PRICE = 1111, VARP_SLOT = 1112, VARP_SELL = 1113, VARP_GUIDE = 1114;
	// the last offer placed, (item + 1) | sell << 16 | X << 17 (X the -X% / +X% percentage), its quantity and price
	private static final int VARP_LAST = 3447, VARP_LAST_QTY = 3448, VARP_LAST_PRICE = 3449;
	private static final int COLLECT_INV = 523, SIDE_ITEMS = 18, COINS = 995, EXAMINE = 142;
	// the components the world handles or fills in (server/src/main/platform/market/OsrsExchange.kt)
	static final int BOX = 214, BUY = 222, SELL = 230, COLLECT_ALL = 238, HISTORY = 239, BACK = 240, CHOOSE = 241;
	static final int QTY_MINUS = 242, QTY_PLUS = 243, QTY_ADD = 244, QTY_X = 248;
	static final int PRICE_MINUS = 249, PRICE_PLUS = 250, PRICE_DOWN = 251, PRICE_GUIDE = 252, PRICE_X = 253, PRICE_UP = 254;
	static final int CONFIRM = 255, ABORT = 256, COLLECT = 257, CLOSE = 259, MODIFY = 260, REPEAT = 261, PRICE_DOWN_X = 262, PRICE_UP_X = 263;
	static final int HISTORY_BACK = 264, HISTORY_ROW = 265, HISTORY_DATA = 305, HISTORY_ROWS = 40, LISTED = 345, VISUALS = 346;
	static final int SLOTS = 8;
	// the window: OSRS's 484 x 304, centred in the 512 x 334 main area; its screens at 6, 40
	private static final int W = 484, H = 304, CW = 472, CH = 258;
	private static final int ORANGE = 0xff981f, TEXT = 0xffb83f, WHITE = 0xffffff;
	private static final int PANEL_LIGHT = 0x5a5245, PANEL_DARK = 0x383023; // OSRS's sunken panel lines (script 771)
	private static final int BAR_TRADING = 0xd88020, BAR_DONE = 0x005f00, BAR_ABORTED = 0x8f0000;
	// OSRS sprites (sprites/osrs): sell and buy and their hovered faces; the square button; guide price, search, -, +;
	// the small buy and sell icons; the item box and its glow; back; a field's ends and middle; abort; the wide stone
	// button (Repeat Offer, Collect); close; band; backing; the status band's edge and its corner; modify
	private static final int SELL_ICON = 1106, BUY_ICON = 1108, BUTTON = 1110, GUIDE = 1112, SEARCH = 1113, MINUS = 1116, PLUS = 1117;
	private static final int SMALL_BUY = 1118, SMALL_SELL = 1119, ITEM_BOX = 1120, ITEM_BOX_GLOW = 1121, BACK_ARROW = 1122;
	private static final int FIELD_LEFT = 1123, FIELD_MIDDLE = 1124, FIELD_RIGHT = 1125, CANCEL = 1126, WIDE = 812;
	private static final int CLOSE_X = 535, BAND = 995, BACKING = 1040, EDGE = 990, MODIFY_ICON = 6409;
	private static final int UP = 773, DOWN = 788, THUMB_TOP = 789, THUMB_MIDDLE = 790, THUMB_BOTTOM = 791, TRACK = 792;
	// faces made here from OSRS's pieces (see faces()): the window, a slot's frame, Confirm, History, Exchange
	private static final int FACE_WINDOW = 29100, FACE_SLOT = 29101, FACE_CONFIRM = 29102, FACE_HISTORY = 29103, FACE_EXCHANGE = 30600;
	private static final int SLOT_W = 115, SLOT_H = 110, CONFIRM_W = 152, CONFIRM_H = 40, TITLE_BUTTON_H = 20;
	// the history: its list at 10, 40 (OSRS's 383:3), 46 px rows, the scrollbar 10 in from the right
	private static final int LIST_X = 10, LIST_Y = 40, LIST_W = W - 36, LIST_H = 250, ROW_H = 46, BAR_X = W - 26;
	static final String[] ADDS = {"+1", "+10", "+100", "+1K", "..."};

	private static Component[] all;
	private static int next;
	private static boolean[] topLevel; // 530's components drawn straight in the main area, which hide while ours show
	private static Component root, window, background, title, back, index, setup, status, history;
	private static Component historyFace, historyText, exchangeFace, exchangeText, closeFace;
	private static Component repeatFace, repeatText, collectFace, collectText, bandText;
	private static final Component[] empty = new Component[SLOTS], active = new Component[SLOTS], slotTitle = new Component[SLOTS];
	private static final Component[] slotItem = new Component[SLOTS], slotName = new Component[SLOTS], slotBar = new Component[SLOTS], slotPrice = new Component[SLOTS];
	private static final Component[] buyIcon = new Component[SLOTS], sellIcon = new Component[SLOTS];
	private static final Panels setupPanels = new Panels(), statusPanels = new Panels();
	private static Component searchIcon, qtyAll, confirmText, total, statusText, statusBar, abortIcon, modifyIcon;
	private static final Component[] buttonFaces = new Component[11], buttonLabels = new Component[11], collectItem = new Component[2];
	private static final Component[] rowBacking = new Component[HISTORY_ROWS], rowIcon = new Component[HISTORY_ROWS], rowLabel = new Component[HISTORY_ROWS];
	private static final Component[] rowName = new Component[HISTORY_ROWS], rowItem = new Component[HISTORY_ROWS], rowPrice = new Component[HISTORY_ROWS];
	private static Component list, noTrades;
	private static Component[] bar;
	private static int scroll, drag = -1;
	private static long handledClick;
	private static int winX = -1, winY, winDrawn = -1000;
	private static int frame; // update()'s count: one a drawn frame (client.loop counts logic loops, several a frame when the frame rate drops)

	/** The parts of the setup and offer screens' top half that change: OSRS's 807. */
	private static final class Panels {
		Component side, sideIcon, itemBox, glow, item, guideIcon, guide, name, examine, qty, price;
	}

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != GE || System.getProperty("academy.noge") != null) {
			return;
		}
		Component[] old = InterfaceList.components[GE];
		if (old == null || old.length != OLD) {
			return; // not the 105 this was laid out against
		}
		all = java.util.Arrays.copyOf(old, VISUALS + 900);
		for (int i = OLD; i < VISUALS; i++) {
			all[i] = null;
		}
		topLevel = new boolean[OLD];
		for (int i = 0; i < OLD; i++) {
			topLevel[i] = old[i] != null && old[i].overlayer == -1;
		}
		next = VISUALS;
		build();
		for (int i = OLD; i < VISUALS; i++) {
			if (all[i] == null) { // an id the world knows but this window doesn't use: an empty hidden layer
				make(i, root, 0, 0, 0, 0, 0).hidden = true;
			}
		}
		all = java.util.Arrays.copyOf(all, next);
		InterfaceList.components[GE] = all;
	}

	private static void build() {
		root = layer(null, 0, 0, 512, 334);
		window = layer(root, (512 - W) / 2, (334 - H) / 2, W, H);
		background = sprite(window, FACE_WINDOW, 0, 0, W, H);
		title = text(window, 6, 6, W - 12, 24, Sprites.b12FullId, ORANGE, 1); // OSRS's 228: the title 6 down, 24 high
		int historyW = titleButtonWidth("History"), exchangeW = titleButtonWidth("Exchange");
		historyFace = sprite(window, FACE_HISTORY, 7, 7, historyW, TITLE_BUTTON_H);
		historyText = text(window, 7, 7, historyW, TITLE_BUTTON_H, Sprites.p11FullId, ORANGE, 1);
		historyText.text = JagString.of("History");
		hit(HISTORY, window, 7, 7, historyW, TITLE_BUTTON_H, "History");
		exchangeFace = sprite(window, FACE_EXCHANGE, 7, 7, exchangeW, TITLE_BUTTON_H);
		exchangeText = text(window, 7, 7, exchangeW, TITLE_BUTTON_H, Sprites.p11FullId, ORANGE, 1);
		exchangeText.text = JagString.of("Exchange");
		hit(HISTORY_BACK, window, 7, 7, exchangeW, TITLE_BUTTON_H, "Exchange");
		closeFace = sprite(window, osrs(CLOSE_X), W - 29, 6, 26, 23); // 228: 3 in from the right
		hit(CLOSE, window, W - 29, 6, 26, 23, "Close");

		buildIndex();
		setup = layer(window, 6, 40, CW, CH);
		buildSetup();
		status = layer(window, 6, 40, CW, CH);
		buildStatus();
		history = layer(window, 0, 0, W, H);
		buildHistory();
		back = layer(window, 17, 257, 30, 23); // OSRS's 465:4
		sprite(back, osrs(BACK_ARROW), 0, 0, 30, 23);
		hit(BACK, back, 0, 0, 30, 23, "Back");
	}

	/** The width of a title-bar button with text, as OSRS's script 541: the text's width and 10. */
	private static int titleButtonWidth(String text) {
		return Fonts.p11Full == null ? 47 : Fonts.p11Full.getStringWidth(JagString.of(text)) + 10;
	}

	// ---- the offers screen (465:5): the band (793) and the slots (794) ----

	private static void buildIndex() {
		index = layer(window, 6, 40, CW, CH);
		bandText = text(index, 0, 0, CW, 20, Sprites.p11FullId, ORANGE, 1);
		bandText.text = JagString.of("Select an offer slot to set up or view an offer.");
		repeatFace = sprite(index, osrs(WIDE), 3, -1, 85, 22);
		repeatText = text(index, 3, 0, 85, 20, Sprites.p11FullId, WHITE, 1);
		repeatText.text = JagString.of("Repeat Offer");
		hit(REPEAT, index, 3, -1, 85, 22, "Repeat Offer");
		collectFace = sprite(index, osrs(WIDE), CW - 88, -1, 85, 22);
		collectText = text(index, CW - 88, 0, 85, 20, Sprites.p11FullId, WHITE, 1);
		collectText.text = JagString.of("Collect");
		hit(COLLECT_ALL, index, CW - 88, -1, 85, 22, "Collect to inventory", "Collect to bank");
		for (int i = 0; i < SLOTS; i++) {
			slot(i, 3 + (i % 4) * 117, 26 + (i / 4) * 118);
		}
	}

	/** Slot i at x, y of the offers screen: its frame and title, Buy and Sell while empty, else its offer. */
	private static void slot(int i, int x, int y) {
		Component s = layer(index, x, y, SLOT_W, SLOT_H);
		sprite(s, FACE_SLOT, 0, 0, SLOT_W, SLOT_H);
		slotTitle[i] = text(s, 0, 0, SLOT_W, 25, Sprites.b12FullId, ORANGE, 1);
		empty[i] = layer(s, 0, 0, SLOT_W, SLOT_H);
		int top = 25 + (SLOT_H - 73) / 2; // 798: Buy and Sell, each in a sunken box, centred under the title
		rect(empty[i], 7, top + 1, 46, 45, PANEL_LIGHT).filled = false;
		rect(empty[i], SLOT_W - 53 + 1, top + 1, 46, 45, PANEL_LIGHT).filled = false;
		rect(empty[i], 6, top, 46, 45, PANEL_DARK).filled = false;
		rect(empty[i], SLOT_W - 46 - 7, top, 46, 45, PANEL_DARK).filled = false;
		buyIcon[i] = sprite(empty[i], osrs(BUY_ICON), 13, top + 5, 35, 35);
		sellIcon[i] = sprite(empty[i], osrs(SELL_ICON), SLOT_W - 35 - 11, top + 5, 35, 35);
		hit(BUY + i, empty[i], 6, top, 47, 46, "Create <col=ff9040>Buy</col> offer");
		hit(SELL + i, empty[i], SLOT_W - 53, top, 47, 46, "Create <col=ff9040>Sell</col> offer");
		active[i] = layer(s, 0, 0, SLOT_W, SLOT_H);
		sprite(active[i], osrs(ITEM_BOX), 4, 32, 40, 36);
		slotItem[i] = item(active[i], 6, 34);
		slotName[i] = text(active[i], SLOT_W - 4 - (SLOT_W - 50), 34, SLOT_W - 50, 32, Sprites.p11FullId, TEXT, 0);
		slotName[i].valign = 0;
		slotBar[i] = bar(active[i], 4, 74, SLOT_W - 8);
		slotPrice[i] = text(active[i], 3, SLOT_H - 18 - 3, SLOT_W - 6, 18, Sprites.p11FullId, ORANGE, 1);
		hit(BOX + i, active[i], 0, 0, SLOT_W, SLOT_H, "View offer", "Abort offer", "Modify offer");
	}

	/**
	 * A progress bar of width w as OSRS's (794, 819): a black outline, the backing darkened, the fill, and the shade along
	 * its top and left edges over the fill. Returns the outline; the fill is the third component after it.
	 */
	private static Component bar(Component parent, int x, int y, int w) {
		Component outline = rect(parent, x, y, w, 15, 0);
		outline.filled = false;
		rect(parent, x + 1, y + 1, w - 2, 13, 0).alpha = 200;
		rect(parent, x + 1, y + 1, 0, 13, BAR_TRADING);
		rect(parent, x + 1, y + 1, w - 2, 3, 0).alpha = 200;
		rect(parent, x + 1, y + 4, 3, 10, 0).alpha = 200;
		return outline;
	}

	private static Component fillOf(Component bar) {
		return all[(bar.id & 0xFFFF) + 2];
	}

	// ---- the setup screen (465:26): 807's panels and texts, 773's buttons ----

	/** A sunken panel as OSRS's 771: the light line one down and right, the dark one over it. */
	private static void panel(Component parent, int x, int y, int w, int h) {
		rect(parent, x + 1, y + 1, w, h, PANEL_LIGHT).filled = false;
		rect(parent, x, y, w, h, PANEL_DARK).filled = false;
	}

	/** A number field as OSRS's 810: its two ends and the middle tiled between them. */
	private static void field(Component parent, int x, int y, int w) {
		sprite(parent, osrs(FIELD_MIDDLE), x + 4, y, w - 8, 20).spriteTiling = true;
		sprite(parent, osrs(FIELD_LEFT), x, y, 4, 20);
		sprite(parent, osrs(FIELD_RIGHT), x + w - 4, y, 4, 20);
	}

	/**
	 * The top half the setup and offer screens share (807): the side and the item, its guide price and examine text, the
	 * quantity and price panels with their fields, the total's field. ex is where the examine text starts (465:27 or 465:16),
	 * gx the guide price's text (465:28 or 465:17); values in font.
	 */
	private static void panels(Component parent, Panels p, int ex, int gx, int font) {
		int x = 3, w = CW - 6, qtyW = 212;
		sprite(parent, osrs(BAND), 0, 178, CW, 32).spriteTiling = true; // 465:31 / 465:20
		panel(parent, x, 0, 150, 91);
		panel(parent, x, 25, 150, 66);
		p.side = text(parent, x, 2, 150, 23, Sprites.b12FullId, ORANGE, 1);
		p.sideIcon = sprite(parent, osrs(SMALL_BUY), x + 150 - 25, 5, 20, 18);
		p.itemBox = sprite(parent, osrs(ITEM_BOX), x + 55, 31, 40, 36);
		p.glow = sprite(parent, osrs(ITEM_BOX_GLOW), x + 55, 31, 40, 36); // 773's: lit once an item is chosen, pulsing until then
		p.glow.hidden = parent != setup;
		p.item = item(parent, x + (150 - 36) / 2, 33);
		p.item.objDrawText = false;
		p.guideIcon = sprite(parent, osrs(GUIDE), 5, 70, 20, 18);
		p.guide = text(parent, gx, 70, 150, 18, Sprites.p11FullId, TEXT, 2);
		panel(parent, x + 149, 0, w - 149, 91);
		p.name = text(parent, x + 149 + 10, 2, w - 149 - 20, 23, Sprites.b12FullId, ORANGE, 0);
		p.examine = text(parent, ex, 25, CW - 23 - ex, 64, Sprites.p11FullId, TEXT, 0);
		p.examine.valign = 0;
		panel(parent, x, 93, qtyW + 1, 76);
		text(parent, x, 95, qtyW + 1, 23, Sprites.b12FullId, ORANGE, 1).text = JagString.of("Quantity:");
		field(parent, x + 30, 118, qtyW + 1 - 60);
		p.qty = text(parent, x, 118, qtyW + 1, 20, font, TEXT, 1);
		panel(parent, x + qtyW, 93, w - qtyW, 76);
		text(parent, x + qtyW, 95, w - qtyW, 23, Sprites.b12FullId, ORANGE, 1).text = JagString.of("Price per item:");
		field(parent, x + qtyW + 30, 118, w - qtyW - 60);
		p.price = text(parent, x + qtyW, 118, w - qtyW, 20, font, TEXT, 1);
		field(parent, 30, 172, CW - 60);
	}

	private static void buildSetup() {
		panels(setup, setupPanels, 165, 5, Sprites.p11FullId);
		searchIcon = sprite(setup, osrs(SEARCH), 3 + 55, 31, 20, 18);
		hit(CHOOSE, setup, 3 + 55, 31, 40, 36, "Choose item");
		int x = 3, qtyW = 212, ix = x + 7, px = x + qtyW + 7;
		sprite(setup, osrs(MINUS), x + 5, 119, 20, 18);
		hit(QTY_MINUS, setup, x + 5, 119, 20, 18, "-1");
		sprite(setup, osrs(PLUS), x + qtyW - 25, 119, 20, 18);
		hit(QTY_PLUS, setup, x + qtyW - 25, 119, 20, 18, "+1");
		sprite(setup, osrs(MINUS), x + qtyW + 5, 119, 20, 18);
		hit(PRICE_MINUS, setup, x + qtyW + 5, 119, 20, 18, "-1");
		sprite(setup, osrs(PLUS), x + (CW - 6) - 25, 119, 20, 18);
		hit(PRICE_PLUS, setup, x + (CW - 6) - 25, 119, 20, 18, "+1");
		String[] qtyOps = {"+1", "+10", "+100", "+1K", "Enter quantity"};
		for (int i = 0; i < ADDS.length; i++) {
			button(setup, ix + i * 41, i < 4 ? QTY_ADD + i : QTY_X, i, ADDS[i], qtyOps[i]);
		}
		qtyAll = buttonLabels[3];
		// -X%, -5%, the guide price, a custom price, +5%, +X%
		button(setup, px, PRICE_DOWN_X, 5, "-X%", "", "Customise");
		button(setup, px + 41, PRICE_DOWN, 6, "-5%", "-5%");
		button(setup, px + 82, PRICE_GUIDE, 7, "", "Guide price");
		sprite(setup, osrs(GUIDE), px + 82 + 8, 136 + 8, 20, 18);
		button(setup, px + 123, PRICE_X, 8, "...", "Enter price");
		button(setup, px + 164, PRICE_UP, 9, "+5%", "+5%");
		button(setup, px + 205, PRICE_UP_X, 10, "+X%", "", "Customise");
		total = text(setup, 0, 172, CW, 20, Sprites.b12FullId, WHITE, 1);
		sprite(setup, FACE_CONFIRM, 160, 209, CONFIRM_W, CONFIRM_H);
		confirmText = text(setup, 160, 209, CONFIRM_W, CONFIRM_H, Sprites.b12FullId, ORANGE, 1);
		confirmText.text = JagString.of("Confirm");
		hit(CONFIRM, setup, 160, 209, CONFIRM_W, CONFIRM_H, "Confirm");
	}

	/** One of the setup's square buttons at x (face buttonFaces[face]) with its label (774) and ops. */
	private static void button(Component parent, int x, int id, int face, String label, String... ops) {
		buttonFaces[face] = sprite(parent, osrs(BUTTON), x, 136, 35, 35);
		buttonLabels[face] = text(parent, x, 136, 35, 35, Sprites.p11FullId, ORANGE, 1);
		buttonLabels[face].text = JagString.of(label);
		String[] withNulls = new String[ops.length];
		for (int i = 0; i < ops.length; i++) {
			withNulls[i] = ops[i].isEmpty() ? null : ops[i];
		}
		hit(id, parent, x, 136, 35, 35, withNulls);
	}

	// ---- the offer screen (465:15): 807's panels, 819's progress and buttons, 816's collect boxes ----

	private static void buildStatus() {
		panels(status, statusPanels, 175, 15, Sprites.b12FullId);
		total(status);
		sprite(status, osrs(BACKING), 356, 195, 116, 63).spriteTiling = true; // 465:19
		// 465:21, OSRS's flipped edge: 530 doesn't flip a tiled sprite, so the edge (its line 14 px in) goes where OSRS's
		// screenshot has the line, 357 across; 465:22's corner, unflipped, only left a stray mark beside Abort
		sprite(status, osrs(EDGE), 357 - 14, 196, 32, 62).spriteTiling = true;
		int bx = 53, by = 195, bw = 292, rule = 64 - 20; // 465:23
		statusText = text(status, bx, by, bw - 44, rule + 3, Sprites.p11FullId, ORANGE, 1);
		statusText.vpadding = 15;
		statusBar = bar(status, bx, by + rule, bw);
		modifyIcon = sprite(status, osrs(MODIFY_ICON), bx + bw - 44, by + (rule - 20) / 2, 20, 20);
		hit(MODIFY, status, bx + bw - 44, by + (rule - 20) / 2, 20, 20, "Modify offer");
		abortIcon = sprite(status, osrs(CANCEL), bx + bw - 20, by + (rule - 20) / 2, 20, 20);
		hit(ABORT, status, bx + bw - 20, by + (rule - 20) / 2, 20, 20, "Abort offer");
		int cx = 359, cy = 198, cw = 113, ch = 60, gap = (cw - 80) / 3, top = (ch - 36) / 2; // 465:24
		for (int i = 0; i < 2; i++) {
			int x = cx + (i == 0 ? gap : cw - (gap + 40));
			sprite(status, osrs(ITEM_BOX), x, cy + top, 40, 36);
			collectItem[i] = item(status, x + 2, cy + top + 2);
			hit(COLLECT + i, status, x, cy + top, 40, 36, "Collect-notes", "Collect-item", "Bank");
		}
	}

	private static Component statusTotal;

	private static void total(Component parent) {
		statusTotal = text(parent, 0, 172, CW, 20, Sprites.b12FullId, WHITE, 1);
	}

	// ---- the trade history (383): 1645's rows in a list 1646 fills, OSRS's scrollbar ----

	private static void buildHistory() {
		list = layer(history, LIST_X, LIST_Y, LIST_W, LIST_H);
		for (int i = 0; i < HISTORY_ROWS; i++) {
			int y = i * ROW_H, x = 0;
			rowBacking[i] = sprite(list, osrs(BACKING), 0, y, LIST_W, ROW_H);
			rowBacking[i].spriteTiling = true;
			rowIcon[i] = sprite(list, osrs(BUY_ICON), x, y + (ROW_H - 35) / 2, 35, 35);
			x += 35;
			rowLabel[i] = text(list, x, y, 45, ROW_H, Sprites.p11FullId, ORANGE, 0);
			x += 45;
			rowName[i] = text(list, x, y, 170, ROW_H, Sprites.p12FullId, ORANGE, 1);
			x += 170;
			rowItem[i] = item(list, x, y + (ROW_H - 32) / 2);
			x += 36;
			rowPrice[i] = text(list, x, y, LIST_W - x, ROW_H, Sprites.p11FullId, ORANGE, 1);
			hit(HISTORY_ROW + i, list, 0, y, LIST_W, ROW_H, "Buy-offer", "Examine");
			Component data = make(HISTORY_DATA + i, history, 4, 0, 0, 0, 0); // the world's row, never drawn
			data.hidden = true;
		}
		make(LISTED, root, 4, 0, 0, 0, 0).hidden = true; // the world's list of what the exchange trades, never drawn
		noTrades = text(history, LIST_X, LIST_Y, LIST_W, LIST_H, Sprites.p12FullId, ORANGE, 1);
		noTrades.text = JagString.of("You have no recorded Grand Exchange trades.");
		bar = new Component[6];
		bar[0] = sprite(history, osrs(TRACK), BAR_X, LIST_Y + 16, 16, LIST_H - 32);
		bar[0].spriteTiling = true;
		bar[1] = sprite(history, osrs(THUMB_MIDDLE), BAR_X, LIST_Y + 16, 16, LIST_H - 32);
		bar[1].spriteTiling = true;
		bar[2] = sprite(history, osrs(THUMB_TOP), BAR_X, LIST_Y + 16, 16, 5);
		bar[3] = sprite(history, osrs(THUMB_BOTTOM), BAR_X, LIST_Y + LIST_H - 21, 16, 5);
		bar[4] = sprite(history, osrs(UP), BAR_X, LIST_Y, 16, 16);
		bar[5] = sprite(history, osrs(DOWN), BAR_X, LIST_Y + LIST_H - 16, 16, 16);
	}

	/** A history row from the world's "sell:item:amount:coins", or null for none. */
	static int[] historyRow(JagString data) {
		String[] f = data == null ? new String[0] : data.toString().split(":");
		if (f.length != 4) {
			return null;
		}
		try {
			return new int[] {Integer.parseInt(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3])};
		} catch (NumberFormatException bad) {
			return null;
		}
	}

	/** A history row's price, as OSRS's 1645: the total, and each item's price under it when more than one traded. */
	static String historyPrice(int amount, long coins) {
		String total = coins == 1 ? "<col=ffb83f>1 coin</col>" : "<col=ffb83f>" + number(coins) + " coins</col>";
		return amount > 1 ? total + "<br>= " + number(coins / amount) + " each" : total;
	}

	/** A history row's name, as OSRS's 1645: the item, and the quantity under it when more than one. */
	static String historyName(String name, int amount) {
		return amount >= 2 ? "<col=ffb83f>" + name + "</col><br>x " + number(amount) : "<col=ffb83f>" + name + "</col>";
	}

	private static void showHistory() {
		int rows = 0;
		for (int i = 0; i < HISTORY_ROWS; i++) {
			int[] row = historyRow(all[HISTORY_DATA + i].text);
			boolean shown = row != null;
			rowBacking[i].hidden = rowIcon[i].hidden = rowLabel[i].hidden = rowName[i].hidden = rowItem[i].hidden = rowPrice[i].hidden = !shown;
			all[HISTORY_ROW + i].hidden = !shown;
			if (!shown) {
				continue;
			}
			rows = i + 1;
			boolean sold = row[0] == 1;
			rowIcon[i].spriteId = osrs(sold ? SELL_ICON : BUY_ICON);
			rowLabel[i].text = JagString.of(sold ? "Sold:" : "Bought:");
			String name = name(row[1]).toString();
			rowName[i].text = JagString.of(historyName(name, row[2]));
			rowItem[i].objId = row[1];
			rowItem[i].objCount = Math.max(1, row[2]);
			rowPrice[i].text = JagString.of(historyPrice(row[2], row[3]));
			boolean hover = over(all[HISTORY_ROW + i]);
			rowBacking[i].alpha = i % 2 == 0 ? (hover ? 75 : 0) : (hover ? 200 : 125);
			all[HISTORY_ROW + i].optionBase = JagString.of("<col=ff9040>" + name + "</col>");
		}
		noTrades.hidden = rows > 0;
		int content = rows * ROW_H;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, content - LIST_H)));
		list.scrollY = scroll;
		list.scrollMaxV = Math.max(content, LIST_H);
		int track = LIST_H - 32, y0 = LIST_Y + 16;
		int th = content <= LIST_H ? track : Math.max(10, track * LIST_H / content);
		int ty = content <= LIST_H ? y0 : y0 + scroll * (track - th) / (content - LIST_H);
		bar[1].y = bar[1].baseY = ty;
		bar[1].height = bar[1].baseHeight = th;
		bar[2].y = bar[2].baseY = ty;
		bar[3].y = bar[3].baseY = ty + th - 5;
	}

	/** In the game loop, before the wheel can zoom: the wheel, the arrows, the track and the thumb scroll the history. */
	public static void click() {
		if (all == null || InterfaceList.components[GE] != all || history == null || history.hidden || root.hidden) {
			return;
		}
		if (MouseWheel.wheelRotation != 0 && (overArea(list) || overArea(bar[0]))) {
			scroll += MouseWheel.wheelRotation * 45;
			AcademyZoom.consumed = true;
		}
		if (drag >= 0) {
			if (Mouse.pressedButton == 0) {
				drag = -1;
			} else {
				int free = bar[0].height - bar[1].height, content = list.scrollMaxV;
				if (free > 0 && content > LIST_H) {
					int along = Mouse.lastMouseY - drag - (winY + bar[0].y);
					scroll = Math.max(0, Math.min(content - LIST_H, along * (content - LIST_H) / free));
				}
			}
		}
		if (Mouse.clickButton != 1 || Mouse.clickTime == handledClick || Cs1ScriptRunner.isMenuOpen || winX < 0) {
			return;
		}
		int mx = Mouse.clickX - winX, my = Mouse.clickY - winY;
		if (inside(bar[4], mx, my)) {
			scroll -= 45;
		} else if (inside(bar[5], mx, my)) {
			scroll += 45;
		} else if (inside(bar[1], mx, my)) {
			drag = Mouse.clickY - (winY + bar[1].y);
		} else if (inside(bar[0], mx, my)) {
			scroll += my < bar[1].y ? -LIST_H : LIST_H;
		} else {
			return;
		}
		handledClick = Mouse.clickTime;
	}

	private static boolean inside(Component c, int x, int y) {
		return x >= c.x && y >= c.y && x < c.x + c.width && y < c.y + c.height;
	}

	private static boolean overArea(Component c) {
		return winX >= 0 && inside(c, Mouse.lastMouseX - winX, Mouse.lastMouseY - winY);
	}

	// ---- component makers ----

	private static Component make(int at, Component parent, int type, int x, int y, int w, int h) {
		Component c = new Component();
		c.if3 = true;
		c.type = type;
		c.id = GE << 16 | at;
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

	private static Component sprite(Component parent, int sprite, int x, int y, int w, int h) {
		Component c = make(next++, parent, 5, x, y, w, h);
		c.spriteId = sprite;
		return c;
	}

	/** An item as OSRS draws one in the window: its 1 px outline and shadow (0x333333). */
	private static Component item(Component parent, int x, int y) {
		Component c = make(next++, parent, 5, x, y, 36, 32);
		c.outlineThickness = 1;
		c.shadowColor = 0x333333;
		return c;
	}

	private static Component text(Component parent, int x, int y, int w, int h, int font, int color, int halign) {
		Component c = make(next++, parent, 4, x, y, w, h);
		c.font = font;
		c.color = color;
		c.halign = halign;
		c.valign = 1;
		c.shadowed = true;
		return c;
	}

	private static Component rect(Component parent, int x, int y, int w, int h, int color) {
		Component c = make(next++, parent, 3, x, y, w, h);
		c.color = color;
		c.filled = true;
		return c;
	}

	/** A clickable area the world handles (its id is one of BOX..HISTORY_ROW), its ops in order. */
	private static Component hit(int id, Component parent, int x, int y, int w, int h, String... ops) {
		Component c = make(id, parent, 0, x, y, w, h);
		setOps(c, ops);
		return c;
	}

	static void setOps(Component c, String... ops) {
		c.ops = new JagString[ops.length];
		int events = 0;
		for (int i = 0; i < ops.length; i++) {
			if (ops[i] != null) {
				c.ops[i] = JagString.of(ops[i]);
				events |= 1 << (i + 1);
			}
		}
		if (c.properties == null || c.properties.events != events) {
			c.properties = new ServerActiveProperties(events, -1);
		}
	}

	static int osrs(int id) {
		return SpriteLoader.OSRS_BASE + id;
	}

	/** A component was drawn at x, y: the window's background says where the window is on screen. */
	public static void drawn(Component c, int x, int y) {
		if (c == background) {
			winX = x - c.x;
			winY = y - c.y;
			winDrawn = frame;
		}
	}

	// ---- every frame ----

	/** Every frame: OSRS's window or 530's, the screen the world is on, the slots, the fields and the hovered faces. */
	public static void update() {
		frame++;
		Component[] cur = InterfaceList.components[GE];
		if (all == null || cur != all) {
			return;
		}
		boolean on = (VarpDomain.varp[VARP_ACADEMY] & HANDLED) != 0;
		root.hidden = !on;
		if (!on) {
			return; // a world without OsrsExchange keeps 530's window as it was
		}
		for (int i = 0; i < OLD; i++) {
			if (topLevel[i]) {
				all[i].hidden = true;
			}
		}
		faces();
		dimSide();
		boolean showHistory = (VarpDomain.varp[VARP_ACADEMY] & HISTORY_SHOWN) != 0;
		int slot = VarpDomain.varp[VARP_SLOT];
		StockMarketOffer open = slot >= 0 && slot < SLOTS ? StockMarketManager.offers[slot] : null;
		boolean modifying = (VarpDomain.varp[VARP_ACADEMY] & MODIFYING) != 0; // the setup screen over a live offer
		boolean live = open != null && open.getStatus() != 0 && !modifying;
		index.hidden = showHistory || slot >= 0;
		back.hidden = showHistory || slot < 0;
		setup.hidden = showHistory || slot < 0 || live;
		status.hidden = showHistory || slot < 0 || !live;
		historyFace.hidden = historyText.hidden = all[HISTORY].hidden = showHistory;
		exchangeFace.hidden = exchangeText.hidden = all[HISTORY_BACK].hidden = !showHistory;
		title.text = JagString.of(showHistory ? "Grand Exchange Trade History" : slot < 0 ? "Grand Exchange" : live ? "Grand Exchange: Offer status" : "Grand Exchange: Set up offer");
		if (showHistory && history.hidden) {
			scroll = 0; // 1646: the list opens at the top
		}
		history.hidden = !showHistory;
		if (showHistory) {
			showHistory();
		} else if (slot < 0) {
			band();
			for (int i = 0; i < SLOTS; i++) {
				slot(i);
			}
		} else if (live) {
			status(slot, open);
		} else {
			setup(modifying);
		}
		hover();
	}

	/** The band over the slots (796): Repeat Offer while there is a last offer, Collect while anything waits, the hint between. */
	private static void band() {
		int last = VarpDomain.varp[VARP_LAST], lastItem = (last & 0xFFFF) - 1;
		boolean repeat = lastItem >= 0, collect = anythingToCollect();
		repeatFace.hidden = repeatText.hidden = all[REPEAT].hidden = !repeat;
		collectFace.hidden = collectText.hidden = all[COLLECT_ALL].hidden = !collect;
		int x = repeat ? 88 : 0, w = CW - (repeat ? 88 : 0) - (collect ? 88 : 0);
		bandText.x = bandText.baseX = x;
		bandText.width = bandText.baseWidth = w;
		if (repeat) {
			boolean sell = (last >> 16 & 1) == 1;
			all[REPEAT].ops[0] = JagString.of((sell ? "Sell: " : "Buy: ") + number(VarpDomain.varp[VARP_LAST_QTY]) + " x " + name(lastItem));
		}
	}

	private static boolean anythingToCollect() {
		for (int i = 0; i < SLOTS; i++) {
			for (int box = 0; box < 2; box++) {
				if (Inv.getItemType(COLLECT_INV + i, box) >= 0) {
					return true;
				}
			}
		}
		return false;
	}

	private static void slot(int i) {
		StockMarketOffer o = StockMarketManager.offers[i];
		boolean none = o == null || o.getStatus() == 0;
		empty[i].hidden = !none;
		active[i].hidden = none;
		slotTitle[i].text = JagString.of(none ? "Empty" : o.getType() == 1 ? "Sell" : "Buy");
		if (none) {
			return;
		}
		slotItem[i].objId = o.item;
		slotItem[i].objCount = o.count;
		slotName[i].text = name(o.item);
		progress(slotBar[i], o);
		slotPrice[i].text = JagString.of(coins(o.price));
		all[BOX + i].optionBase = JagString.of("<col=ff9040>" + name(o.item));
	}

	/** The top half's side, item, guide price, name and examine text (807, 779, 821). */
	private static void top(Panels p, boolean sell, int item, int guide, int count) {
		boolean chosen = item >= 0;
		p.side.text = JagString.of(sell ? "Sell offer" : "Buy offer");
		p.sideIcon.spriteId = osrs(sell ? SMALL_SELL : SMALL_BUY);
		p.item.hidden = !chosen;
		p.item.objId = chosen ? item : -1;
		p.item.objCount = count;
		p.name.text = chosen ? name(item) : JagString.of("Choose an item...");
		p.examine.text = chosen ? all[EXAMINE].text : JagString.of("");
		String guideText = chosen ? number(guide) : "";
		p.guide.text = JagString.of(guideText);
		p.guideIcon.hidden = guideText.isEmpty();
		if (!guideText.isEmpty()) { // 809: the coins and the price centred under the item
			int textW = Fonts.p11Full == null ? 0 : Fonts.p11Full.getStringWidth(p.guide.text);
			int inset = (150 - (textW + 21)) / 2;
			p.guideIcon.x = p.guideIcon.baseX = 5 + inset;
			p.guide.width = p.guide.baseWidth = 150 - inset;
		}
	}

	/** The setup screen: the item chosen (or the box glowing), quantity, price, total and the buttons' labels (779). */
	private static void setup(boolean modifying) {
		boolean sell = VarpDomain.varp[VARP_SELL] == 1;
		int item = VarpDomain.varp[VARP_ITEM];
		boolean chosen = item >= 0;
		top(setupPanels, sell, item, VarpDomain.varp[VARP_GUIDE], 1);
		setupPanels.glow.alpha = chosen ? 0 : glow();
		searchIcon.hidden = chosen;
		all[CHOOSE].hidden = modifying || sell; // a modified offer keeps its item; a sell's comes from the inventory
		int q = VarpDomain.varp[VARP_QTY], p = VarpDomain.varp[VARP_PRICE];
		setupPanels.qty.text = JagString.of(chosen ? number(q) : "");
		setupPanels.price.text = JagString.of(chosen ? coins(p) : "");
		total.text = JagString.of(chosen ? coins((long) q * p) : "");
		confirmText.text = JagString.of(chosen ? "<col=ffffff>Confirm</col>" : "Confirm");
		qtyAll.text = JagString.of(sell ? "All" : "+1K");
		all[QTY_ADD + 3].ops[0] = JagString.of(sell ? "All" : "+1K");
		int percent = VarpDomain.varp[VARP_LAST] >>> 17 & 0x7F;
		buttonLabels[5].text = JagString.of("-" + percentLabel(percent));
		buttonLabels[10].text = JagString.of("+" + percentLabel(percent));
		all[PRICE_DOWN_X].ops[0] = percent > 0 ? JagString.of("-" + percent + "%") : null;
		all[PRICE_UP_X].ops[0] = percent > 0 ? JagString.of("+" + percent + "%") : null;
		setOps(all[PRICE_DOWN_X], opsOf(all[PRICE_DOWN_X]));
		setOps(all[PRICE_UP_X], opsOf(all[PRICE_UP_X]));
	}

	private static String[] opsOf(Component c) {
		String[] ops = new String[c.ops.length];
		for (int i = 0; i < ops.length; i++) {
			ops[i] = c.ops[i] == null ? null : c.ops[i].toString();
		}
		return ops;
	}

	/** OSRS's 5130: the -X% / +X% label, "X%" until a percentage is set. */
	static String percentLabel(int percent) {
		return percent > 0 ? percent + "%" : "X%";
	}

	/** The empty item box's glow, as OSRS's 811: its transparency from 100 to 250 and back every 100 client cycles (2 s). */
	private static int glow() {
		int t = (int) (System.currentTimeMillis() / 20 % 100);
		int along = t >= 50 ? 100 - t : t;
		return 100 + 150 * along / 50;
	}

	/** The offer screen for slot: the top half, what has traded, the bar, Modify and Abort, the collect boxes (821). */
	private static void status(int slot, StockMarketOffer o) {
		boolean sell = o.getType() == 1;
		top(statusPanels, sell, o.item, VarpDomain.varp[VARP_GUIDE], Math.max(1, o.count));
		statusPanels.qty.text = JagString.of(number(o.count));
		statusPanels.price.text = JagString.of(coins(o.price));
		statusTotal.text = JagString.of(coins((long) o.count * o.price));
		progress(statusBar, o);
		boolean finished = o.getStatus() == 5;
		abortIcon.hidden = all[ABORT].hidden = modifyIcon.hidden = all[MODIFY].hidden = finished;
		statusText.text = JagString.of(statusLine(sell, finished, o.completedCount, o.completedGold));
		for (int i = 0; i < 2; i++) {
			int id = Inv.getItemType(COLLECT_INV + slot, i), count = Inv.getItemCount(COLLECT_INV + slot, i);
			Component hit = all[COLLECT + i];
			collectItem[i].hidden = hit.hidden = id < 0;
			if (id < 0) {
				continue;
			}
			collectItem[i].objId = id;
			collectItem[i].objCount = count;
			ObjType type = ObjTypeList.get(id);
			boolean notes = count > 1 && type.stackable != 1 && type.certtemplate == -1 && type.certlink != -1;
			setOps(hit, notes ? "Collect-notes" : null, count > 1 || type.stackable == 1 ? (notes ? "Collect-items" : "Collect") : "Collect-item", "Bank");
			hit.optionBase = JagString.of("<col=ff9040>" + name(id));
		}
	}

	/** What has traded, in OSRS's words (821): "You have bought a total of N so far" while live, "You bought ..." when done. */
	static String statusLine(boolean sell, boolean finished, int traded, long gold) {
		String verb = sell ? "sold" : "bought";
		String head = (finished ? "You " + verb : "You have " + verb) + " a total of <col=ffb83f>" + number(traded) + "</col>" + (finished ? "" : " so far");
		String price = gold == 1 ? "<col=ffb83f>one</col> coin." : "<col=ffb83f>" + number(gold) + "</col> coins.";
		return head + "<br>for a total price of " + price;
	}

	/** An offer's bar (812): orange as far as it has traded, green when done, red when aborted. */
	private static void progress(Component bar, StockMarketOffer o) {
		Component fill = fillOf(bar);
		boolean finished = o.getStatus() == 5;
		boolean aborted = finished && o.completedCount < o.count;
		fill.color = aborted ? BAR_ABORTED : finished ? BAR_DONE : BAR_TRADING;
		int w = bar.width - 2;
		fill.width = fill.baseWidth = finished ? w : o.count <= 0 ? 0 : (int) ((long) w * o.completedCount / o.count);
	}

	/** Buttons under the mouse show their hovered faces. */
	private static void hover() {
		for (int i = 0; i < SLOTS; i++) {
			buyIcon[i].spriteId = osrs(over(all[BUY + i]) ? BUY_ICON + 1 : BUY_ICON);
			sellIcon[i].spriteId = osrs(over(all[SELL + i]) ? SELL_ICON + 1 : SELL_ICON);
		}
		int[] ids = {QTY_ADD, QTY_ADD + 1, QTY_ADD + 2, QTY_ADD + 3, QTY_X, PRICE_DOWN_X, PRICE_DOWN, PRICE_GUIDE, PRICE_X, PRICE_UP, PRICE_UP_X};
		for (int i = 0; i < ids.length; i++) {
			buttonFaces[i].spriteId = osrs(over(all[ids[i]]) ? BUTTON + 1 : BUTTON);
		}
		repeatFace.spriteId = osrs(over(all[REPEAT]) ? WIDE + 1 : WIDE);
		collectFace.spriteId = osrs(over(all[COLLECT_ALL]) ? WIDE + 1 : WIDE);
		historyText.color = over(all[HISTORY]) ? WHITE : ORANGE;
		exchangeText.color = over(all[HISTORY_BACK]) ? WHITE : ORANGE;
		closeFace.spriteId = osrs(over(all[CLOSE]) ? CLOSE_X + 1 : CLOSE_X);
		abortIcon.spriteId = osrs(over(all[ABORT]) ? CANCEL + 1 : CANCEL);
		modifyIcon.spriteId = osrs(over(all[MODIFY]) ? MODIFY_ICON + 1 : MODIFY_ICON);
	}

	/** Whether the mouse is over c, a component of the window drawn this frame (and no menu is open). */
	private static boolean over(Component c) {
		if (winX < 0 || winDrawn < frame - 1 || Cs1ScriptRunner.isMenuOpen) {
			return false;
		}
		int x = 0, y = 0;
		for (Component p = c; p != null && p != window; p = p.overlayer == -1 ? null : all[p.overlayer & 0xFFFF]) {
			if (p.hidden) {
				return false;
			}
			x += p.x - (p == c ? 0 : p.scrollX); // a scrolled layer moves what is in it
			y += p.y - (p == c ? 0 : p.scrollY);
		}
		int mx = Mouse.lastMouseX - winX, my = Mouse.lastMouseY - winY;
		return mx >= x && my >= y && mx < x + c.width && my < y + c.height;
	}

	/** The inventory beside the window: what the Grand Exchange doesn't trade is drawn faded, as OSRS's is. */
	private static void dimSide() {
		Component[] side = InterfaceList.components[SIDE];
		Component items = side != null && side.length > SIDE_ITEMS ? side[SIDE_ITEMS] : null;
		if (items == null || items.createdComponents == null) {
			return;
		}
		for (Component c : items.createdComponents) {
			if (c != null && c.objId >= 0) {
				c.alpha = tradeable(c.objId) ? 0 : 0x90;
			}
		}
	}

	/** The cache's Grand Exchange flag, a note going by its item's; coins are never offered. The world has the last word. */
	static boolean tradeable(int obj) {
		if (obj == COINS) {
			return false;
		}
		ObjType type = ObjTypeList.get(obj);
		if (type.certtemplate != -1 && type.certlink != -1) {
			type = ObjTypeList.get(type.certlink);
		}
		return type.stockMarket;
	}

	private static JagString listedText;
	private static java.util.BitSet listedBits;

	/**
	 * Whether the exchange lists obj, as the world says in LISTED (a bit per item id, base64): the cache's flag also
	 * covers broken pickaxes and axes and pickaxe handles. Everything is listed until the world has said.
	 */
	static boolean listed(int obj) {
		JagString text = all == null ? null : all[LISTED].text;
		if (text == null || text.length() == 0) {
			return true;
		}
		if (text != listedText) {
			listedBits = listed(text.toString());
			listedText = text;
		}
		return listedBits.get(obj);
	}

	static java.util.BitSet listed(String text) {
		try {
			return java.util.BitSet.valueOf(java.util.Base64.getDecoder().decode(text));
		} catch (IllegalArgumentException bad) {
			return new java.util.BitSet();
		}
	}

	static JagString name(int obj) {
		JagString n = ObjTypeList.get(obj).name;
		return n == null ? JagString.of("") : n;
	}

	static String number(long n) {
		return String.format(java.util.Locale.US, "%,d", n);
	}

	static String coins(long n) {
		return number(n) + (n == 1 ? " coin" : " coins");
	}

	// ---- the faces made from OSRS's pieces, kept in the sprite cache under ids of their own ----

	private static void faces() {
		face(FACE_WINDOW, W, H, AcademyExchange::window);
		face(FACE_SLOT, SLOT_W, SLOT_H, AcademyExchange::slotFrame);
		face(FACE_CONFIRM, CONFIRM_W, CONFIRM_H, s -> nine(s, new int[] {929, 934, 930, 933, -1, 935, 931, 936, 932}, 0x494034));
		face(FACE_HISTORY, historyFace.width, TITLE_BUTTON_H, s -> nine(s, STONE, 0));
		face(FACE_EXCHANGE, exchangeFace.width, TITLE_BUTTON_H, s -> nine(s, STONE, 0));
	}

	private static final int[] STONE = {1141, 1142, 1143, 1144, 1145, 1146, 1147, 1148, 1149}; // OSRS's stone button

	static void face(int id, int w, int h, java.util.function.Consumer<SoftwareSprite> paint) {
		if (Component.sprites.get(id) != null) {
			return;
		}
		SoftwareSprite s = new SoftwareSprite(w, h);
		try {
			paint.accept(s);
		} catch (NullPointerException missing) {
			return; // a piece isn't in sprites/osrs: 530's look stays until it is
		}
		Component.sprites.put(GlRenderer.enabled ? new GlSprite(s) : s, id);
	}

	/**
	 * The window as OSRS's 228 lays it: the dark backing 1 px in, its steel frame (6 px edges, drawn in the middle of 36 px
	 * pieces) and the title's rule, 5 in from each side and 14 down.
	 */
	private static void window(SoftwareSprite s) {
		SoftwareSprite tile = piece(297);
		for (int y = 1; y < H - 1; y += tile.height) {
			tileX(s, tile, 1, W - 1, y, H - 1);
		}
		tileX(s, piece(2546), 5, W - 5, 14);
		tileX(s, piece(314), 25, W - 25, -15);
		tileX(s, piece(173), 25, W - 25, H - 21);
		tileY(s, piece(172), -15, 30, H - 30);
		tileY(s, piece(315), W - 21, 30, H - 30);
		blit(s, piece(310), 0, 0);
		blit(s, piece(311), W - 25, 0);
		blit(s, piece(312), 0, H - 30);
		blit(s, piece(313), W - 25, H - 30);
	}

	/** A slot's frame: OSRS's 3 px border and the rule under its title, ending in its T pieces. */
	private static void slotFrame(SoftwareSprite s) {
		int w = SLOT_W, h = SLOT_H, rule = 22;
		tileX(s, piece(987), 32, w - 32, -13);
		tileX(s, piece(989), 32, w - 32, h - 20);
		tileY(s, piece(988), -14, 32, h - 32); // OSRS's left edge shows the piece's two right columns (at -13 its bright third stood inside the corners' line)
		tileY(s, piece(990), w - 20, 32, h - 32);
		tileX(s, piece(995), 7, w - 8, rule - 17);
		blit(s, piece(991), 0, 0);
		blit(s, piece(992), w - 32, 0);
		blit(s, piece(993), 0, h - 32);
		blit(s, piece(994), w - 32, h - 32);
		blit(s, piece(996), 0, rule - 15);
		blit(s, piece(997), w - 32, rule - 15);
	}

	/** A 9-slice: corners and edges from ids (TL T TR L M R BL B BR; -1 for a middle filled with fill). */
	static void nine(SoftwareSprite s, int[] ids, int fill) {
		SoftwareSprite tl = piece(ids[0]), br = piece(ids[8]);
		int l = tl.width, t = tl.height, r = br.width, b = br.height;
		if (ids[4] < 0) {
			for (int y = 0; y < s.height; y++) {
				for (int x = 0; x < s.width; x++) {
					s.pixels[y * s.width + x] = fill;
				}
			}
		} else {
			for (int y = t; y < s.height - b; y += piece(ids[4]).height) {
				tileX(s, piece(ids[4]), l, s.width - r, y, s.height - b);
			}
		}
		tileX(s, piece(ids[1]), l, s.width - r, 0);
		tileX(s, piece(ids[7]), l, s.width - r, s.height - b);
		tileY(s, piece(ids[3]), 0, t, s.height - b);
		tileY(s, piece(ids[5]), s.width - r, t, s.height - b);
		blit(s, tl, 0, 0);
		blit(s, piece(ids[2]), s.width - r, 0);
		blit(s, piece(ids[6]), 0, s.height - b);
		blit(s, br, s.width - r, s.height - b);
	}

	static SoftwareSprite piece(int id) {
		return SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, osrs(id));
	}

	static void tileX(SoftwareSprite s, SoftwareSprite p, int x0, int x1, int y) {
		tileX(s, p, x0, x1, y, s.height);
	}

	static void tileX(SoftwareSprite s, SoftwareSprite p, int x0, int x1, int y, int y1) {
		for (int x = x0; x < x1; x += p.width) {
			blit(s, p, x, y, x1, y1);
		}
	}

	static void tileY(SoftwareSprite s, SoftwareSprite p, int x, int y0, int y1) {
		for (int y = y0; y < y1; y += p.height) {
			blit(s, p, x, y, s.width, y1);
		}
	}

	static void blit(SoftwareSprite s, SoftwareSprite p, int x, int y) {
		blit(s, p, x, y, s.width, s.height);
	}

	/** Copies p's opaque pixels onto s at x, y, inside s and left of x1, above y1. */
	static void blit(SoftwareSprite s, SoftwareSprite p, int x, int y, int x1, int y1) {
		for (int py = 0; py < p.height; py++) {
			int dy = y + py;
			if (dy < 0 || dy >= y1 || dy >= s.height) {
				continue;
			}
			for (int px = 0; px < p.width; px++) {
				int dx = x + px, v = p.pixels[py * p.width + px];
				if (v != 0 && dx >= 0 && dx < x1 && dx < s.width) {
					s.pixels[dy * s.width + dx] = v;
				}
			}
		}
	}

	private AcademyExchange() {
	}
}
