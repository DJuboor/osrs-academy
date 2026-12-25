package rt4;

/**
 * academy: OSRS's quest side tab: its three tabs (Character Summary, Quest List, Achievement Diaries) over each page, laid
 * out to OSRS's own screens (the tabs 58 x 21 from 4, 3 and 62 apart on a rule at 23, the page's name in bold under
 * them, the framed list from 3, 44).
 *
 * The quest list is 530's own (274), moved into OSRS's frame: its "Quest Points" line goes under the list beside the
 * count of the quests completed, which the world sends (the server's content.interfaces.QuestTab), and its Achievement Diary
 * swap (274:3) becomes the third tab.
 *
 * The other two pages are drawn on 530's area tasks page (259, its own components dropped) from texts the world sends
 * (the server's content.diary.DiaryJournal), which also says which of the two shows:
 *  - the Character Summary: OSRS's boxes for combat level, total level, total experience, quests completed,
 *    achievements (diary tasks) completed, collections logged and time played. The quests and achievements boxes go to
 *    their tabs, and the collections box opens the collection log, as OSRS's do. OSRS's Combat Tasks box has nothing to
 *    show here, so Collections Logged takes the row.
 *  - the diary list: a 28 px row per area and one for the Daemonheim Tasks, its name (red not started, yellow started,
 *    green done) with its done/total count on the right and under them a bar of one box per tier (as many as the world
 *    sends: three for an area, four for Daemonheim's sets), filled red through orange as the tier's tasks are done and
 *    green once it is complete. The row under the mouse lights white; a click opens the area's journal, which
 *    the world shows on 530's journal scroll (275).
 *
 * The journal scroll (275) loses its dim backing, a see-through rectangle the size of the fixed game view that stood
 * behind every journal (OSRS's has none). A diary's journal comes from the world as whole paragraphs, one to a line of
 * the scroll, with their count in a text added after the scroll's own (J_WRAP): they are wrapped here to the scroll's
 * width by the font's own measure, a task a paragraph from the left with a gap above it, a heading centred in bold.
 */
public final class AcademyDiary {
	public static final int TAB = 259, QUESTS = 274;
	// 259, the world's ids (the server's DiaryJournal): the tabs, an area's row and its text, the summary's boxes and its
	// figures, the page that shows; the seventh row (the Daemonheim Tasks) takes its ids after the rest
	static final int TAB_BACK = 40, TAB_AREA = 41, TAB_SUMMARY = 47, TAB_DIARIES = 48, TAB_COLLECTIONS = 49, TAB_DATA = 50, AREAS = 6,
		SUMMARY_DATA = 56, PAGE = 57, BOX_QUESTS = 58, BOX_DIARIES = 59, TAB_DAEMONHEIM = 60, TAB_DAEMONHEIM_DATA = 61, ROWS = 7, TAB_START = 62;
	// 274: 530's own backing, list, "Quest Points" line, diary swap, scrollbar and two rules; the Character Summary tab
	// added after its 166 components (166 was an older client's collection log button, which the world still answers)
	static final int Q_BACK = 0, Q_LIST = 1, Q_POINTS = 2, Q_DIARIES = 3, Q_BAR = 4, Q_RULE = 164, Q_OLD = 166, Q_SUMMARY = 167;
	/** 274: the quests completed and their number, "done/total", from the world (the server's content.interfaces.QuestTab.COUNT). */
	static final int Q_COUNT = 168;
	// 275, the journal scroll: its dim backing, the layer its lines scroll in, the first line a journal uses and how many
	// there are, and the text added after its own components: how many lines hold a paragraph to wrap (the server's DiaryJournal.WRAP)
	static final int JOURNAL = 275, J_DIM = 0, J_LAYER = 6, J_LINE = 12, J_LINES = 299, J_WRAP = 311;
	// a journal line's place: 530's first line's y and its lines' width; here 16 px a line, 8 more over a task or heading, tasks 8 px in
	static final int J_TOP = 19, J_W = 404, J_STEP = 16, J_GAP = 8, J_INDENT = 8;
	private static final java.util.regex.Pattern TAG = java.util.regex.Pattern.compile("<(/?col(?:=[0-9a-fA-F]+)?|/?str)>");

