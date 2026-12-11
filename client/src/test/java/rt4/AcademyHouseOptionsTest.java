package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyHouseOptionsTest {
	private static final short WALK = 23, OP1 = 42, OP2 = 50, OP5 = 1001, EXAMINE = 1004;

	@Test
	public void anUnbuiltHotspotsBuildBecomesTheLeftClick() {
		// the menu as sorted, the left click last: op5 Build sits under Walk here
		String[] ops = {"Examine", "Build", "Walk here"};
		short[] actions = {EXAMINE, OP5, WALK};
		long[] keys = {7, 7, 0};
		assertEquals(1, AcademyHouseOptions.firstOption(ops, actions, keys, 3));
	}

	@Test
	public void builtFurnitureGetsRemoveBeforeItsOwnFirstOption() {
		String[] ops = {"Examine", "Remove", "Walk here", "Sit-on"};
		short[] actions = {EXAMINE, OP5, WALK, OP1};
		long[] keys = {9, 9, 0, 9};
		assertEquals(1, AcademyHouseOptions.firstOption(ops, actions, keys, 4));
	}

	@Test
	public void onlyTheTopmostLocsOptionsAreConsidered() {
		// a chair (key 9) on top, a hotspot (key 7) under it: the chair's Remove, not the hotspot's Build
		String[] ops = {"Build", "Remove", "Sit-on"};
		short[] actions = {OP5, OP5, OP1};
		long[] keys = {7, 9, 9};
		assertEquals(1, AcademyHouseOptions.firstOption(ops, actions, keys, 3));
		// a loc with neither keeps its own left click
		assertEquals(-1, AcademyHouseOptions.firstOption(new String[] {"Examine", "Open"}, new short[] {EXAMINE, OP2}, new long[] {3, 3}, 2));
		// already the left click: nothing to move
		assertEquals(-1, AcademyHouseOptions.firstOption(new String[] {"Examine", "Build"}, new short[] {EXAMINE, OP5}, new long[] {7, 7}, 2));
	}

	@Test
	public void theChosenSettingsArePressedIn() {
		int v = AcademyHouseOptions.HANDLED | AcademyHouseOptions.BUILD | (2 << AcademyHouseOptions.DOORS_SHIFT);
		assertTrue(AcademyHouseOptions.pressed(AcademyHouseOptions.BUILD_ON, v));
		assertFalse(AcademyHouseOptions.pressed(AcademyHouseOptions.BUILD_OFF, v));
		assertTrue("Teleport inside off", AcademyHouseOptions.pressed(AcademyHouseOptions.TELEPORT_OFF, v));
		assertTrue("doors off", AcademyHouseOptions.pressed(AcademyHouseOptions.DOORS_CLOSED + 2, v));
		assertFalse(AcademyHouseOptions.pressed(AcademyHouseOptions.DOORS_CLOSED, v));
	}
}
