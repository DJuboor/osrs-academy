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

	/** The menu as the client builds it over an npc: the tile it stands on, then its index (MiniMenu.addEntries). */
	@Test
	public void theMenuOverEvilBobHasBothForHisOwnPlayer() {
		NpcType bob = new NpcType();
		bob.name = JagString.of("Evil Bob");
		bob.combatLevel = 0;
		int saved = VarpDomain.varp[AcademyMenu.EVENT_VARP], size = MiniMenu.size;
		try {
			VarpDomain.varp[AcademyMenu.EVENT_VARP] = 1234;
			assertEquals("[Dismiss, Talk-to, Examine]", over(bob, 52, 1234));
			assertEquals("[Examine]", over(bob, 52, 1235)); // someone else's
			assertEquals("[Examine]", over(bob, 1234, 52)); // a tile is no index
		} finally {
			VarpDomain.varp[AcademyMenu.EVENT_VARP] = saved;
			MiniMenu.size = size;
		}
	}

	private static String over(NpcType type, int tileX, int index) {
		MiniMenu.size = 0;
		MiniMenu.addNpcEntries(type, tileX, index, 50);
		java.util.List<String> ops = new java.util.ArrayList<>();
		for (int i = 0; i < MiniMenu.size; i++) {
			assertEquals(index, MiniMenu.keys[i]);
			ops.add(MiniMenu.ops[i].toString());
		}
		return ops.toString();
	}
}
