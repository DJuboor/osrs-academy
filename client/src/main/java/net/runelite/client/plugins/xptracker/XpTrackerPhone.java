package net.runelite.client.plugins.xptracker;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Skill;
import net.runelite.client.util.QuantityFormatter;
import rt4.AcademyPhonePanel;

/**
 * The sidebar panel in the phone's form (rt4.AcademyPhonePanel): the session's XP, the total and then every skill trained,
 * the most gained first, with its XP an hour, what is left to the next level and how long that takes at this pace.
 */
final class XpTrackerPhone implements AcademyPhonePanel
{
	private static final Color GREY = new Color(0x9c, 0x94, 0x84), XP = new Color(0x9f, 0xd4, 0x5f);

	private final XpTrackerPlugin plugin;
	private final net.runelite.api.Client client;

	XpTrackerPhone(XpTrackerPlugin plugin, net.runelite.api.Client client)
	{
		this.plugin = plugin;
		this.client = client;
	}

	@Override
	public String name()
	{
		return "XP this session";
	}

	@Override
	public List<Row> rows()
	{
		List<Row> out = new ArrayList<>();
		List<Skill> trained = new ArrayList<>();
		for (Skill skill : Skill.values())
		{
			if (plugin.getSkillSnapshot(skill).getXpGainedInSession() > 0)
			{
				trained.add(skill);
			}
		}
		if (trained.isEmpty())
		{
			out.add(new Row("No XP gained yet").note("Each skill you train is listed here with its XP an hour").colour(GREY));
			return out;
		}
		trained.sort((a, b) -> Integer.compare(plugin.getSkillSnapshot(b).getXpGainedInSession(), plugin.getSkillSnapshot(a).getXpGainedInSession()));
		XpSnapshotSingle total = plugin.getTotalSnapshot();
		out.add(new Row("Total").note(QuantityFormatter.formatNumber(total.getXpPerHour()) + " xp/hr").right(QuantityFormatter.formatNumber(total.getXpGainedInSession()) + " xp", XP));
		for (Skill skill : trained)
		{
			XpSnapshotSingle s = plugin.getSkillSnapshot(skill);
			StringBuilder note = new StringBuilder(QuantityFormatter.formatNumber(s.getXpPerHour())).append(" xp/hr");
			if (s.getXpRemainingToGoal() > 0)
			{
				note.append("  -  ").append(QuantityFormatter.formatNumber(s.getXpRemainingToGoal())).append(" xp to level ").append(Math.min(99, client.getRealSkillLevel(skill) + 1));
				if (s.getActionsRemainingToGoal() > 0 && s.getActionsRemainingToGoal() < Integer.MAX_VALUE)
				{
					note.append(" (").append(QuantityFormatter.formatNumber(s.getActionsRemainingToGoal())).append(" actions)");
				}
				if (s.getTimeTillGoalShort() != null && !s.getTimeTillGoalShort().isEmpty())
				{
					note.append("  -  ").append(s.getTimeTillGoalShort());
				}
			}
			out.add(new Row(skill.getName()).note(note.toString()).right(QuantityFormatter.formatNumber(s.getXpGainedInSession()) + " xp", XP));
		}
		out.add(new Row("Reset the session").colour(new Color(0xe0, 0x60, 0x50)).tap(() -> rt4.AcademyRuneLite.clientThreadLater(plugin::resetAndInitState)));
		return out;
	}
}
