package net.runelite.client.plugins.config;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PluginCategoryTest {
	private static PluginCategory of(String name, String... tags) {
		return PluginCategory.of(new PluginConfigurationDescriptor(name, "", tags, null, null));
	}

	@Test
	public void categoryComesFromTagsThenNameThenUtility() {
		assertEquals(PluginCategory.COMBAT, of("Boosts Information", "combat", "notifications", "skilling", "overlay"));
		assertEquals(PluginCategory.SKILLING, of("Blast Furnace", "minigame", "overlay", "skilling", "smithing"));
		assertEquals(PluginCategory.COMBAT, of("NPC Aggression Timer", "highlight", "slayer"));
		assertEquals(PluginCategory.INTERFACE, of("NPC Indicators", "highlight", "npcs"));
		assertEquals(PluginCategory.SKILLING, of("Runecraft", "abyssal", "minimap"));
		assertEquals(PluginCategory.UTILITY, of("World Hopper", "ping", "switcher"));
		assertEquals(PluginCategory.GAME_SETTINGS, of("Shift Drop", "shift", "drop"));
		assertEquals(PluginCategory.INTERFACE, of("Player Indicators"));
	}
}
