package net.runelite.client.plugins.skillcalculator;

import static org.junit.Assert.assertEquals;

import java.lang.reflect.Proxy;
import java.util.List;
import net.runelite.api.Client;
import org.junit.Test;
import rt4.AcademyPhonePanel.Row;

public class SkillCalculatorPhoneTest
{
	private static Row row(List<Row> rows, String text)
	{
		return rows.stream().filter(r -> !r.heading && r.text.equals(text)).findFirst().orElseThrow();
	}

	/** The phone's calculator takes the bonuses the desktop's boxes do: a tap ticks one, one of its group goes off. */
	@Test
	public void aTickedBonusCountsAndOneOfItsGroupGoesOff()
	{
		// a level 1 player on a world at the plain rate
		Client client = (Client) Proxy.newProxyInstance(Client.class.getClassLoader(), new Class<?>[]{Client.class}, (p, m, a) ->
			m.getName().equals("getRealSkillLevel") ? 1 : m.getName().equals("getVarpValue") ? 100 : m.getReturnType() == int.class ? 0 : null);
		SkillCalculatorPhone phone = new SkillCalculatorPhone(client);
		row(phone.rows(), "Firemaking").tap.run();
		row(phone.rows(), "Target level").typed.accept("50");
		String logs = CalculatorType.FIREMAKING.getSkillActions().stream().sorted((x, y) -> Integer.compare(x.getLevel(), y.getLevel())).findFirst().orElseThrow().getName();
		String plain = row(phone.rows(), logs).right;

		row(phone.rows(), "Brawling gloves").tap.run();
		row(phone.rows(), "Brawling gloves (Wilderness)").tap.run();
		List<Row> rows = phone.rows();
		assertEquals("Off", row(rows, "Brawling gloves").right);
		assertEquals("On", row(rows, "Brawling gloves (Wilderness)").right);
		assertEquals("400% xp", row(rows, "Brawling gloves (Wilderness)").note);
		// four times the XP an action: a quarter of the actions, rounded up
		int n = Integer.parseInt(plain.replace(",", ""));
		assertEquals(true, n > 100);
		assertEquals((n + 3) / 4, Integer.parseInt(row(rows, logs).right.replace(",", "")), 1);

		row(rows, "Brawling gloves (Wilderness)").tap.run(); // untick
		assertEquals(plain, row(phone.rows(), logs).right);
	}
}
