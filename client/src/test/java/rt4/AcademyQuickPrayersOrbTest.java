package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AcademyQuickPrayersOrbTest {
	@Test
	public void theOrbKeepsTheFrame530sScriptPicked() {
		// 749 as decoded: the frame is 1206 until its onLoad script sets 1207, the number box on the left
		Component[] orb = new Component[6];
		for (int i = 0; i < orb.length; i++) {
			orb[i] = new Component();
		}
		orb[1].spriteId = 1206;
		Component[][] saved = InterfaceList.components;
		InterfaceList.components = new Component[1000][];
		try {
			InterfaceList.components[749] = orb;
			AcademyQuickPrayers.loaded(749);
			orb[1].spriteId = 1207; // the onLoad script ran
			VarpDomain.varp[AcademyQuickPrayers.VARP_STATE] = 1; // the world handles quick-prayers; they are off
			AcademyQuickPrayers.update();
			assertEquals(1207, orb[1].spriteId);
		} finally {
			InterfaceList.components = saved;
			VarpDomain.varp[AcademyQuickPrayers.VARP_STATE] = 0;
		}
	}
}
