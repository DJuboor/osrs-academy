package net.runelite.client.plugins.runecraft;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * academy: what's in this world's essence pouches, as the world sends it (the server's PouchManager.sendCounts; OSRS
 * sends varbits, which RuneLite reads): varp FIRST_VARP + the pouch's place is amount | room << 12 | (fills left before
 * its next decay + 1) << 24, at login and whenever a pouch changes. A pouch holds what the world's pouch size dial makes
 * it (ten times 2009's in Express), so nothing is worked out here: playing the world's rules over each click with
 * 2009's sizes counted 6 in a medium pouch that held 60. A world that sends nothing leaves the varp 0.
 */
final class EssencePouches
{
	static final int FIRST_VARP = 3550;

	@AllArgsConstructor
	@Getter
	enum Pouch
	{
		SMALL(5509, -1),
		MEDIUM(5510, 5511),
		LARGE(5512, 5513),
		GIANT(5514, 5515),
		ULTRA(15680, -1); // the server's UltraPouch: FIRST_VARP + 4 is amount | room << 14, as it holds up to 10,000; it never decays

		private final int itemId;
		private final int decayedId;

		static Pouch forItem(int itemId)
		{
			for (Pouch pouch : values())
			{
				if (pouch.itemId == itemId || pouch.decayedId == itemId)
				{
					return pouch;
				}
			}
			return null;
		}
	}

	private EssencePouches()
	{
	}

	/** Whether the world has sent this pouch (its room is never 0). */
	static boolean sent(int varp)
	{
		return varp != 0;
	}

	static int amount(int varp)
	{
		return varp & 0xFFF;
	}

	static int amount(Pouch pouch, int varp)
	{
		return pouch == Pouch.ULTRA ? varp & 0x3FFF : amount(varp);
	}

	/** The room it has: less than its size once it has decayed. */
	static int room(int varp)
	{
		return varp >>> 12 & 0xFFF;
	}

	static int room(Pouch pouch, int varp)
	{
		return pouch == Pouch.ULTRA ? varp >>> 14 & 0x3FFF : room(varp);
	}

	/** Fills left before its next decay, -1 for a pouch that never decays. */
	static int fillsLeft(int varp)
	{
		return (varp >>> 24) - 1;
	}

	static int fillsLeft(Pouch pouch, int varp)
	{
		return pouch == Pouch.ULTRA ? -1 : fillsLeft(varp);
	}
}
