package net.runelite.client.plugins.poison;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PoisonPluginTest
{
	/** The world's poison varp is OSRS's: a poison's severity hits for a fifth of it, rounded up; venom is past a million. */
	@Test
	public void theNextHitFromTheWorldsVarp()
	{
		assertEquals(4, PoisonPlugin.nextDamage(20));
		assertEquals(1, PoisonPlugin.nextDamage(1));
		assertEquals("venom's first hit", 6, PoisonPlugin.nextDamage(1_000_000));
		assertEquals(8, PoisonPlugin.nextDamage(1_000_001));
		assertEquals("venom's cap", 20, PoisonPlugin.nextDamage(1_000_020));
	}

	/** A poison hits every 30 of this world's ticks. */
	@Test
	public void aHitEveryThirtyTicks()
	{
		assertEquals(30L * net.runelite.api.Constants.GAME_TICK_LENGTH, PoisonPlugin.poisonTickMillis());
	}
}
