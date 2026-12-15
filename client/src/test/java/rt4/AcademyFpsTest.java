package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.After;
import org.junit.Test;

/** The frame rate: 50 a second off, Unlock FPS up to the screen's (AcademyFps). */
public class AcademyFpsTest {
	private final int state = client.gameState;
	private final int size = NpcList.size;
	private final int camX = Camera.cameraX, camY = Camera.cameraY, camType = Camera.cameraType;
	private final long rate = GameShell.VARIABLE_RENDER_RATE_NS;

	@After
	public void back() {
		AcademyFps.restore();
		AcademyFps.set(false, 0);
		AcademyFps.drawNow(0);
		client.gameState = state;
		NpcList.npcs[7] = null;
		NpcList.npcs[8] = null;
		NpcList.size = size;
		Camera.cameraX = camX;
		Camera.cameraY = camY;
		Camera.cameraType = camType;
		GameShell.VARIABLE_RENDER_RATE_NS = rate;
	}

	private static String src(String f) throws Exception {
		return new String(Files.readAllBytes(Paths.get("src/main/java/" + f)), StandardCharsets.UTF_8);
	}

	private static int count(String s, String what) {
		return s.split(java.util.regex.Pattern.quote(what), -1).length - 1;
	}

	@Test
	public void offDrawsOnlyAfterTheGameMoved() {
		AcademyFps.set(false, 0);
		AcademyFps.drawNow(0);
		assertFalse("no step, no frame, however long since the last", AcademyFps.drawNow(1_000_000_000L));
		AcademyFps.stepped(1);
		assertTrue(AcademyFps.drawNow(0));
		assertFalse("one frame per step", AcademyFps.drawNow(0));
		assertEquals("off waits only for the next step", 20_000_000L, AcademyFps.waitNs(20_000_000L, 3_000_000L));
	}

	@Test
	public void unlockedDrawsOnTheFrameClock() {
		GameShell.setFpsTarget(144);
		AcademyFps.set(true, 0);
		assertEquals(6_944_444L, AcademyFps.frameNs(), 1);
		assertFalse(AcademyFps.drawNow(6_000_000L));
		assertTrue(AcademyFps.drawNow(7_000_000L));
		assertEquals("the sooner of step and frame", 3_000_000L, AcademyFps.waitNs(20_000_000L, 3_000_000L));
		AcademyFps.set(true, 60);
		assertEquals("the plugin's limit", 16_666_666L, AcademyFps.frameNs());
	}

	@Test
	public void pauseWaitsToTheTime() {
		AcademyFps.set(true, 0);
		long t = System.nanoTime();
		AcademyFps.pause(3_500_000L);
		long took = System.nanoTime() - t;
		assertTrue("waited " + took, took >= 3_500_000L && took < 40_000_000L);
	}

	@Test
	public void behindAndAlpha() {
		assertEquals(1.0, AcademyFps.alpha(5, 0), 0);
		assertEquals(0.5, AcademyFps.alpha(110_000_000L, 100_000_000L), 1e-9);
		assertEquals(1.0, AcademyFps.alpha(200_000_000L, 100_000_000L), 0);
		assertEquals(0.0, AcademyFps.alpha(90_000_000L, 100_000_000L), 0);
		assertEquals("half a step behind", 8, AcademyFps.behind(100, 116, 0.5));
		assertEquals(-8, AcademyFps.behind(116, 100, 0.5));
		assertEquals("at the step's end, where the game has it", 0, AcademyFps.behind(100, 116, 1.0));
		assertEquals("a jump is not smoothed", 0, AcademyFps.behind(100, 100 + AcademyFps.JUMP + 1, 0.5));
	}

	@Test
	public void placeMovesBetweenStepsAndRestorePutsBack() {
		client.gameState = 30;
		Npc walker = new Npc(), jumper = new Npc();
		walker.xFine = 1000;
		walker.yFine = 2000;
		jumper.xFine = 5000;
		jumper.yFine = 5000;
		NpcList.npcs[7] = walker;
		NpcList.npcs[8] = jumper;
		NpcList.ids[0] = 7;
		NpcList.ids[1] = 8;
		NpcList.size = 2;
		Camera.cameraType = 1;
		Camera.cameraX = 300;
		Camera.cameraY = 400;
		AcademyFps.set(true, 0);
		AcademyFps.beforeStep();
		walker.xFine += 16; // the step: a walk, a teleport and the camera's follow
		jumper.xFine += 1280;
		Camera.cameraX += 10;
		AcademyFps.stepped(1);
		AcademyFps.place();
		assertTrue(AcademyFps.placed());
		assertTrue("between where it was and where it is", walker.xFine >= 1000 && walker.xFine < 1016);
		assertEquals(2000, walker.yFine);
		assertEquals("a teleport is shown where it ended", 6280, jumper.xFine);
		assertTrue(Camera.cameraX >= 300 && Camera.cameraX < 310);
		AcademyFps.place();
		walker.yFine += 3; // anything the frame itself changes is kept
		AcademyFps.restore();
		assertFalse(AcademyFps.placed());
		assertEquals(1016, walker.xFine);
		assertEquals(2003, walker.yFine);
		assertEquals(6280, jumper.xFine);
		assertEquals(310, Camera.cameraX);
	}

	@Test
	public void offPlacesNothing() {
		client.gameState = 30;
		Npc walker = new Npc();
		walker.xFine = 1000;
		NpcList.npcs[7] = walker;
		NpcList.ids[0] = 7;
		NpcList.size = 1;
		AcademyFps.set(false, 0);
		AcademyFps.beforeStep();
		walker.xFine += 16;
		AcademyFps.stepped(1);
		AcademyFps.place();
		assertFalse(AcademyFps.placed());
		assertEquals(1016, walker.xFine);
	}

	@Test
	public void theHooksAreInPlace() throws Exception {
		String shell = src("rt4/GameShell.java");
		assertEquals("the main loop's seven hooks and the screen's rate", 8, count(shell, "AcademyFps."));
		assertEquals(1, count(shell, "AcademyFps.drawNow(renderDelta)"));
		assertEquals(1, count(shell, "AcademyFps.pause(nextUpdate)"));
		assertEquals(1, count(shell, "AcademyFps.beforeStep();"));
		assertEquals(1, count(shell, "AcademyFps.restore();"));
		assertEquals(1, count(shell, "AcademyFps.stepped(logicCycles);"));
		assertEquals("the loop waits through AcademyFps.pause, not in whole milliseconds", 0, count(shell, "ThreadUtils.sleep(nextUpdate)"));
		assertEquals(1, count(src("rt4/ScriptRunner.java"), "AcademyFps.place();"));
		assertEquals(1, count(shell, "AcademyFps.frame();"));
		assertEquals(1, count(src("rt4/AcademyCamera.java"), "\t\tturn();"));
		assertEquals("the plugin is on the list", 1, count(src("net/runelite/client/plugins/PluginManager.java"), "unlockfps.UnlockFpsPlugin.class"));
		assertTrue("off by default", src("net/runelite/client/plugins/unlockfps/UnlockFpsPlugin.java").contains("enabledByDefault = false"));
	}
}
