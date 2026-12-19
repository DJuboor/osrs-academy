package rt4;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.junit.Test;

/**
 * North is straight up: 530's anti-bot drift is gone. Logging in used to start the camera a few degrees off north, off
 * the player's centre, and the minimap turned and zoomed by a random amount, all wandering further every 500 client
 * loops. Logging in now starts square and centred, and nothing wanders. (resetGameSessionState needs the whole client
 * loaded, so this reads the source.)
 */
public class SteadyCameraTest {
	private static String source(String name) throws IOException {
		return new String(Files.readAllBytes(Paths.get("src/main/java/rt4/" + name)), StandardCharsets.UTF_8);
	}

	@Test
	public void loginStartsSquareAndCentred() throws IOException {
		String reset = source("client.java");
		reset = reset.substring(reset.indexOf("void resetGameSessionState()"));
		reset = reset.substring(0, reset.indexOf("\n\t}\n"));
		String[] fields = {"Camera.cameraOffsetX", "Camera.cameraOffsetY", "Camera.yawTarget", "Camera.yawDrift", "MiniMap.zoomOffset", "MiniMap.compassAngleOffset"};
		for (String field : fields) {
			assertTrue(field, reset.contains(field + " = 0;"));
		}
		assertFalse(reset.contains("Math.random"));
	}

	@Test
	public void nothingWanders() throws IOException {
		for (String name : new String[] {"Protocol.java", "Camera.java", "MiniMap.java"}) {
			String code = source(name);
			for (String field : new String[] {"cameraOffsetX +=", "cameraOffsetY +=", "yawDrift +=", "zoomOffset +=", "compassAngleOffset +=", "JitterStep", "jitterTimer", "JitterTimer"}) {
				assertFalse(name + ": " + field, code.contains(field));
			}
		}
	}
}
