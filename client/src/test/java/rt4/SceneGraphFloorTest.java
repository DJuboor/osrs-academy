package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SceneGraphFloorTest {
	/** Loc ids for the tests' types: one walks on the first (blockwalk 0), the second is solid. */
	private static final int WALKED_ON = 65000, SOLID = 65001;

	static {
		LocType walkedOn = new LocType();
		walkedOn.blockwalk = 0;
		LocTypeList.types.put(walkedOn, WALKED_ON);
		LocType solid = new LocType();
		solid.blockwalk = 2;
		LocTypeList.types.put(solid, SOLID);
	}

	/** A loc's scene key, as addLoc makes it: its id above bit 32, 2 its kind. */
	private static long key(int loc, int x, int y) {
		return (long) loc << 32 | 2L << 29 | x | y << 7;
	}

	private static Scenery scenery(int tiles, int minY, int loc) {
		Scenery s = new Scenery();
		s.xMax = s.yMax = tiles - 1;
		s.key = key(loc, 0, 0);
		SoftwareModel model = new SoftwareModel();
		model.vertexCount = 1;
		model.vertexX = new int[] {0};
		model.vertexY = new int[] {minY};
		model.vertexZ = new int[] {0};
		s.entity = model;
		return s;
	}

	/** A model of a low loc of [tiles] square that reaches [past] beyond its tiles on every side. */
	private static SoftwareModel reaching(int tiles, int past) {
		SoftwareModel m = new SoftwareModel();
		m.vertexCount = 2;
		int half = tiles * 64 + past;
		m.vertexX = new int[] {-half, half};
		m.vertexY = new int[] {-40, 0};
		m.vertexZ = new int[] {-half, half};
		return m;
	}

	/** Runs [test] on an empty 104x104 scene, then puts the scene back. */
	private static void onEmptyScene(Runnable test) {
		Tile[][][] tiles = SceneGraph.tiles;
		int[][][] heights = SceneGraph.tileHeights;
		int width = SceneGraph.width, length = SceneGraph.length;
		try {
			SceneGraph.tiles = new Tile[4][104][104];
			SceneGraph.tileHeights = new int[4][105][105];
			SceneGraph.width = SceneGraph.length = 104;
			test.run();
		} finally {
			SceneGraph.tiles = tiles;
			SceneGraph.tileHeights = heights;
			SceneGraph.width = width;
			SceneGraph.length = length;
		}
	}

	/**
	 * A floor's span takes in the tiles its model reaches past its loc's own. The scene looked a loc up by its span's
	 * first tile, where a widened floor does not start: such a loc was never removed again, and stayed drawn.
	 */
	@Test
	public void aFloorWiderThanItsLocIsRemovedByTheTileItsLocStartsOn() {
		onEmptyScene(() -> {
			long key = key(WALKED_ON, 50, 50);
			assertTrue(SceneGraph.addEntity(0, 50, 50, 0, 2, 2, reaching(2, 72), key)); // one tile more on each side
			assertEquals("its span takes in the tiles its model reaches", 1, SceneGraph.tiles[0][49][49].sceneryLen);
			assertEquals("found where the loc starts", key, SceneGraph.getSceneryKey(0, 50, 50));
			assertEquals("and nowhere else", 0L, SceneGraph.getSceneryKey(0, 49, 49));
			assertNotNull("removed where the loc starts", SceneGraph.removeScenery(0, 50, 50));
			for (int x = 49; x <= 52; x++) {
				for (int y = 49; y <= 52; y++) {
					assertEquals("gone from " + x + "," + y, 0, SceneGraph.tiles[0][x][y].sceneryLen);
				}
			}
		});
	}

	/**
	 * The Duel Arena's hospital beds are low and solid, their models a little past their tiles: taken for
	 * floors, their spans grew over the tiles around them, and the player standing behind one, the cabinets beside it and
	 * the wall in front were drawn in the wrong order with it.
	 */
	@Test
	public void aSolidLowLocKeepsItsOwnTilesAndIsNoFloor() {
		onEmptyScene(() -> {
			long key = key(SOLID, 50, 50);
			assertTrue(SceneGraph.addEntity(0, 50, 50, 0, 2, 2, reaching(2, 72), key));
			assertEquals("its own tiles", 1, SceneGraph.tiles[0][50][50].sceneryLen);
			assertNull("none past them", SceneGraph.tiles[0][49][49]);
			assertFalse(SceneGraph.isFloor(SceneGraph.tiles[0][50][50].scenery[0]));
		});
	}

	@Test
	public void aWideLocOneWalksOnIsAFloorWhatStandsOnItIsDrawnAfter() {
		// the Polypore Dungeon's caps (12x12 tiles, 138 at most above their base) and its cliffs with a ledge inside
		assertTrue(SceneGraph.isFloor(scenery(12, -138, WALKED_ON)));
		assertTrue(SceneGraph.isFloor(scenery(11, -423, WALKED_ON)));
		assertFalse(SceneGraph.isFloor(scenery(2, -132, SOLID)));
		assertFalse(SceneGraph.isFloor(scenery(1, -20, WALKED_ON)));
	}

	/** The Mime's spotlights: in HD whoever stands in one was hidden by it, drawn before them as a floor. */
	@Test
	public void inHdALightOneStandsInIsNoFloor() {
		boolean hd = GlRenderer.enabled;
		try {
			Scenery light = scenery(3, -785, WALKED_ON);
			light.floor = 2; // SceneGraph.floor's answer for a tall see-through loc
			GlRenderer.enabled = true;
			assertTrue(SceneGraph.isStoodIn(light));
			assertFalse(SceneGraph.isFloor(light));
			GlRenderer.enabled = false;
			assertFalse("standard mode draws it as before", SceneGraph.isStoodIn(light));
			assertTrue(SceneGraph.isFloor(light));
		} finally {
			GlRenderer.enabled = hd;
		}
	}

	@Test
	public void onlyATallMostlySeeThroughModelIsALightToStandIn() {
		assertTrue("a spotlight", LocType.isTallAndSeeThrough(model(-785, -16, -112, 0)));
		assertFalse("a see-through floor", LocType.isTallAndSeeThrough(model(-40, -16, -112, 0)));
		assertFalse("a cliff", LocType.isTallAndSeeThrough(model(-423, 0, 0, 0)));
	}

	/** A model that rises to [top], a face to each of [alpha]. */
	private static RawModel model(int top, int... alpha) {
		RawModel m = new RawModel(2, alpha.length, 0);
		m.vertexCount = 2;
		m.triangleCount = alpha.length;
		m.vertexY[1] = top;
		m.triangleAlpha = new byte[alpha.length];
		for (int i = 0; i < alpha.length; i++) {
			m.triangleAlpha[i] = (byte) alpha[i];
		}
		return m;
	}

	/** Brimhaven Dungeon's stairs down from its upper floor: their tiles are marked to be drawn with the ground's (0x8). */
	@Test
	public void underThePlayersFloorACaveIsDrawnAndAboveItNot() {
		byte flags = SceneGraph.renderFlags[2][50][50];
		int zoneY = SceneGraph.centralZoneY, plane = SceneGraph.centralPlane, first = SceneGraph.firstVisibleLevel;
		try {
			SceneGraph.renderFlags[2][50][50] = 0;
			SceneGraph.centralZoneY = 1199;
			SceneGraph.centralPlane = 2;
			assertEquals("a cave's ceiling", 99, firstLevelWithALocOn(3));
			assertEquals("the player's floor", 2, firstLevelWithALocOn(2));
			assertEquals("the floor below", 0, firstLevelWithALocOn(0));
			SceneGraph.renderFlags[2][50][50] = 0x8;
			assertEquals("stairs drawn with the ground's", 2, firstLevelWithALocOn(2));
		} finally {
			SceneGraph.renderFlags[2][50][50] = flags;
			SceneGraph.centralZoneY = zoneY;
			SceneGraph.centralPlane = plane;
			SceneGraph.firstVisibleLevel = first;
		}
	}

	@Test
	public void theUnderwaterPassLeavesTheWalkClickToTheFloor() {
		int[][][] heights = SceneGraph.tileHeights, under = SceneGraph.underwaterTileHeights;
		int start = SceneGraph.startLevel;
		try {
			SceneGraph.startLevel = SceneGraph.levels;
			SceneGraph.tileHeights = SceneGraph.underwaterTileHeights = new int[1][1][1];
			MiniMenu.walkPending = true;
			SceneGraph.setShapedTile(0, 0, 0, null, 0, (byte) 0, 0, 0);
			assertTrue("under the water", MiniMenu.walkPending);
			SceneGraph.tileHeights = new int[4][1][1];
			SceneGraph.setShapedTile(0, 0, 0, null, 0, (byte) 0, 0, 0);
			assertFalse("the floor itself", MiniMenu.walkPending);
		} finally {
			SceneGraph.tileHeights = heights;
			SceneGraph.underwaterTileHeights = under;
			SceneGraph.startLevel = start;
			MiniMenu.walkPending = false;
		}
	}

	/** A dragon of 2x2 at 50, 50 whose wings reach two tiles past it, seen from the south: the tiles behind and beside it are its own too, those in front are not. */
	@Test
	public void aWingPastItsTilesIsDrawnAfterTheWallBehindItNotTheOneInFront() {
		int camX = Camera.renderX, camY = Camera.renderY, count = SceneGraph.sceneryLen;
		Scenery[] all = SceneGraph.scenery;
		try {
			Camera.renderX = 51 << 7;
			Camera.renderY = 40 << 7;
			SceneGraph.scenery = new Scenery[2];
			SceneGraph.sceneryLen = 0;
			int[] reach = {-300, 300, -300, 300};
			onEmptyScene(() -> {
				SceneGraph.add(0, 51 << 7, 51 << 7, 0, 124, new SoftwareModel(), 0, 1L, false, reach);
				assertSpan(SceneGraph.scenery[0], 48, 50, 53, 53);
			});
			onEmptyScene(() -> {
				Tile crowded = SceneGraph.tiles[0][53][53] = new Tile(0, 53, 53);
				crowded.sceneryLen = crowded.scenery.length - 2;
				SceneGraph.add(0, 51 << 7, 51 << 7, 0, 124, new SoftwareModel(), 0, 1L, false, reach);
				assertSpan(SceneGraph.scenery[1], 50, 50, 51, 51);
			});
		} finally {
			Camera.renderX = camX;
			Camera.renderY = camY;
			SceneGraph.scenery = all;
			SceneGraph.sceneryLen = count;
		}
	}

	private static void assertSpan(Scenery s, int x0, int y0, int x1, int y1) {
		assertEquals(x0 + "," + y0 + " to " + x1 + "," + y1, s.xMin + "," + s.yMin + " to " + s.xMax + "," + s.yMax);
	}

	/** The lowest level with something on it once the map's loc on [level] is read: 99 when it is left out. */
	private static int firstLevelWithALocOn(int level) {
		SceneGraph.firstVisibleLevel = 99;
		SceneGraph.addLocOrLeaveOut(level, true, level, false, null, SOLID, 22, 50, 50, 0);
		return SceneGraph.firstVisibleLevel;
	}
}
