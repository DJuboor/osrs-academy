package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

public class AcademyReconnectTest {
	@After
	public void reset() {
		LoginManager.step = 0;
		LoginManager.reply = -2;
		LoginManager.held = 0;
	}

	/** A lost connection's login the world answers "already logged in" is tried again every two seconds, for forty in all; then the title screen. */
	@Test
	public void aSessionTheWorldStillHoldsIsWaitedFor() {
		LoginManager.held = 0;
		int tries = 0;
		for (int loop = 0; loop < LoginManager.HELD_LOOPS; loop++) {
			LoginManager.reply = 5; // the last answer, or the last try's
			LoginManager.step = 0;
			assertTrue("loop " + loop, LoginManager.triesAgain());
			if (LoginManager.step == 1) { // a login under way
				assertEquals(-3, LoginManager.reply);
				tries++;
			}
		}
		assertEquals(20, tries);
		LoginManager.reply = 5;
		LoginManager.step = 0;
		assertFalse(LoginManager.triesAgain());
		assertEquals(0, LoginManager.step);
	}
}
