package net.runelite.client.plugins.config;

import com.google.common.collect.ImmutableMap;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * academy: the sections of the plugin list, in display order. The client's own controls (Shift Drop, Esc Close) head
 * the list on their own, without a header. A plugin's section is the one {@link #BY_NAME} gives it, else its first tag in {@link #BY_TAG} (RuneLite's
 * tags, so a newly added RuneLite plugin usually lands right without an entry), else Utility.
 */
@Getter
@RequiredArgsConstructor
enum PluginCategory
{
	GAME_SETTINGS(""),
	PINNED("Pinned"),
	SKILLING("Skilling"),
	COMBAT("Combat"),
	INTERFACE("Interface"),
	UTILITY("Utility");

	private final String displayName;

	// first matching tag wins, so "combat" outranks "skilling" (Boosts), "skilling" outranks "minigame" (Blast Furnace)
	// and "slayer" outranks "highlight" (NPC Aggression Timer)
	private static final Map<String, PluginCategory> BY_TAG = ImmutableMap.<String, PluginCategory>builder()
		.put("combat", COMBAT)
		.put("slayer", COMBAT)
		.put("skilling", SKILLING)
		.put("experience", SKILLING)
		.put("minigame", COMBAT)
		.put("highlight", INTERFACE)
		.put("players", INTERFACE)
		.put("hide", INTERFACE)
		.build();

	private static final Map<String, PluginCategory> BY_NAME = ImmutableMap.<String, PluginCategory>builder()
		.put("Anti Drag", GAME_SETTINGS)
		.put("Combat Level", COMBAT)
		.put("Player Alarm", COMBAT)
		.put("Run Energy", INTERFACE)
		.put("Inventory Viewer", INTERFACE)
		.put("Inventory Value", INTERFACE)
		.put("Shift Drop", GAME_SETTINGS)
		.put("Esc Close", GAME_SETTINGS)
		// RuneLite's, where their tags don't say
		.put("Runecraft", SKILLING)
		.put("Skill Calculator", SKILLING)
		.put("Status Bars", INTERFACE)
		.put("Interact Highlight", INTERFACE)
		.put("Ground Markers", INTERFACE)
		.put("Object Markers", INTERFACE)
		.put("Entity Hider", INTERFACE)
		.put("Player Indicators", INTERFACE)
		.put("Item Charges", INTERFACE)
		.put("Item Prices", INTERFACE)
		.build();

	static PluginCategory of(PluginConfigurationDescriptor plugin)
	{
		PluginCategory named = BY_NAME.get(plugin.getName());
		if (named != null)
		{
			return named;
		}

		List<String> tags = Arrays.asList(plugin.getTags());
		return BY_TAG.entrySet().stream()
			.filter(e -> tags.contains(e.getKey()))
			.map(Map.Entry::getValue)
			.findFirst()
			.orElse(UTILITY);
	}
}
