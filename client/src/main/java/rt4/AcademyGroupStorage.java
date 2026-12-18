package rt4;

/**
 * academy: a Group Iron Man's group storage, the other side of the bank window (the server's
 * content.system.groupironman.GroupStorage). A tab at the right end of the bank's tab row, the bank's own tab faces
 * (1421, and 1419 while selected) around Old School RuneScape's group helm, switches the window between the player's
 * bank and the group's storage: the world fills the grid with the storage's items and puts its name in the title.
 *
 * While the group side shows, the bank's own tabs, Sort and the placeholders button are hidden (the world refuses them
 * there too); the presets column and the potion storage hide as their worlds' varps go off. The tab shows only to a
 * member (VARP bit HAS); SHOWN says which side is up.
 */
public final class AcademyGroupStorage {
	static final int CHIP = 810, VARP = 3560, HAS = 1, SHOWN = 2;
	private static final int TAB_FACE = 1421, TAB_SELECTED = 1419, TAB_W = 48, TAB_Y = 33, GAP = 4;
	private static final int HELM = 50612, HELM_W = 10, HELM_H = 13; // sprites/sprites.json: the group helm
	private static final int FIRST_TAB = 25, TAB_ALL = 41; // 762's tabs, faces odd and icons even, up to 42

	private static Component face, helm, chip;
	private static final boolean[] tabsHidden = new boolean[TAB_ALL + 2 - FIRST_TAB]; // the own bank's tabs as they were
	private static boolean wasGroup;

	/** Added to 762 after the potion storage (AcademyBankWorn.loaded), under its root. */
	static void build(AcademyOsrsUi u, Component root) {
		u.padTo(CHIP);
		chip = u.hit(CHIP, root, 0, TAB_Y, TAB_W, TAB_W, "Group storage");
		face = u.sprite(root, AcademyOsrsUi.osrs(TAB_FACE), 0, TAB_Y, TAB_W, TAB_W);
		helm = u.sprite(root, HELM, 0, TAB_Y + (TAB_W - HELM_H) / 2, HELM_W, HELM_H);
	}

	/** Whether the group's storage is the side shown. */
	static boolean shown() {
		return (VarpDomain.varp[VARP] & SHOWN) != 0;
	}

	/**
	 * Every frame the bank is up with the world's additions on (AcademyBankWorn.update): the tab left of the tab row's
	 * buttons (Show worn items, and fixed mode's potion storage), and the bank's own tabs and buttons hidden on the group side.
	 */
	static void update(Component[] all, AcademyOsrsUi ui, boolean covered) {
		boolean has = (VarpDomain.varp[VARP] & HAS) != 0 && !covered, group = has && shown();
		chip.hidden = face.hidden = helm.hidden = !has;
		if (group != wasGroup) { // the tabs' states kept going in, given back coming out (the bank's scripts redraw only what changes)
			for (int c = FIRST_TAB; c <= TAB_ALL + 1; c++) {
				if (all[c] != null) {
					if (group) {
						tabsHidden[c - FIRST_TAB] = all[c].hidden;
					} else {
						all[c].hidden = tabsHidden[c - FIRST_TAB];
					}
				}
			}
			wasGroup = group;
		}
		if (!has) {
			return;
		}
		AcademyBank.Layout l = AcademyBank.layout();
		int x = (l.potionsY == TAB_Y + 10 ? l.potionsX : l.worn) - GAP - TAB_W; // fixed mode's potion storage sits on the tab row
		chip.x = chip.baseX = face.x = face.baseX = x;
		helm.x = helm.baseX = x + (TAB_W - HELM_W) / 2;
		face.spriteId = AcademyOsrsUi.osrs(group || ui.over(chip) ? TAB_SELECTED : TAB_FACE);
		chip.ops[0] = JagString.of(group ? "My bank" : "Group storage");
		if (group) {
			for (int c = FIRST_TAB; c <= TAB_ALL + 1; c++) {
				if (all[c] != null) {
					all[c].hidden = true;
				}
			}
			AcademyBank.hideOwnBankButtons(all);
		}
	}

	private AcademyGroupStorage() {
	}
}
