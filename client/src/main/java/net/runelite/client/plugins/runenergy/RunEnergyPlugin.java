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
	/** 1 on a world with OSRS's run energy (the server's OsrsRunEnergy). */
	static final int OSRS_VARP = 3595;

	// OsrsRunEnergy.restore gives a tenth of the agility level, rounded down, plus 15 hundredths of a percent on each such tick.
	static long osrsSeconds(int percent, int agility, int tickMs)
	{
		int units = agility / 10 + 15;
		long ticks = ((100L - percent) * 100 + units - 1) / units;
		return (ticks * tickMs + 999) / 1000;
	}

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
		int agility = client.getBoostedSkillLevel(Skill.AGILITY), tickMs = rt4.GlobalJsonConfig.tickMs();
		long time = client.getVarpValue(OSRS_VARP) == 1 ? osrsSeconds(energy, agility, tickMs) : seconds(energy, agility, tickMs);
		return List.of(line("Run", energy + "%"), line("Walk to full", "~" + time + "s"));
	}
}
