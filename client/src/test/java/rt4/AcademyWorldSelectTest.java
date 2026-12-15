package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** The title screen's world select (AcademyWorldSelect) and what it says of the account's AIs (AcademyAgents). */
public class AcademyWorldSelectTest {
	private static AcademyHop.HopWorld world(int id, int number, String activity, int players, int flags) {
		AcademyHop.HopWorld w = new AcademyHop.HopWorld(id, flags | number << AcademyHop.NUMBER_SHIFT, activity, activity, "h");
		w.players = players;
		return w;
	}

	private static List<Integer> numbers(List<AcademyHop.HopWorld> list) {
		List<Integer> out = new ArrayList<>();
		list.forEach(w -> out.add(w.number));
		return out;
	}

	/** The worlds the player may pick (the unlisted dev world only when it is this one), sorted by any column either way. */
	@Test
	public void theListSortsByEachColumn() {
		List<AcademyHop.HopWorld> all = Arrays.asList(world(6, 2, "Express", 40, AcademyHop.FLAG_MEMBERS), world(5, 1, "Normal", 12, AcademyHop.FLAG_MEMBERS),
			world(8, 3, "Quest", 90, AcademyHop.FLAG_MEMBERS | AcademyHop.FLAG_QUESTING), world(7, 7, "Dev", 1, AcademyHop.FLAG_UNLISTED));
		assertEquals(Arrays.asList(1, 2, 3), numbers(AcademyWorldSelect.listed(all, 6, AcademyWorldSelect.WORLD, true)));
		assertEquals(Arrays.asList(1, 2, 3, 7), numbers(AcademyWorldSelect.listed(all, 7, AcademyWorldSelect.WORLD, true)));
		assertEquals(Arrays.asList(3, 2, 1), numbers(AcademyWorldSelect.listed(all, 6, AcademyWorldSelect.PLAYERS, false)));
		assertEquals("by type: members, then the speedrun world", Arrays.asList(1, 2, 3), numbers(AcademyWorldSelect.listed(all, 6, AcademyWorldSelect.TYPE, true)));
		assertEquals(Arrays.asList(3, 1, 2), numbers(AcademyWorldSelect.listed(all, 6, AcademyWorldSelect.TYPE, false)));

		AcademyWorldSelect.sortBy = AcademyWorldSelect.WORLD;
		AcademyWorldSelect.ascending = true;
		AcademyWorldSelect.sortClick(AcademyWorldSelect.PLAYERS);
		assertFalse("players sort busiest first", AcademyWorldSelect.ascending);
		AcademyWorldSelect.sortClick(AcademyWorldSelect.PLAYERS);
		assertTrue("a second click turns it round", AcademyWorldSelect.ascending);
	}

	/** Each world's pill is OSRS's colour for its type: members gold, the speedrun world teal, the test worlds purple. */
	@Test
	public void pillsTakeOsrsTypeColours() {
		assertEquals(AcademyWorldSelect.MEMBERS, AcademyWorldSelect.type(world(6, 2, "Express", 1, AcademyHop.FLAG_MEMBERS)));
		assertEquals(AcademyWorldSelect.FREE, AcademyWorldSelect.type(world(6, 2, "Express", 1, 0)));
		assertEquals(AcademyWorldSelect.SPEEDRUN, AcademyWorldSelect.type(world(8, 3, "Quest", 1, AcademyHop.FLAG_MEMBERS | AcademyHop.FLAG_QUESTING)));
		assertEquals(AcademyWorldSelect.BETA, AcademyWorldSelect.type(world(9, 4, "Beta", 1, AcademyHop.FLAG_MEMBERS)));
		assertEquals(AcademyWorldSelect.BETA, AcademyWorldSelect.type(world(7, 5, "Testing", 1, AcademyHop.FLAG_UNLISTED)));
	}

