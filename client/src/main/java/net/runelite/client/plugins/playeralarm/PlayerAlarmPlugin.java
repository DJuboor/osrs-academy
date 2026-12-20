package net.runelite.client.plugins.playeralarm;

import java.util.HashSet;
import java.util.Set;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.Notifier;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

@PluginDescriptor(name = "Player Alarm", description = "Warn when strangers approach in the Wilderness or anywhere. Bots count as players.",
	tags = {"wilderness", "pvp", "nearby"}, enabledByDefault = false)
public class PlayerAlarmPlugin extends Plugin
{
	@Inject private Client client;
	@Inject private PlayerAlarmConfig config;
	@Inject private Notifier notifier;
	private Set<String> nearby = Set.of();

	@Override
	protected void shutDown()
	{
		nearby = Set.of();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGIN_SCREEN || event.getGameState() == GameState.HOPPING)
		{
			nearby = Set.of();
		}
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		Player self = client.getLocalPlayer();
		if (self == null || (config.wildernessOnly() && !client.isInWilderness()))
		{
			nearby = Set.of();
			return;
		}
		Set<String> now = new HashSet<>();
		String closest = null;
		int distance = Integer.MAX_VALUE;
		int radius = config.radius();
		boolean skull = config.skulled();
		net.runelite.api.coords.WorldPoint here = self.getWorldLocation();
		for (Player p : client.getPlayers())
		{
			String name = p.getName();
			if (p == self || name == null || name.equals(self.getName()) || p.isFriend()
				|| p.isClanMember() || (self.getTeam() != 0 && self.getTeam() == p.getTeam())
				|| (skull && p.getSkullIcon() < 0))
			{
				continue;
			}
			int tiles = p.getWorldLocation().distanceTo(here);
			if (tiles <= radius)
			{
				now.add(name);
				if (!nearby.contains(name) && tiles < distance)
				{
					closest = name;
					distance = tiles;
				}
			}
		}
		if (closest != null)
		{
			notifier.notify("Nearby: " + closest + " (" + distance + (distance == 1 ? " tile)" : " tiles)"));
		}
		nearby = now;
	}
}
