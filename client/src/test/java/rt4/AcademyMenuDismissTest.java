package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

public class AcademyMenuDismissTest {
	@Test
	public void dismissShowsOnlyOnThePlayersOwnEvent() {
		JagString[] ops = {JagString.of("Talk-to"), null, null, null, null};
		int saved = VarpDomain.varp[AcademyMenu.EVENT_VARP];
		try {
			VarpDomain.varp[AcademyMenu.EVENT_VARP] = 0;
			assertSame(ops, AcademyMenu.npcOps(ops, 0));
			assertSame(ops, AcademyMenu.npcOps(ops, 41));
			VarpDomain.varp[AcademyMenu.EVENT_VARP] = 41;
			assertSame(ops, AcademyMenu.npcOps(ops, 40)); // another npc
			assertEquals("Dismiss", AcademyMenu.npcOps(ops, 41)[AcademyMenu.DISMISS].toString());
			assertEquals("Talk-to", AcademyMenu.npcOps(ops, 41)[0].toString());
			assertNull(ops[AcademyMenu.DISMISS]); // the type's own options are shared
			assertEquals("Talk-to", AcademyMenu.npcOps(new JagString[5], 41)[0].toString()); // Evil Bob
			assertEquals("Dismiss", AcademyMenu.npcOps(null, 41)[AcademyMenu.DISMISS].toString());
		} finally {
			VarpDomain.varp[AcademyMenu.EVENT_VARP] = saved;
		}
	}
}
