package rt4;

/**
 * academy: the Guide Mode row of the ring of kinship's party panel (the world's interface 804, 601's "Party Details"):
 * its label, box and tick. Hovered, the Dungeoneering plugin shows what the switch does, which the panel does not say.
 */
public final class AcademyGuideMode {
	static final int ROW = 804 << 16 | 87;
	public static final String ABOUT = "Guide mode marks the rooms on the way to the boss</br>on the dungeon map, as you uncover them.</br>"
		+ "You earn 5% less Dungeoneering XP with it on.</br>The party leader sets it before entering a floor.";

	private static int x, y, w, h, drawnAt = -1000;

	/** A component was drawn (AcademyComponentDraw): the row's place, while the panel is up. */
	static void drawn(Component c, int atX, int atY) {
		if (c.id == ROW && c.createdComponentId < 0) {
			x = atX;
			y = atY;
			w = c.width;
			h = c.height;
			drawnAt = client.loop;
		}
	}

	/** Whether the row is on screen and the mouse is over it. */
	public static boolean hovered(int mouseX, int mouseY) {
		return drawnAt >= client.loop - 1 && mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
	}

	private AcademyGuideMode() {
	}
}
