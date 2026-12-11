package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyBarrowsTeleportTest {
	@Test
	public void ghorrocksScriptBecomesBarrowsTeleports() {
		// Ghorrock Teleport's spell script as the cache has it (193:27)
		Object[] ghorrock = {6, 0x80000003, 193 << 16 | 35, 348, 398, 96, JagString.of("Ghorrock Teleport"), JagString.of("A teleportation spell"), 563, 2, 555, 8, -1, 0, -1, 0};
		Object[] s = AcademyBarrowsTeleport.script(ghorrock);
		assertNotSame(ghorrock, s);
		assertEquals("its hooks: the script, itself, the tooltip layer", java.util.Arrays.asList(6, 0x80000003, 193 << 16 | 35), java.util.Arrays.asList(s[0], s[1], s[2]));
		assertEquals(AcademyBarrowsTeleport.ACTIVE, s[3]);
		assertEquals(AcademyBarrowsTeleport.INACTIVE, s[4]);
		assertEquals(83, s[5]);
		assertEquals("Barrows Teleport", String.valueOf(s[6]));
		assertEquals(java.util.Arrays.asList(563, 2, 566, 2, 565, 1, -1, 0), java.util.Arrays.asList(s).subList(8, 16));
		assertEquals("filed as a teleport", AcademySpellFilter.TELEPORT, AcademySpellFilter.type(String.valueOf(s[6]), 0, false));
	}

	/** The cell 530's layout script (2059) gives the [i]th spell of the Ancient book: struct 505's grid. */
	private static int[] cell(int i) {
		return new int[] {19 + i % 4 * (24 + 18), 19 + i / 4 * (24 + 4)};
	}

	/** The Ancient book's components in 530's level order (enum 2185) and teleports-first order (enums 2187, 2186). */
	private static final int[] BY_LEVEL = {28, 8, 12, 20, 4, 0, 21, 16, 10, 14, 22, 6, 2, 23, 18, 9, 13, 24, 5, 1, 25, 17, 11, 15, 26, 7, 3, 27, 19};
	private static final int[] TELEPORTS_FIRST = {28, 20, 21, 22, 23, 24, 25, 26, 27, 8, 12, 4, 0, 16, 10, 14, 6, 2, 18, 9, 13, 5, 1, 17, 11, 15, 7, 3, 19};
	private static final int ICE_BLITZ = 1, DAREEYAK = 24;

	/** The book's spells by component (0-27, home 28, then Barrows Teleport, 38), each where 530's script puts it in [flow]. */
	private static int[][] placed(int[] flow) {
		Object[] args = AcademyBarrowsTeleport.script(new Object[] {6, 0, 0, 348, 398, 96, JagString.of("Ghorrock Teleport"), JagString.of(""), 563, 2, 555, 8, -1, 0, -1, 0});
		AcademySpellFilter.Spell[] book = new AcademySpellFilter.Spell[30];
		int[][] naturals = new int[30][];
		for (int i = 0; i < 30; i++) {
			book[i] = new AcademySpellFilter.Spell(i < 29 ? i : AcademyBarrowsTeleport.BUTTON, args, 0, false);
		}
		for (int k = 0; k < flow.length; k++) {
			naturals[flow[k]] = cell(k);
		}
		naturals[29] = new int[] {64, 204}; // anywhere: the cache's place, which the script doesn't move
		AcademyBarrowsTeleport.place(book, naturals);
		return naturals;
	}

	@Test
	public void itTakesItsLevelsCellAndTheLaterSpellsMoveOneOn() {
		int[][] at = placed(BY_LEVEL);
		int carrallangar = 20; // its cell in the level order
		assertArrayEquals("between Ice Blitz (82) and Carrallangar (84)", cell(carrallangar), at[29]);
		assertArrayEquals("Ice Blitz keeps its cell", cell(carrallangar - 1), at[ICE_BLITZ]);
		for (int k = carrallangar; k < BY_LEVEL.length; k++) {
			assertArrayEquals("one cell on: " + BY_LEVEL[k], cell(k + 1), at[BY_LEVEL[k]]);
		}
		for (int k = 0; k < carrallangar; k++) {
			assertArrayEquals(cell(k), at[BY_LEVEL[k]]);
		}

		at = placed(TELEPORTS_FIRST);
		assertArrayEquals("teleports first: after Dareeyak (78)", cell(6), at[29]);
		assertArrayEquals(cell(5), at[DAREEYAK]);
		assertArrayEquals("the last spell one cell on", cell(29), at[19]);
	}

	@Test
	public void theFiltersSpreadItWithTheOtherSpells() {
		// the filters take it as a spell (530's spell script, 6, on load), and repack it with the rest when one is hidden
		Object[] args = AcademyBarrowsTeleport.script(new Object[] {6, 0, 0, 348, 398, 96, JagString.of(""), JagString.of(""), 563, 2, 555, 8, -1, 0, -1, 0});
		assertTrue(args.length >= 16 && Integer.valueOf(6).equals(args[0]));
		int[][] slots = new int[30][];
		boolean[] keep = new boolean[30];
		for (int i = 0; i < 30; i++) {
			slots[i] = cell(i);
			keep[i] = i != 3;
		}
		int[][] to = AcademySpellFilter.spread(slots, keep, 24, 24, 237);
		assertNotNull("kept and moved like the rest", to[29]);
		assertTrue("still the last in the book's order", AcademySpellFilter.compare(to[29], to[28]) > 0);
	}
}
