package net.runelite.client.plugins.party;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.TickPanelPlugin;
import net.runelite.client.ui.overlay.components.LineComponent;

@PluginDescriptor(name = "Party Panel", description = "Nearby Group Finder teammates, lowest visible health first. Distance is in tiles.",
	tags = {"group", "health", "party"}, enabledByDefault = false)
public class PartyPanelPlugin extends TickPanelPlugin
{
	static int health(int ratio, int scale)
	{
		return ratio < 0 || scale <= 0 ? -1 : Math.min(100, (int) Math.ceil(ratio * 100.0 / scale));
	}

	@Override protected List<LineComponent> snapshot()
	{
		Player me = client.getLocalPlayer();
		if (me == null || (client.getVarpValue(PartyMarkersPlugin.GROUP_CHANNEL) & 1) == 0) return List.of();
		WorldPoint tile = me.getWorldLocation();
		List<Player> members = new ArrayList<>();
		for (Player player : client.getPlayers())
		{
			if (player != me && player.isClanMember() && player.getName() != null
				&& player.getWorldLocation().getPlane() == tile.getPlane()) members.add(player);
		}
		if (members.isEmpty()) return List.of();
		members.sort(Comparator.comparingInt((Player p) -> {
			int hp = health(p.getHealthRatio(), p.getHealthScale());
			return hp < 0 ? 101 : hp;
		}).thenComparing(Player::getName));
		List<LineComponent> lines = new ArrayList<>();
		lines.add(line("Nearby (" + members.size() + ")", "HP / tiles"));
		for (Player player : members.subList(0, Math.min(8, members.size())))
		{
			int hp = health(player.getHealthRatio(), player.getHealthScale());
			lines.add(line(player.getName(), (hp < 0 ? "-" : hp + "%") + " / " + tile.distanceTo(player.getWorldLocation())));
		}
		if (members.size() > 8) lines.add(line("Others nearby", "+" + (members.size() - 8)));
		return lines;
	}
}
