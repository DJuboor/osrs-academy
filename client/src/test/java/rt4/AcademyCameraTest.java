package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.awt.Canvas;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.After;
import org.junit.Test;

/** The Camera plugin (AcademyCamera), and the places in the game's files that call it. */
public class AcademyCameraTest {
	private final int zoom = Camera.ZOOM, pitch = Camera.cameraPitch;
	private final double pitchTarget = Camera.pitchTarget, yawTarget = Camera.yawTarget;
	private final int menuSize = MiniMenu.size;

	@After
	public void off() {
		AcademyCamera.setControls(false, true, false, true, false, false, false, 100, false, AcademyCamera.CTRL_NONE, 600, false);
		AcademyCamera.set(false, true, 1200, 50, false, true);
		AcademyCamera.loop(); // nothing left over
		Keyboard.pressedKeys[Keyboard.KEY_CTRL] = false;
		AcademyCamera.loop();
		MiniMenu.size = menuSize;
		Camera.yawTarget = yawTarget;
		Camera.ZOOM = zoom;
		Camera.cameraPitch = pitch;
		Camera.pitchTarget = pitchTarget;
	}

	private static void on() {
		AcademyCamera.set(true, true, 1200, 50, true, true);
	}

	@Test
	public void offEverythingIsTheGamesOwn() {
		AcademyCamera.set(false, true, 2400, 200, true, true);
		assertEquals(250, AcademyCamera.minZoom());
		assertEquals(1200, AcademyCamera.maxZoom());
		assertEquals("the wheel's step stays 50", 650, AcademyCamera.wheel(600, 1));
		assertEquals(250, AcademyCamera.wheel(260, -1));
		assertEquals(1200, AcademyCamera.wheel(1190, 1));
		assertEquals(128, AcademyCamera.minPitch());
		assertEquals(383, AcademyCamera.maxPitch());
		assertEquals(250, AcademyCamera.clampZoom(-100));
		assertEquals(40, AcademyCamera.tiles(40));
		Camera.ZOOM = 1200;
		Camera.cameraPitch = 383;
		assertEquals(5600, AcademyCamera.depth(5600));
		assertEquals(3500, AcademyCamera.modelFar);
	}

	@Test
	public void onTheZoomGoesCloserAndFurther() {
		on();
		assertEquals(AcademyCamera.INNER_MIN, AcademyCamera.minZoom());
		assertEquals(2400, AcademyCamera.maxZoom());
		assertEquals(2400, AcademyCamera.wheel(2390, 1));
		assertEquals(-150, AcademyCamera.wheel(-100, -3));
		AcademyCamera.set(true, false, 0, 25, false, false); // RuneLite's own defaults: the game's limits, slower wheel
		assertEquals(250, AcademyCamera.minZoom());
		assertEquals(1200, AcademyCamera.maxZoom());
		assertEquals(625, AcademyCamera.wheel(600, 1));
		AcademyCamera.set(true, true, 99999, 0, false, false);
		assertEquals("the outer limit is capped", 3600, AcademyCamera.maxZoom());
		assertEquals("a step is at least 1", 601, AcademyCamera.wheel(600, 1));
	}

	@Test
	public void switchingOffBringsTheZoomAndPitchBack() {
		on();
		Camera.ZOOM = 2000;
		Camera.pitchTarget = 500;
		AcademyCamera.set(false, true, 1200, 50, true, true);
		assertEquals(1200, Camera.ZOOM);
		assertEquals(383, Camera.pitchTarget, 0);
		on();
		Camera.ZOOM = -150;
		AcademyCamera.set(true, false, 1200, 50, true, true); // inner limit off
		assertEquals(250, Camera.ZOOM);
	}

	@Test
	public void aSavedZoomIsKeptForThePluginThatStartsLater() {
		assertEquals(3000, AcademyCamera.clampSaved(3000));
		assertEquals(-150, AcademyCamera.clampSaved(-999));
		assertEquals(3600, AcademyCamera.clampSaved(99999));
	}