	static final int RED = 0xff0000, YELLOW = 0xffff00, GREEN = 0x0dc10d, ORANGE = 0xff981f, LABEL = 0xff9933,
		BAR_DONE = 0x37b514, BAR_LOW = 0xd42e00, BAR_HIGH = 0xd0b000, BAR_EMPTY = 0x1d1913, ROW_EDGE = 0x855727, TAB_EDGE = 0x5d5848;
	// OSRS sprites: the scrollbar's pieces (the tabs' end pieces are 2277 selected, 2279 not and 2281 under the mouse)
	private static final int UP = 773, DOWN = 788, THUMB_TOP = 789, THUMB_MIDDLE = 790, THUMB_BOTTOM = 791, TRACK = 792;
	// sprites/academy/questtab (cut from OSRS's own screens): the tabs' icons, the summary's icons and boxes, the lists' frames
	static final int ICON_SUMMARY = 31600, ICON_COMBAT = 31603, ICON_TOTAL = 31604, ICON_XP = 31605, ICON_QUESTS = 31601,
		ICON_DIARIES = 31602, ICON_COLLECTIONS = 31606, BOX_LEVEL = 31607, BOX_XP = 31608, BOX_COUNT = 31609, BOX_COUNT_WIDE = 31610,
		BOX_TIME = 31611, FRAME_DIARIES = 31612, FRAME_QUESTS = 31613;
	// faces composed here
	private static final int FACE_TAB = 31620, FACE_TAB_ON = 31621, FACE_TAB_OVER = 31622;

	/** Every quest in the quest list with its state by its colour there: 0 not started (red), 1 started (yellow), 2 done (green). */
	public static java.util.Map<String, Integer> questStates() {
		java.util.Map<String, Integer> out = new java.util.HashMap<>();
		Component[] list = InterfaceList.components == null || QUESTS >= InterfaceList.components.length ? null : InterfaceList.components[QUESTS];
		for (int i = 0; list != null && i < Math.min(list.length, Q_OLD); i++) {
			Component c = list[i];
			if (c != null && c.type == 4 && c.text != null && (c.overlayer & 0xffff) == Q_LIST) {
				boolean red = (c.color >> 16 & 0xff) > 0x80, green = (c.color >> 8 & 0xff) > 0x80;
				out.put(c.text.toString(), !green ? 0 : red ? 1 : 2);
			}
		}
		return out;
	}

	// 530's side panel area, laid out as OSRS's
	static final int TW = 190, TH = 261, TAB_X = 4, TAB_STEP = 62, TAB_W = 58, TAB_H = 21, LIST_X = 3, LIST_Y = 44,
		ROW_STEP = 28, ROW_W = 152, ROW_H = 27, BAR_W = 145, TIERS = 4, FIGURE_GAP = 4;
	/** The summary's figures (combat, total level, experience, quests, diary tasks, collections): box x, icon y, box width, icon, text y. */
	private static final int[][] FIGURES = {{3, 64, 91, ICON_COMBAT, 67}, {96, 64, 91, ICON_TOTAL, 67}, {3, 93, 184, ICON_XP, 97},
		{3, 150, 91, ICON_QUESTS, 153}, {96, 150, 91, ICON_DIARIES, 153}, {3, 206, 184, ICON_COLLECTIONS, 209}};

	// Beta's Tests button under the quest list, on OSRS's grey button face (812), and where it stands
	static final int FACE_TESTS = 51100, TESTS_X = 144, TESTS_Y = 229, TESTS_W = 42, TESTS_H = 22;

