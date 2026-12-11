package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SceneGraphFloorTest {
	private static Scenery scenery(int tiles, int minY) {
		Scenery s = new Scenery();
		s.xMax = s.yMax = tiles - 1;
		SoftwareModel model = new SoftwareModel();
		model.vertexCount = 1;
		model.vertexX = new int[] {0};
		model.vertexY = new int[] {minY};
		model.vertexZ = new int[] {0};
		s.entity = model;
		return s;
	}

	/**
	 * A felled willow's stump is such a floor, its roots a tile past its 2x2. The scene looked a loc up by its span's
	 * first tile, where a widened floor does not start: the stump was never removed when the tree grew back, stayed drawn
	 * under it, and whoever stood on its span was drawn after it, over the tree.
	 */
	@Test
	public void aFloorWiderThanItsLocIsRemovedByTheTileItsLocStartsOn() {
		Tile[][][] tiles = SceneGraph.tiles;
		int[][][] heights = SceneGraph.tileHeights;
		int width = SceneGraph.width, length = SceneGraph.length;
		try {
			SceneGraph.tiles = new Tile[4][104][104];
			SceneGraph.tileHeights = new int[4][105][105];
			SceneGraph.width = SceneGraph.length = 104;
			SoftwareModel stump = new SoftwareModel();
			stump.vertexCount = 2;
			stump.vertexX = new int[] {-200, 200}; // 72 past its two tiles each way: one tile more on each side
			stump.vertexY = new int[] {-40, 0};
			stump.vertexZ = new int[] {-200, 200};
			long key = 2L << 29 | 50 | 50 << 7;
			assertTrue(SceneGraph.addEntity(0, 50, 50, 0, 2, 2, stump, key));
			assertEquals("its span takes in the tiles its model reaches", 1, SceneGraph.tiles[0][49][49].sceneryLen);
			assertEquals("found where the loc starts", key, SceneGraph.getSceneryKey(0, 50, 50));
			assertEquals("and nowhere else", 0L, SceneGraph.getSceneryKey(0, 49, 49));
			assertNotNull("removed where the loc starts", SceneGraph.removeScenery(0, 50, 50));
			for (int x = 49; x <= 52; x++) {
				for (int y = 49; y <= 52; y++) {
					assertEquals("gone from " + x + "," + y, 0, SceneGraph.tiles[0][x][y].sceneryLen);
				}
			}
		} finally {
			SceneGraph.tiles = tiles;
			SceneGraph.tileHeights = heights;
			SceneGraph.width = width;
			SceneGraph.length = length;
		}
	}

	@Test
	public void aWideLocNoHigherThanAStepIsAFloorWhatStandsOnItIsDrawnAfter() {
		// the Polypore Dungeon's caps: 12x12 tiles, 138 at most above their base; its rock walls rise 1440
		assertTrue(SceneGraph.isFloor(scenery(12, -138)));
		assertFalse(SceneGraph.isFloor(scenery(12, -1440)));
		assertFalse(SceneGraph.isFloor(scenery(1, -20)));
	}
}
