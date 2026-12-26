package rt4;

/**
 * academy: the Soul Wars overlay (the server's content.minigame.soulwars.SoulWarsGame.overlayLines), drawn on 530's unused 808,
 * which predates the game. The 2010 overlay is a panel at the top of the game view with:
 *  - the west graveyard, the obelisk and the east graveyard in their owner's colour;
 *  - each avatar's Slayer level and health;
 *  - the score (each side's kills of the other's avatar);
 *  - the time left;
 *  - the player's activity bar.
 *
 * The world sends twelve lines to components 0-11 (hidden here) whenever one changes. Each frame the panel is laid
 * from them.
 */
public final class AcademySoulWars {
	public static final int IFACE = 808;
	// the world's lines (the server's SoulWarsGame.overlayLines)
	static final int WEST = 0, OBELISK = 1, EAST = 2, BLUE_DEATHS = 3, RED_DEATHS = 4, BLUE_LEVEL = 5, RED_LEVEL = 6, BLUE_HP = 7,
		RED_HP = 8, TIME = 9, ACTIVITY = 10, COUNTS = 11, LINES = 12;
	static final int BLUE = 0x3c8cff, RED = 0xff4040, NEUTRAL = 0xcfc6b4, PANEL = 0x3e3529, EDGE = 0x1d1a15, BAR_BACK = 0x2b2620,
		ACTIVE = 0x30c030, LOW = 0xe0a020;
	static final int W = 270, H = 82, BAR_W = 90;
	private static final String[] PLACES = {"West graveyard", "Obelisk", "East graveyard"};

	private static AcademyOsrsUi ui;
	private static final Component[] place = new Component[3];
	private static Component blueLine, redLine, blueHp, redHp, score, time, activityLabel, activityBar, activityBack;

	private AcademySoulWars() {
	}

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != IFACE || InterfaceList.components[id] == null) {
			return;
		}
		ui = new AcademyOsrsUi(IFACE, new Component[0], LINES, 40);
		for (int i = 0; i < LINES; i++) {
			Component line = ui.make(i, null, 4, 0, 0, 0, 0);
			line.hidden = true;
			line.text = JagString.of("");
		}
		build();
		ui.finish();
	}

	private static void build() {
		Component root = ui.layer(null, 0, 0, 0, 0);
		root.dynamicWidthValue = 1;
		root.dynamicHeightValue = 1;
		Component panel = ui.layer(root, 0, 4, W, H);
		panel.yMode = 1; // centred across the game view
		ui.rect(panel, 0, 0, W, H, EDGE);
		Component fill = ui.rect(panel, 1, 1, W - 2, H - 2, PANEL);
		fill.alpha = 0x30;
		for (int i = 0; i < 3; i++) {
			place[i] = ui.text(panel, 4 + i * (W - 8) / 3, 3, (W - 8) / 3, 14, Sprites.p11FullId, NEUTRAL, 1);
		}
		ui.rect(panel, 4, 19, W - 8, 1, EDGE);
		blueLine = ui.text(panel, 6, 22, W - BAR_W - 16, 14, Sprites.p11FullId, BLUE, 0);
		ui.rect(panel, W - BAR_W - 6, 25, BAR_W, 8, BAR_BACK);
		blueHp = ui.rect(panel, W - BAR_W - 6, 25, BAR_W, 8, BLUE);
		redLine = ui.text(panel, 6, 37, W - BAR_W - 16, 14, Sprites.p11FullId, RED, 0);
		ui.rect(panel, W - BAR_W - 6, 40, BAR_W, 8, BAR_BACK);
		redHp = ui.rect(panel, W - BAR_W - 6, 40, BAR_W, 8, RED);
		score = ui.text(panel, 6, 52, W / 2, 14, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 0);
		time = ui.text(panel, W / 2, 52, W / 2 - 6, 14, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 2);
		activityLabel = ui.text(panel, 6, 66, 60, 14, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 0);
		activityLabel.text = JagString.of("Activity");
		activityBack = ui.rect(panel, 60, 69, W - 66, 8, BAR_BACK);
		activityBar = ui.rect(panel, 60, 69, W - 66, 8, ACTIVE);
	}

	private static String line(int i) {
		JagString s = ui.all[i].text;
		return s == null ? "" : s.toString();
	}

	private static int number(int i, int otherwise) {
		String s = line(i).trim();
		if (s.isEmpty()) {
			return otherwise; // as it is outside the minigame, every frame: an exception for each is slow, most of all in a browser
		}
		try {
			return Integer.parseInt(s);
		} catch (NumberFormatException e) {
			return otherwise;
		}
	}

	private static int colour(String owner) {
		return owner.equals("blue") ? BLUE : owner.equals("red") ? RED : NEUTRAL;
	}

	private static void width(Component c, int w) {
		if (c.width != w) {
			c.width = c.baseWidth = w;
			InterfaceList.redraw(c);
		}
	}

	private static void text(Component c, String s, int colour) {
		if (!s.equals(String.valueOf(c.text)) || c.color != colour) {
			c.text = JagString.of(s);
			c.color = colour;
			InterfaceList.redraw(c);
		}
	}

	/** Every frame the overlay is up: the panel laid from the world's lines. */
	public static void update() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all) {
			return;
		}
		for (int i = 0; i < 3; i++) {
			String owner = line(WEST + i);
			text(place[i], PLACES[i], colour(owner));
		}
		text(blueLine, "Blue avatar: Slayer " + line(BLUE_LEVEL), BLUE);
		text(redLine, "Red avatar: Slayer " + line(RED_LEVEL), RED);
		width(blueHp, BAR_W * Math.max(0, Math.min(100, number(BLUE_HP, 100))) / 100);
		width(redHp, BAR_W * Math.max(0, Math.min(100, number(RED_HP, 100))) / 100);
		// blue scores when the red avatar dies
		text(score, "Blue " + line(RED_DEATHS) + " - " + line(BLUE_DEATHS) + " Red   (" + line(COUNTS) + ")", AcademyOsrsUi.ORANGE);
		text(time, line(TIME), AcademyOsrsUi.ORANGE);
		int activity = number(ACTIVITY, -1);
		boolean playing = activity >= 0;
		activityLabel.hidden = activityBack.hidden = activityBar.hidden = !playing;
		if (playing) {
			width(activityBar, (W - 66) * Math.min(100, activity) / 100);
			activityBar.color = activity < 25 ? LOW : ACTIVE;
		}
	}
}
