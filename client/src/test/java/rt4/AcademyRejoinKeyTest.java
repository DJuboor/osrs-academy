package rt4;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

/** What the person does while a rejoin goes on: only a click or Escape ends it. */
public class AcademyRejoinKeyTest {
	@After
	public void off() {
		AcademyRejoin.stop();
		InterfaceList.keyQueueSize = 0;
	}

	private static void press(int code, char c) {
		InterfaceList.keyQueueSize = 1;
		InterfaceList.keyCodes[0] = code;
		InterfaceList.keyChars[0] = c;
		AcademyLogin.handleKeys();
	}

	/** An arrow or a chat line held as the world goes leaves it on, and types nothing into the box; Escape ends it. */
	@Test
	public void onlyEscapeEndsIt() {
		AcademyRejoin.start(7, 1_000L);
		press(96, (char) 0); // the left arrow
		press(0, 'h');
		assertTrue(AcademyRejoin.on());
		press(13, (char) 27);
		assertFalse(AcademyRejoin.on());
	}
}
