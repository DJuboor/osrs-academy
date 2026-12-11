package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Watch mode's login (AcademyWatch): --watch names the character, and a watch logs in with its own opcode, never 16 or 18. */
public class AcademyWatchTest
{
	@Test
	public void watchNamesACharacterAndItsLoginsAreWatches()
	{
		assertFalse(AcademyWatch.on());
		assertEquals(16, AcademyWatch.opcode(false));
		assertEquals(18, AcademyWatch.opcode(true));
		AcademyWatch.start(new String[] {"--config", "config.json", "--watch", "Walk Alt@express"});
		assertTrue(AcademyWatch.on());
		assertEquals("walk_alt", AcademyWatch.target());
		assertEquals("a watch's login, also when it reconnects", AcademyWatch.LOGIN, AcademyWatch.opcode(true));
		assertEquals(AcademyWatch.LOGIN, AcademyWatch.opcode(false));
		AcademyWatch.loggedOutByPlayer();
		assertFalse("the player's own Logout ends it", AcademyWatch.on());
	}
}