	private static AcademyOsrsUi tabUi, questUi;
	private static Component tabTitle, diaries, summary, played, completed, testsFace, testsLabel, testsHit;
	private static Component[] tabFaces, questFaces;
	private static final Component[] rowLight = new Component[ROWS], rowName = new Component[ROWS], rowCount = new Component[ROWS];
	private static final Component[][] barFill = new Component[ROWS][TIERS], barEdge = new Component[ROWS][TIERS];
	private static final Component[] figure = new Component[FIGURES.length], figureIcon = new Component[FIGURES.length];

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		Component[] old = InterfaceList.components[id];
		if (old == null) {
			return;
		}
		if (id == TAB) {
			tabUi = new AcademyOsrsUi(TAB, new Component[0], TAB_START, 180);
			buildTab();
			tabUi.finish();
		} else if (id == QUESTS && old.length == Q_OLD) { // the 274 this is laid out against
			questUi = new AcademyOsrsUi(QUESTS, old, Q_OLD, 140);
			buildQuests();
			buildSpeedruns();
			questUi.finish();
		} else if (id == JOURNAL && old.length == J_WRAP) { // the 275 the journal is laid out against
			old[J_DIM].hidden = true;
			Component[] all = java.util.Arrays.copyOf(old, J_WRAP + 1);
			Component wrap = all[J_WRAP] = new Component();
			wrap.if3 = true;
			wrap.type = 4;
			wrap.id = JOURNAL << 16 | J_WRAP;
			wrap.overlayer = -1;
			wrap.hidden = true;
			wrap.text = JagString.of("");
			InterfaceList.components[JOURNAL] = all;
		}
	}

	// ---- what the pages share ----

	/**
	 * OSRS's three tabs across the top of a quest tab page (its 629): the rule they stand on, a face and an icon each,
	 * the selected one open at the bottom. Returns the faces, for their hovers.
	 */
	private static Component[] header(AcademyOsrsUi ui, Component root, int selected) {
		ui.rect(root, 0, 23, TW, 1, TAB_EDGE);
		Component[] faces = new Component[3];
		for (int i = 0; i < 3; i++) {
			faces[i] = ui.sprite(root, i == selected ? FACE_TAB_ON : FACE_TAB, TAB_X + i * TAB_STEP, 3, TAB_W, TAB_H);
			ui.sprite(root, ICON_SUMMARY + i, TAB_X + i * TAB_STEP + 20, 5, 18, 18);
		}
		return faces;
	}

	/** A page's name under the tabs. */
	private static Component heading(AcademyOsrsUi ui, Component root, String name, int color) {
		Component c = ui.text(root, 0, 25, TW, 18, Sprites.b12FullId, color, 1);
		c.text = JagString.of(name);
		return c;
	}

	/** A line of OSRS's small text, its top at y; a centred one a pixel wider, as OSRS centres to the right of a half pixel. */
	private static Component small(AcademyOsrsUi ui, Component parent, int x, int y, int w, int h, int color, int halign) {
		Component c = ui.text(parent, x, y, halign == 1 ? w + 1 : w, h, Sprites.p11FullId, color, halign);
		c.valign = 0;
		return c;
	}

	/** A tab's face: OSRS's 20 px end piece at the left, mirrored at the right, its last column drawn out between them. */
	private static void tabFace(SoftwareSprite s, int end) {
		SoftwareSprite e = AcademyOsrsUi.piece(end);
		for (int y = 0; y < s.height; y++) {
			java.util.Arrays.fill(s.pixels, y * s.width, (y + 1) * s.width, e.pixels[(y + 1) * e.width - 1]);
			for (int x = 0; x < e.width; x++) {
				s.pixels[y * s.width + x] = s.pixels[(y + 1) * s.width - 1 - x] = e.pixels[y * e.width + x];
			}
		}
	}

	private static void faces() {
		AcademyOsrsUi.face(FACE_TAB, TAB_W, TAB_H, s -> tabFace(s, 2279));
		AcademyOsrsUi.face(FACE_TAB_ON, TAB_W, TAB_H, s -> tabFace(s, 2277));
		AcademyOsrsUi.face(FACE_TAB_OVER, TAB_W, TAB_H, s -> tabFace(s, 2281));
	}

	private static void place(Component c, int x, int y, int w, int h) {
		c.x = c.baseX = x;
		c.y = c.baseY = y;
		c.width = c.baseWidth = w;
		c.height = c.baseHeight = h;
	}

	// ---- the quest list ----

	private static void buildQuests() {
		AcademyOsrsUi ui = questUi;
		Component[] all = ui.all;
		// OSRS's frame behind the list, in the place of 530's dark backing (drawn first, as the backing was)
		Component back = all[Q_BACK];
		back.type = 5;
		back.spriteId = FRAME_QUESTS;
		back.alpha = 0;
		place(back, LIST_X, LIST_Y, 184, 178);
		// the list and its scrollbar inside the frame: 530's own names start 7 in, where OSRS's do
		place(all[Q_LIST], LIST_X + 3, LIST_Y + 6, 159, 166);
		place(all[Q_BAR], LIST_X + 162, LIST_Y + 6, 16, 166);
		all[Q_RULE].hidden = all[Q_RULE + 1].hidden = true;
		// under the list: the quests completed, then 530's "Quest Points" line in OSRS's small text
		Component points = all[Q_POINTS];
		points.font = Sprites.p11FullId;
		points.color = ORANGE;
		points.valign = 0;
		place(points, 6, 243, 140, 12);

		Component root = ui.layer(null, 0, 0, TW, TH);
		ui.hit(Q_SUMMARY, root, TAB_X, 3, TAB_W, TAB_H, "Character Summary");
		Component count = ui.make(Q_COUNT, root, 4, 0, 0, 0, 0);
		count.hidden = true;
		count.text = JagString.of("");
		questFaces = header(ui, root, 1);
		ui.anchor(heading(ui, root, "Quest List", ORANGE));
		completed = small(ui, root, 6, 227, 140, 12, ORANGE, 0);
		// Beta only: the Tests button beside the count opens Beta's Tests window (AcademyTests), as the login does
		testsFace = ui.sprite(root, FACE_TESTS, TESTS_X, TESTS_Y, TESTS_W, TESTS_H);
		testsLabel = small(ui, root, TESTS_X, TESTS_Y + 5, TESTS_W, 12, ORANGE, 1);
		testsLabel.text = JagString.of("Tests");
		testsHit = ui.hit(ui.next, root, TESTS_X, TESTS_Y, TESTS_W, TESTS_H, "Tests");
		// 530's Achievement Diary swap, over the third tab without its own star
		Component swap = all[Q_DIARIES];
		swap.spriteId = -1;
		AcademyOsrsUi.adopt(swap, root, TAB_X + 2 * TAB_STEP, 3);
		place(swap, swap.x, swap.y, TAB_W, TAB_H);
		AcademyOsrsUi.setOps(swap, "Achievement Diaries");
	}

	// ---- the Questing world's speedrun list (the server's content.minigame.questing.QuestingWindow.questTab) ----

	/** 274: the speedrun list the Questing world sends ("H|length" and "Q|quest|done|selected" rows, then "F|points|trophies"),
	 *  clear of the quest list's own additions, and the list's click, which opens the speedrun menu (the server's QuestingWindow). */
	static final int Q_SPEEDRUNS = 260, Q_SPEEDRUN_MENU = 261, GROUPS = 6;
	private static Component speedList, speedMenu, speedPoints, speedTrophies;
	private static AcademyListBar speedBar;
	private static final Component[] groupHead = new Component[GROUPS], groupNames = new Component[GROUPS];
	private static String speedLaid = "";

	private static void buildSpeedruns() {
		AcademyOsrsUi ui = questUi;
		speedLaid = ""; // a new decode (after a login) has none of the last layout
		ui.padTo(Q_SPEEDRUNS);
		Component data = ui.make(Q_SPEEDRUNS, null, 4, 0, 0, 0, 0);
		data.hidden = true;
		data.text = JagString.of("");
		speedList = ui.layer(null, LIST_X + 3, LIST_Y + 6, 159, 166);
		speedList.hidden = true;
		speedMenu = ui.hit(Q_SPEEDRUN_MENU, null, LIST_X + 3, LIST_Y + 6, 159, 166, "Speedrun menu");
		speedMenu.hidden = true;
		for (int i = 0; i < GROUPS; i++) {
			groupHead[i] = small(ui, speedList, 9, 0, 140, 14, ORANGE, 0);
			groupHead[i].font = Sprites.b12FullId;
			groupNames[i] = small(ui, speedList, 9, 0, 145, 0, GREEN, 0);
			groupNames[i].vpadding = 13;
		}
		speedBar = new AcademyListBar(ui, null, speedList);
		speedPoints = small(ui, null, 8, 227, 160, 12, ORANGE, 0);
		speedTrophies = small(ui, null, 8, 241, 160, 12, ORANGE, 0);
		speedPoints.hidden = speedTrophies.hidden = true;
	}

	/** Lays the speedrun list out from the world's text: a length's header 8 px below the group above, its first quest 18 px under it, quests 13 apart. */
	private static void layoutSpeedruns(String text) {
		java.util.List<String[]> rows = AcademyQuesting.rows(text);
		int y = 16, g = -1;
		StringBuilder names = null;
		int lines = 0;
		for (int i = 0; i < GROUPS; i++) {
			groupHead[i].hidden = groupNames[i].hidden = true;
		}
		for (String[] r : rows) {
			if (r[0].equals("H") && g + 1 < GROUPS) {
				if (names != null) {
					finishGroup(g, names, lines);
					y += 8;
				}
				g++;
				Component h = groupHead[g];
				h.hidden = false;
				h.text = JagString.of(AcademyQuesting.field(r, 1));
				h.y = h.baseY = y - (Fonts.b12Full == null ? 11 : Fonts.b12Full.topPadding());
				y += 18;
				names = new StringBuilder();
				lines = 0;
				Component n = groupNames[g];
				n.y = n.baseY = y - (Fonts.p11Full == null ? 10 : Fonts.p11Full.topPadding());
			} else if (r[0].equals("Q") && names != null) {
				int color = AcademyQuesting.field(r, 3).equals("1") ? 0xffffff : AcademyQuesting.field(r, 2).equals("1") ? GREEN : RED;
				names.append(lines == 0 ? "" : "<br>").append("<col=").append(Integer.toHexString(color)).append(">").append(AcademyQuesting.field(r, 1)).append("</col>");
				lines++;
				y += 13;
			} else if (r[0].equals("F")) {
				speedPoints.text = JagString.of(AcademyQuesting.field(r, 1));
				speedTrophies.text = JagString.of(AcademyQuesting.field(r, 2));
			}
		}
		if (names != null) {
			finishGroup(g, names, lines);
		}
		speedList.scrollMaxV = Math.max(speedList.height, y);
	}

	private static void finishGroup(int g, StringBuilder names, int lines) {
		Component n = groupNames[g];
		n.hidden = false;
		n.text = JagString.of(names.toString());
		n.height = n.baseHeight = lines * 13 + 4;
	}

	/** On the Questing world the speedrun list stands in 530's list; anywhere else 530's list shows as before. */
	private static void updateSpeedruns(AcademyOsrsUi ui) {
		String text = String.valueOf(ui.all[Q_SPEEDRUNS].text);
		boolean on = !text.isEmpty();
		speedList.hidden = speedMenu.hidden = speedPoints.hidden = speedTrophies.hidden = !on;
		ui.all[Q_LIST].hidden = ui.all[Q_BAR].hidden = ui.all[Q_POINTS].hidden = on;
		speedBar.update(LIST_X + 162);
		if (on && MouseWheel.wheelRotation != 0 && speedBar.wheel(ui, 26)) {
			AcademyZoom.consumed = true;
		}
		if (on) {
			completed.text = JagString.of("");
			if (!text.equals(speedLaid)) {
				speedLaid = text;
				layoutSpeedruns(text);
			}
		}
	}

	private static void updateQuests() {
		AcademyOsrsUi ui = questUi;
		if (ui == null || InterfaceList.components[QUESTS] != ui.all) {
			return;
		}
		faces();
		AcademyOsrsUi.face(FACE_TESTS, TESTS_W, TESTS_H, s -> AcademyLogout.stretch(s, 812));
		testsFace.hidden = testsLabel.hidden = testsHit.hidden = !AcademyTests.onBeta;
		updateSpeedruns(ui);
		if (!speedList.hidden) {
			questFaces[0].spriteId = ui.over(ui.all[Q_SUMMARY]) ? FACE_TAB_OVER : FACE_TAB;
			questFaces[2].spriteId = ui.over(ui.all[Q_DIARIES]) ? FACE_TAB_OVER : FACE_TAB;
			return;
		}
		questFaces[0].spriteId = ui.over(ui.all[Q_SUMMARY]) ? FACE_TAB_OVER : FACE_TAB;
		questFaces[2].spriteId = ui.over(ui.all[Q_DIARIES]) ? FACE_TAB_OVER : FACE_TAB;
		// the world's count: the list's own colours change under the mouse, so they can't be counted
		String count = String.valueOf(ui.all[Q_COUNT].text);
		completed.text = JagString.of(count.isEmpty() ? "" : "Completed: " + count);
		// a completed quest's name in OSRS's green (530's is pure green; its scripts set it back as the mouse leaves a name)
		int list = QUESTS << 16 | Q_LIST;
		for (Component c : ui.all) {
			if (c != null && c.overlayer == list && c.type == 4 && c.color == 0x00ff00) {
				c.color = GREEN;
			}
		}
	}

	// ---- the journal scroll ----

	/**
	 * Lays out a journal the world sent as paragraphs (J_WRAP holds their count; the paragraphs are in the lines from
	 * J_LINE): each is its kind, "|" and its text; "h" a heading (centred, bold, a gap above), "c" centred, "t" a task
	 * (from the left, a gap above), "l" from the left under the line before; an empty one is a blank line. The wrapped
	 * lines go back into the scroll's lines, placed from the top, and the scroll's own script sets its length.
	 */
	private static void updateJournal() {
		Component[] all = InterfaceList.components[JOURNAL];
		if (all == null || all.length <= J_WRAP || all[J_WRAP] == null || all[J_WRAP].text == null || all[J_WRAP].text.length() == 0
			|| Fonts.p12Full == null || Fonts.b12Full == null) {
			return;
		}
		int n = Math.min(Integer.parseInt(all[J_WRAP].text.toString().trim()), J_LINES);
		all[J_WRAP].text = JagString.of("");
		String[] paragraphs = new String[n];
		for (int i = 0; i < n; i++) {
			paragraphs[i] = all[J_LINE + i].text == null ? "" : all[J_LINE + i].text.toString();
		}
		int line = 0, y = J_TOP;
		for (String p : paragraphs) {
			if (p.length() < 2 || p.charAt(1) != '|') {
				y += J_STEP;
				continue;
			}
			char kind = p.charAt(0);
			boolean centred = kind == 'h' || kind == 'c', bold = kind == 'h';
			if ((kind == 'h' || kind == 't') && line > 0) {
				y += J_GAP;
			}
			int x = centred ? 0 : J_INDENT, w = J_W - 2 * x;
			for (String s : wrap(p.substring(2), bold ? Fonts.b12Full : Fonts.p12Full, w)) {
				if (line == J_LINES) {
					break;
				}
				Component c = all[J_LINE + line++];
				c.text = JagString.of(s);
				c.font = bold ? Sprites.b12FullId : Sprites.p12FullId;
				c.halign = centred ? 1 : 0;
				place(c, x, y, w, c.height);
				y += J_STEP;
			}
		}
		for (int i = line; i < J_LINES; i++) {
			all[J_LINE + i].text = JagString.of("");
		}
		// the scroll's length, from its top: 530's script 1207 counts 20 px lines (the world sends it for the other journals)
		HookRequest request = new HookRequest();
		request.source = all[J_LAYER]; // the queue's loop reads the source: a request without one stops the client (error_game_crash)
		request.arguments = new Object[] {1207, (y + 19) / 20 + 2, 1};
		InterfaceList.lowPriorityRequests.addTail(request);
	}

	/** text in lines no wider than width in font, broken at spaces; a colour or strike-through open at a break carries on. */
	static java.util.List<String> wrap(String text, Font font, int width) {
		java.util.List<String> out = new java.util.ArrayList<>();
		String line = "";
		for (String word : text.split(" ")) {
			if (word.isEmpty()) {
				continue;
			}
			if (line.isEmpty()) {
				line = word;
			} else if (font.getStringWidth(JagString.of(line + " " + word)) <= width) {
				line += " " + word;
			} else {
				out.add(line);
				line = open(line) + word;
			}
		}
		if (!line.isEmpty()) {
			out.add(line);
		}
		return out;
	}

	/** The tags that open again what a line leaves open at its end: its colour, its strike-through. */
	static String open(String line) {
		String colour = "";
		boolean struck = false;
		java.util.regex.Matcher m = TAG.matcher(line);
		while (m.find()) {
			String tag = m.group(1);
			if (tag.startsWith("col")) {
				colour = "<" + tag + ">";
			} else if (tag.equals("/col")) {
				colour = "";
			} else {
				struck = tag.equals("str");
			}
		}
		return colour + (struck ? "<str>" : "");
	}

	// ---- the Character Summary and the diary list ----

	private static void buildTab() {
		AcademyOsrsUi ui = tabUi;
		Component root = ui.layer(null, 0, 0, TW, TH);
		tabFaces = header(ui, root, 2);
		ui.hit(TAB_SUMMARY, root, TAB_X, 3, TAB_W, TAB_H, "Character Summary");
		ui.hit(TAB_BACK, root, TAB_X + TAB_STEP, 3, TAB_W, TAB_H, "Quest List");
		ui.hit(TAB_DIARIES, root, TAB_X + 2 * TAB_STEP, 3, TAB_W, TAB_H, "Achievement Diaries");
		tabTitle = heading(ui, root, "Achievement Diaries", LABEL);
		ui.anchor(tabTitle);
		for (int id : new int[] {SUMMARY_DATA, PAGE}) {
			Component data = ui.make(id, root, 4, 0, 0, 0, 0);
			data.hidden = true;
			data.text = JagString.of("");
		}

		// the diary list: OSRS's framed list and its scrollbar (the seven rows fit, so its thumb fills the track)
		diaries = ui.layer(root, 0, 0, TW, TH);
		ui.sprite(diaries, FRAME_DIARIES, LIST_X, LIST_Y, 168, 213);
		int bx = LIST_X + 168;
		ui.sprite(diaries, AcademyOsrsUi.osrs(TRACK), bx, LIST_Y + 16, 16, 213 - 32).spriteTiling = true;
		ui.sprite(diaries, AcademyOsrsUi.osrs(THUMB_MIDDLE), bx, LIST_Y + 16, 16, 213 - 32).spriteTiling = true;
		ui.sprite(diaries, AcademyOsrsUi.osrs(THUMB_TOP), bx, LIST_Y + 16, 16, 5);
		ui.sprite(diaries, AcademyOsrsUi.osrs(THUMB_BOTTOM), bx, LIST_Y + 213 - 21, 16, 5);
		ui.sprite(diaries, AcademyOsrsUi.osrs(UP), bx, LIST_Y, 16, 16);
		ui.sprite(diaries, AcademyOsrsUi.osrs(DOWN), bx, LIST_Y + 213 - 16, 16, 16);
		for (int i = 0; i < ROWS; i++) {
			Component row = ui.layer(diaries, LIST_X + 8, LIST_Y + 8 + i * ROW_STEP, ROW_W, ROW_H);
			rowLight[i] = ui.rect(row, 1, 1, ROW_W - 2, ROW_H - 2, 0xffffff);
			rowLight[i].alpha = 255;
			ui.rect(row, 0, 0, ROW_W, ROW_H, ROW_EDGE).filled = false;
			rowName[i] = small(ui, row, 4, 3, 104, 12, RED, 0);
			rowCount[i] = small(ui, row, 108, 3, 40, 12, RED, 2);
			ui.rect(row, 4, 17, BAR_W, 7, BAR_EMPTY);
			for (int t = 0; t < TIERS; t++) { // laid out by the row's tier count as it updates
				barEdge[i][t] = ui.rect(row, 4, 17, 0, 7, 0);
				barEdge[i][t].filled = false;
				barFill[i][t] = ui.rect(row, 5, 18, 0, 5, BAR_LOW);
			}
			ui.hit(rowHit(i), row, 0, 0, ROW_W, ROW_H, "Open");
			Component data = ui.make(rowData(i), row, 4, 0, 0, 0, 0);
			data.hidden = true;
			data.text = JagString.of("");
			row.hidden = true;
		}

		// the Character Summary: OSRS's boxes, a label over an icon and a figure in each
		summary = ui.layer(root, 0, 0, TW, TH);
		summary.hidden = true;
		ui.sprite(summary, BOX_LEVEL, 3, 44, 91, 42);
		ui.sprite(summary, BOX_LEVEL, 96, 44, 91, 42);
		ui.sprite(summary, BOX_XP, 3, 88, 184, 28);
		ui.sprite(summary, BOX_COUNT, 3, 118, 91, 54);
		ui.sprite(summary, BOX_COUNT, 96, 118, 91, 54);
		ui.sprite(summary, BOX_COUNT_WIDE, 3, 174, 184, 54);
		ui.sprite(summary, BOX_TIME, 3, 230, 184, 26);
		small(ui, summary, 3, 50, 91, 12, LABEL, 1).text = JagString.of("Combat Level:");
		small(ui, summary, 96, 50, 91, 12, LABEL, 1).text = JagString.of("Total Level:");
		small(ui, summary, 3, 124, 91, 22, LABEL, 1).text = JagString.of("Quests<br>Completed:");
		small(ui, summary, 96, 124, 91, 22, LABEL, 1).text = JagString.of("Achievements<br>Completed:");
		small(ui, summary, 3, 180, 184, 22, LABEL, 1).text = JagString.of("Collections<br>Logged:");
		for (int i = 0; i < FIGURES.length; i++) {
			figureIcon[i] = ui.sprite(summary, FIGURES[i][3], FIGURES[i][0], FIGURES[i][1], 18, 18);
			figure[i] = small(ui, summary, FIGURES[i][0], FIGURES[i][4], FIGURES[i][2], 12, LABEL, 0);
		}
		played = small(ui, summary, 3, 237, 184, 12, LABEL, 1);
		ui.hit(BOX_QUESTS, summary, 3, 118, 91, 54, "Quest List");
		ui.hit(BOX_DIARIES, summary, 96, 118, 91, 54, "Achievement Diaries");
		ui.hit(TAB_COLLECTIONS, summary, 3, 174, 184, 54, "Collection Log");
	}

	private static void updateTab() {
		AcademyOsrsUi ui = tabUi;
		if (ui == null || InterfaceList.components[TAB] != ui.all) {
			return;
		}
		faces();
		boolean onSummary = "summary".equals(String.valueOf(ui.all[PAGE].text));
		summary.hidden = !onSummary;
		diaries.hidden = onSummary;
		String[] sum = String.valueOf(ui.all[SUMMARY_DATA].text).split("\\|");
		tabTitle.text = JagString.of(onSummary ? sum[0] : "Achievement Diaries");
		tabTitle.color = onSummary ? ORANGE : LABEL;
		int[] hits = {TAB_SUMMARY, TAB_BACK, TAB_DIARIES};
		for (int i = 0; i < 3; i++) {
			boolean selected = i == (onSummary ? 0 : 2);
			ui.all[hits[i]].hidden = selected;
			tabFaces[i].spriteId = selected ? FACE_TAB_ON : ui.over(ui.all[hits[i]]) ? FACE_TAB_OVER : FACE_TAB;
		}
		if (onSummary && sum.length >= 11 && Fonts.p11Full != null) {
			String[] text = {sum[1], sum[2], "Total XP: <col=0dc10d>" + group(sum[3]), sum[4] + "/" + sum[5], sum[6] + "/" + sum[7], sum[8] + "/" + sum[9]};
			for (int i = 0; i < figure.length; i++) {
				// the icon and the figure beside it, centred in the box as one
				figure[i].text = JagString.of(i == 2 ? text[i] : "<col=0dc10d>" + text[i]);
				int x = FIGURES[i][0] + (FIGURES[i][2] - (18 + FIGURE_GAP + Fonts.p11Full.getStringWidth(figure[i].text))) / 2 + (i == 2 ? 1 : 0); // OSRS's experience line stands a pixel right
				figureIcon[i].x = figureIcon[i].baseX = x;
				figure[i].x = figure[i].baseX = x + 18 + FIGURE_GAP;
			}
			played.text = JagString.of("Time Played: <col=0dc10d>" + played(Long.parseLong(sum[10])));
		}
		for (int i = 0; i < ROWS; i++) {
			Component data = ui.all[rowData(i)];
			String[] f = data.text == null ? new String[0] : data.text.toString().split("\\|");
			Component row = ui.all[rowName[i].overlayer & 0xFFFF];
			row.hidden = f.length < 5;
			if (row.hidden) {
				continue;
			}
			int state = Integer.parseInt(f[1]);
			boolean hover = !onSummary && ui.over(ui.all[rowHit(i)]);
			int color = hover ? 0xffffff : state == 2 ? GREEN : state == 1 ? YELLOW : RED;
			rowLight[i].alpha = hover ? 225 : 255;
			rowName[i].text = JagString.of(f[0]);
			rowName[i].color = color;
			rowCount[i].text = JagString.of(f[2] + "/" + f[3]);
			rowCount[i].color = color;
			ui.all[rowHit(i)].optionBase = JagString.of("<col=ff9040>" + f[0] + " Journal</col>");
			int tiers = Math.min(TIERS, f.length - 4), step = (BAR_W - 1) / tiers; // 48 a box for three tiers, 36 for four
			for (int t = 0; t < TIERS; t++) {
				Component edge = barEdge[i][t], fill = barFill[i][t];
				edge.hidden = fill.hidden = t >= tiers;
				if (t >= tiers) {
					continue;
				}
				edge.x = edge.baseX = 4 + t * step;
				edge.width = edge.baseWidth = step + 1;
				fill.x = fill.baseX = 5 + t * step;
				String[] dt = f[4 + t].split("/");
				int done = Integer.parseInt(dt[0]), total = Math.max(1, Integer.parseInt(dt[1]));
				fill.width = fill.baseWidth = (step - 1) * done / total;
				fill.color = done == total ? BAR_DONE : blend(BAR_LOW, BAR_HIGH, done * 256 / total);
			}
		}
	}

	/** Row i's "Open" and its text: the areas' ids, then the Daemonheim Tasks'. */
	static int rowHit(int i) {
		return i < AREAS ? TAB_AREA + i : TAB_DAEMONHEIM;
	}

	static int rowData(int i) {
		return i < AREAS ? TAB_DATA + i : TAB_DAEMONHEIM_DATA;
	}

	/** 1234567 as 1,234,567. */
	private static String group(String digits) {
		return digits.replaceAll("(?<=\\d)(?=(\\d{3})+$)", ",");
	}

	/** Time played as days and hours, or hours and minutes within the first day. */
	static String played(long seconds) {
		long minutes = seconds / 60, hours = minutes / 60, days = hours / 24;
		return days > 0 ? days + (days == 1 ? " day, " : " days, ") + hours % 24 + (hours % 24 == 1 ? " hour" : " hours")
			: hours + (hours == 1 ? " hour, " : " hours, ") + minutes % 60 + (minutes % 60 == 1 ? " min" : " mins");
	}

	/** OSRS's bar colour between low and high at f/256 (its script 2195). */
	static int blend(int low, int high, int f) {
		int r = ((low >> 16 & 0xff) * (256 - f) + (high >> 16 & 0xff) * f) >> 8;
		int g = ((low >> 8 & 0xff) * (256 - f) + (high >> 8 & 0xff) * f) >> 8;
		int b = ((low & 0xff) * (256 - f) + (high & 0xff) * f) >> 8;
		return r << 16 | g << 8 | b;
	}

	/** A menu row is about to run; true when it was Beta's Tests button, which opens the Tests window here. */
	public static boolean doAction(int i) {
		short action = MiniMenu.actions[i];
		if (testsHit == null || testsHit.hidden || MiniMenu.intArgs2[i] != testsHit.id || action != MiniMenu.UNKNOWN_9 && action != MiniMenu.UNKNOWN_1003) {
			return false;
		}
		AcademyTests.open = true;
		return true;
	}

	/** Every frame. */
	public static void update() {
		updateQuests();
		updateTab();
		updateJournal();
	}

	public static void drawn(Component c, int x, int y) {
		if (tabUi != null) {
			tabUi.drawn(c, x, y);
		}
		if (questUi != null) {
			questUi.drawn(c, x, y);
		}
	}

	private AcademyDiary() {
	}
}
