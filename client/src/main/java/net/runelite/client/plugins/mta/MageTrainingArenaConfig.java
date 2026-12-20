package net.runelite.client.plugins.mta;

import net.runelite.client.config.*;

@ConfigGroup("mageTrainingArena")
public interface MageTrainingArenaConfig extends Config
{
	// The four balances used by MTAShop, in shop order. A wand upgrade also consumes the previous wand.
	enum Goal
	{
		NONE(0, 0, 0, 0),
		BONES_TO_PEACHES(200, 300, 2000, 200),
		MAGES_BOOK(500, 550, 6000, 500),
		BEGINNER_WAND(30, 30, 300, 30),
		APPRENTICE_WAND(60, 60, 600, 60),
		TEACHER_WAND(150, 200, 1500, 150),
		MASTER_WAND(240, 240, 2400, 240),
		INFINITY_TOP(400, 450, 4000, 400),
		INFINITY_HAT(350, 400, 3000, 350),
		INFINITY_BOOTS(120, 120, 1200, 120),
		INFINITY_GLOVES(175, 225, 1500, 175),
		INFINITY_BOTTOMS(450, 500, 5000, 450);

		private final int[] prices;

		Goal(int... prices) { this.prices = prices; }

		int remaining(int room, int points)
		{
			int index = room == 198 ? 0 : room == 194 ? 1 : room == 195 ? 2 : 3;
			return Math.max(0, prices[index] - points);
		}
	}

	@ConfigItem(keyName = "reward", name = "Reward", description = "Show points still needed in each room. Wand prices assume the previous wand.")
	default Goal reward() { return Goal.BONES_TO_PEACHES; }
}
