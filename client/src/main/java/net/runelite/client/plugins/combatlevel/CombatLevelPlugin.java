package net.runelite.client.plugins.combatlevel;

import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Skill;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.TickPanelPlugin;
import net.runelite.client.ui.overlay.components.LineComponent;

@PluginDescriptor(name = "Combat Level", description = "Base combat, Summoning bonus and levels to the next combat level",
	tags = {"pure", "training", "pvp"}, enabledByDefault = false)
public class CombatLevelPlugin extends TickPanelPlugin
{
	private static final Skill[] SKILLS = {Skill.ATTACK, Skill.STRENGTH, Skill.DEFENCE, Skill.HITPOINTS,
		Skill.PRAYER, Skill.RANGED, Skill.MAGIC};
	private static final String[] LABELS = {"Att/Str", "Def/HP", "Prayer", "Ranged", "Magic"};

	// Skills.calculateCombatLevel on this world rounds half the ranged or magic level before multiplying.
	static int level(int[] stats)
	{
		int base = stats[2] + stats[3] + stats[4] / 2;
		int best = Math.max(stats[0] + stats[1], Math.max(stats[5], stats[6]) / 2 * 3);
		return (int) (0.25 * base + 0.325 * best);
	}

	// Each route is an alternative. Attack and Strength (and Defence and HP) can split the gain.
	static int needed(int[] stats, int skill)
	{
		int current = level(stats);
		int room = 99 - stats[skill];
		if (skill == 0 || skill == 2)
		{
			room += 99 - stats[skill + 1];
		}
		int[] raised = stats.clone();
		for (int gain = 1; gain <= room; gain++)
		{
			raised[skill]++;
			if (level(raised) > current)
			{
				return gain;
			}
		}
		return 0;
	}

	@Override protected List<LineComponent> snapshot()
	{
		int[] stats = new int[SKILLS.length];
		for (int i = 0; i < stats.length; i++)
		{
			stats[i] = client.getRealSkillLevel(SKILLS[i]);
			if (stats[i] < 1)
			{
				return List.of();
			}
		}
		List<LineComponent> lines = new ArrayList<>();
		int summon = client.getRealSkillLevel(Skill.SUMMONING) / 8;
		lines.add(line("Combat", level(stats) + (summon > 0 ? " + " + summon : "")));
		int i = 0;
		for (int skill : new int[]{0, 2, 4, 5, 6})
		{
			int gain = needed(stats, skill);
			if (gain > 0)
			{
				lines.add(line(LABELS[i], "+" + gain));
			}
			i++;
		}
		return lines;
	}
}