	@Test
	public void theSliderSpansTheLimitsOfTheMoment() {
		assertEquals(0, AcademyCamera.toSlider(250));
		assertEquals(1000, AcademyCamera.toSlider(1200));
		assertEquals(250, AcademyCamera.fromSlider(0));
		assertEquals(1200, AcademyCamera.fromSlider(1000));
		assertEquals("the game's start, 600, comes back where it was", 600, AcademyCamera.fromSlider(AcademyCamera.toSlider(600)));
		on();
		assertEquals(-150, AcademyCamera.fromSlider(0));
		assertEquals(2400, AcademyCamera.fromSlider(1000));
		assertEquals(2400, AcademyCamera.fromSlider(5000));
		for (int z = -150; z <= 2400; z += 7) {
			assertTrue("within a step of the slider: " + z, Math.abs(AcademyCamera.fromSlider(AcademyCamera.toSlider(z)) - z) <= 3);
		}
	}

	@Test
	public void thePitchCanGoLowAndStraightDown() {
		on();
		assertEquals(64, AcademyCamera.minPitch());
		assertEquals(512, AcademyCamera.maxPitch());
		Camera.pitchTarget = 600;
		Camera.cameraX = Camera.cameraY = 0; // clampCameraAngle also looks at the ground under the camera
		Camera.clampCameraAngle();
		assertEquals(512, Camera.pitchTarget, 0);
		Camera.pitchTarget = 10;
		Camera.clampCameraAngle();
		assertEquals(64, Camera.pitchTarget, 0);
	}

	@Test
	public void farZoomDrawsTheCamerasOwnDistanceFurther() {
		on();
		assertEquals(72, AcademyCamera.tiles(40));
		Camera.ZOOM = 2400;
		Camera.cameraPitch = 300;
		assertEquals(5600 + 3300, AcademyCamera.depth(5600));
		assertEquals("models as deep as the ground", 8900, AcademyCamera.modelFar);
		Camera.ZOOM = -150;
		Camera.cameraPitch = 128;
		assertEquals(3500 + 234, AcademyCamera.depth(3500));
		assertEquals(3734, AcademyCamera.modelFar);
		Camera.ZOOM = 3600;
		Camera.cameraPitch = 512;
		assertTrue("fits the scene's short", AcademyCamera.depth(30000) <= Short.MAX_VALUE);
		AcademyCamera.set(true, true, 1200, 50, true, false); // far drawing off
		assertEquals(40, AcademyCamera.tiles(40));
		assertEquals(5600, AcademyCamera.depth(5600));
		assertEquals(3500, AcademyCamera.modelFar);
	}

	private static MouseEvent press(int button, int x, int y) {
		int mask = button == MouseEvent.BUTTON2 ? InputEvent.BUTTON2_DOWN_MASK : button == MouseEvent.BUTTON3 ? InputEvent.BUTTON3_DOWN_MASK : InputEvent.BUTTON1_DOWN_MASK;
		return new MouseEvent(new Canvas(), MouseEvent.MOUSE_PRESSED, 0, mask, x, y, 1, false, button);
	}

	private static MouseEvent drag(int button, int x, int y) {
		int mask = button == MouseEvent.BUTTON2 ? InputEvent.BUTTON2_DOWN_MASK : InputEvent.BUTTON3_DOWN_MASK;
		return new MouseEvent(new Canvas(), MouseEvent.MOUSE_DRAGGED, 0, mask, x, y, 1, false, 0);
	}

	private static MouseEvent release(int button) {
		return new MouseEvent(new Canvas(), MouseEvent.MOUSE_RELEASED, 0, 0, 0, 0, 1, false, button);
	}

	private static void menu(int... actions) {
		MiniMenu.size = actions.length;
		System.arraycopy(shorts(actions), 0, MiniMenu.actions, 0, actions.length);
	}

	private static short[] shorts(int... v) {
		short[] s = new short[v.length];
		for (int i = 0; i < v.length; i++) {
			s[i] = (short) v[i];
		}
		return s;
	}

