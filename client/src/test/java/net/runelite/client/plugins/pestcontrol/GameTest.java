package net.runelite.client.plugins.pestcontrol;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GameTest
{
	@Test
	public void theWorldsShieldLinesDropTheirPortalsShield()
	{
		Game game = new Game();
		game.fall("Yellow");
		assertFalse(game.getYellow().isShielded());
		assertTrue(game.getPurple().isShielded());
		assertTrue(PestControlOverlay.isZero(" 0"));
		assertFalse(PestControlOverlay.isZero("200"));
		assertFalse(PestControlOverlay.isZero(null));
	}
}
