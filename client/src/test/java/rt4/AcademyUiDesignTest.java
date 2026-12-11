package rt4;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyUiDesignTest {
	@Test
	public void theCharacterDesignWindowLosesFixedModesBlackBackdrop() {
		// 771: the layer (0), the black box the size of fixed mode's game view (1), the window's frame (2)
		Component[] design = new Component[3];
		for (int i = 0; i < design.length; i++) {
			design[i] = new Component();
		}
		design[1].type = 3;
		design[2].type = 5;
		Component[][] saved = InterfaceList.components;
		InterfaceList.components = new Component[1000][];
		try {
			InterfaceList.components[771] = design;
			AcademyUi.loaded(771);
			assertTrue(design[1].hidden);
			assertFalse(design[2].hidden);
		} finally {
			InterfaceList.components = saved;
		}
	}
}
