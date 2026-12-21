package rt4;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The party panel's Guide Mode row explains itself while the mouse is anywhere on it. */
public class AcademyGuideModeTest {
	@Test
	public void theWholeRowIsHoveredWhileItIsDrawn() {
		Component label = new Component(); // the row's own layer is never drawn, only what is in it
		label.id = AcademyGuideMode.LABEL;
		label.createdComponentId = -1;
		AcademyGuideMode.drawn(label, 564, 405);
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
