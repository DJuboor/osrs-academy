package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AcademyMenuRunOrbTest {
	@Test
	public void theRunOrbSaysToggleRun() {
		int size = MiniMenu.size;
		JagString[] ops = MiniMenu.ops.clone();
		try {
			MiniMenu.size = 3;
			MiniMenu.ops[0] = JagString.of("Cancel");
			MiniMenu.ops[1] = JagString.of("Turn run mode off");
			MiniMenu.ops[2] = JagString.of("Turn run mode on");
			AcademyMenu.renameRunOrb();
			assertEquals("Cancel", MiniMenu.ops[0].toString());
			assertEquals("Toggle Run", MiniMenu.ops[1].toString());
			assertEquals("Toggle Run", MiniMenu.ops[2].toString());
		} finally {
			MiniMenu.size = size;
			System.arraycopy(ops, 0, MiniMenu.ops, 0, ops.length);
		}
	}
}
