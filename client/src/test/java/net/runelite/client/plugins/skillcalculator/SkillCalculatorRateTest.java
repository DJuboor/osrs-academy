package net.runelite.client.plugins.skillcalculator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import java.awt.GridLayout;
import java.lang.reflect.Proxy;
import net.runelite.api.Client;
import net.runelite.api.Skill;
import org.junit.Test;
import rt4.AcademyPhonePanel.Row;

/** The XP multiplier is there to see only where the world pays other than 1x. */
public class SkillCalculatorRateTest
{
	private int worldRate, smithingRate;
	private final Client client = (Client) Proxy.newProxyInstance(Client.class.getClassLoader(), new Class<?>[]{Client.class}, (p, m, a) ->
		m.getName().equals("getVarpValue") ? varp((Integer) a[0]) : m.getReturnType() == int.class ? 0 : null);

	private int varp(int id)
	{
		return id == SkillCalculator.XP_RATE_VARP ? worldRate : id == SkillCalculator.SKILL_RATE_VARPS + Skill.SMITHING.ordinal() ? smithingRate : 0;
	}

	private static void assertBox(boolean shown, UICalculatorInputArea area)
	{
		assertEquals(shown, area.getUiFieldXPMultiplier().getParent().getParent() == area);
		assertEquals(shown ? 5 : 4, area.getComponentCount());
		assertEquals(shown ? 3 : 2, ((GridLayout) area.getLayout()).getRows());
	}

	@Test
	public void theBoxShowsOnlyOffOneX()
	{
		UICalculatorInputArea area = new UICalculatorInputArea();
		assertBox(false, area); // before a skill is picked
		SkillCalculator calculator = new SkillCalculator(client, area, null);

		calculator.showRate(Skill.COOKING); // a world that has sent no rate
		assertBox(false, area);

		worldRate = 100;
		smithingRate = 300;
		calculator.showRate(Skill.COOKING);
		assertBox(false, area);

		calculator.showRate(Skill.SMITHING); // a skill the world pays more for
		assertBox(true, area);
		area.setXPMultiplier(5.0); // typed in

		calculator.showRate(Skill.COOKING); // back at 1x: hidden, and the typed rate is gone with it
		assertBox(false, area);
		assertEquals(1.0, calculator.xpMultiplier(), 0);
	}

	@Test
	public void thePhoneNamesARateOnlyOffOneX()
	{
		worldRate = 100;
		assertFalse(targetNote().contains("at x"));
		worldRate = 250;
		assertTrue(targetNote().endsWith(" xp to go, at x2.5 XP"));
	}

	private String targetNote()
	{
		SkillCalculatorPhone phone = new SkillCalculatorPhone(client);
		row(phone, "Cooking").tap.run();
		return row(phone, "Target level").note;
	}

	private static Row row(SkillCalculatorPhone phone, String text)
	{
		return phone.rows().stream().filter(r -> !r.heading && r.text.equals(text)).findFirst().orElseThrow();
	}
}
