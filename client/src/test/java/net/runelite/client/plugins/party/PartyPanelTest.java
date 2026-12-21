package net.runelite.client.plugins.party;

import org.junit.Test;
import static org.junit.Assert.*;

public class PartyPanelTest
{
	@Test public void anExpiredBarDoesNotBecomeADeath()
	{
		assertEquals(-1, PartyPanelPlugin.health(-1, -1));
		assertEquals(0, PartyPanelPlugin.health(0, 255));
		assertEquals(1, PartyPanelPlugin.health(1, 255));
		assertEquals(100, PartyPanelPlugin.health(255, 255));
	}
}
