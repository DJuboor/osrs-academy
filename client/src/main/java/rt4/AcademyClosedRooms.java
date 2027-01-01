package rt4;

/**
 * academy: rooms that stand in the black with unrelated places beside them in the same map square. Whoever is in one
 * sees that room alone, in the world and on the minimap; the camera far out showed the rest. The places beside it are
 * untouched: from anywhere outside the room, and in every private copy of the square, all of it is drawn.
 */
final class AcademyClosedRooms {
	/** Each room with its outer walls, in world tiles: level, least x, least y, most x, most y. */
	private static final int[][] ROOMS = {
		// Recipe for Disaster: Lumbridge Castle's dining room frozen in time. Beside it: a second dining room, and the
		// Culinaromancer's dimension, where his champions are fought in a private copy
		{0, 1858, 5315, 1869, 5332},
	};

	/** The room the player is in this frame (null: none), and the one the minimap was last drawn for. */
	private static int[] room, mapRoom;

	private AcademyClosedRooms() {
	}

	/** The room with the world tile [x],[y] of [level] in it, or null. */
	static int[] at(int level, int x, int y) {
		for (int[] r : ROOMS) {
			if (level == r[0] && x >= r[1] && y >= r[2] && x <= r[3] && y <= r[4]) {
				return r;
			}
		}
		return null;
	}

	/** SceneGraph, before each frame and each look at the minimap: the room the player is in now. */
	static void update() {
		Player self = PlayerList.self;
		room = self == null ? null : at(Player.plane, Camera.originX + (self.xFine >> 7), Camera.originY + (self.yFine >> 7));
	}

	/** Whether the scene tile [x],[y] is outside the closed room the player is in: nothing on it, at any level, is drawn. */
	static boolean hides(int x, int y) {
		int[] r = room;
		if (r == null) {
			return false;
		}
		int worldX = Camera.originX + x, worldY = Camera.originY + y;
		return worldX < r[1] || worldY < r[2] || worldX > r[3] || worldY > r[4];
	}

	/** SceneGraph.checkPlaneChange: has the minimap drawn again once the player has come into or left a closed room. */
	static void updateMinimap() {
		update();
		if (room != mapRoom) {
			mapRoom = room;
			MiniMap.softwareSprite = null; // a picture half drawn for the other view
			LightingManager.minimapRenderedPlane = -1;
		}
	}
}