	/** OSRS's grid: five worlds one centred column, forty in two columns of twenty, OSRS's 88-wide pills its seven of 24. */
	@Test
	public void theGridIsOsrssForTheCount() {
		int[] five = AcademyWorldSelect.grid(5);
		assertEquals(1, five[0]);
		assertEquals(5, five[1]);
		assertEquals("centred across", (AcademyWorldSelect.AREA_W - AcademyWorldSelect.PILL_W) / 2, AcademyWorldSelect.pillX(0, five));
		int[] forty = AcademyWorldSelect.grid(40);
		assertEquals(2, forty[0]);
		assertEquals(20, forty[1]);
		assertEquals("columns fill top to bottom", AcademyWorldSelect.pillX(0, forty), AcademyWorldSelect.pillX(19, forty));
		assertEquals(AcademyWorldSelect.pillX(0, forty) + AcademyWorldSelect.PILL_W + forty[2], AcademyWorldSelect.pillX(20, forty));
		assertTrue("the list fits the frame", AcademyWorldSelect.pillY(19, forty) + AcademyWorldSelect.PILL_H <= AcademyWorldSelect.H);

		int x = AcademyWorldSelect.pillX(1, five) + 50, y = AcademyWorldSelect.pillY(1, five) + 5;
		assertEquals(1, AcademyWorldSelect.pillAt(x, y, 5));
		assertFalse(AcademyWorldSelect.onStar(1, x, y, 5));
		assertTrue(AcademyWorldSelect.onStar(1, AcademyWorldSelect.pillX(1, five) + AcademyWorldSelect.PILL_W - 10, y, 5));
		assertEquals(AcademyWorldSelect.PLAYERS, AcademyWorldSelect.headerAt(AcademyWorldSelect.HEAD_X[1] + 40, 10));
		assertEquals("its arrows sort it too", AcademyWorldSelect.TYPE, AcademyWorldSelect.headerAt(AcademyWorldSelect.HEAD_X[3] + 5, 10));
		assertEquals(-1, AcademyWorldSelect.headerAt(AcademyWorldSelect.HEAD_X[1] + 5, 40));
	}

	/** A pill is OSRS's sprite drawn longer: both ends kept, the well's column repeated between. */
	@Test
	public void aPillStretchesItsWell() {
		int[] src = {1, 2, 3, 4, 5};
		assertArrayEquals(new int[] {1, 2, 3, 3, 3, 4, 5}, AcademyWorldSelect.stretch(src, 5, 1, 7, 2, 2));
	}

	private static AcademyAgents.Char ch(String name, String world, int id, String status, String agent) {
		AcademyAgents.Char c = new AcademyAgents.Char();
		c.name = name;
		c.worldName = world;
		c.character = name + "@" + world.toLowerCase();
		c.worldId = id;
		c.number = id;
		c.status = status;
		c.agent = agent;
		return c;
	}

	private static AcademyAgents.View view(List<AcademyAgents.Char> own, List<AcademyAgents.Char> woody) {
		AcademyAgents.View v = new AcademyAgents.View();
		v.own = own;
		AcademyAgents.Agent a = new AcademyAgents.Agent();
		a.name = "woody";
		a.characters = woody;
		v.agents = Arrays.asList(a);
		return v;
	}

	/** The title screen's line: the character about to log in when an AI plays it, else the one AI, else how many and where. */
	@Test
	public void theTitleSaysWhatTheAccountsAisAreDoing() {
		AcademyAgents.View v = view(Arrays.asList(ch("kestrel", "Express", 6, "offline", null), ch("kestrel", "Quest", 8, "running", null)),
			Arrays.asList(ch("woody", "Express", 6, "running", "woody")));
		assertEquals("Your AI is playing Kestrel on Quest (world 8)", AcademyAgents.summary(v, "kestrel"));
		assertEquals(8, AcademyAgents.aiPlays(v, "kestrel").worldId);
		assertEquals("2 agents running: Quest, Express", AcademyAgents.summary(v, "bramble"));
		assertNull(AcademyAgents.aiPlays(v, "bramble"));

		AcademyAgents.View one = view(Arrays.asList(ch("kestrel", "Express", 6, "online", null)), Arrays.asList(ch("woody", "Quest", 8, "paused", "woody")));
		assertEquals("Agent woody has paused Woody on Quest (world 8)", AcademyAgents.summary(one, "kestrel"));
		assertNull("the person playing is no AI", AcademyAgents.aiPlays(one, "kestrel"));

		AcademyAgents.View none = view(Arrays.asList(ch("kestrel", "Express", 6, "online", null)), new ArrayList<>());
		assertNull("no AI plays: nothing said", AcademyAgents.summary(none, "kestrel"));
		assertNull("no remembered account: nothing", AcademyAgents.summary(null, "kestrel"));
	}

	/** On a canvas wider than the list's frame, Cancel stands at the bar's right end, where a click on it shuts the list. */
	@Test
	public void cancelStandsAtTheRightEndOfAWideCanvas() {
		try {
			AcademyWorldSelect.right = 300;
			AcademyWorldSelect.open = true;
			assertEquals(0, AcademyWorldSelect.click(AcademyWorldSelect.CANCEL_X + 5, AcademyWorldSelect.CANCEL_Y + 2));
			assertTrue("the frame's own Cancel place is the bar now", AcademyWorldSelect.open);
			AcademyWorldSelect.click(AcademyWorldSelect.CANCEL_X + 300 + 5, AcademyWorldSelect.CANCEL_Y + 2);
			assertFalse(AcademyWorldSelect.open);
		} finally {
			AcademyWorldSelect.right = 0;
			AcademyWorldSelect.open = false;
		}
	}
}
