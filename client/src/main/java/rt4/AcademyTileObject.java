package rt4;

import java.awt.Polygon;
import java.awt.Shape;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Perspective;
import net.runelite.api.TileObject;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

/** academy: a scene loc as RuneLite's TileObject: its render key (base id, tile, shape) and where it stands. */
final class AcademyTileObject implements TileObject {
	final long key;
	private final int plane, xFine, yFine, sizeX, sizeY;

	AcademyTileObject(long key, int plane, int xFine, int yFine, int sizeX, int sizeY) {
		this.key = key;
		this.plane = plane;
		this.xFine = xFine;
		this.yFine = yFine;
		this.sizeX = sizeX;
		this.sizeY = sizeY;
	}

	/** The locs on a tile: wall, wall decoration, ground decoration, then sceneries that start there. */
	static java.util.List<net.runelite.api.TileObject> on(int plane, int x, int y, java.util.List<net.runelite.api.TileObject> into) {
		Tile tile = SceneGraph.tiles == null ? null : SceneGraph.tiles[plane][x][y];
		if (tile == null) {
			return into;
		}
		if (tile.wall != null && tile.wall.key != 0) {
			into.add(new AcademyTileObject(tile.wall.key, plane, tile.wall.xFine, tile.wall.yFine, 1, 1));
		}
		if (tile.wallDecor != null && tile.wallDecor.key != 0) {
			into.add(new AcademyTileObject(tile.wallDecor.key, plane, tile.wallDecor.xFine, tile.wallDecor.yFine, 1, 1));
		}
		if (tile.groundDecor != null && tile.groundDecor.key != 0) {
			into.add(new AcademyTileObject(tile.groundDecor.key, plane, tile.groundDecor.xFine, tile.groundDecor.yFine, 1, 1));
		}
		for (int i = 0; i < tile.sceneryLen; i++) {
			Scenery s = tile.scenery[i];
			// a big loc is on each of its tiles: count it once, where it starts; type 2 keys are locs (not NPCs or players)
			if (s != null && s.key != 0 && ((int) s.key >> 29 & 3) == 2 && SceneGraph.startsAt(s, x, y)) {
				into.add(new AcademyTileObject(s.key, plane, s.xFine, s.yFine, s.xMax - s.xMin + 1 - 2 * s.marginX, s.yMax - s.yMin + 1 - 2 * s.marginY));
			}
		}
		return into;
	}

	@Override
	public int getId() {
		return (int) (key >>> 32) & Integer.MAX_VALUE;
	}

	@Override
	public int getPlane() {
		return plane;
	}

	@Override
	public LocalPoint getLocalLocation() {
		return new LocalPoint(xFine, yFine);
	}

	@Override
	public WorldPoint getWorldLocation() {
		return new WorldPoint((xFine >> 7) + Camera.originX, (yFine >> 7) + Camera.originY, plane);
	}

	@Override
	public Polygon getCanvasTilePoly() {
		return Perspective.getCanvasTileAreaPoly(AcademyRuneLite.rl, getLocalLocation(), Math.max(sizeX, sizeY));
	}

	@Override
	public Shape getConvexHull() {
		return AcademyRuneLite.hull(key);
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof AcademyTileObject && ((AcademyTileObject) o).key == key && ((AcademyTileObject) o).plane == plane;
	}

	@Override
	public int hashCode() {
		return Long.hashCode(key) * 31 + plane;
	}

	@Override
	public String toString() {
		return "loc " + getId() + " at " + getWorldLocation();
	}

	/** A LocType as RuneLite's ObjectComposition. */
	static ObjectComposition composition(LocType type) {
		return new ObjectComposition() {
			@Override
			public int getId() {
				return type.id;
			}

			@Override
			public String getName() {
				return type.name == null ? null : type.name.toString();
			}

			@Override
			public int[] getImpostorIds() {
				return type.multiLocs;
			}

			@Override
			public ObjectComposition getImpostor() {
				LocType now = type.multiLocs == null ? null : type.getMultiLoc();
				return now == null ? null : composition(now);
			}
		};
	}
}
