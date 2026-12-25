package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The game's last picture over a rejoin after an update: when it goes up, what it says, and what takes it down. */
public class AcademyRejoinCoverTest {
	private static final long T = 1_000_000L;

	private final FrameBuffer was = SoftwareRaster.frameBuffer;

	@Before
	public void inTheGame() {
		SoftwareRaster.frameBuffer = FrameBuffer.create(4, 3, new java.awt.Canvas());
		Player.usernameInput = JagString.of("zander");
		Player.rebootTimer = 1;
		Protocol.logoutOnDisconnectTimer = 0;
	}

	@After
	public void off() {
		AcademyRejoin.stop();
		AcademyRejoin.uncover();
		SoftwareRaster.frameBuffer = was;
		Player.usernameInput = null;
		Player.rebootTimer = 0;
		Protocol.logoutOnDisconnectTimer = 0;
	}

	/** The session the update ended is gone back into; the person's own Logout as the timer ends, or one with no timer, is not. */
	@Test
	public void onlyTheUpdatesOwnEndIsCovered() {
		assertTrue(AcademyLogin.rejoins());
		Protocol.logoutOnDisconnectTimer = 250; // the Logout button
		assertFalse(AcademyLogin.rejoins());
		Protocol.logoutOnDisconnectTimer = 0;
		Player.rebootTimer = 0; // a logout or a lost connection on any other day
		assertFalse(AcademyLogin.rejoins());
	}

	/** It stays through the world's answer and the loading, until the game has been drawn under it with its interface there. */
	@Test
	public void itStaysUntilTheGameIsDrawn() {
		AcademyRejoin.cover();
		AcademyRejoin.start(7, T);
		AcademyRejoin.stop(); // in the game (AcademyLogin.loggedIn)
		assertTrue(AcademyRejoin.covering());
		for (int i = 0; i < 50; i++) {
			assertFalse(AcademyRejoin.drawn(false)); // the scene alone
		}
		for (int i = 1; i < AcademyRejoin.UNDER; i++) {
			assertFalse(AcademyRejoin.drawn(true));
			assertTrue(AcademyRejoin.covering());
		}
		assertTrue(AcademyRejoin.drawn(true));
		assertFalse(AcademyRejoin.covering());
	}

	/** An arrow still held as the world goes leaves the camera where the picture shows it. */
	@Test
	public void aHeldArrowTurnsNothingUnderIt() {
		client c = new client();
		double yaw = Camera.yawTarget;
		c.renderDelta = 20_000_000L;
		Keyboard.pressedKeys[Keyboard.KEY_LEFT] = true;
		try {
			AcademyRejoin.cover();
			c.mainInputLoop();
			assertEquals(yaw, Camera.yawTarget, 0);
		} finally {
			Keyboard.pressedKeys[Keyboard.KEY_LEFT] = false;
			Camera.yawTarget = yaw;
		}
	}

	/** The side tab that was open is the one whose button is lit. */
	@Test
	public void theOpenSideTabIsKnown() {
		int top = InterfaceList.topLevelInterface;
		Component[][] all = InterfaceList.components;
		Component stats = new Component(), pack = new Component();
		stats.ops = new JagString[] {JagString.of("Stats")};
		pack.ops = new JagString[] {JagString.of("Inventory")};
		try {
			InterfaceList.topLevelInterface = 0;
			InterfaceList.components = new Component[][] {{null, stats, pack}};
			assertEquals(null, AcademyHotkeys.shown());
			pack.spriteId = 1030;
			assertEquals("Inventory", AcademyHotkeys.shown());
		} finally {
			InterfaceList.topLevelInterface = top;
			InterfaceList.components = all;
		}
	}

	/** A page loaded anew has the camera and the side tab of the one before it. */
	@Test
	public void aNewPageLooksTheSameWay() {
		double yaw = Camera.yawTarget, pitch = Camera.pitchTarget;
		try {
			AcademyRejoin.coveredByPage("600,200,3,Worn Equipment");
			assertEquals("600,200,3,Worn Equipment", AcademyRejoin.view());
			AcademyRejoin.coveredByPage("5,128,0,");
			assertEquals("5,128,0,", AcademyRejoin.view());
		} finally {
			AcademyRejoin.pageCovers = false;
			Camera.yawTarget = yaw;
			Camera.pitchTarget = pitch;
			MiniMap.zoomOffset = 0;
		}
	}

	/** A click or Escape ends it, and the box says so, but not in the first moment: what was pressed as the world went was the game's. */
	@Test
	public void theBoxSaysWhatAClickDoes() {
		AcademyRejoin.cover();
		AcademyRejoin.start(7, T);
		long early = T + AcademyRejoin.GRACE_MS - 1, later = T + AcademyRejoin.GRACE_MS;
		assertEquals("Updating...", AcademyRejoin.text(early));
		assertFalse(AcademyRejoin.ends(true, true, early));
		assertEquals("Updating...<br>Click to cancel.", AcademyRejoin.text(later));
		assertTrue(AcademyRejoin.ends(false, true, later));
		assertTrue(AcademyRejoin.ends(true, false, later));
		assertFalse(AcademyRejoin.ends(false, false, later)); // any other key
	}
}
