package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

/** The compass's right-click menu (AcademyCompass): each Look op turns the camera to face its direction. */
public class AcademyCompassTest {
	private final double yawTarget = Camera.yawTarget;
	private final int menuSize = MiniMenu.size, mouseX = ScriptRunner.interfaceMouseX, mouseY = ScriptRunner.interfaceMouseY;

	@After
	public void restore() {
		Camera.yawTarget = yawTarget;
		MiniMenu.size = menuSize;
		ScriptRunner.interfaceMouseX = mouseX;
		ScriptRunner.interfaceMouseY = mouseY;
	}

	@Test
	public void eachLookFacesItsDirection() {
		// the game's angles, as the minimap turns by them (MiniMap: 512 puts West up): North 0, West 512, South 1024, East 1536
		String[] ops = {"Look North", "Look East", "Look South", "Look West"};
		int[] yaws = {0, 1536, 1024, 512};
		ScriptRunner.interfaceMouseX = 10;
		ScriptRunner.interfaceMouseY = 10;
		for (int k = 0; k < ops.length; k++) {
			MiniMenu.size = 0;
			AcademyCompass.drawn(0, 0, 20, 20);
			MiniMenu.sort();
			assertEquals("the menu's order, North on top", ops[k], MiniMenu.getOp(MiniMenu.size - 1 - k).toString());
			Camera.yawTarget = 300;
			assertTrue(AcademyCompass.doAction(MiniMenu.size - 1 - k));
			assertEquals(ops[k], yaws[k], (int) Camera.yawTarget);
		}
	}
}
