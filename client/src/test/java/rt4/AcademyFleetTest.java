package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The Fleet view's arithmetic: its tiles in the world map's area, a dot's place in a tile, the bar's count; where it
 *  opens and whose feed it reads. */
public class AcademyFleetTest {
	/** The world map's area in the 993x768 window: 981x719 at 6,7. */
	private static final int X = 6, Y = 7, W = 981, H = 719;

	@Test
	public void tilesFillTheMapAreaWithTheFramesDividers() {
		int[][] t = AcademyFleet.tiles(2, X, Y, W, H);
		assertEquals(4, t.length);
		assertArrayEquals(new int[] {6, 7, 487, 356}, t[0]);
		assertArrayEquals(new int[] {499, 7, 488, 356}, t[1]);
		assertArrayEquals(new int[] {6, 369, 487, 357}, t[2]);
		assertEquals("the last column ends at the area's edge", X + W, t[3][0] + t[3][2]);
		int[][] four = AcademyFleet.tiles(4, X, Y, W, H);
		assertEquals(16, four.length);
		assertEquals(Y + H, four[15][1] + four[15][3]);
	}

	@Test
	public void theCharacterIsInItsTilesMiddleAndATileIsFourPixels() {
		int[] tile = {6, 7, 487, 356};
		int[] me = AcademyFleet.spot(tile, 0, 0);
		assertTrue(Math.abs(me[0] - (6 + 487 / 2)) <= 2);
		assertTrue(Math.abs(me[1] - (7 + 356 / 2)) <= 2);
		int[] east = AcademyFleet.spot(tile, 3, 0), north = AcademyFleet.spot(tile, 0, 2);
		assertTrue("three tiles east, about twelve pixels right", Math.abs(east[0] - me[0] - 12) <= 1);
		assertTrue("north is up the tile", Math.abs(me[1] - north[1] - 8) <= 1);
	}

	@Test
	public void theBarCountsCharactersAndDanger() {
		assertEquals("4 characters · 1 in danger", AcademyFleet.summary(4, 1));
		assertEquals("1 character", AcademyFleet.summary(1, 0));
		assertTrue(AcademyFleet.danger(12, 74, false));
		assertFalse(AcademyFleet.danger(30, 74, false));
		assertTrue("under a half in the Wilderness", AcademyFleet.danger(30, 74, true));
	}

	@Test
	public void aDungeonIsOffTheSurfaceMap() {
		// the surface map as the world map loads it: origin 2048,2496, 1856 wide, 1664 long
		assertTrue(AcademyFleet.onMap(3222, 3218, 2048, 2496, 1856, 1664));
		assertFalse("Lumbridge's cellar, 6400 north", AcademyFleet.onMap(3222, 9618, 2048, 2496, 1856, 1664));
	}

	@Test
	public void itOpensInTheGameAndOnTheTitleScreenWithARememberedAccount() {
		assertNull("in the game", AcademyFleet.unavailable(30, false));
		assertNull("on the title screen, the account remembered", AcademyFleet.unavailable(10, true));
		assertNotNull("on the title screen, no account remembered", AcademyFleet.unavailable(10, false));
		assertNotNull("while the game loads", AcademyFleet.unavailable(25, true));
	}

	@Test
	public void theFeedIsTheSessionsInTheGameAndTheTokensOffIt() {
		AcademyAccounts.Account a = new AcademyAccounts.Account("Mod Main", "tok", 0L);
		assertArrayEquals("in the game: the session key", new String[] {"walk_alt", null}, AcademyFleet.auth(true, false, "Walk Alt", a));
		assertArrayEquals("on the title screen: the remembered account's token", new String[] {"mod_main", "tok"}, AcademyFleet.auth(false, false, null, a));
		assertArrayEquals("watching: the token", new String[] {"mod_main", "tok"}, AcademyFleet.auth(true, true, "Walk Alt", a));
		assertNull("off the game with nothing remembered", AcademyFleet.auth(false, false, null, null));
	}

	/** One click on a tile watches its character, as the Agents panel's Watch does, and the view gives way to the watch. */
	@Test
	public void oneClickOnATileWatchesItsCharacter() throws Exception {
		int[][] tiles = AcademyFleet.tiles(2, 0, 0, 800, 600);
		AcademyFleet.Near a = new AcademyFleet.Near(), b = new AcademyFleet.Near();
		a.name = "flint";
		b.name = "aldric";
		set("on", true);
		set("title", true); // opened on the title screen: the click logs in watching
		set("renderedLoop", client.loop);
		set("drawnTiles", tiles);
		set("areaW", 800);
		set("areaH", 600);
		java.util.List<AcademyFleet.Near> drawn = get("drawnFleet");
		drawn.clear();
		drawn.addAll(java.util.Arrays.asList(a, b, null, null));
		String[] watched = new String[1];
		java.util.function.BiFunction<String, Integer, String> before = AcademyFleet.watcher;
		AcademyFleet.watcher = (name, world) -> {
			watched[0] = name;
			return null;
		};
		try {
			Mouse.clickButton = 1;
			Mouse.clickX = tiles[1][0] + 40;
			Mouse.clickY = tiles[1][1] + 40;
			Mouse.clickTime = 4242L;
			AcademyFleet.click();
			assertEquals("the second tile's character, watched", "aldric", watched[0]);
			assertFalse("the view gives way to the watch", AcademyFleet.on());
			assertTrue("Back returns to the tiles", (Boolean) get("watchedFromTile"));
		} finally {
			AcademyFleet.watcher = before;
			Mouse.clickButton = 0;
			drawn.clear();
			set("watchedFromTile", false);
		}
	}

	private static void set(String field, Object value) throws Exception {
		java.lang.reflect.Field f = AcademyFleet.class.getDeclaredField(field);
		f.setAccessible(true);
		f.set(null, value);
	}

	@SuppressWarnings("unchecked")
	private static <T> T get(String field) throws Exception {
		java.lang.reflect.Field f = AcademyFleet.class.getDeclaredField(field);
		f.setAccessible(true);
		return (T) f.get(null);
	}

	/** A tile's idle bar: the share of the last hour idle, or how long it has been idle now once that is a minute. */
	@Test
	public void theIdleBarSaysTheHoursShareOrHowLongItHasStood() {
		AcademyFleet.Idle i = new AcademyFleet.Idle();
		i.hourTicks = 6000;
		i.hourIdle = 42;
		i.idleNow = 12;
		assertEquals("42% idle", AcademyFleet.idleLabel(i));
		i.idleNow = 200;
		assertEquals("Idle 3m", AcademyFleet.idleLabel(i));
		assertEquals("45s", AcademyFleet.duration(45));
		assertEquals("1h 5m", AcademyFleet.duration(3900));
		assertTrue("a minute standing still stands out", AcademyFleet.stuck(i));
		i.idleNow = 0;
		assertFalse(AcademyFleet.stuck(i));
		assertEquals("Idle 42% this hour, 30% since login · longest 7m", AcademyFleet.idleLine(withLogin(i)));
	}

	private static AcademyFleet.Idle withLogin(AcademyFleet.Idle i) {
		i.loginTicks = 9000;
		i.loginIdle = 30;
		i.longest = 420;
		return i;
	}
}
