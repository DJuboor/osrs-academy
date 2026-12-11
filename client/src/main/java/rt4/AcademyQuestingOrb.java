package rt4;

/**
 * academy: the Questing world's **Speedrun orb**: where Beta's Tests orb stands (AcademyTests), left of the XP
 * button under the XP counter, in that button's face with the quest list's icon on it. A click opens the speedrun menu,
 * in a run too, where it offers Abandon run: a click on the window pane at a child no pane has (the server's
 * QuestingWindow.ORB), so it holds whichever page the quest tab shows. It shows only on the world the world list tags
 * Questing.
 */
public final class AcademyQuestingOrb {
	static final int ORB = AcademyTests.ORB, FACE = AcademyTests.ORB_FACE, OVER = AcademyTests.ORB_OVER, ICON = AcademyDiary.ICON_QUESTS, ORB_CLICK = 900;
	private static final int SPRITE_BASE = 33090;
	private static int ox = -1, oy;
	private static long handledClick = -1;

	private AcademyQuestingOrb() {
	}

	/** On the Questing world, in the game. */
	static boolean shown() {
		AcademyHop.HopWorld w = AcademyHop.find(AcademyHop.currentWorld());
		return w != null && w.questing() && client.gameState == 30 && Fonts.p11Full != null;
	}

	private static boolean at(int x, int y) {
		return ox >= 0 && x >= ox && y >= oy && x < ox + ORB && y < oy + ORB;
	}

	/** The orb's own right-click menu: its one option, nothing of the game under it. */
	public static void menu() {
		if (!at(Mouse.lastMouseX, Mouse.lastMouseY) || Cs1ScriptRunner.isMenuOpen) {
			return;
		}
		while (MiniMenu.size > 1) {
			AcademyMenu.remove(MiniMenu.size - 1);
		}
	}

	public static void click() {
		if (Mouse.clickButton != 1 || Mouse.clickTime == handledClick || !at(Mouse.clickX, Mouse.clickY)) {
			return;
		}
		handledClick = Mouse.clickTime;
		ClientProt.sendButtonClick(JagString.EMPTY, -1, 1, InterfaceList.topLevelInterface << 16 | ORB_CLICK);
	}

	/** After the interfaces, as AcademyTests draws its orb. */
	public static void draw() {
		if (!shown()) {
			ox = -1;
			return;
		}
		int[] xp = AcademyXpOrb.screen();
		if (xp == null) {
			ox = -1;
			return;
		}
		ox = xp[0] - ORB - 4;
		oy = Math.max(xp[1], AcademyPhone.XP_COUNTER_H + 3);
		boolean over = at(Mouse.lastMouseX, Mouse.lastMouseY);
		Sprite s = face(over ? OVER : FACE);
		if (s != null) {
			s.render(ox, oy);
		}
		if (over) {
			Fonts.p11Full.renderRight(JagString.of("Speedrun menu"), ox - 4, oy + ORB / 2 + 4, 0xffffff, 0);
		}
	}

	/** The XP button's face [face] with its letters painted out in the face's own colour and the quest icon on it. */
	private static Sprite face(int face) {
		int id = SPRITE_BASE + (face == OVER ? 1 : 0);
		AcademyOsrsUi.face(id, ORB, ORB, s -> {
			SoftwareSprite p = AcademyOsrsUi.piece(face);
			AcademyOsrsUi.blit(s, p, 0, 0);
			int fill = p.pixels[4 * p.width + ORB / 2];
			for (int y = 8; y < 18; y++) {
				for (int x = 4; x < 23; x++) {
					s.pixels[y * s.width + x] = fill;
				}
			}
			SoftwareSprite icon = SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, ICON);
			AcademyOsrsUi.blit(s, icon, (ORB - icon.width) / 2, (ORB - icon.height) / 2);
		});
		Object s = Component.sprites.get(id);
		return s instanceof Sprite ? (Sprite) s : null;
	}
}
