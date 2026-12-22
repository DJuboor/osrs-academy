package rt4;

import java.util.Arrays;
import java.util.Collections;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;

public class AcademyBarbHudTest {
	private Component[][] before;
	private Component[] overlay;

	/** The collector's overlay (486) as the cache lays it out. */
	@Before
	public void overlay() {
		before = InterfaceList.components;
		InterfaceList.components = new Component[500][];
		int[][] at = {{0, 0, 512, 334}, {492, 1, 17, 13}, {416, -9, 70, 32}, {493, 24, 17, 13}, {406, 11, 80, 32}, {491, 44, 17, 13},
			{418, 32, 68, 32}, {491, 64, 17, 13}, {408, 54, 78, 32}};
		overlay = InterfaceList.components[486] = new Component[at.length];
		for (int i = 0; i < at.length; i++) {
			Component c = overlay[i] = new Component();
			c.if3 = true;
			c.id = 486 << 16 | i;
			c.overlayer = i == 0 ? -1 : 486 << 16;
			c.x = at[i][0];
			c.y = at[i][1];
			c.width = at[i][2];
			c.height = at[i][3];
		}
		overlay[1].spriteId = 765;
		overlay[2].text = JagString.of("Wave 3");
		overlay[8].text = JagString.of("Attacker");
		overlay[8].font = 764;
	}

	@After
	public void putBack() {
		AcademyBarbHud.restore();
		InterfaceList.components = before;
	}

	private static java.util.List<AcademyBarbHud.Row> rows(String eggs, String timer) {
		return Arrays.asList(AcademyBarbHud.Row.item(10534, eggs), AcademyBarbHud.Row.sprite(770, timer));
	}

	@Test
	public void thePluginsRowsGoUnderTheRoleInItsFontAndColumn() {
		AcademyBarbHud.show(486, "Wave 3 / 45", 697, false, false, rows("8 / 20", "00:12"));
		assertEquals("Wave 3 / 45", overlay[2].text.toString());
		assertEquals("grown to the left", 486, overlay[2].x + overlay[2].width);
		assertEquals(697, overlay[1].spriteId);
		Component[] made = overlay[0].createdComponents;
		assertEquals(4, made.length);
		assertEquals(10534, made[0].objId);
		assertEquals("8 / 20", made[1].text.toString());
		assertEquals(764, made[1].font);
		assertEquals(486, made[1].x + made[1].width);
		assertEquals(74, made[1].y);
		assertEquals(770, made[2].spriteId);
		assertEquals("00:12", made[3].text.toString());
		assertEquals(94, made[3].y);
		AcademyBarbHud.show(486, "Wave 3 / 46", 699, false, false, rows("9 / 21", "00:11"));
		assertSame("the same rows, written again", made, overlay[0].createdComponents);
		assertEquals("9 / 21", made[1].text.toString());
		assertEquals(699, overlay[1].spriteId);
	}

	@Test
	public void aHiddenRoleGivesItsPlaceToTheRows() {
		AcademyBarbHud.show(486, "Wave 3", -1, true, false, rows("0 / 0", "00:30"));
		assertTrue(overlay[7].hidden);
		assertTrue(overlay[8].hidden);
		assertEquals(54, overlay[0].createdComponents[1].y);
		assertEquals("the game's own icon stays", 765, overlay[1].spriteId);
	}

	@Test
	public void restorePutsTheOverlayBack() {
		AcademyBarbHud.show(486, "Wave 3 / 45", 699, true, false, rows("8 / 20", "00:12"));
		AcademyBarbHud.restore();
		assertEquals("Wave 3", overlay[2].text.toString());
		assertEquals(416, overlay[2].x);
		assertEquals(70, overlay[2].width);
		assertEquals(765, overlay[1].spriteId);
		assertEquals(492, overlay[1].x);
		assertEquals(17, overlay[1].width);
		assertFalse(overlay[8].hidden);
		assertNull(overlay[0].createdComponents);
	}

	@Test
	public void anOverlayNotLoadedIsLeftAlone() {
		InterfaceList.components[486] = null;
		AcademyBarbHud.show(486, "Wave 3", 697, false, false, Collections.emptyList());
		AcademyBarbHud.restore();
	}
}
