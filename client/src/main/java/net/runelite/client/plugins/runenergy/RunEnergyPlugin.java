package net.runelite.client.plugins.runenergy;

import java.util.List;
import net.runelite.api.Skill;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.TickPanelPlugin;
import net.runelite.client.ui.overlay.components.LineComponent;

@PluginDescriptor(name = "Run Energy", description = "Time to full energy at walking pace, before cape bonuses",
	tags = {"agility", "stamina", "restore"}, enabledByDefault = false)
public class RunEnergyPlugin extends TickPanelPlugin
{
	// WalkingQueue.getEnergyRestore gives 60 / (175 - agility) percent on each non-running tick.
	static long seconds(int percent, int agility, int tickMs)
	{
		long ticks = ((100L - percent) * (175 - agility) + 59) / 60;
		return (ticks * tickMs + 999) / 1000;
	}

	@Override protected List<LineComponent> snapshot()
	{
		int energy = client.getEnergy() / 100;
		if (energy >= 100)
		{
			return List.of();
		}
		long time = seconds(energy, client.getBoostedSkillLevel(Skill.AGILITY), rt4.GlobalJsonConfig.tickMs());
		return List.of(line("Run", energy + "%"), line("Walk to full", "~" + time + "s"));
	}
}
