package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyJewelleryBoxTest {
	@Test
	public void shortcutNeedsAPreviousDestination() {
		Component[][] saved = InterfaceList.components;
		try {
			ObjType ring = new ObjType();
			ring.name = JagString.of("Ring of duelling(8)");
			ObjTypeList.types.put(ring, 999999);
			InterfaceList.components = new Component[1000][];
			InterfaceList.components[AcademyJewelleryBox.IFACE] = new Component[0];
			AcademyJewelleryBox.loaded(AcademyJewelleryBox.IFACE);
			Component hit = InterfaceList.components[AcademyJewelleryBox.IFACE][AcademyJewelleryBox.LAST];
			String data = "Fancy Jewellery Box#999999~1~Warriors' Guild|999999~1~A|999999~1~B|999999~1~C|999999~0~D|999999~0~E";
			AcademyJewelleryBox.layout(data);
			assertTrue(hit.hidden);
			AcademyJewelleryBox.layout(data + "|Warriors' Guild");
			assertTrue(!hit.hidden);
			assertEquals("Teleport to Warriors' Guild", hit.ops[0].toString());
		} finally {
			ObjTypeList.types.remove(999999);
			InterfaceList.components = saved;
		}
	}

	@Test
	public void piecesAreNamedAsOsrsAndTheirPlacesFitTheirPanel() {
		assertEquals("Ring of<br>duelling", AcademyJewelleryBox.pieceName("Ring of duelling(8)"));
		assertEquals("Amulet of<br>glory", AcademyJewelleryBox.pieceName("Amulet of glory(4)"));
		assertEquals("Ring of<br>wealth", AcademyJewelleryBox.pieceName("Ring of wealth"));
		for (int n = 1; n <= 7; n++) {
			assertTrue(n + " places start inside the panel", AcademyJewelleryBox.lineY(0, n) >= 2);
			assertTrue(n + " places end inside the panel", AcademyJewelleryBox.lineY(n - 1, n) + 14 <= 83);
		}
		assertEquals("OSRS's three places 25 apart", 25, AcademyJewelleryBox.lineY(1, 3) - AcademyJewelleryBox.lineY(0, 3));
	}
}