	@Test
	public void offTheMouseIsTheGamesOwn() {
		AcademyCamera.setControls(true, true, false, true, false, false, false, 300, true, AcademyCamera.CTRL_RESET, 600, true);
		MouseEvent e = press(MouseEvent.BUTTON2, 10, 10);
		assertSame(e, AcademyCamera.pressed(e));
		menu(MiniMenu.WALK_HERE, 1005);
		e = press(MouseEvent.BUTTON3, 10, 10);
		assertSame(e, AcademyCamera.pressed(e));
		assertFalse(AcademyCamera.dragged(drag(MouseEvent.BUTTON3, 50, 10)));
		assertEquals(1.0, AcademyCamera.speed(), 0);
		assertTrue(AcademyCamera.shake());
		assertEquals(300, AcademyCamera.pushUp(300));
	}

	@Test
	public void theMiddleButtonTurnsTheCamera() {
		on();
		Camera.cameraX = Camera.cameraY = 0;
		Camera.yawTarget = 100;
		Camera.pitchTarget = 200;
		assertNull("the camera takes the press", AcademyCamera.pressed(press(MouseEvent.BUTTON2, 100, 100)));
		assertTrue(AcademyCamera.dragged(drag(MouseEvent.BUTTON2, 140, 80))); // right 40, up 20
		assertEquals("applied on the game's thread, not before", 100, Camera.yawTarget, 0);
		AcademyCamera.loop();
		assertEquals(100 + 40 * AcademyCamera.YAW_PER_PIXEL, Camera.yawTarget, 0.001);
		assertEquals("up raises the camera", 200 + 20 * AcademyCamera.PITCH_PER_PIXEL, Camera.pitchTarget, 0.001);
		AcademyCamera.released(release(MouseEvent.BUTTON2));
		assertFalse(AcademyCamera.dragged(drag(MouseEvent.BUTTON2, 200, 80)));
		// inverted and twice as fast
		AcademyCamera.setControls(false, true, false, true, false, true, true, 200, false, AcademyCamera.CTRL_NONE, 600, false);
		Camera.yawTarget = 500;
		Camera.pitchTarget = 200;
		AcademyCamera.pressed(press(MouseEvent.BUTTON2, 0, 0));
		AcademyCamera.dragged(drag(MouseEvent.BUTTON2, 10, 10));
		AcademyCamera.loop();
		assertEquals(500 - 10 * AcademyCamera.YAW_PER_PIXEL * 2, Camera.yawTarget, 0.001);
		assertEquals(200 + 10 * AcademyCamera.PITCH_PER_PIXEL * 2, Camera.pitchTarget, 0.001);
		assertEquals("the arrow keys too", 2.0, AcademyCamera.speed(), 0);
	}

	@Test
	public void middleButtonOpensMenuIsARightPress() {
		on();
		AcademyCamera.setControls(false, true, false, true, true, false, false, 100, false, AcademyCamera.CTRL_NONE, 600, false);
		MouseEvent e = AcademyCamera.pressed(press(MouseEvent.BUTTON2, 30, 40));
		assertEquals(MouseEvent.BUTTON3, e.getButton());
		assertTrue("Mouse.mousePressed reads the right button from the modifiers", (e.getModifiersEx() & InputEvent.BUTTON3_DOWN_MASK) != 0);
		assertEquals(0, e.getModifiersEx() & InputEvent.BUTTON2_DOWN_MASK);
		assertEquals(30, e.getX());
		assertEquals(40, e.getY());
	}

