package rt4;

/**
 * academy: the clan chat tab (589) with the Group Finder up front: its own second button, which read
 * "Clan Setup", reads "Group Finder" and opens it (the server's GroupFinderWindow.CLAN_BUTTON, 589:9), and Clan Setup is a
 * gear above LootShare's button (OSRS's own gear, its account tab's: sprites/osrs/2410), whose click is the world's
 * 589:[BUTTON] (GroupFinderWindow.CLAN_SETUP). 530 has no spare side tab for OSRS's Grouping tab, and the group lives
 * in clan chat anyway.
 */
public final class AcademyClanTab {
	static final int IFACE = 589, SETUP = 9, LOOTSHARE = 14, BUTTON = 40, GEAR = SpriteLoader.OSRS_BASE + 2410;
	private static final JagString CLAN_SETUP = JagString.of("Clan Setup"), GROUP_FINDER = JagString.of("Group Finder");
	private static AcademyOsrsUi ui;
	private static Component face, hit;

	private AcademyClanTab() {
	}

	/** Called when an interface's components are decoded: the button renamed, the gear over LootShare's. */
	public static void loaded(int id) {
		Component[] old = id == IFACE ? InterfaceList.components[id] : null;
		if (old == null || old.length > BUTTON || old.length <= LOOTSHARE || old[LOOTSHARE] == null) {
			return;
		}
		Component setup = old[SETUP];
		if (setup != null) {
			if (CLAN_SETUP.strEquals(setup.text)) {
				setup.text = GROUP_FINDER;
			}
			for (int i = 0; setup.ops != null && i < setup.ops.length; i++) {
				if (CLAN_SETUP.strEquals(setup.ops[i])) {
					setup.ops[i] = GROUP_FINDER;
				}
			}
		}
		Component loot = old[LOOTSHARE];
		ui = new AcademyOsrsUi(IFACE, old, BUTTON, 4);
		Component parent = loot.overlayer == -1 ? null : old[loot.overlayer & 0xFFFF];
		// above the bags, in the title row's room right of "Clan Chat": beside them the channel's two lines run under (530's
		// "Talking in: Not in chat" already reaches the bags)
		int w = 24, h = 23, x = loot.baseX + (loot.baseWidth - w) / 2, y = 0;
		hit = ui.hit(BUTTON, parent, x, y, w, h, "Clan Setup");
		hit.optionBase = JagString.of("");
		hit.xMode = loot.xMode;
		hit.yMode = loot.yMode;
		face = ui.sprite(parent, AcademyGroupFinder.box(w, h, new int[] {0x4a4033, 0x6b5f4c, 0x2b2620}), x, y, w, h);
		face.xMode = loot.xMode;
		face.yMode = loot.yMode;
		Component icon = ui.sprite(parent, GEAR, x + 4, y + 3, 16, 16);
		icon.xMode = loot.xMode;
		icon.yMode = loot.yMode;
		ui.anchor(face);
		ui.finish();
	}

	public static void drawn(Component c, int x, int y) {
		if (ui != null) {
			ui.drawn(c, x, y);
		}
	}

	/** Every frame: the face lit under the mouse, as the tab's own buttons. */
	public static void update() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all) {
			return;
		}
		boolean lit = ui.over(hit);
		face.spriteId = AcademyGroupFinder.box(face.width, face.height, lit ? new int[] {0x5a4f3e, 0xffff00, 0xffff00} : new int[] {0x4a4033, 0x6b5f4c, 0x2b2620});
	}
}
