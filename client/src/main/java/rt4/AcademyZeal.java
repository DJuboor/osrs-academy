package rt4;

/**
 * academy: Nomad's zeal rewards (the server's content.minigame.soulwars.SoulWarsRewards), drawn on 530's unused 809, which
 * predates Soul Wars. It follows the 2010 Reward Shop's sections:
 *  - Experience: eight skills, each with Buy-1, Buy-10 and Buy-100, and the experience a zeal gives at your level;
 *  - Charms: what a purchase gives at your combat level;
 *  - Pets: each one's zeal;
 *  - Gamble!
 * It is drawn in the academy's steel window colours (AcademyGroupFinder's).
 *
 * The world fills the zeal, the rates and the charm counts with text packets on the ids below, the same in the server.
 */
public final class AcademyZeal {
	public static final int IFACE = 809;
	// the world's ids (the server's SoulWarsRewards)
	static final int CLOSE = 0, ZEAL = 1, SKILL = 10, RATE = 20, CHARM = 30, CHARM_COUNT = 34, PET = 40, GAMBLE = 50;
	private static final int START = 60;
	static final String[] SKILLS = {"Attack", "Strength", "Defence", "Constitution", "Ranged", "Magic", "Prayer", "Slayer"};
	static final String[] CHARMS = {"Gold charms", "Green charms", "Crimson charms", "Blue charms"};
	static final int[] CHARM_PRICES = {4, 5, 12, 30};
	static final String[] PETS = {"Creeping hand", "Minitrice", "Baby basilisk", "Baby kurask", "Abyssal minion"};
	static final int[] PET_PRICES = {5, 25, 40, 70, 85};
	static final int W = 480, H = 300, ROW = 26, TOP = 52;
	static final int FILL = 0x3e3529, RULE = 0x5a5045, EDGE = 0x1d1a15, SEL = 0x4e4436, LABEL = 0xcfc6b4, GREEN = 0x2de120;

	private static AcademyOsrsUi ui;
	private static Component closeFace;

	private AcademyZeal() {
	}

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != IFACE || InterfaceList.components[id] == null) {
			return;
		}
		ui = new AcademyOsrsUi(IFACE, new Component[0], START, 120);
		build();
		ui.finish();
	}

	private static void build() {
		Component root = ui.layer(null, 0, 0, 0, 0);
		root.dynamicWidthValue = 1;
		root.dynamicHeightValue = 1;
		Component win = ui.layer(root, 0, 0, W, H);
		win.xMode = 1; // centred down the game view
		win.yMode = 1; // and across it
		ui.rect(win, 0, 0, W, H, EDGE);
		ui.anchor(ui.rect(win, 3, 3, W - 6, H - 6, FILL));
		ui.text(win, 0, 6, W, 20, Sprites.b12FullId, AcademyOsrsUi.ORANGE, 1).text = JagString.of("Nomad's Rewards");
		Component zeal = ui.make(ZEAL, win, 4, W - 200, 6, 160, 20);
		zeal.font = Sprites.p11FullId;
		zeal.color = AcademyOsrsUi.ORANGE;
		zeal.halign = 2;
		zeal.valign = 1;
		zeal.shadowed = true;
		zeal.text = JagString.of("");
		closeFace = ui.sprite(win, AcademyOsrsUi.osrs(AcademyOsrsUi.CLOSE), W - 33, 4, 26, 23);
		ui.hit(CLOSE, win, W - 33, 4, 26, 23, "Close");
		ui.rect(win, 6, 30, W - 12, 1, RULE);

		int half = W / 2;
		heading(win, 10, 34, "Experience: a zeal at your level");
		for (int i = 0; i < SKILLS.length; i++) {
			int y = TOP + i * ROW;
			row(win, SKILL + i, 8, y, half - 14, SKILLS[i], "Buy-1", "Buy-10", "Buy-100");
			ui.text(win, 14, y, 110, ROW, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 0).text = JagString.of(SKILLS[i]);
			value(RATE + i, win, 120, y, half - 140, GREEN);
		}
		ui.rect(win, half, 34, 1, H - 42, RULE);

		heading(win, half + 10, 34, "Charms: per purchase");
		for (int i = 0; i < CHARMS.length; i++) {
			int y = TOP + i * 22;
			row(win, CHARM + i, half + 6, y, half - 14, CHARMS[i], "Buy");
			ui.text(win, half + 12, y, 120, 22, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 0).text = JagString.of(CHARMS[i]);
			value(CHARM_COUNT + i, win, half + 120, y, 40, GREEN);
			ui.text(win, half + 160, y, half - 172, 22, Sprites.p11FullId, LABEL, 2).text = JagString.of(CHARM_PRICES[i] + " zeal");
		}
		int petTop = TOP + CHARMS.length * 22 + 22;
		heading(win, half + 10, petTop - 18, "Pets: bring its Slayer trophy");
		for (int i = 0; i < PETS.length; i++) {
			int y = petTop + i * 22;
			row(win, PET + i, half + 6, y, half - 14, PETS[i], "Buy");
			ui.text(win, half + 12, y, 140, 22, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 0).text = JagString.of(PETS[i]);
			ui.text(win, half + 160, y, half - 172, 22, Sprites.p11FullId, LABEL, 2).text = JagString.of(PET_PRICES[i] + " zeal");
		}
		int gy = H - 32;
		row(win, GAMBLE, half + 6, gy, half - 14, "Gamble!", "Gamble");
		ui.rect(win, half + 6, gy, half - 14, 1, RULE);
		ui.text(win, half + 12, gy, 140, 24, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 0).text = JagString.of("Gamble!");
		ui.text(win, half + 160, gy, half - 172, 24, Sprites.p11FullId, LABEL, 2).text = JagString.of("2 zeal");
	}

	private static void heading(Component parent, int x, int y, String s) {
		ui.text(parent, x, y, W / 2 - 20, 16, Sprites.p11FullId, LABEL, 0).text = JagString.of(s);
	}

	/** A clickable row: a panel under its text, and its hit area with the world's ops. */
	private static void row(Component parent, int id, int x, int y, int w, String name, String... ops) {
		ui.rect(parent, x, y + 1, w, 20, SEL);
		Component hit = ui.hit(id, parent, x, y + 1, w, 20, ops);
		hit.optionBase = JagString.of("<col=ff9040>" + name);
	}

	private static void value(int id, Component parent, int x, int y, int w, int colour) {
		Component c = ui.make(id, parent, 4, x, y, w, ROW);
		c.font = Sprites.p11FullId;
		c.color = colour;
		c.halign = 2;
		c.valign = 1;
		c.shadowed = true;
		c.text = JagString.of("");
	}

	/** Every frame the window is up: the close button's face. */
	public static void update() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all) {
			return;
		}
		closeFace.spriteId = AcademyOsrsUi.osrs(ui.over(ui.all[CLOSE]) ? AcademyOsrsUi.CLOSE + 1 : AcademyOsrsUi.CLOSE);
	}
}
