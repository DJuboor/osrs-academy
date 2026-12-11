package rt4;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.Test;

public class AcademyLogoutTest {
	private static AcademyHop.HopWorld world(int id, int flags, int players, String activity) {
		AcademyHop.HopWorld w = new AcademyHop.HopWorld(id, flags, "w" + id, activity, "192.0.2.11");
		w.players = players;
		return w;
	}

	private static List<Integer> ids(List<AcademyHop.HopWorld> worlds) {
		return worlds.stream().map(w -> w.id).collect(Collectors.toList());
	}

	@Test
	public void theSwitcherListsTheListedWorldsAndTheCurrentOneInTheChosenOrder() {
		List<AcademyHop.HopWorld> worlds = Arrays.asList(world(8, 0, 5, "New content."), world(6, AcademyHop.FLAG_MEMBERS, 40, "The academy world."),
			world(7, AcademyHop.FLAG_MEMBERS | AcademyHop.FLAG_UNLISTED, 2, ""), world(9, AcademyHop.FLAG_UNLISTED, 0, ""));
		assertEquals("by world; an unlisted world only when it is the current one", Arrays.asList(6, 7, 8), ids(AcademyLogout.sorted(worlds, 7, AcademyLogout.SORT_WORLD, false)));
		assertEquals("by players, most first", Arrays.asList(6, 8), ids(AcademyLogout.sorted(worlds, 6, AcademyLogout.SORT_PLAYERS, true)));
		assertEquals("members first, then by world", Arrays.asList(6, 7, 8), ids(AcademyLogout.sorted(worlds, 7, AcademyLogout.SORT_STAR, false)));
		assertEquals("no activity sorts as \"-\"", Arrays.asList(7, 8, 6), ids(AcademyLogout.sorted(worlds, 7, AcademyLogout.SORT_ACTIVITY, false)));
	}
}
