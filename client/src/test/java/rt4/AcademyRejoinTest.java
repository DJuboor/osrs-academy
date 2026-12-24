package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyRejoinTest {
	private static final long T = 1_000_000L;

	/** Only a session that closed with the update timer at its end rejoins: not one with no timer, nor a logout mid-countdown. */
	@Test
	public void onlyTheUpdatesEndRejoins() {
		assertFalse(AcademyRejoin.updateEnded(0));
		assertTrue(AcademyRejoin.updateEnded(1)); // the timer stays at 1 once it has run out
		assertTrue(AcademyRejoin.updateEnded(AcademyRejoin.END_LOOPS));
		assertFalse(AcademyRejoin.updateEnded(AcademyRejoin.END_LOOPS + 1));
		assertFalse(AcademyRejoin.updateEnded(120 * 50)); // a logout with two minutes to go
	}

	/** A login every few seconds, none while another is under way or a client update is staged, until five minutes are up. */
	@Test
	public void triesEveryFewSecondsForFiveMinutes() {
		AcademyRejoin.start(7, T);
		assertTrue(AcademyRejoin.on());
		assertEquals(AcademyRejoin.Act.NONE, AcademyRejoin.tick(T + 1_000, false, false, 7)); // the world has only just gone
		assertEquals(AcademyRejoin.Act.TRY, AcademyRejoin.tick(T + AcademyRejoin.EVERY_MS, false, false, 7));
		assertEquals(AcademyRejoin.Act.NONE, AcademyRejoin.tick(T + AcademyRejoin.EVERY_MS + 100, false, false, 7));
		AcademyRejoin.answered(14); // being updated
		assertTrue(AcademyRejoin.on());
		assertEquals(AcademyRejoin.Act.NONE, AcademyRejoin.tick(T + 3 * AcademyRejoin.EVERY_MS, true, false, 7)); // a login under way
		assertEquals(AcademyRejoin.Act.NONE, AcademyRejoin.tick(T + 3 * AcademyRejoin.EVERY_MS, false, true, 7)); // the relaunch logs back in
		assertEquals(AcademyRejoin.Act.TRY, AcademyRejoin.tick(T + 3 * AcademyRejoin.EVERY_MS, false, false, 7));
		assertEquals(AcademyRejoin.Act.GIVE_UP, AcademyRejoin.tick(T + AcademyRejoin.WINDOW_MS + 1, false, false, 7));
		assertFalse(AcademyRejoin.on());
		assertEquals(AcademyRejoin.Act.NONE, AcademyRejoin.tick(T + AcademyRejoin.WINDOW_MS + AcademyRejoin.EVERY_MS * 2, false, false, 7));
	}

	/** In, or a refusal that waiting will not change, ends it; the world still restarting does not. */
	@Test
	public void theWorldsAnswerEndsItOrNot() {
		for (int reply : new int[]{1, 5, 8, 13, 14, 20, 21}) {
			AcademyRejoin.start(7, T);
			AcademyRejoin.answered(reply);
			assertTrue("reply " + reply, AcademyRejoin.on());
		}
		for (int reply : new int[]{2, 3, 4, 6, 7, 12, 17}) {
			AcademyRejoin.start(7, T);
			AcademyRejoin.answered(reply);
			assertFalse("reply " + reply, AcademyRejoin.on());
		}
	}

	/** The person's own word or hop to another world stops it. */
	@Test
	public void thePersonStopsIt() {
		AcademyRejoin.start(7, T);
		AcademyRejoin.stop();
		assertEquals(AcademyRejoin.Act.NONE, AcademyRejoin.tick(T + AcademyRejoin.EVERY_MS, false, false, 7));
		AcademyRejoin.start(7, T);
		assertEquals(AcademyRejoin.Act.NONE, AcademyRejoin.tick(T + AcademyRejoin.EVERY_MS, false, false, 9));
		assertFalse(AcademyRejoin.on());
		assertEquals(AcademyRejoin.Act.NONE, AcademyRejoin.tick(T + 2 * AcademyRejoin.EVERY_MS, false, false, 7));
	}

	/** The check of the world's files is a login under way: no second try beside it, and the five minutes run on. */
	@Test
	public void theFileCheckIsATryUnderWay() {
		AcademyRejoin.start(7, T);
		assertEquals(AcademyRejoin.Act.TRY, AcademyRejoin.tick(T + AcademyRejoin.EVERY_MS, false, false, 7));
		assertEquals(AcademyRejoin.Act.NONE, AcademyRejoin.tick(T + 10 * AcademyRejoin.EVERY_MS, true, false, 7));
		AcademyRejoin.stop(); // a click while the files load: the login that waited for them asks on() and stays out
		assertFalse(AcademyRejoin.on());
	}

	private static void press(int code, char c) {
		InterfaceList.keyQueueSize = 1;
		InterfaceList.keyCodes[0] = code;
		InterfaceList.keyChars[0] = c;
		AcademyLogin.handleKeys();
	}

	/** An arrow or a chat line held as the world goes leaves it on, and types nothing into the box; Escape ends it. */
	@Test
	public void noKeyButEscapeEndsIt() {
		AcademyRejoin.start(7, T);
		press(Keyboard.KEY_LEFT, (char) 0);
		press(0, 'h');
		assertTrue(AcademyRejoin.on());
		press(AcademyRejoin.KEY_ESCAPE, (char) 27);
		assertFalse(AcademyRejoin.on());
	}
}
