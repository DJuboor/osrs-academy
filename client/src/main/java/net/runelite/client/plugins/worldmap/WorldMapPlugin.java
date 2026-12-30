/*
 * Copyright (c) 2018, Morgan Lewis <https://github.com/MESLewis>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *   list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *   this list of conditions and the following disclaimer in the documentation
 *   and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.plugins.worldmap;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Skill;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.StatChanged;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.worldmap.MapPoint.Type;
import net.runelite.client.ui.overlay.worldmap.ArrowMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import net.runelite.client.util.ImageUtil;

/**
 * academy: RuneLite's World Map, with this world's places (worldmap/points.json, each checked against the world's own
 * data) where RuneLite has OSRS's in its enums, and the player's own markers. A quest's state is what the
 * quest list's own script makes of the varps, as 530 has no quest table. No rooftop courses, Arceuus spells, scrolls, moorings or salvaging here.
 */
@PluginDescriptor(
	name = "World Map",
	description = "Enhance the world map to display additional information",
	tags = {"agility", "dungeon", "fairy", "farming", "rings", "teleports", "quests", "markers"}
)
@Slf4j
public class WorldMapPlugin extends Plugin
{
	static final BufferedImage BLANK_ICON;
	private static final BufferedImage FAIRY_TRAVEL_ICON;
	private static final BufferedImage NOPE_ICON;
	private static final BufferedImage NOT_STARTED_ICON;
	private static final BufferedImage STARTED_ICON;
	private static final BufferedImage FINISHED_ICON;
	private static final BufferedImage MINING_SITE_ICON;

	static final String CONFIG_KEY = "worldmap";
	static final String CONFIG_KEY_FAIRY_RING_TOOLTIPS = "fairyRingTooltips";
	static final String CONFIG_KEY_FAIRY_RING_ICON = "fairyRingIcon";
	static final String CONFIG_KEY_AGILITY_SHORTCUT_TOOLTIPS = "agilityShortcutTooltips";
	static final String CONFIG_KEY_AGILITY_SHORTCUT_LEVEL_ICON = "agilityShortcutIcon";
	static final String CONFIG_KEY_AGILITY_COURSE_TOOLTIPS = "agilityCourseTooltips";
	static final String CONFIG_KEY_NORMAL_TELEPORT_ICON = "standardSpellbookIcon";
	static final String CONFIG_KEY_ANCIENT_TELEPORT_ICON = "ancientSpellbookIcon";
	static final String CONFIG_KEY_LUNAR_TELEPORT_ICON = "lunarSpellbookIcon";
	static final String CONFIG_KEY_JEWELLERY_TELEPORT_ICON = "jewelleryIcon";
	static final String CONFIG_KEY_QUEST_START_TOOLTIPS = "questStartTooltips";
	static final String CONFIG_KEY_MINIGAME_TOOLTIP = "minigameTooltip";
	static final String CONFIG_KEY_FARMING_PATCH_TOOLTIPS = "farmingpatchTooltips";
	static final String CONFIG_KEY_RARE_TREE_TOOLTIPS = "rareTreeTooltips";
	static final String CONFIG_KEY_RARE_TREE_LEVEL_ICON = "rareTreeIcon";
	static final String CONFIG_KEY_TRANSPORTATION_TELEPORT_TOOLTIPS = "transportationTooltips";
	static final String CONFIG_KEY_RUNECRAFTING_ALTAR_ICON = "runecraftingAltarIcon";
	static final String CONFIG_KEY_MINING_SITE_TOOLTIPS = "miningSiteTooltips";
	static final String CONFIG_KEY_DUNGEON_TOOLTIPS = "dungeonTooltips";
	static final String CONFIG_KEY_HUNTER_AREA_TOOLTIPS = "hunterAreaTooltips";
	static final String CONFIG_KEY_FISHING_SPOT_TOOLTIPS = "fishingSpotTooltips";
	static final String CONFIG_KEY_MARKERS = "markers";
	/** Where the player's markers are kept: [[x, y, plane], ...]. */
	private static final String MARKED = "marked";
	private static final int MOST_MARKERS = 100;

