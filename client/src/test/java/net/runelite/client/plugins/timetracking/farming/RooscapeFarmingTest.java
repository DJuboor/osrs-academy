package net.runelite.client.plugins.timetracking.farming;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.runelite.client.plugins.timetracking.Tab;
import org.junit.Test;

/**
 * academy: the farming tracker reads this world's patches as the server writes them (content.skill.farming), and
 * times their growth as CropGrowth grows them.
 */
public class RooscapeFarmingTest
{
	/** The server's FarmingPatch varbits, in its order (FarmingTrackerVarpsTest checks the same list there). */
	static final int[] SERVER_PATCH_VARBITS = {
		708, 709, 710, 711, 713, 712, 714, 715, 3402,
		781, 780, 782, 783, 2788,
		728, 729, 730, 731, 5067,
		701, 700, 2953, 703, 702,
		704, 707, 705, 706, 4317,
		717, 718, 719, 716,
		732, 733, 735, 734,
		722, 720, 724,
		748, 746, 744, 4291, 726,
	};

	private static final FarmingWorld WORLD = new FarmingWorld();

	@Test
	public void everyServerPatchIsTrackedInTheServersOrder()
	{
		int[] byOrdinal = new int[SERVER_PATCH_VARBITS.length];
		Arrays.fill(byOrdinal, -1);
		Set<Integer> varbits = new HashSet<>();
		int bins = 0;
		for (FarmingPatch p : WORLD.getPatches())
		{
			assertTrue("varbit " + p.getVarbit() + " listed twice", varbits.add(p.getVarbit()));
			if (p.getImplementation() == PatchImplementation.COMPOST)
			{
				assertEquals(-1, p.getServerOrdinal());
				bins++;
				continue;
			}
			assertEquals("ordinal " + p.getServerOrdinal() + " twice", -1, byOrdinal[p.getServerOrdinal()]);
			byOrdinal[p.getServerOrdinal()] = p.getVarbit();
		}
		assertEquals(Arrays.toString(SERVER_PATCH_VARBITS), Arrays.toString(byOrdinal));
		assertEquals(4, bins); // CompostBins: Falador, Catherby, Port Phasmatys, Ardougne
	}

	@Test
	public void everyFarmingTabHasPatches()
	{
		for (Tab tab : Tab.FARMING_TABS)
		{
			assertTrue(tab.name(), WORLD.getTabs().get(tab) != null && !WORLD.getTabs().get(tab).isEmpty());
		}
	}

	private static void reads(PatchImplementation impl, int value, Produce produce, CropState state, int stage)
	{
		PatchState s = impl.forVarbitValue(value);
		assertNotNull(impl + " " + value, s);
		assertEquals(impl + " " + value, produce, s.getProduce());
		assertEquals(impl + " " + value, state, s.getCropState());
		assertEquals(impl + " " + value, stage, s.getStage());
	}

