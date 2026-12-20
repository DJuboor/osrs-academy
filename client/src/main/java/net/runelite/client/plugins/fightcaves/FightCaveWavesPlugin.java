package net.runelite.client.plugins.fightcaves;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.TickPanelPlugin;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.util.Text;

@PluginDescriptor(name = "Fight Cave Waves", description = "Show this wave, the next wave and the first ranged, magic and Jad waves.",
	tags = {"jad", "tzhaar", "pvm"}, enabledByDefault = false)
public class FightCaveWavesPlugin extends TickPanelPlugin
{
	private static final Pattern WAVE = Pattern.compile("Current wave: ([1-9][0-9]?)\\.");
	private static final int[] COST = {63, 31, 15, 7, 3, 1};
	private static final String[] NAMES = {"Jad", "Mage", "Melee", "Ranger", "Blob", "Bat"};
	private int wave;
	private WorldPoint origin;

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		int number = parse(event.getType(), event.getMessage());
		if (number > 0)
		{
			wave = number;
			origin = null;
		}
	}

	static int parse(ChatMessageType type, String message)
	{
		if (type != ChatMessageType.GAMEMESSAGE || message == null) return 0;
		Matcher match = WAVE.matcher(Text.removeTags(message));
		if (!match.matches()) return 0;
		int n = Integer.parseInt(match.group(1));
		return n <= 63 ? n : 0;
	}

	// TzhaarFightCavesPlugin.waveNpcs assigns each monster a cost of 2^k - 1.
	static String composition(int number)
	{
		List<String> parts = new ArrayList<>();
		for (int i = 0; i < COST.length; i++)
		{
			int count = number / COST[i];
			if (count > 0) parts.add((count == 2 ? "2x " : "") + NAMES[i]);
			number %= COST[i];
		}
		return String.join(", ", parts);
	}

	@Override protected List<LineComponent> snapshot()
	{
		Player me = client.getLocalPlayer();
		if (wave == 0 || me == null) return List.of();
		WorldPoint tile = me.getWorldLocation();
		if (origin == null) origin = tile;
		if (tile.getRegionID() != origin.getRegionID() || tile.getPlane() != origin.getPlane())
		{
			resetSession();
			return List.of();
		}
		List<LineComponent> lines = new ArrayList<>();
		lines.add(line("Fight Caves", wave + " / 63"));
		lines.add(line(composition(wave), ""));
		if (wave < 63)
		{
			lines.add(line("Next", Integer.toString(wave + 1)));
			lines.add(line(composition(wave + 1), ""));
		}
		if (wave == 62) lines.add(line("Jad spawns at", "Pale mage"));
		else if (wave == 63) lines.add(line("Healers", "At half HP"));
		else if (wave < 7) lines.add(line("First ranger", "7"));
		else if (wave < 31) lines.add(line("First mage", "31"));
		else lines.add(line("Jad", "63"));
		return lines;
	}

	@Override protected void resetSession()
	{
		wave = 0;
		origin = null;
	}
}