	static
	{
		// Original size of world map icons
		final int worldMapIconSize = 15;
		//A size of 17 gives us a buffer when triggering tooltips
		final int iconOffset = 1;
		final int iconBufferSize = worldMapIconSize + iconOffset * 2;
		// Quest icons are a bit bigger than regular icons
		// A size of 25 aligns the quest icons when converting the world map point to pixel coordinates
		// The new quest icons must be offset by 5, for a size of 25, to align when drawing on top of the original icon
		final int questIconOffset = 5;
		final int questIconBufferSize = worldMapIconSize + questIconOffset * 2;

		BLANK_ICON = new BufferedImage(iconBufferSize, iconBufferSize, BufferedImage.TYPE_INT_ARGB);
		FAIRY_TRAVEL_ICON = icon("fairy_ring_travel", iconBufferSize, iconOffset);
		NOPE_ICON = icon("nope_icon", iconBufferSize, iconOffset);
		NOT_STARTED_ICON = icon("quest_not_started_icon", questIconBufferSize, questIconOffset);
		STARTED_ICON = icon("quest_started_icon", questIconBufferSize, questIconOffset);
		FINISHED_ICON = icon("quest_completed_icon", questIconBufferSize, questIconOffset);
		MINING_SITE_ICON = icon("mining_site_icon", iconBufferSize, iconOffset);
	}

	/** One of points.json's places. */
	static class Place
	{
		/** Its kind: altar, course, dungeon, fairy, farming, fishing, hunter, minigame, mining, quest, shortcut, tele, transport, tree. */
		String t;
		int x, y, z;
		/** What its tooltip says: for a fairy ring its code, for a quest its name. */
		String tip;
		/** The level it takes (shortcuts, trees). */
		int level;
		/** A picture's name (altars, teleports), or 0 for a mining site the map itself has no icon at. */
		String icon;
		/** The spellbook, or jewellery (teleports). */
		String book;
		/** Where it goes (transport). */
		int[] to;
		/** The quest list's script that knows its state, and its number there (quests; AcademyDiary.questState). */
		int[] q;

		WorldPoint at()
		{
			return new WorldPoint(x, y, z);
		}
	}

	@Inject
	private Client client;

	@Inject
	private WorldMapConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private Gson gson;

	@Inject
	private WorldMapPointManager worldMapPointManager;

	private List<Place> places = List.of();
	private int agilityLevel = 0;
	private int woodcuttingLevel = 0;
	/** The quest states the quest points were made from. */
	private volatile String questStates;

	private static BufferedImage icon(String name, int size, int offset)
	{
		BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		out.getGraphics().drawImage(ImageUtil.loadImageResource(WorldMapPlugin.class, name + ".png"), offset, offset, null);
		return out;
	}

	static List<Place> places(Gson gson) throws IOException
	{
		try (Reader in = new InputStreamReader(WorldMapPlugin.class.getResourceAsStream("/worldmap/points.json"), StandardCharsets.UTF_8))
		{
			return gson.fromJson(in, new TypeToken<List<Place>>()
			{
			}.getType());
		}
	}

	@Override
	protected void startUp() throws Exception
	{
		places = places(gson);
		agilityLevel = client.getBoostedSkillLevel(Skill.AGILITY);
		woodcuttingLevel = client.getBoostedSkillLevel(Skill.WOODCUTTING);
		updateShownIcons();
	}

	@Override
	protected void shutDown() throws Exception
	{
		worldMapPointManager.removeIf(w -> w instanceof MapPoint || w instanceof Marker);
		rt4.AcademyWorldMap.markers(null, null);
		places = List.of();
		questStates = null;
		agilityLevel = 0;
		woodcuttingLevel = 0;
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!event.getGroup().equals(CONFIG_KEY))
		{
			return;
		}

