package net.runelite.client.plugins.skillcalculator;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.runelite.api.Client;
import net.runelite.api.Experience;
import net.runelite.client.plugins.skillcalculator.CalculatorType.SkillAction;
import net.runelite.client.plugins.skillcalculator.CalculatorType.SkillBonus;
import net.runelite.client.util.QuantityFormatter;
import rt4.AcademyPhonePanel;

/**
 * The sidebar panel in the phone's form (rt4.AcademyPhonePanel): a skill is picked from a list, the target level is typed
 * (it starts a level up), and every action of the skill is listed with how many of it take the player from their XP to
 * the target's, at the XP rate the world pays them and with the bonuses ticked (an outfit, brawling gloves: a tap ticks
 * one, and one of the same group goes off, as the desktop's boxes do), with SkillCalculator's sums.
 */
final class SkillCalculatorPhone implements AcademyPhonePanel
{
	private static final Color GREY = new Color(0x9c, 0x94, 0x84), LOCKED = new Color(0xe0, 0x60, 0x50);

	private final Client client;
	private CalculatorType type;
	private int target; // 0: a level up from the player's
	private final Set<SkillBonus> bonuses = new HashSet<>(); // the ticked ones, of this skill

	SkillCalculatorPhone(Client client)
	{
		this.client = client;
	}

	@Override
	public String name()
	{
		return "Calculator";
	}

	@Override
	public List<Row> rows()
	{
		List<Row> out = new ArrayList<>();
		if (type == null)
		{
			out.add(Row.heading("Choose a skill"));
			for (CalculatorType t : CalculatorType.values())
			{
				out.add(new Row(t.getSkill().getName()).right("Level " + client.getRealSkillLevel(t.getSkill()), Color.LIGHT_GRAY).tap(() ->
				{
					type = t;
					target = 0;
					bonuses.clear();
				}));
			}
			return out;
		}
		int xp = client.getSkillExperience(type.getSkill()), level = Experience.getLevelForXp(xp);
		int goal = Math.min(Experience.MAX_VIRT_LEVEL, Math.max(level + 1, target)), goalXp = Experience.getXpForLevel(goal);
		int rate = SkillCalculator.worldRate(client, type.getSkill());
		double multiplier = rate > 0 ? rate / 100.0 : 1;
		out.add(new Row("Skill").right(type.getSkill().getName(), null).tap(() -> type = null));
		out.add(new Row("Your level").right(level + "   (" + QuantityFormatter.formatNumber(xp) + " xp)", Color.LIGHT_GRAY));
		out.add(new Row("Target level").note(QuantityFormatter.formatNumber(Math.max(0, goalXp - xp)) + " xp to go" + (multiplier == 1 ? "" : ", at x" + multiplier + " XP")).right(String.valueOf(goal), null)
			.ask("Target level (" + (level + 1) + " to " + Experience.MAX_VIRT_LEVEL + ")", text ->
			{
				try
				{
					target = Integer.parseInt(text.trim());
				}
				catch (NumberFormatException e)
				{
					// not a number: the target stays
				}
			}));
		float bonus = 1f;
		if (!type.getSkillBonuses().isEmpty())
		{
			out.add(Row.heading("Bonuses"));
			for (SkillBonus b : type.getSkillBonuses())
			{
				boolean on = bonuses.contains(b);
				if (on)
				{
					bonus *= b.getValue();
				}
				out.add(new Row(b.getName()).note(SkillCalculator.formatBonusPercentage(b.getValue()) + "% xp")
					.right(on ? "On" : "Off", on ? Color.GREEN : GREY).tap(() -> toggle(b)));
			}
		}
		out.add(Row.heading("Actions to level " + goal));
		List<SkillAction> actions = new ArrayList<>(type.getSkillActions());
		actions.sort((a, b) -> Integer.compare(a.getLevel(), b.getLevel()));
		for (SkillAction a : actions)
		{
			int tenths = SkillCalculator.actionXpTenths(a.getXp(), bonus, multiplier);
			boolean can = a.getLevel() <= level;
			out.add(new Row(a.getName()).colour(can ? Color.WHITE : GREY)
				.note("Level " + a.getLevel() + "   " + tenths / 10.0 + " xp each")
				.right(QuantityFormatter.formatNumber(SkillCalculator.actionsNeeded(xp, goalXp, tenths)), can ? null : LOCKED));
		}
		return out;
	}

	/** A bonus ticked or unticked; ticking one unticks those it does not stack with. */
	void toggle(SkillBonus b)
	{
		if (!bonuses.remove(b))
		{
			bonuses.removeIf(o -> !o.canBeStackedWith(b));
			bonuses.add(b);
		}
	}
}