	@Test
	public void valuesReadAsTheServerWritesThem()
	{
		// weeds: 0 full, 3 raked (Patch.isWeedy, isEmptyAndWeeded)
		reads(PatchImplementation.HERB, 0, Produce.WEEDS, CropState.GROWING, 3);
		reads(PatchImplementation.ALLOTMENT, 3, Produce.WEEDS, CropState.GROWING, 0);
		// allotments, flowers, hops: planted value + stage; watered 0x40, diseased 0x80, dead both
		reads(PatchImplementation.ALLOTMENT, 8, Produce.POTATO, CropState.GROWING, 2);
		reads(PatchImplementation.ALLOTMENT, 8 | 0x40, Produce.POTATO, CropState.GROWING, 2);
		reads(PatchImplementation.ALLOTMENT, 10, Produce.POTATO, CropState.HARVESTABLE, 0);
		reads(PatchImplementation.ALLOTMENT, 8 | 0x80, Produce.POTATO, CropState.DISEASED, 2);
		reads(PatchImplementation.ALLOTMENT, 8 | 0xC0, Produce.POTATO, CropState.DEAD, 2);
		reads(PatchImplementation.ALLOTMENT, 60, Produce.WATERMELON, CropState.HARVESTABLE, 0);
		reads(PatchImplementation.HOPS, 61, Produce.JUTE, CropState.HARVESTABLE, 0);
		reads(PatchImplementation.FLOWER, 32, Produce.LIMPWURT, CropState.HARVESTABLE, 0);
		reads(PatchImplementation.FLOWER, 41, Produce.WHITE_LILY, CropState.HARVESTABLE, 0);
		reads(PatchImplementation.FLOWER, 36, Produce.SCARECROW, CropState.GROWING, 0);
		reads(PatchImplementation.FLOWER, 33, Produce.SCARECROW, CropState.HARVESTABLE, 0);
		// herbs (Patch.getHerbDiseaseValue, getHerbDeathValue)
		reads(PatchImplementation.HERB, 36, Produce.RANARR, CropState.HARVESTABLE, 0);
		reads(PatchImplementation.HERB, 128 + 4 * 3 + 1, Produce.RANARR, CropState.DISEASED, 2);
		reads(PatchImplementation.HERB, 128 + 13 * 3 + 2, Produce.TORSTOL, CropState.DISEASED, 3);
		reads(PatchImplementation.HERB, 171, Produce.ANYHERB, CropState.DEAD, 2);
		reads(PatchImplementation.HERB, 206, Produce.SPIRIT_WEED, CropState.GROWING, 2);
		reads(PatchImplementation.HERB, 212, Produce.SPIRIT_WEED, CropState.DISEASED, 2);
		reads(PatchImplementation.HERB, 196, Produce.GOUTWEED, CropState.HARVESTABLE, 0);
		reads(PatchImplementation.HERB, 199, Produce.GOUTWEED, CropState.DISEASED, 2);
		reads(PatchImplementation.HERB, 202, Produce.GOUTWEED, CropState.DEAD, 2);
		reads(PatchImplementation.HERB, 114, Produce.FELLSTALK, CropState.HARVESTABLE, 0);
		reads(PatchImplementation.HERB, 129, Produce.GUAM, CropState.DISEASED, 2); // a diseased Fellstalk is sent as Guam's
		// trees: grown is to check, then to chop, then the stump; diseased 0x40, dead 0x80
		reads(PatchImplementation.TREE, 59, Produce.MAGIC, CropState.GROWING, 11);
		reads(PatchImplementation.TREE, 60, Produce.MAGIC, CropState.HARVESTABLE, 0);
		reads(PatchImplementation.TREE, 61, Produce.MAGIC, CropState.HARVESTABLE, 0);
		reads(PatchImplementation.TREE, 62, Produce.MAGIC, CropState.GROWING, 0);
		reads(PatchImplementation.TREE, 10 | 0x40, Produce.OAK, CropState.DISEASED, 2);
		reads(PatchImplementation.TREE, 10 | 0xC0, Produce.OAK, CropState.DEAD, 2);
		// fruit trees: grown, a fruit more each regrowth to six; check +20, chopped +19, diseased +12, dead +18
		reads(PatchImplementation.FRUIT_TREE, 14, Produce.APPLE, CropState.HARVESTABLE, 0);
		reads(PatchImplementation.FRUIT_TREE, 20, Produce.APPLE, CropState.HARVESTABLE, 6);
		reads(PatchImplementation.FRUIT_TREE, 34, Produce.APPLE, CropState.HARVESTABLE, 6);
		reads(PatchImplementation.FRUIT_TREE, 33, Produce.APPLE, CropState.HARVESTABLE, 0);
		reads(PatchImplementation.FRUIT_TREE, 8 + 3 + 12, Produce.APPLE, CropState.DISEASED, 3);
		reads(PatchImplementation.FRUIT_TREE, 8 + 3 + 18, Produce.APPLE, CropState.DEAD, 3);
		reads(PatchImplementation.FRUIT_TREE, 212, Produce.PALM, CropState.HARVESTABLE, 6);
		// bushes: check 250 on, diseased +64/+65, dead +128/+129, poison ivy +12/+20
		reads(PatchImplementation.BUSH, 14, Produce.REDBERRIES, CropState.HARVESTABLE, 4);
		reads(PatchImplementation.BUSH, 254, Produce.WHITEBERRIES, CropState.HARVESTABLE, 4);
		reads(PatchImplementation.BUSH, 5 + 2 + 65, Produce.REDBERRIES, CropState.DISEASED, 2);
		reads(PatchImplementation.BUSH, 38 + 2 + 64, Produce.JANGERBERRIES, CropState.DISEASED, 2);
		reads(PatchImplementation.BUSH, 51 + 2 + 129, Produce.WHITEBERRIES, CropState.DEAD, 2);
		reads(PatchImplementation.BUSH, 26 + 2 + 128, Produce.DWELLBERRIES, CropState.DEAD, 2);
		reads(PatchImplementation.BUSH, 209, Produce.POISON_IVY, CropState.HARVESTABLE, 4);
		// the rest
		reads(PatchImplementation.SPIRIT_TREE, 20, Produce.SPIRIT_TREE, CropState.HARVESTABLE, 0);
		reads(PatchImplementation.SPIRIT_TREE, 44, Produce.SPIRIT_TREE, CropState.HARVESTABLE, 0);
		reads(PatchImplementation.SPIRIT_TREE, 8 + 5 + 24, Produce.SPIRIT_TREE, CropState.DEAD, 5);
		reads(PatchImplementation.BELLADONNA, 8, Produce.BELLADONNA, CropState.HARVESTABLE, 0);
		reads(PatchImplementation.BELLADONNA, 4 + 2 + 7, Produce.BELLADONNA, CropState.DEAD, 2);
		reads(PatchImplementation.MUSHROOM, 10, Produce.MUSHROOM, CropState.HARVESTABLE, 5);
		reads(PatchImplementation.MUSHROOM, 15, Produce.MUSHROOM, CropState.HARVESTABLE, 0);
		reads(PatchImplementation.MUSHROOM, 18, Produce.MUSHROOM, CropState.DISEASED, 3);
		reads(PatchImplementation.MUSHROOM, 40, Produce.MORCHELLA, CropState.HARVESTABLE, 0);
		reads(PatchImplementation.MUSHROOM, 26 + 3 + 14, Produce.MORCHELLA, CropState.DISEASED, 3);
		reads(PatchImplementation.CACTUS, 18, Produce.CACTUS, CropState.HARVESTABLE, 3);
		reads(PatchImplementation.CACTUS, 31, Produce.CACTUS, CropState.HARVESTABLE, 3);
		reads(PatchImplementation.CALQUAT, 34, Produce.CALQUAT, CropState.HARVESTABLE, 6);
		reads(PatchImplementation.CALQUAT, 4 + 2 + 21, Produce.CALQUAT, CropState.DEAD, 2);
		reads(PatchImplementation.EVIL_TURNIP, 4, Produce.EVIL_TURNIP, CropState.GROWING, 0);
		reads(PatchImplementation.EVIL_TURNIP, 5, Produce.EVIL_TURNIP, CropState.HARVESTABLE, 0);
		// compost bins (CompostBin.updateBit)
		reads(PatchImplementation.COMPOST, 0, Produce.COMPOST, CropState.EMPTY, 0);
		reads(PatchImplementation.COMPOST, 7, Produce.COMPOST, CropState.FILLING, 6);
		reads(PatchImplementation.COMPOST, 0x40, Produce.COMPOST, CropState.GROWING, 0);
		reads(PatchImplementation.COMPOST, 15 | 0x20, Produce.SUPERCOMPOST, CropState.HARVESTABLE, 14);
		assertEquals(Produce.ROTTEN_TOMATO, PatchImplementation.doneCompost(14 | 0x80).getProduce());
		assertNull(PatchImplementation.doneCompost(7));
	}

