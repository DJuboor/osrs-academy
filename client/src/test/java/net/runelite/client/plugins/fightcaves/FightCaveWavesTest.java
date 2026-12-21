package net.runelite.client.plugins.fightcaves;

import net.runelite.api.ChatMessageType;
import org.junit.Test;
import static net.runelite.client.plugins.fightcaves.FightCaveWavesPlugin.*;
import static org.junit.Assert.*;

public class FightCaveWavesTest
{
	@Test public void trustsOnlyGameMessagesAndHandlesExpress()
	{
		assertEquals(31, parse(ChatMessageType.GAMEMESSAGE, "Current wave: 31."));
		assertEquals(0, parse(ChatMessageType.PUBLICCHAT, "Current wave: 63."));
		assertEquals(0, parse(ChatMessageType.GAMEMESSAGE, "Current wave: 64."));
		assertEquals("Mage", composition(31));
		assertEquals("Mage, Melee, Ranger, Blob, Bat", composition(57));
		assertEquals("2x Mage", composition(62));
		assertEquals("Jad", composition(63));
	}
}
