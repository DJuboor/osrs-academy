package rt4;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The party panel's Guide Mode row explains itself while the mouse is anywhere on it. */
public class AcademyGuideModeTest {
	@Test
	public void theWholeRowIsHoveredWhileItIsDrawn() {
		Component row = new Component();
		row.id = AcademyGuideMode.ROW;
		row.createdComponentId = -1;
		row.width = 190;
		row.height = 29;
		AcademyGuideMode.drawn(row, 560, 400);
		assertTrue("its label", AcademyGuideMode.hovered(565, 410));
		assertTrue("its box", AcademyGuideMode.hovered(725, 410));
		assertFalse("the row under it", AcademyGuideMode.hovered(565, 430));
		int loop = client.loop;
		client.loop += 2;
		try {
			assertFalse("the panel closed", AcademyGuideMode.hovered(565, 410));
		} finally {
			client.loop = loop;
		}
	}
}