	@Test
	public void noCropOverlapsAnother()
	{
		// every crop's growing values are its own within its kind of patch
		for (Produce p : Produce.values())
		{
			if (p.getPatchImplementation() == null || p.getValue() < 0 || p == Produce.SCARECROW || p.getPatchImplementation() == PatchImplementation.COMPOST)
			{
				continue;
			}
			for (int s = 0; s < p.getGrowthStages(); s++)
			{
				reads(p.getPatchImplementation(), p.getValue() + s, p, CropState.GROWING, s);
			}
		}
	}

	private static final long T = 1_800_000_000L; // a whole five minutes (00:00 UTC)

	@Test
	public void growthCyclesAsCropGrowth()
	{
		// a cycle grows a patch due less than four minutes ahead
		assertEquals(T, FarmingTracker.growsAt(T, T + 239));
		assertEquals(T + 300, FarmingTracker.growsAt(T, T + 240));
		assertEquals(T + 300, FarmingTracker.nextCycle(T, T));
		assertEquals(T + 17, FarmingTracker.nextCycle(T + 17, T + 16)); // cycles at :17 past
		assertEquals(T + 317, FarmingTracker.nextCycle(T + 17, T + 17));

		// herbs planted a minute past: due 20 minutes on (Patch.plant), grown at the 20-minute cycles after
		PatchState planted = PatchImplementation.HERB.forVarbitValue(32);
		long plantedAt = T + 60;
		PatchPrediction p = FarmingTracker.predict(planted, plantedAt + 1200, plantedAt, T, 1.0);
		assertEquals(Produce.RANARR, p.getProduce());
		assertEquals(0, p.getStage());
		assertEquals(T + 1200 + 3 * 1200, p.getDoneEstimate()); // 20, 40, 60, 80 minutes on
		// half an hour on, two stages are done
		assertEquals(1, FarmingTracker.predict(planted, plantedAt + 1200, T + 1800, T, 1.0).getStage());
		assertEquals(4, p.getStages() - 1);

		// a farming_growth of 2: ten-minute herb stages
		PatchPrediction fast = FarmingTracker.predict(planted, plantedAt + 600, plantedAt, T, 2.0);
		assertEquals(T + 600 + 3 * 600, fast.getDoneEstimate());

		// a full fruit tree has nothing left to do
		PatchPrediction full = FarmingTracker.predict(PatchImplementation.FRUIT_TREE.forVarbitValue(20), T, T, T, 1.0);
		assertEquals(0, full.getDoneEstimate());
		// a fruit a 40 minutes
		PatchPrediction refill = FarmingTracker.predict(PatchImplementation.FRUIT_TREE.forVarbitValue(18), T + 2400, T, T, 1.0);
		assertEquals(T + 2400 + 2400, refill.getDoneEstimate());
	}

	@Test
	public void savedReadingsRoundTrip()
	{
		FarmingTracker.Stored s = FarmingTracker.Stored.parse("36:1800000000:1800000100");
		assertEquals(36, s.value);
		assertEquals("36:1800000000:1800000100", s.toString());
		assertNull(FarmingTracker.Stored.parse("36:x"));
		assertNull(FarmingTracker.Stored.parse("36:1800000000")); // RuneLite's value:time is not this world's
	}

	@Test
	public void careBitsFollowTheServersPacking()
	{
		List<FarmingPatch> patches = WORLD.getPatches();
		for (FarmingPatch p : patches)
		{
			if (p.getServerOrdinal() >= 0)
			{
				int varp = CompostTracker.CARE_VARP + p.getServerOrdinal() / CompostTracker.PATCHES_PER_VARP;
				assertTrue(varp >= 3470 && varp <= 3474);
			}
		}
	}
}
