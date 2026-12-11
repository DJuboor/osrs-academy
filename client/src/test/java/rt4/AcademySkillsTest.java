package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademySkillsTest {
	private static Component at(int type, int x, int y, int width, int height) {
		Component c = new Component();
		c.type = type;
		c.baseX = c.x = x;
		c.baseY = c.y = y;
		c.baseWidth = c.width = width;
		c.baseHeight = c.height = height;
		return c;
	}

	@Test
	public void everySkillShowsAndTheTotalLevelIsInABlackBarAtTheBottom() {
		Component[][] saved = InterfaceList.components;
		try {
			InterfaceList.components = new Component[1000][];
			Component[] all = new Component[203]; // 320 as the cache has it (601's, server/tools/cache/rs601/iface/320)
			all[0] = at(3, 0, 0, 0, 0); // the tint over the whole tab
			for (int s = 0; s < 25; s++) { // the 25 cells, three to a row from 3, 5 at a 28 px pitch
				all[1 + s * 8] = at(0, 3 + s % 3 * 62, 5 + s / 3 * 28, 60, 27);
			}
			Object[] hook = {544, 0x80000003};
			Component total = all[201] = at(4, 65, 231, 122, 27); // "Total Lvl: ..." beside Dungeoneering
			total.onStatTransmit = hook;
			all[202] = at(0, 0, 0, 0, 0); // the tooltip layer
			InterfaceList.components[320] = all;
			AcademySkills.loaded(320);
			Component[] now = InterfaceList.components[320];
			Component dungeoneering = now[1 + 24 * 8], bar = now[201], text = now[203];
			assertTrue("every row in the tab's 260 px", dungeoneering.y + dungeoneering.height <= 260);
			assertTrue("the bar is a black fill", bar.type == 3 && bar.filled && bar.color == 0);
			assertNull("the bar keeps no hook", bar.onStatTransmit);
			assertEquals("the bar is level with Dungeoneering, beside it", dungeoneering.y, bar.y);
			assertEquals("the total is drawn on the bar", bar.y, text.y);
			assertEquals(bar.width, text.width);
			assertSame("the total keeps its hook", hook, text.onStatTransmit);
			assertEquals((320 << 16) | 203, text.id);
			assertEquals(1, text.halign);
		} finally {
			InterfaceList.components = saved;
		}
	}
}