	@Test
	public void rightClickMovesCameraOverTheGameUnlessThereIsAMenuWorthOpening() {
		on();
		AcademyCamera.setControls(true, true, false, true, false, false, false, 100, false, AcademyCamera.CTRL_NONE, 600, false);
		menu(1005, MiniMenu.WALK_HERE); // bare ground
		assertNull(AcademyCamera.pressed(press(MouseEvent.BUTTON3, 5, 5)));
		AcademyCamera.released(release(MouseEvent.BUTTON3));
		menu(1005, MiniMenu.WALK_HERE, MiniMenu.NPC_EXAMINE, 2000 + MiniMenu.NPC_ACTION_2); // a monster (Attack put below)
		MouseEvent e = press(MouseEvent.BUTTON3, 5, 5);
		assertSame("its menu opens", e, AcademyCamera.pressed(e));
		assertFalse("and blocks the camera", AcademyCamera.dragged(drag(MouseEvent.BUTTON3, 50, 5)));
		menu(1005, MiniMenu.WALK_HERE, MiniMenu.LOC_ACTION_EXAMINE); // scenery with Examine only
		assertNull(AcademyCamera.pressed(press(MouseEvent.BUTTON3, 5, 5)));
		AcademyCamera.released(release(MouseEvent.BUTTON3));
		AcademyCamera.setControls(true, true, true, false, false, false, false, 100, false, AcademyCamera.CTRL_NONE, 600, false);
		e = press(MouseEvent.BUTTON3, 5, 5);
		assertSame("Right-click examine", e, AcademyCamera.pressed(e));
		assertTrue("the menu does not block the camera", AcademyCamera.dragged(drag(MouseEvent.BUTTON3, 50, 5)));
		AcademyCamera.released(release(MouseEvent.BUTTON3));
		menu(1005, MiniMenu.COMPONENT_ACTION_CLOSE); // over an interface
		e = press(MouseEvent.BUTTON3, 5, 5);
		assertSame(e, AcademyCamera.pressed(e));
		e = press(MouseEvent.BUTTON1, 5, 5);
		assertSame("a left click is the game's", e, AcademyCamera.pressed(e));
	}

	@Test
	public void theMenuIsReadForWhatIsUnderTheCursor() {
		assertEquals(AcademyCamera.NOT_SCENE, AcademyCamera.sceneMenu(1, shorts(1005)));
		assertEquals(AcademyCamera.NOTHING, AcademyCamera.sceneMenu(2, shorts(1005, MiniMenu.WALK_HERE)));
		assertEquals(AcademyCamera.NOTHING, AcademyCamera.sceneMenu(2, shorts(1005, 2000 + MiniMenu.WALK_HERE)));
		assertEquals(AcademyCamera.EXAMINE, AcademyCamera.sceneMenu(3, shorts(1005, MiniMenu.WALK_HERE, MiniMenu.OBJ_EXAMINE)));
		assertEquals(AcademyCamera.ENTITY, AcademyCamera.sceneMenu(3, shorts(1005, MiniMenu.WALK_HERE, MiniMenu.PLAYER_ACTION_TRADE)));
		assertEquals("only the first size entries", AcademyCamera.NOTHING, AcademyCamera.sceneMenu(2, shorts(1005, MiniMenu.WALK_HERE, MiniMenu.LOC_ACTION_1)));
	}

	@Test
	public void ctrlZoomsToTheResetPosition() {
		on();
		AcademyCamera.setControls(false, true, false, true, false, false, false, 100, false, AcademyCamera.CTRL_HOLD, 2000, false);
		Camera.ZOOM = 700;
		Keyboard.pressedKeys[Keyboard.KEY_CTRL] = true;
		AcademyCamera.loop();
		assertEquals("held: the reset zoom", 2000, Camera.ZOOM);
		AcademyCamera.loop();
		assertEquals(2000, Camera.ZOOM);
		Keyboard.pressedKeys[Keyboard.KEY_CTRL] = false;
		AcademyCamera.loop();
		assertEquals("let go: back", 700, Camera.ZOOM);
		AcademyCamera.setControls(false, true, false, true, false, false, false, 100, false, AcademyCamera.CTRL_RESET, 9999, false);
		Keyboard.pressedKeys[Keyboard.KEY_CTRL] = true;
		AcademyCamera.loop();
		assertEquals("pressed: reset, inside the limits", 2400, Camera.ZOOM);
		Camera.ZOOM = 800;
		AcademyCamera.loop();
		assertEquals("only once a press", 800, Camera.ZOOM);
		AcademyCamera.setControls(false, true, false, true, false, false, false, 100, false, AcademyCamera.CTRL_NONE, 2000, false);
		Keyboard.pressedKeys[Keyboard.KEY_CTRL] = false;
		AcademyCamera.loop();
		Keyboard.pressedKeys[Keyboard.KEY_CTRL] = true;
		AcademyCamera.loop();
		assertEquals("None: Ctrl is the game's", 800, Camera.ZOOM);
	}

