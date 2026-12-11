package rt4;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyRuneLiteTest {
	/**
	 * The plugins' GameTick handlers read getLocalPlayer() unchecked, as RuneLite lets them: a tick is theirs only with
	 * the player in the world (OpponentInfoPlugin.onGameTick threw on each tick of a login still loading).
	 */
	@Test
	public void aTickIsThePluginsOnlyWithThePlayerInTheWorld() {
		Player self = PlayerList.self;
		int state = client.gameState;
		try {
			PlayerList.self = new Player();
			client.gameState = 25; // the login's map still loads: the first player updates have come
			assertFalse(AcademyRuneLite.ticking());
			client.gameState = 30;
			assertTrue(AcademyRuneLite.ticking());
			PlayerList.self = null;
			assertFalse(AcademyRuneLite.ticking());
		} finally {
			PlayerList.self = self;
			client.gameState = state;
		}
	}
}
