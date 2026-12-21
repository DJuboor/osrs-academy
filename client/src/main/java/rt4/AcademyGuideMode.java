package rt4;

/**
 * academy: the Guide Mode row of the ring of kinship's party panel (the world's interface 804, 601's "Party Details"):
 * its label, box and tick. Hovered, the Dungeoneering plugin shows what the switch does, which the panel does not say.
 */
public final class AcademyGuideMode {
	/** The row's label: the row is a layer, whose own draw is not reported, and the label stands at 4, 5 in it. */
	static final int LABEL = 804 << 16 | 89;
	private static final int LABEL_X = 4, LABEL_Y = 5, W = 190, H = 29;
	public static final String ABOUT = "Guide mode marks the rooms on the way to the boss</br>on the dungeon map, as you uncover them.</br>"
		+ "You earn 5% less Dungeoneering XP with it on.</br>The party leader sets it before entering a floor.";

	private static int x, y, drawnAt = -1000;

	/** A component was drawn (AcademyComponentDraw): the row's place, while the panel is up. */
	static void drawn(Component c, int atX, int atY) {
		if (c.id == LABEL && c.createdComponentId < 0) {
			x = atX - LABEL_X;
			y = atY - LABEL_Y;
			drawnAt = client.loop;
		}
	}

	/** Whether the row is on screen and the mouse is over it. */
	public static boolean hovered(int mouseX, int mouseY) {
		return drawnAt >= client.loop - 1 && mouseX >= x && mouseY >= y && mouseX < x + W && mouseY < y + H;
	}

	private AcademyGuideMode() {
	}
}
