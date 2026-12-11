package net.runelite.client.plugins.cannon;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class CannonTest {
	@Test
	public void diagonalsAreInThreeArcsAxesInOne() {
		assertEquals(1, CannonPlugin.hitsPerTurn(0, 3));
		assertEquals(1, CannonPlugin.hitsPerTurn(-2, 0));
		assertEquals(2, CannonPlugin.hitsPerTurn(1, 3));
		assertEquals(2, CannonPlugin.hitsPerTurn(-3, -1));
		assertEquals(3, CannonPlugin.hitsPerTurn(2, 2));
		assertEquals(3, CannonPlugin.hitsPerTurn(-3, 3));
	}
}
