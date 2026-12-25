package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.io.ByteArrayOutputStream;
import org.junit.Test;

/** A Fleet view tile off the surface map: drawn from the cache's map squares in the world map's arrays and by its renderer. */
public class AcademyFleetMapTest {
	/** Overlay 5 (stored 6) and its colour on the world map. */
	private static final int FLOOR = 6, FLOOR_RGB = 0x5a4a3a;
	private static final int WALL = 100;

	/** A terrain file with overlay [FLOOR] (full tile, unturned) on plane 0's tiles that [floor] holds. */
	private static byte[] terrain(java.util.function.BiPredicate<Integer, Integer> floor) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		for (int plane = 0; plane < 4; plane++) {
			for (int x = 0; x < 64; x++) {
				for (int y = 0; y < 64; y++) {
					if (plane == 0 && floor.test(x, y)) {
						out.write(2);
						out.write(FLOOR);
					}
					out.write(0);
				}
			}
		}
		return out.toByteArray();
	}

	/** A loc file with one loc [id] at x, y on plane 0, of [shape] turned [rotation]. */
	private static byte[] loc(int id, int x, int y, int shape, int rotation) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write(id + 1); // the first id's step from -1, a one-byte smart
		int position = (x << 6 | y) + 1;
		out.write((position + 0x8000) >> 8);
		out.write(position + 0x8000);
		out.write(shape << 2 | rotation);
		out.write(0);
		out.write(0);
		return out.toByteArray();
	}

	private static void wallType() {
		LocType wall = new LocType();
		wall.id = WALL;
		wall.interactable = 0;
		LocTypeList.types.put(wall, WALL);
	}

	@Test
	public void aSquareBelowTheSurfaceIsDrawnFromItsMapFiles() {
		wallType();
		// the Fremennik Slayer Dungeon's square: a floor on its south-west 12 x 12, a wall on the west of tile 10, 10
		AcademyFleetMap.Square sq = AcademyFleetMap.decode(terrain((x, y) -> x < 12 && y < 12), loc(WALL, 10, 10, 0, 0));
		AcademyFleetMap.Area a = AcademyFleetMap.plain(43 * 64 + 5, 156 * 64 + 5, 0, (x, y) -> x == 43 && y == 156 ? sq : null);
		assertNotNull(a);
		assertEquals("the squares about it from its own's south-west two over", (43 - 2) * 64, a.originX);

		int w = 64, h = 64;
		int[] pixels = new int[w * h];
		SoftwareRaster.setSize(pixels, w, h);
		WorldMap.overlayColors = new int[256];
		WorldMap.overlayColors[FLOOR] = FLOOR_RGB;
		int mx = a.mapX(43 * 64 + 10), my = a.mapY(156 * 64 + 10);
		// tiles 6..21 across and down about tile 10, 10 of the square, 4 px each: tile 10, 10's pixels from 16, 12
		AcademyFleetMap.drawWith(a, () -> WorldMap.renderMapViewport(w, 0, mx + 8, my - 8, 0, my + 8, h, mx - 8));
		assertEquals("the floor at its tile", FLOOR_RGB, pixels[(8 * 4 + 1) * w + 8 * 4 + 1]);
		assertEquals("its wall's line on the tile's west edge", 0xcccccc, pixels[(8 * 4 + 1) * w + 8 * 4]);
		assertEquals("past the floor: the dark, not a word", 1, pixels[2 * w + 62]);
		SoftwareRaster.pixels = null;
	}

	@Test
	public void anInstancesChunksAreCopiedFromTheirSourceTurnedAsTheClientTurnsThem() {
		wallType();
		// source square 50, 50: the floor on tile 1, 2 of its first chunk, a wall on the west of tile 3, 0
		AcademyFleetMap.Square sq = AcademyFleetMap.decode(terrain((x, y) -> x == 1 && y == 2), loc(WALL, 3, 0, 0, 0));
		int[] chunks = new int[169];
		java.util.Arrays.fill(chunks, -1);
		chunks[6 * 13 + 6] = 1 << 1 | 400 << 14 | 400 << 3; // chunk (400, 400) on plane 0, turned once
		AcademyFleetMap.Area a = AcademyFleetMap.instance(0, 1000, 1000, chunks, (x, y) -> x == 50 && y == 50 ? sq : null);
		assertNotNull(a);
		// SceneGraph.rotateX/rotateY turn tile 1, 2 to 2, 6 of the chunk; LoginManager.rotateLocX/Y the wall at 3, 0 to 0, 4
		assertEquals(FLOOR, tile(a.overlayIds, a, 48 + 2, 48 + 6));
		assertEquals("the overlay's shape turned with it", 1, tile(a.overlayShapes, a, 48 + 2, 48 + 6) & 0x3);
		assertEquals("nothing where it lay unturned", 0, tile(a.overlayIds, a, 48 + 1, 48 + 2));
		assertEquals("the west wall turned once is the north one", 2, tile(a.walls, a, 48, 48 + 4));
	}

	@Test
	public void aWallIsTheMinimapsLines() {
		assertEquals(1, AcademyFleetMap.wall(0, 0, false));
		assertEquals("a door's line red", 5, AcademyFleetMap.wall(0, 0, true));
		assertEquals("a corner's two sides", 11, AcademyFleetMap.wall(2, 2, false));
		assertEquals("a pillar's pixel", 20, AcademyFleetMap.wall(3, 3, false));
		assertEquals(26, AcademyFleetMap.wall(9, 1, true));
		assertEquals("wall decoration: none", 0, AcademyFleetMap.wall(4, 0, false));
	}

	@Test
	public void aSquareStillLoadingDrawsNothingYet() {
		assertNull(AcademyFleetMap.plain(3200, 9600, 0, (x, y) -> AcademyFleetMap.PENDING));
	}

	/** The world map's entry for the area's tile x, y (y north). */
	private static int tile(byte[][][] arrays, AcademyFleetMap.Area a, int x, int y) {
		byte[] c = arrays[x >> 6][(a.length - 1 - y) >> 6];
		return c == null ? 0 : c[(63 - (y & 63)) << 6 | x & 63];
	}
}