	@Test
	public void shakeAndPushUpCanBeSwitchedOff() {
		on();
		assertTrue(AcademyCamera.shake());
		assertEquals(300, AcademyCamera.pushUp(300));
		AcademyCamera.setControls(false, true, false, true, false, false, false, 100, true, AcademyCamera.CTRL_NONE, 600, true);
		assertFalse(AcademyCamera.shake());
		assertEquals(0, AcademyCamera.pushUp(300));
	}

	/**
	 * The lines in the game's own files the Camera plugin hangs on. A change that rewrites one of these places drops the
	 * line without a conflict anyone would notice until the plugin is switched on: this says which.
	 */
	@Test
	public void theGamesFilesStillCallIt() throws Exception {
		assertEquals("the plugin is on the list", 1, count(src("net/runelite/client/plugins/PluginManager.java"), "camera.CameraPlugin.class"));
		assertEquals("AcademyZoom.apply: the wheel", 1, count(src("rt4/AcademyZoom.java"), "Camera.ZOOM = AcademyCamera.wheel(Camera.ZOOM, wheel);"));
		String settings = src("rt4/AcademySettings.java");
		assertEquals("All Settings' Camera zoom slider", 1, count(settings, "() -> AcademyCamera.toSlider(Camera.ZOOM), v -> Camera.ZOOM = AcademyCamera.fromSlider(v)"));
		assertEquals("AcademySettings.load", 1, count(settings, "Camera.ZOOM = AcademyCamera.clampSaved("));
		assertEquals("::zoom", 1, count(src("rt4/AcademyChat.java"), "Camera.ZOOM = AcademyCamera.clampZoom("));
		String camera = src("rt4/Camera.java");
		assertEquals("Camera.clampCameraAngle", 2, count(camera, "pitchTarget = AcademyCamera.minPitch();") + count(camera, "pitchTarget = AcademyCamera.maxPitch();"));
		assertEquals(1, count(camera, "if (pitchTarget < AcademyCamera.minPitch())"));
		assertEquals(1, count(camera, "if (pitchTarget > AcademyCamera.maxPitch())"));
		assertEquals("LoginManager: the scene's tiles", 1, count(src("rt4/LoginManager.java"), "AcademyCamera.tiles(GlobalJsonConfig.drawDistance())"));
		assertEquals("SceneGraph: the ground's depth", 1, count(src("rt4/SceneGraph.java"), "viewDistance = (short) AcademyCamera.depth(GlobalJsonConfig.drawDistance() * 140);"));
		assertEquals("SoftwareModel.render: the models' far clip", 1, count(src("rt4/SoftwareModel.java"), "d >= AcademyCamera.modelFar"));
		assertEquals("no 3500 left in SoftwareModel.render's clip", 0, count(src("rt4/SoftwareModel.java"), "d >= 3500"));
		String mouse = src("rt4/Mouse.java");
		assertEquals("Mouse.mousePressed", 1, count(mouse, "if ((event = AcademyCamera.pressed(event)) == null) return;"));
		assertEquals("Mouse.mouseDragged", 1, count(mouse, "if (AcademyCamera.dragged(event)) return;"));
		assertEquals("Mouse.mouseReleased", 1, count(mouse, "AcademyCamera.released(event);"));
		assertEquals("Protocol: each loop", 1, count(src("rt4/Protocol.java"), "AcademyCamera.loop();"));
		assertEquals("GameShell.mainInputLoop: the arrow keys' speed", 2, count(src("rt4/GameShell.java"), ") * AcademyCamera.speed();"));
		String script = src("rt4/ScriptRunner.java");
		assertEquals("ScriptRunner: the push up near buildings", 1, count(script, "if (savedRenderX < AcademyCamera.pushUp(Camera.maxPitchDistance / 256)) {"));
		assertEquals("ScriptRunner: camera shake", 1, count(script, "if (Camera.customCameraActive[i] && AcademyCamera.shake()) {"));
	}

	static String src(String path) throws Exception {
		return new String(Files.readAllBytes(Paths.get("src/main/java", path)), StandardCharsets.UTF_8);
	}

	static int count(String s, String what) {
		int n = 0;
		for (int i = s.indexOf(what); i >= 0; i = s.indexOf(what, i + 1)) {
			n++;
		}
		return n;
	}
}
