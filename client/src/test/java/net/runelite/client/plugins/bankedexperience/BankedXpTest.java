package net.runelite.client.plugins.bankedexperience;

import static org.junit.Assert.assertEquals;

import com.google.gson.Gson;
import java.util.Collections;
import java.util.Set;
import net.runelite.api.Experience;
import net.runelite.api.Skill;
import org.junit.Test;
import rt4.AcademyPhonePanel;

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

	@Test
	public void aTypedTargetCountsFromWhatTheBankReaches()
	{
		int end = Experience.getXpForLevel(60) + 1000;
		assertEquals("Level 61 requires: " + BankedCalculatorPanel.XP_FORMAT_COMMA.format(Experience.getXpForLevel(61) - end) + "xp", BankedCalculatorPanel.goal("", end));
		assertEquals("Level 70 requires: " + BankedCalculatorPanel.XP_FORMAT_COMMA.format(Experience.getXpForLevel(70) - end) + "xp", BankedCalculatorPanel.goal("70", end));
		assertEquals("Your bank reaches level 60", BankedCalculatorPanel.goal("60", end));
		assertEquals(BankedCalculatorPanel.goal("126", end), BankedCalculatorPanel.goal("99999999999", end));
		assertEquals(" ", BankedCalculatorPanel.goal("", Experience.MAX_SKILL_XP));
	}

	private static AcademyPhonePanel.Row row(BankedExperiencePhone phone, String text)
	{
		return phone.rows().stream().filter(r -> !r.heading && r.text.equals(text)).findFirst().orElseThrow();
	}

	/** The phone goes from the skills to the items to an item's uses, and a tap on a use chooses it. */
	@Test
	public void thePhoneChoosesWhatToMake()
	{
		int[] use = {0};
		BankedExperiencePhone phone = new BankedExperiencePhone(new BankedExperiencePlugin()
		{
			private Skill skill;

			@Override
			public Skill getSkill()
			{
				return skill;
			}

			@Override
			void open(Skill s)
			{
				skill = s;
			}

			@Override
			String message()
			{
				return null;
			}

			@Override
			BankedXp banked()
			{
				return BankedXpTest.banked(99, use[0], Collections.emptySet());
			}

			@Override
			void pick(BankedXp.Item item, BankedXp.Use u)
			{
				use[0] = item.uses.indexOf(u);
			}

			@Override
			int xp()
			{
				return 0;
			}

			@Override
			int level()
			{
				return 1;
			}
		}, (id, amount) -> null);
		row(phone, "Smithing").tap.run();
		assertEquals("450 xp", row(phone, "Total banked").right);
		assertEquals("20", row(phone, "Coal").right);
		row(phone, "Bar x 13").tap.run();
		row(phone, "Body").tap.run();
		assertEquals("Chosen", row(phone, "Body").right);
		row(phone, "All items").tap.run();
		assertEquals("375 xp", row(phone, "Total banked").right);
	}
}
