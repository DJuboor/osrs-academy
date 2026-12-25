package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class RoofOverCameraTest {
	/** HD's camera, further back than the standard one, stood over a building's last tile: its upper floor filled the picture. */
	@Test
	public void theFloorRightUnderTheCameraIsHidden() {
		byte flag = SceneGraph.renderFlags[0][50][41];
		Tile[][][] tiles = SceneGraph.tiles;
		int[][][] heights = SceneGraph.tileHeights;
		Player self = PlayerList.self;
		boolean selective = Preferences.removeRoofsSelectively;
		int[] camera = {Camera.renderX, Camera.renderY, Camera.cameraPitch, Camera.cameraType, Player.plane};
		try {
			SceneGraph.tiles = new Tile[4][104][104];
			SceneGraph.tileHeights = new int[4][105][105];
			PlayerList.self = new Player();
			PlayerList.self.xFine = PlayerList.self.yFine = 50 << 7;
			Preferences.removeRoofsSelectively = true;
			Camera.renderX = 50 << 7;
			Camera.renderY = 41 << 7;
			Camera.cameraPitch = 128;
			Camera.cameraType = 1;
			Player.plane = 0;
			SceneGraph.renderFlags[0][50][41] = 0x4; // under a roof
			ScriptRunner.updateRoofRemovalMode();
			ScriptRunner.updateRoofVisibilityGroups();
			assertEquals((byte) ScriptRunner.renderCycle, ScriptRunner.roofVisibility[1][50][41]);
		} finally {
			SceneGraph.renderFlags[0][50][41] = flag;
			SceneGraph.tiles = tiles;
			SceneGraph.tileHeights = heights;
			PlayerList.self = self;
			Preferences.removeRoofsSelectively = selective;
			Camera.renderX = camera[0];
			Camera.renderY = camera[1];
			Camera.cameraPitch = camera[2];
			Camera.cameraType = camera[3];
			Player.plane = camera[4];
		}
	}
}
