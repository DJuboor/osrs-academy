package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.Test;

/** The Fleet view's Command page: its groups, what needs the player, the box and the map's arithmetic. */
public class AcademyFleetCommandTest {
	private static AcademyFleetCommand.Char c(String name, String skill, String need) {
		AcademyFleetCommand.Char c = new AcademyFleetCommand.Char();
		c.name = name;
		c.skill = skill;
		c.need = need;
		c.here = c.ai = true;
		c.place = "Varrock";
		return c;
	}

	private static AcademyFleetCommand.Saved s(String name, String... who) {
		AcademyFleetCommand.Saved s = new AcademyFleetCommand.Saved();
		s.name = name;
		s.characters = Arrays.asList(who);
		return s;
	}

	private static List<String> shown(List<AcademyFleetCommand.Group> groups) {
		return groups.stream().map(g -> g.name + g.characters.stream().map(c -> c.name).collect(Collectors.toList())).collect(Collectors.toList());
	}

	@Test
	public void groupsAreThePlayersOwnThenByWorkAndKeepTheirPlaces() {
		Map<String, String> trained = new HashMap<>();
		List<String> seen = new ArrayList<>();
		List<AcademyFleetCommand.Saved> saved = Collections.singletonList(s("Team", "dan", "gone"));
		assertEquals(Arrays.asList("Team[dan]", "Miners[ann, bob]", "Fighters[cat]", "Others[eve]"), shown(AcademyFleetCommand.groups(
			Arrays.asList(c("cat", "Attack", null), c("bob", "Mining", null), c("ann", "Mining", null), c("dan", "Mining", null), c("eve", null, null)), saved, trained, seen)));
		assertEquals("a pause between ores moves nobody, and a larger group does not jump ahead", Arrays.asList("Miners[ann, bob]", "Fighters[cat, dan, eve]"),
			shown(AcademyFleetCommand.groups(Arrays.asList(c("cat", null, null), c("bob", null, null), c("ann", "Mining", null), c("dan", "Magic", null), c("eve", "Ranged", null)),
				Collections.emptyList(), trained, seen)));
	}

	@Test
	public void regroupingMovesCharactersAndDropsAnEmptyGroup() {
		List<AcademyFleetCommand.Saved> now = AcademyFleetCommand.regroup(Arrays.asList(s("A", "ann", "bob"), s("B", "cat")), Arrays.asList("bob", "cat"), "a");
		assertEquals(1, now.size());
		assertEquals(Arrays.asList("ann", "bob", "cat"), now.get(0).characters);
		assertEquals("no name: in none", 0, AcademyFleetCommand.regroup(now, Arrays.asList("ann", "bob", "cat"), "").size());
	}

	@Test
	public void whatNeedsThePlayerIsGroupedByCauseTheMostUrgentFirst() {
		AcademyFleetCommand.Char idle = c("ann", null, "idle"), idle2 = c("bob", null, "idle"), ask = c("cat", null, "ask"), hurt = c("dan", null, "danger");
		idle.idleNow = 240;
		ask.question = "Sell the bars?";
		hurt.foe = "Dark wizard";
		hurt.hp = 18;
		hurt.maxHp = 99;
		List<AcademyFleetCommand.Cause> k = AcademyFleetCommand.causes(Arrays.asList(idle, c("eve", "Mining", null), ask, idle2, hurt));
		assertEquals(Arrays.asList("1 in danger", "1 has a question", "2 idle for 4m"), k.stream().map(x -> x.title).collect(Collectors.toList()));
		assertEquals(Arrays.asList("Retreat", "Answer", "Tell..."), k.stream().map(x -> x.button).collect(Collectors.toList()));
		assertEquals("Varrock", k.get(2).about);
		idle.hears = idle2.hears = false;
		idle.fault = idle2.fault = "Your bank is full.";
		AcademyFleetCommand.Cause stuck = AcademyFleetCommand.causes(Arrays.asList(idle, idle2)).get(0);
		assertEquals("a script reads no message: why it is stuck, and a look", Arrays.asList("Varrock. Your bank is full.", "Look"), Arrays.asList(stuck.about, stuck.button));
		assertEquals("18% health: Dark wizard", AcademyFleetCommand.line(hurt));
		assertEquals("No word from its AI yet", AcademyFleetCommand.line(c("eve", null, null)));
		assertArrayEquals(new int[] {1, 4}, AcademyFleetCommand.counts(Arrays.asList(idle, c("eve", "Mining", null), ask, idle2, hurt)));
	}

	@Test
	public void theBarSaysWhatAnOrderDid() {
		assertEquals("Sent 12", AcademyFleetCommand.answer("send", 12, Collections.emptyList()));
		assertEquals("Paused 5, 1 refused: no AI plays it now", AcademyFleetCommand.answer("pause", 5, Collections.singletonList("no AI plays it now")));
		assertEquals("1 refused: no AI plays it now", AcademyFleetCommand.answer("pause", 0, Collections.singletonList("no AI plays it now")));
	}

	@Test
	public void charactersOnOneTileAreAllSeenAndABoxTakesThemEitherWay() {
		List<int[]> at = AcademyFleetCommand.spread(Arrays.asList(new int[] {100, 100}, new int[] {100, 100}, new int[] {100, 100}, new int[] {300, 100}), 11);
		assertArrayEquals(new int[] {100, 100}, at.get(0));
		assertArrayEquals("alone, where it is", new int[] {300, 100}, at.get(3));
		for (int i = 0; i < 3; i++) {
			for (int k = 0; k < i; k++) {
				assertTrue(Math.max(Math.abs(at.get(i)[0] - at.get(k)[0]), Math.abs(at.get(i)[1] - at.get(k)[1])) >= 11);
			}
		}
		Map<String, int[]> dots = new LinkedHashMap<>();
		dots.put("in", at.get(0));
		dots.put("out", at.get(3));
		assertEquals(Collections.singletonList("in"), AcademyFleetCommand.inBox(dots, 150, 150, 50, 50));
	}

	@Test
	public void aClickOnTheMapIsTheTileDrawnThere() {
		int[] map = {6, 7, 981, 719};
		for (float z : new float[] {3F, 4F, 6F, 8F}) {
			for (int u : new int[] {1100, 1174, 1250}) {
				int[] p = AcademyFleetCommand.screen(map, 1174, 941, z, u, 941 + u - 1174);
				assertArrayEquals("zoom " + z, new int[] {u, 941 + u - 1174}, AcademyFleetCommand.unit(map, 1174, 941, z, p[0], p[1]));
			}
		}
	}

	@Test
	public void theMapGoesOutUntilAllOfItShows() {
		int i = AcademyFleetCommand.least(new int[] {0, 0, 981, 719}, 1856, 1536);
		float z = AcademyFleetCommand.ZOOMS[i];
		assertTrue("all of it", 1856 * z / 2 <= 981 && 1536 * z / 2 <= 719);
		assertTrue("and no further", 1536 * AcademyFleetCommand.ZOOMS[i + 1] / 2 > 719);
		assertEquals("a small window: as far as there is", 0, AcademyFleetCommand.least(new int[] {0, 0, 300, 200}, 1856, 1536));
	}

	@Test
	public void aPixelOfTheSmallerMapIsTheMeanOfItsTiles() {
		int[] from = {0x000000, 0x0000FE, 0x100000, 0x100000, 0x00FE00, 0x000000, 0x100000, 0x100000};
		assertArrayEquals(new int[] {0x003F3F, 0x100000}, AcademyFleetOverview.shrink(from, 4, 2, 2, 1));
	}
}
