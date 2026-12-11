package rt4;

/**
 * academy: OSRS's Equipment Stats screen (interface 84) over 530's (667), and OSRS's Items Kept on Death look over 530's
 * (102), while the world says it handles them (VARP_ACADEMY, the server's content.interfaces.EquipStats).
 *
 * Equipment Stats: OSRS's steel-framed window, "Equip Your Character..." in its title, the worn equipment on the left in
 * OSRS's places with its steel bars and the weight under it (530's own grid, which keeps its items and clicks, moved
 * and given OSRS's faces), the character in the middle, and on the right OSRS's bonus list: Attack and Defence bonuses
 * in two columns (530's Summoning defence beside Range), Other bonuses (melee and ranged strength, magic damage,
 * prayer), Target-specific (undead, slayer) and Weapon speed. The world fills the lines (ids LINES..LINES+18).
 *
 * Items Kept on Death: the same window around 530's kept and lost lists and its information, and the value of what
 * would be lost (RISK, from the world) above the information's last lines, as OSRS's "Items lost are worth". The
 * world's always-kept rewards (container ALWAYS, the server's content.items.KeptOnDeath) move from 530's lost grid into the
 * kept one, as OSRS's "Items that are KEPT" holds every item kept, and both grids share 530's lost-grid spacing; the kept
 * grid wraps to more rows and the lost list moves down under it.
 */
public final class AcademyEquipStats {
	public static final int STATS = 667, DEATH = 102;
	static final int VARP_ACADEMY = 3430; // bits: 1 Equipment Stats, 2 Items Kept on Death (the world handles each)
	private static final int EQUIP_BIT = 1, DEATH_BIT = 2;
	static final int LINES = 50; // 667:50..68, the world's bonus lines
	static final int RISK = 33; // 102:33, the world's "Items lost are worth"
	static final int KEPT = 18, LOST = 21; // 102:18 and 102:21, the layers script 118 makes the kept and lost items in
	static final int ALWAYS = 621; // the world's container of the always-kept rewards it sends with the window
	static final int GRID_X = 5, GRID_Y = 25, PITCH = 38, PER_ROW = 8; // script 118's lost grid: 8 to a row, 38 apart
	private static final int FACE = 29500; // the 500 x 324 window both share
	private static final int WX = 6, WY = 5, W = 500, H = 324;

