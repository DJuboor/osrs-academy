package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyDungeonKeysTest {
	/**
	 * The world's party keys (1174) sat under the phone's buttons and could not be moved. The overlay
	 * shows the keys the world's slots show, in their order, and the world's box is hidden while it does.
	 */
	@Test
	public void theOverlayReadsTheWorldsKeysAndHidesItsBox() {
		Component[][] saved = InterfaceList.components;
		boolean savedPanel = AcademyDungeonKeys.panel;
		try {
			InterfaceList.components = new Component[AcademyDungeonKeys.IFACE + 1][];
			Component[] group = new Component[AcademyDungeonKeys.SLOT + AcademyDungeonKeys.SLOTS];
			for (int i = 0; i < group.length; i++) {
				group[i] = new Component();
				group[i].hidden = i >= AcademyDungeonKeys.SLOT;
			}
			InterfaceList.components[AcademyDungeonKeys.IFACE] = group;
			assertArrayEquals("none held", new int[0], AcademyDungeonKeys.keys());
			show(group, 0, 18213); // DungeonKeyBag: slot i shows the party's i-th key
			show(group, 1, 18247);
			show(group, 4, 18211);
			assertArrayEquals(new int[] {18213, 18247, 18211}, AcademyDungeonKeys.keys());

			AcademyDungeonKeys.panel = true;
			AcademyDungeonKeys.update();
			assertTrue(group[AcademyDungeonKeys.LAYER].hidden);
			AcademyDungeonKeys.panel = false; // the plugin off: the world's box again
			AcademyDungeonKeys.update();
			assertFalse(group[AcademyDungeonKeys.LAYER].hidden);
		} finally {
			InterfaceList.components = saved;
			AcademyDungeonKeys.panel = savedPanel;
		}
	}

	private static void show(Component[] group, int slot, int item) {
		group[AcademyDungeonKeys.SLOT + slot].hidden = false;
		group[AcademyDungeonKeys.SLOT + slot].objId = item;
	}
}
