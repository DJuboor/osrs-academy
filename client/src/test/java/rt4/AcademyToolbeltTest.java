package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyToolbeltTest {
	// the world's 387:INFO (the server's ToolbeltInterface.info)
	private static final String WORLD = "Toolbelt;3 of 3 unlocked;Toolbelt^60 points or 60k coins~Farming^90 points or 90k coins~Master gardener's toolbelt^120 points or 120k coins|"
		+ "Slayer belt;<col=ff0000>Locked</col>;Slayer belt^100 points or 100k coins~Stocked^150 points or 150k coins|Keeps your tools.|Unlock them from a Slayer master.";

	@Test
	public void theButtonsHoverIsOsrsShortToolbeltOnceABeltIsUnlocked() {
		assertEquals("Toolbelt", AcademyToolbelt.info(WORLD, false, new int[] {3, 0}));
	}

	@Test
	public void whileLockedTheHoverListsThePricesAndAnOwnedTierIsNeverRed() {
		String locked = AcademyToolbelt.info(WORLD, true, new int[] {0, 0});
		assertTrue(locked.contains("Toolbelt: <col=ff0000>60 points or 60k coins"));
		assertTrue(locked.contains("Unlock them from a Slayer master."));
		String owned = AcademyToolbelt.info(WORLD, true, new int[] {1, 0});
		assertFalse(owned.contains("<col=ff0000>60 points"));
		assertTrue(owned.contains(" Farming: <col=ff0000>90 points"));
	}

	private static void openPanel(boolean open) {
		InterfaceList.openInterfaces = new HashTable(8);
		if (open) {
			ComponentPointer p = new ComponentPointer();
			p.interfaceId = AcademyToolbelt.PANEL;
			p.type = 1;
			InterfaceList.openInterfaces.put(p, (long) 746 << 16 | 87); // the inventory's tab
		}
	}

	@Test
	public void theListTakesTheWheelWhereItIsDrawn() {
		Component[][] saved = InterfaceList.components;
		try {
			InterfaceList.components = new Component[800][];
			InterfaceList.components[AcademyToolbelt.PANEL] = new Component[0];
			AcademyToolbelt.loaded(AcademyToolbelt.PANEL);
			AcademyOsrsUi.tick();
			int x = 550, y = 205; // the panel's corner on screen
			Component root = InterfaceList.components[AcademyToolbelt.PANEL][AcademyToolbelt.START];
			for (Component c : InterfaceList.components[AcademyToolbelt.PANEL]) {
				if (c != null && c.overlayer == root.id) { // as the software renderer reports them: a tiled sprite a tile (88 by 60) past its corner
					AcademyToolbelt.drawn(c, x + c.x + (c.spriteTiling ? 88 : 0), y + c.y + (c.spriteTiling ? 60 : 0));
				}
			}
			assertTrue("the list's top left", AcademyToolbelt.overList(x + 10, y + 30));
			assertFalse("the title above it", AcademyToolbelt.overList(x + 10, y + 5));
			Mouse.lastMouseX = x + 10;
			Mouse.lastMouseY = y + 30;
			MouseWheel.wheelRotation = 1;
			AcademyToolbelt.scroll = 0;
			AcademyToolbelt.click();
			assertEquals("a notch scrolls a row", AcademyToolbelt.ROW, AcademyToolbelt.scroll);
		} finally {
			MouseWheel.wheelRotation = 0;
			AcademyZoom.consumed = false;
			InterfaceList.components = saved;
		}
	}

	@Test
	public void theCloseXSitsOverTheScrollbarTheArrowsSize() {
		Component[][] saved = InterfaceList.components;
		try {
			InterfaceList.components = new Component[800][];
			InterfaceList.components[AcademyToolbelt.PANEL] = new Component[0];
			AcademyToolbelt.loaded(AcademyToolbelt.PANEL);
			Component x = AcademyToolbelt.closeFace, hit = InterfaceList.components[AcademyToolbelt.PANEL][AcademyToolbelt.CLOSE], up = AcademyToolbelt.bar[4];
			for (Component c : new Component[] {x, hit}) {
				assertEquals("in the scrollbar's column", up.x, c.x);
				assertEquals("as wide as its arrows", up.width, c.width);
				assertEquals("as tall as its arrows", up.height, c.height);
				assertTrue("above the scrollbar, not over it", c.y + c.height <= up.y);
			}
			assertEquals("flush with the panel's right edge", AcademyToolbelt.W, x.x + x.width);
		} finally {
			InterfaceList.components = saved;
		}
	}

	/** A tool not on the belt said nothing on hover. Its Examine names it. */
	@Test
	public void aToolNotOnTheBeltStillNamesItselfOnHover() {
		assertArrayEquals(new String[] {null, null, null, "Examine"}, AcademyToolbelt.ops(0));
		assertArrayEquals("a locked tier's too", new String[] {null, null, null, "Examine"}, AcademyToolbelt.ops(2));
		assertArrayEquals(new String[] {"Dig", "Take", "Use", "Examine"}, AcademyToolbelt.ops(1 | 4 | 8));
		assertArrayEquals(new String[] {null, "Take", null, "Examine"}, AcademyToolbelt.ops(1));
	}

	@Test
	public void escClosesTheOpenPanel() {
		HashTable saved = InterfaceList.openInterfaces;
		Component[][] savedComponents = InterfaceList.components;
		try {
			InterfaceList.components = new Component[800][]; // the panel not loaded: no Close to send
			openPanel(false);
			assertFalse(AcademyToolbelt.open());
			openPanel(true);
			assertTrue(AcademyToolbelt.open());
			InterfaceList.keyCodes[0] = 13; // Esc
			InterfaceList.keyChars[0] = 0;
			InterfaceList.keyQueueSize = 1;
			AcademyChat.filterKeys();
			assertEquals("Esc went to the panel's Close, not on to the client", 0, InterfaceList.keyQueueSize);
		} finally {
			InterfaceList.openInterfaces = saved;
			InterfaceList.components = savedComponents;
		}
	}
}
