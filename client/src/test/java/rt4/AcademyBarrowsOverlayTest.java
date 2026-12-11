package rt4;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyBarrowsOverlayTest {
	/** 530's kill count sat under the Status Bars; the Barrows panel shows it instead. */
	@Test
	public void theKillCountIsHiddenWhileThePanelShowsItAndBackWhenItIsOff() {
		Component[][] saved = InterfaceList.components;
		boolean savedPanel = AcademyBarrowsOverlay.panel;
		try {
			InterfaceList.components = new Component[30][];
			Component count = new Component();
			Component head = new Component();
			InterfaceList.components[24] = new Component[] {count, head};
			AcademyBarrowsOverlay.panel = true;
			AcademyBarrowsOverlay.update();
			assertTrue(count.hidden);
			assertFalse(head.hidden); // the drain heads stay
			AcademyBarrowsOverlay.panel = false;
			AcademyBarrowsOverlay.update();
			assertFalse(count.hidden);
		} finally {
			InterfaceList.components = saved;
			AcademyBarrowsOverlay.panel = savedPanel;
		}
	}
}
