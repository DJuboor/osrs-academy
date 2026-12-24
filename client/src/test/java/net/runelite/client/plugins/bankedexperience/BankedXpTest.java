package net.runelite.client.plugins.bankedexperience;

import static org.junit.Assert.assertEquals;

import com.google.gson.Gson;
import java.util.Collections;
import java.util.Set;
import org.junit.Test;

public class BankedXpTest
{
	// ore into bars (coal beside it), bars into a five-bar body or a one-bar dagger, and daggers into nothing
	private static final BankedXp.Answer SMITHING = new Gson().fromJson("{'items': ["
		+ "{'id': 1, 'name': 'Ore', 'amount': 10, 'uses': [{'name': 'Bar', 'level': 1, 'xp': 12.5, 'take': 1, 'makes': {'id': 2, 'name': 'Bar', 'amount': 1}, 'with': [{'id': 9, 'name': 'Coal', 'amount': 2}]}]},"
		+ "{'id': 2, 'name': 'Bar', 'amount': 3, 'uses': [{'name': 'Dagger', 'level': 1, 'xp': 25, 'take': 1, 'makes': {'id': 3, 'name': 'Dagger', 'amount': 1}},"
		+ " {'name': 'Body', 'level': 50, 'xp': 125, 'take': 5, 'makes': {'id': 4, 'name': 'Body', 'amount': 1}}]}], 'banked': {'9': 15}}", BankedXp.Answer.class);

	private static BankedXp banked(int level, int barUse, Set<Integer> ignored)
	{
		return new BankedXp(SMITHING, level, i -> i.id == 2 ? barUse : -1, i -> ignored.contains(i.id));
	}

	@Test
	public void oreCountsOnceAndGoesOnAsItsBars()
	{
		BankedXp b = banked(99, 0, Collections.emptySet());
		assertEquals(13, b.amount(SMITHING.items.get(1)));
		assertEquals(10 * 12.5 + 13 * 25, b.total(), 0);
		assertEquals(20, b.secondaries().get(9).needed);
		assertEquals(15, b.secondaries().get(9).banked);
	}

	@Test
	public void onlyWholeSetsAreMade()
	{
		assertEquals(10 * 12.5 + 2 * 125, banked(99, 1, Collections.emptySet()).total(), 0);
	}

	@Test
	public void aChoiceAboveTheLevelFallsBackAndAnIgnoredItemPassesNothingOn()
	{
		assertEquals("Dagger", banked(10, 1, Collections.emptySet()).chosen(SMITHING.items.get(1)).name);
		BankedXp b = banked(99, 0, Collections.singleton(1));
		assertEquals(3 * 25, b.total(), 0);
		assertEquals(0, b.secondaries().size());
	}
}
