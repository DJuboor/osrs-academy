package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Recipe for Disaster's frozen dining room (map square 29,83) is seen alone; the places beside it, from anywhere else, as ever. */
public class AcademyClosedRoomsTest {
	private static final int GREY = 0x808080, NOTHING = 1;
	/** The scene's corner, as the game has it around the room. */
	private static final int BASE_X = 1816, BASE_Y = 5272;

	private final Object[] was = {SceneGraph.surfaceGroundTiles, SceneGraph.surfaceTileHeights, PlayerList.self, SoftwareRaster.frameBuffer, MiniMap.sprite, MiniMap.softwareSprite, SceneGraph.tiles, SceneGraph.tileHeights};
	private final int[] camera = {Camera.originX, Camera.originY, Player.plane, LightingManager.minimapRenderedPlane, SceneGraph.visibility, Rasteriser.screenLowerX, Rasteriser.screenLowerY, Rasteriser.screenUpperX, Rasteriser.screenUpperY};

	@Before
	public void aSceneOfGreyGround() {
		SceneGraph.init(50, false);
		for (int level = 0; level < 4; level++) {
			for (int x = 0; x < 104; x++) {
				for (int y = 0; y < 104; y++) {
					SceneGraph.tiles[level][x][y] = new Tile(level, x, y);
					SceneGraph.tiles[level][x][y].plainTile = new PlainTile(0, 0, 0, 0, -1, GREY, true);
				}
			}
		}
		SoftwareRaster.frameBuffer = FrameBuffer.create(4, 3, new java.awt.Canvas());
		Rasteriser.screenLowerX = Rasteriser.screenLowerY = -1000;
		Rasteriser.screenUpperX = Rasteriser.screenUpperY = 1000;
		MiniMap.sprite = null;
		MiniMap.softwareSprite = null;
		PlayerList.self = new Player();
		Camera.originX = BASE_X;
		Camera.originY = BASE_Y;
	}

	@After
	public void putBack() {
		SceneGraph.init(Math.max(1, camera[4]), false);
		SceneGraph.surfaceGroundTiles = (Tile[][][]) was[0];
		SceneGraph.surfaceTileHeights = (int[][][]) was[1];
		SceneGraph.tiles = (Tile[][][]) was[6];
		SceneGraph.tileHeights = (int[][][]) was[7];
		Rasteriser.screenLowerX = camera[5];
		Rasteriser.screenLowerY = camera[6];
		Rasteriser.screenUpperX = camera[7];
		Rasteriser.screenUpperY = camera[8];
		PlayerList.self = (Player) was[2];
		SoftwareRaster.frameBuffer = (FrameBuffer) was[3];
		MiniMap.sprite = (Sprite) was[4];
		MiniMap.softwareSprite = (SoftwareSprite) was[5];
		Camera.originX = camera[0];
		Camera.originY = camera[1];
		Player.plane = camera[2];
		LightingManager.minimapRenderedPlane = camera[3];
		AcademyClosedRooms.update();
	}

	private static void stand(int level, int x, int y) {
		Player.plane = level;
		PlayerList.self.xFine = (x - Camera.originX << 7) + 64;
		PlayerList.self.yFine = (y - Camera.originY << 7) + 64;
	}

	/** Whether the frame draws the world tile [x],[y], the camera high over the player and looking straight down. */
	private static boolean drawn(int x, int y) {
		int camX = PlayerList.self.xFine, camY = PlayerList.self.yFine;
		SceneGraph.startLevel = 4; // what is in view is worked out; nothing is painted
		try {
			SceneGraph.setPlainTile(camX, -3000, camY, 512, 0, null, null, null, null, null, null, 0, (byte) 0, camX >> 7, camY >> 7);
		} finally {
			SceneGraph.startLevel = 0;
		}
		return SceneGraph.visibleTiles[x - Camera.originX - (camX >> 7) + SceneGraph.visibility][y - Camera.originY - (camY >> 7) + SceneGraph.visibility];
	}

	private static int mapped(int x, int y) {
		SceneGraph.checkPlaneChange();
		return ((SoftwareSprite) MiniMap.sprite).pixels[4 * 512 * (103 - (y - Camera.originY)) + 24628 + (x - Camera.originX - 1) * 4];
	}

	@Test
	public void theRoomReachesItsOuterWallsAndNoFurther() {
		for (int[] t : new int[][] {{1858, 5316}, {1869, 5331}, {1859, 5315}, {1868, 5332}, {1866, 5324}}) {
			assertEquals(1858, AcademyClosedRooms.at(0, t[0], t[1])[1]);
			assertNull(AcademyClosedRooms.at(2, t[0], t[1]));
		}
		for (int[] t : new int[][] {{1857, 5324}, {1870, 5324}, {1866, 5314}, {1866, 5333}, {1866, 5350}, {1900, 5356}, {3210, 3221}}) {
			assertNull(AcademyClosedRooms.at(0, t[0], t[1]));
		}
	}

	@Test
	public void insideTheRoomIsSeenAlone() {
		stand(0, 1866, 5324);
		assertTrue(drawn(1866, 5324));
		assertTrue(drawn(1858, 5316));
		assertTrue(drawn(1869, 5332));
		assertFalse("the ground beside it", drawn(1870, 5324));
		assertFalse("the other dining room", drawn(1865, 5340));
		assertFalse("the floating floors", drawn(1878, 5338));
	}

	@Test
	public void fromOutsideEverythingIsDrawnAsBefore() {
		stand(0, 1873, 5330); // beside it
		assertTrue(drawn(1866, 5324));
		assertTrue(drawn(1865, 5340));
		stand(2, 1866, 5324); // the level of the Culinaromancer's dimension
		assertTrue(drawn(1878, 5338));
		Camera.originX = 6400; // his dimension, and a private copy of the room, far off in the map
		stand(0, 6450, 5324);
		assertTrue(drawn(6465, 5340));
	}

	@Test
	public void theMinimapFollowsInAndOut() {
		LightingManager.minimapRenderedPlane = -1;
		stand(0, 1873, 5330);
		assertEquals(GREY, mapped(1866, 5324));
		assertEquals(GREY, mapped(1865, 5340));
		stand(0, 1866, 5324);
		assertEquals(GREY, mapped(1866, 5324));
		assertEquals(NOTHING, mapped(1865, 5340));
		assertEquals(NOTHING, mapped(1870, 5324));
		stand(0, 1873, 5330);
		assertEquals(GREY, mapped(1865, 5340));
	}
}