		if (MARKED.equals(event.getKey()))
		{
			updateMarkers();
			return;
		}
		updateShownIcons();
	}

	@Subscribe
	public void onStatChanged(StatChanged statChanged)
	{
		switch (statChanged.getSkill())
		{
			case AGILITY:
			{
				int newAgilityLevel = statChanged.getBoostedLevel();
				if (newAgilityLevel != agilityLevel)
				{
					agilityLevel = newAgilityLevel;
					updateAgilityIcons();
				}
				break;
			}
			case WOODCUTTING:
			{
				int newWoodcutLevel = statChanged.getBoostedLevel();
				if (newWoodcutLevel != woodcuttingLevel)
				{
					woodcuttingLevel = newWoodcutLevel;
					updateRareTreeIcons();
				}
				break;
			}
		}
	}

	/** academy: RuneLite reads the quests again when its map opens; ours can stay open while one is done. */
	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (rt4.WorldMap.academyViewArea() != null && client.getGameState() == GameState.LOGGED_IN)
		{
			updateQuestStartPointIcons();
		}
	}

	/** academy: made at once when the map opens or the settings change, not a game tick later. */
	@Subscribe
	public void onClientTick(ClientTick event)
	{
		if (questStates == null)
		{
			onGameTick(null);
		}
	}

	private void updateAgilityIcons()
	{
		show(Type.AGILITY_SHORTCUT, "shortcut", config.agilityShortcutLevelIcon() || config.agilityShortcutTooltips(), (p, b) -> b
			.image(agilityLevel > 0 && config.agilityShortcutLevelIcon() && p.level > agilityLevel ? NOPE_ICON : BLANK_ICON)
			.tooltip(config.agilityShortcutTooltips() ? p.tip : null));
	}

	private void updateRareTreeIcons()
	{
		show(Type.RARE_TREE, "tree", config.rareTreeLevelIcon() || config.rareTreeTooltips(), (p, b) -> b
			.image(woodcuttingLevel > 0 && config.rareTreeLevelIcon() && p.level > woodcuttingLevel ? NOPE_ICON : BLANK_ICON)
			.tooltip(config.rareTreeTooltips() ? p.tip : null));
	}

	private void updateShownIcons()
	{
		updateAgilityIcons();
		show(Type.AGILITY_COURSE, "course", config.agilityCourseTooltip(), (p, b) -> b.image(BLANK_ICON));
		updateRareTreeIcons();
		questStates = null; // made on the client thread, where the quest list's script can run
		show(Type.FAIRY_RING, "fairy", config.fairyRingIcon() || config.fairyRingTooltips(), (p, b) -> b
			.image(config.fairyRingIcon() ? FAIRY_TRAVEL_ICON : BLANK_ICON)
			.tooltip(config.fairyRingTooltips() ? "Fairy Ring - " + p.tip : null));
		show(Type.MINIGAME, "minigame", config.minigameTooltip(), (p, b) -> b.image(BLANK_ICON));
		show(Type.TRANSPORTATION, "transport", config.transportationTeleportTooltips(), (p, b) -> b
			.image(BLANK_ICON)
			.target(p.to == null ? null : new WorldPoint(p.to[0], p.to[1], p.to[2]))
			.jumpOnClick(p.to != null)
			.name(p.tip));
		show(Type.FARMING_PATCH, "farming", config.farmingPatchTooltips(), (p, b) -> b.image(BLANK_ICON));
		Map<String, BufferedImage> imageCache = new HashMap<>();
		show(Type.TELEPORT, "tele", true, (p, b) -> teleportShown(p.book) ? b.image(imageCache.computeIfAbsent(p.icon, WorldMapPlugin::picture)) : null);
		show(Type.RUNECRAFT_ALTAR, "altar", config.runecraftingAltarIcon(), (p, b) -> b.image(picture(p.icon)));
		show(Type.MINING_SITE, "mining", config.miningSiteTooltips(), (p, b) -> b.image("0".equals(p.icon) ? MINING_SITE_ICON : BLANK_ICON));
		show(Type.DUNGEON, "dungeon", config.dungeonTooltips(), (p, b) -> b.image(BLANK_ICON));
		show(Type.HUNTER, "hunter", config.hunterAreaTooltips(), (p, b) -> b.image(BLANK_ICON));
		show(Type.FISHING, "fishing", config.fishingSpotTooltips(), (p, b) -> b.image(BLANK_ICON));
		updateMarkers();
	}

	private boolean teleportShown(String book)
	{
		switch (book)
		{
			case "normal":
				return config.normalTeleportIcon();
			case "ancient":
				return config.ancientTeleportIcon();
			case "lunar":
				return config.lunarTeleportIcon();
			case "jewellery":
				return config.jewelleryTeleportIcon();
			default:
				return false;
		}
	}

	private static BufferedImage picture(String name)
	{
		return ImageUtil.loadImageResource(WorldMapPlugin.class, name + ".png");
	}

	/** A place's look on the map; null: not shown. */
	private interface Look
	{
		MapPoint.MapPointBuilder<?, ?> of(Place place, MapPoint.MapPointBuilder<?, ?> point);
	}

	/** The points of one kind, made again from points.json's places of kind [t], or none. */
	private void show(Type type, String t, boolean shown, Look look)
	{
		worldMapPointManager.removeIf(isType(type));
		if (!shown)
		{
			return;
		}
		List<MapPoint> made = new ArrayList<>();
		for (Place p : places)
		{
			if (p.t.equals(t))
			{
				MapPoint.MapPointBuilder<?, ?> b = look.of(p, MapPoint.builder().type(type).worldPoint(p.at()).tooltip(p.tip));
				if (b != null)
				{
					made.add(b.build());
				}
			}
		}
		worldMapPointManager.addAll(made);
	}

	private void updateQuestStartPointIcons()
	{
		Map<WorldPoint, List<Place>> starts = new LinkedHashMap<>(); // a place can start several
		Map<Place, Integer> quests = new HashMap<>();
		StringBuilder states = new StringBuilder();
		if (config.questStartTooltips())
		{
			for (Place p : places)
			{
				if (p.t.equals("quest"))
				{
					int state = rt4.AcademyDiary.questState(p.q[0], p.q[1]);
					starts.computeIfAbsent(p.at(), k -> new ArrayList<>()).add(p);
					quests.put(p, state);
					states.append(state).append(' ');
				}
			}
		}
		if (states.toString().equals(questStates))
		{
			return;
		}
		questStates = states.toString();
		worldMapPointManager.removeIf(isType(Type.QUEST));
		List<MapPoint> made = new ArrayList<>();
		starts.forEach((at, here) ->
		{
			int[] state = here.stream().mapToInt(quests::get).toArray();
			StringBuilder tip = new StringBuilder();
			for (int i = 0; i < state.length; i++)
			{
				tip.append(i == 0 ? "" : "<br>").append(questTip(here.get(i).tip, state[i]));
			}
			made.add(MapPoint.builder()
				.type(Type.QUEST)
				.worldPoint(at)
				.image(questIcon(state))
				.tooltip(tip.toString())
				.build());
		});
		worldMapPointManager.addAll(made);
	}

	/** RuneLite's words after a quest's name; none while its state is not known. */
	static String questTip(String name, int state)
	{
		return name + (state == 2 ? " - Finished" : state == 1 ? " - Started" : state == 0 ? " - Not Started" : "");
	}

	/** The mark of a place where quests of these states start: done only when each is. */
	static BufferedImage questIcon(int... states)
	{
		boolean started = false, open = false;
		for (int state : states)
		{
			if (state < 0)
			{
				return BLANK_ICON;
			}
			started |= state == 1;
			open |= state == 0;
		}
		return started ? STARTED_ICON : open ? NOT_STARTED_ICON : FINISHED_ICON;
	}

	private static Predicate<WorldMapPoint> isType(MapPoint.Type type)
	{
		return w -> w instanceof MapPoint && ((MapPoint) w).getType() == type;
	}

	// ---- the player's own markers ----

	private static final class Marker extends ArrowMapPoint
	{
		private static final BufferedImage CROSS = ImageUtil.loadImageResource(WorldMapPlugin.class, "marker.png");

		Marker(WorldPoint at)
		{
			super(at, "Marker", CROSS, null);
		}
	}

	private List<int[]> marked()
	{
		String json = configManager.getConfiguration(CONFIG_KEY, MARKED);
		List<int[]> out = null;
		try
		{
			out = json == null ? null : gson.fromJson(json, new TypeToken<ArrayList<int[]>>()
			{
			}.getType());
		}
		catch (com.google.gson.JsonParseException e)
		{
			log.warn("world map markers", e);
		}
		if (out == null)
		{
			return new ArrayList<>();
		}
		out.removeIf(m -> m == null || m.length != 3);
		return out;
	}

	private void updateMarkers()
	{
		worldMapPointManager.removeIf(Marker.class::isInstance);
		if (!config.markers())
		{
			rt4.AcademyWorldMap.markers(null, null);
			return;
		}
		List<int[]> marked = marked();
		List<Marker> made = new ArrayList<>();
		for (int[] m : marked)
		{
			made.add(new Marker(new WorldPoint(m[0], m[1], m[2])));
		}
		worldMapPointManager.addAll(made);
		rt4.AcademyWorldMap.markers(marked, this::mark);
	}

	/** The floating map's Place marker and Remove marker, at world tile {x, y, plane}. */
	private void mark(int[] at)
	{
		List<int[]> marked = marked();
		if (!marked.removeIf(m -> java.util.Arrays.equals(m, at)))
		{
			if (marked.size() >= MOST_MARKERS)
			{
				marked.remove(0); // the oldest makes room
			}
			marked.add(at);
		}
		configManager.setConfiguration(CONFIG_KEY, MARKED, gson.toJson(marked));
	}
}