	private static AcademyOsrsUi stats, death;
	private static Component statsRoot, deathRoot, statsClose, deathClose;
	private static Component[] keptMade, lostMade, keptShown, lostShown; // script 118's children; as arranged
	private static java.util.Map<Integer, Integer> arrangedFor; // the ALWAYS container the grids were last arranged for
	private static int lostY, lostH; // the lost layer's place under one row of kept items

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		Component[] old = InterfaceList.components[id];
		if (id == STATS && old != null && old.length == LINES) {
			buildStats(old);
		} else if (id == DEATH && old != null && old.length == RISK) {
			buildDeath(old);
		}
	}

	private static void buildStats(Component[] old) {
		AcademyOsrsUi ui = stats = new AcademyOsrsUi(STATS, old, LINES + 19, 40);
		statsRoot = ui.layer(null, 0, 0, 512, 334);
		Component back = ui.sprite(statsRoot, FACE, WX, WY, W, H);
		ui.anchor(back);
		Component content = ui.layer(statsRoot, WX, WY, W, H);
		Component title = old[12];
		AcademyOsrsUi.adopt(title, content, 0, 9);
		title.baseWidth = title.width = W;
		title.halign = 1;
		statsClose = close(old[11], content);
		// 530's grid: its slots sit where OSRS's do once moved here; OSRS's slot faces and bars, the weight under it
		Component grid = old[14];
		AcademyOsrsUi.adopt(grid, content, 7, 59);
		for (int i = 16; i <= 33; i++) {
			Component c = old[i];
			if (c.type == 5 && c.spriteId == 841) {
				c.spriteId = AcademyOsrsUi.osrs(172);
			} else if (c.type == 5 && c.spriteId == 828) {
				c.spriteId = AcademyOsrsUi.osrs(173);
			} else if (c.type == 5 && c.spriteId == 170) {
				c.spriteId = AcademyOsrsUi.osrs(AcademyOsrsUi.BUTTON);
			}
		}
		AcademyOsrsUi.adopt(old[33], grid, 54, 207); // the weight's icon and text, under the grid as OSRS's
		AcademyOsrsUi.adopt(old[32], grid, 75, 207);
		old[32].valign = 1;
		AcademyOsrsUi.adopt(old[13], content, 175, 75); // the character
		AcademyOsrsUi.adopt(old[15], ui.parking(statsRoot), 0, 0); // 530's bonus panel: the world's lines take its place
		ui.bonuses(content, 335, 38, LINES, AcademyOsrsUi.BONUS_HEADS.length, 0, 69); // the window's inner edge is 157 from the list: a three-digit Summoning line ends 6 short of it
		ui.finish();
	}

	private static void buildDeath(Component[] old) {
		AcademyOsrsUi ui = death = new AcademyOsrsUi(DEATH, old, RISK + 1, 20);
		deathRoot = ui.layer(null, 0, 0, 512, 334);
		Component back = ui.sprite(deathRoot, FACE, WX, WY, W, H);
		ui.anchor(back);
		Component content = ui.layer(deathRoot, WX, WY, W, H);
		// the risk takes RISK, the first id after 530's: made before anything else is added
		Component risk = ui.make(RISK, content, 4, 342, 222, 149, 28);
		risk.font = Sprites.p11FullId;
		risk.color = AcademyOsrsUi.ORANGE;
		risk.valign = 1;
		risk.shadowed = true;
		risk.text = JagString.of("");
		Component title = old[15];
		AcademyOsrsUi.adopt(title, content, 0, 9);
		title.baseWidth = title.width = W;
		title.halign = 1;
		deathClose = close(old[13], content);
		// 530's lists and information, where they were in the window, on OSRS's darker panel
		for (int i : new int[] {14, 18, 21, 25, 26, 28, 31, 32}) {
			AcademyOsrsUi.adopt(old[i], content, old[i].baseX - WX, old[i].baseY - WY);
		}
		old[31].baseHeight = old[31].height = 160; // the information scrolls above the risk
		old[32].baseHeight = old[32].height = 160;
		ui.sprite(content, AcademyOsrsUi.osrs(172), 318, 38, 36, 274).spriteTiling = true; // OSRS's divider for 530's 22-24
		keptMade = lostMade = keptShown = lostShown = null;
		lostY = old[LOST].baseY;
		lostH = old[LOST].baseHeight;
		ui.finish();
	}

	/**
	 * Script 118's kept and lost items with the world's always-kept rewards moved from lost to kept, both in one grid's
	 * spacing; again whenever the script runs or the container changes.
	 */
	private static void arrangeKept() {
		Component keptLayer = death.all[KEPT], lostLayer = death.all[LOST];
		if (keptShown == null || !same(keptLayer.createdComponents, keptShown) || !same(lostLayer.createdComponents, lostShown)) {
			if (keptLayer.createdComponents == null && lostLayer.createdComponents == null) {
				return; // the script hasn't run (or made nothing)
			}
			keptMade = made(keptLayer.createdComponents);
			lostMade = made(lostLayer.createdComponents);
			arrangedFor = null;
		}
		java.util.Map<Integer, Integer> kept = new java.util.HashMap<>();
		for (int i = 0; Inv.getItemType(ALWAYS, i) >= 0; i++) {
			kept.merge(Inv.getItemType(ALWAYS, i), Inv.getItemCount(ALWAYS, i), Integer::sum);
		}
		if (kept.equals(arrangedFor)) {
			return;
		}
		arrangedFor = kept;
		Component[][] grids = arrange(keptMade, lostMade, kept);
		keptShown = keptLayer.createdComponents = place(grids[0], keptLayer);
		lostShown = lostLayer.createdComponents = place(grids[1], lostLayer);
		int extra = Math.max(0, (grids[0].length - 1) / PER_ROW) * PITCH; // kept rows past the first push the lost list down
		lostLayer.baseY = lostLayer.y = lostY + extra;
		lostLayer.baseHeight = lostLayer.height = lostH - extra;
		InterfaceList.redraw(keptLayer);
		InterfaceList.redraw(lostLayer);
	}

	/**
	 * The kept grid and the lost grid: [kept] (obj -> how many) moved from [lost] to after [kept]'s own, as many of each
	 * as it says. Both keep their order.
	 */
	static Component[][] arrange(Component[] keptItems, Component[] lostItems, java.util.Map<Integer, Integer> always) {
		java.util.Map<Integer, Integer> left = new java.util.HashMap<>(always);
		java.util.List<Component> kept = new java.util.ArrayList<>(java.util.Arrays.asList(keptItems));
		java.util.List<Component> lost = new java.util.ArrayList<>();
		for (Component c : lostItems) {
			int n = left.getOrDefault(c.objId, 0);
			if (n > 0) {
				left.put(c.objId, n - c.objCount);
				kept.add(c);
			} else {
				lost.add(c);
			}
		}
		return new Component[][] {kept.toArray(new Component[0]), lost.toArray(new Component[0])};
	}

	/** [items] as [layer]'s children, in the grid from its top left. */
	private static Component[] place(Component[] items, Component layer) {
		for (int i = 0; i < items.length; i++) {
			Component c = items[i];
			c.createdComponentId = i;
			c.id = c.overlayer = layer.id;
			c.baseX = c.x = GRID_X + i % PER_ROW * PITCH;
			c.baseY = c.y = GRID_Y + i / PER_ROW * PITCH;
		}
		return items;
	}

	private static Component[] made(Component[] children) {
		java.util.List<Component> out = new java.util.ArrayList<>();
		if (children != null) {
			for (Component c : children) {
				if (c != null) {
					out.add(c);
				}
			}
		}
		return out.toArray(new Component[0]);
	}

	private static boolean same(Component[] now, Component[] shown) {
		if (now == null) {
			return shown.length == 0;
		}
		if (now.length != shown.length) {
			return false;
		}
		for (int i = 0; i < now.length; i++) {
			if (now[i] != shown[i]) {
				return false;
			}
		}
		return true;
	}

	/** 530's close button, moved to OSRS's place in the window with OSRS's face (hovered in update). */
	private static Component close(Component c, Component content) {
		AcademyOsrsUi.adopt(c, content, W - 33, 6);
		c.baseWidth = c.width = 26;
		c.baseHeight = c.height = 23;
		c.spriteId = AcademyOsrsUi.osrs(AcademyOsrsUi.CLOSE);
		c.onMouseOver = c.onMouseLeave = null; // 530's hover would put its own face back
		return c;
	}

	public static void drawn(Component c, int x, int y) {
		if (stats != null) {
			stats.drawn(c, x, y);
		}
		if (death != null) {
			death.drawn(c, x, y);
		}
	}

	/** Every frame: OSRS's window or 530's, the faces, the close buttons' hover. */
	public static void update() {
		int academy = VarpDomain.varp[VARP_ACADEMY];
		if (stats != null && InterfaceList.components[STATS] == stats.all) {
			show(stats, statsRoot, (academy & EQUIP_BIT) != 0, statsClose);
		}
		if (death != null && InterfaceList.components[DEATH] == death.all) {
			show(death, deathRoot, (academy & DEATH_BIT) != 0, deathClose);
			if ((academy & DEATH_BIT) != 0) {
				arrangeKept();
			}
		}
	}

	private static void show(AcademyOsrsUi ui, Component root, boolean on, Component close) {
		ui.show(root, on); // a world without academy/interfaces keeps 530's screen as it was
		if (!on) {
			return;
		}
		AcademyOsrsUi.face(FACE, W, H, AcademyOsrsUi::window);
		close.spriteId = AcademyOsrsUi.osrs(ui.over(close) ? AcademyOsrsUi.CLOSE + 1 : AcademyOsrsUi.CLOSE);
	}

	private AcademyEquipStats() {
	}
}
