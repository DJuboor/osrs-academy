package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** No loc on the scene's last tiles reads past the height map, and one loc that fails cannot stop the map loading. */
public class SceneEdgeTest {
	/** A loc type five tiles wide and one long, with no model. */
	private static final int WIDE = 65010;

	static {
		LocType wide = new LocType();
		wide.width = 5;
		wide.length = 1;
		LocTypeList.types.put(wide, WIDE);
	}

	/** Runs [test] on flat 105-corner height maps, then puts the scene's back. */
	private static void onFlatScene(Runnable test) {
		int[][][] heights = SceneGraph.tileHeights, surface = SceneGraph.surfaceTileHeights;
		try {
			SceneGraph.tileHeights = SceneGraph.surfaceTileHeights = new int[4][105][105];
			test.run();
		} finally {
			SceneGraph.tileHeights = heights;
			SceneGraph.surfaceTileHeights = surface;
		}
	}

	/**
	 * A loc's model takes its height from the corners round its middle. A loc five wide on tile 102 has its middle's
	 * far corner at 105, one past the height map: it keeps to its first tile, as a loc's shadow does
	 * (Loc.buildStaticShadow), and the map loads.
	 */
	@Test
	public void aWideLocOnTheScenesLastTilesBuildsInsideTheHeightMap() {
		onFlatScene(() -> {
			assertNull("no model, and no read past the height map", new Loc(WIDE, 10, 0, 0, 102, 50, -1, false, null).getEntity());
			assertNull(new Loc(WIDE, 10, 1, 0, 50, 102, -1, false, null).getEntity());
		});
	}

	/** The height between four corners reads the corner after its tile: the last row of corners has no tile. */
	@Test
	public void theLastRowOfCornersHasNoHeightBetween() {
		int[][] heights = new int[105][105];
		assertEquals(0, Model.interpolateHeight(heights, 104 * 128 + 5, 50 * 128));
		assertEquals(0, Model.interpolateHeight(heights, 50 * 128, 104 * 128 + 5));
		assertEquals(0, RawModel.interpolateHeight(heights, 104 * 128 + 5, 50 * 128));
		assertEquals(0, RawModel.interpolateHeight(heights, 50 * 128, 104 * 128 + 5));
		heights[103][103] = heights[104][103] = heights[103][104] = heights[104][104] = -240;
		assertEquals(-240, Model.interpolateHeight(heights, 103 * 128 + 64, 103 * 128 + 64));
		assertEquals(-240, RawModel.interpolateHeight(heights, 103 * 128 + 64, 103 * 128 + 64));
	}

	/** A loc that fails while the map is built is left out; the rest of the map loads. */
	@Test
	public void aLocThatFailsIsLeftOut() {
		int before = SceneGraph.locsLeftOut;
		// no scene is set up here, so the loc fails on its first read
		SceneGraph.addLocOrLeaveOut(0, true, 0, false, null, 1, 10, 500, 500, 0);
		assertEquals(before + 1, SceneGraph.locsLeftOut);
	}
}
