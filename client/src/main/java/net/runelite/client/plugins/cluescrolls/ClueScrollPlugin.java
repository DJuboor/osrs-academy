/*
 * Copyright (c) 2016-2017, Seth <Sethtroll3@gmail.com>
 * Copyright (c) 2018, Lotto <https://github.com/devLotto>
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
package net.runelite.client.plugins.cluescrolls;

import com.google.common.base.Strings;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import javax.inject.Inject;
import lombok.Getter;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import static net.runelite.api.MenuAction.RUNELITE_OVERLAY;
import net.runelite.api.NPC;
import net.runelite.api.TileObject;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.chatbox.ChatboxPanelManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.cluescrolls.clues.AnagramClue;
import net.runelite.client.plugins.cluescrolls.clues.ClueScroll;
import net.runelite.client.plugins.cluescrolls.clues.CoordinateClue;
import net.runelite.client.plugins.cluescrolls.clues.CrypticClue;
import net.runelite.client.plugins.cluescrolls.clues.EmoteClue;
import net.runelite.client.plugins.cluescrolls.clues.LocationClueScroll;
import net.runelite.client.plugins.cluescrolls.clues.MapClue;
import net.runelite.client.plugins.cluescrolls.clues.NpcClueScroll;
import net.runelite.client.plugins.cluescrolls.clues.ObjectClueScroll;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.ui.overlay.worldmap.ArrowMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import net.runelite.client.ui.overlay.components.TextComponent;
import net.runelite.client.util.ImageUtil;

/**
 * academy: RuneLite's Clue Scroll for this world's treasure trails (the server's content.clue), which have emote, map,
 * coordinate, anagram, cryptic and simple clues: no ciphers, music, hot-cold, Falo, fairy ring, skill challenge or
 * three-step cryptic clues and no beginner, elite or master level, so those aren't ported. Every one of its clues is its
 * own item, so a clue read is known by its scroll's id (RuneLite reads the clue window's text for the ones that share an
 * id). There are no container events here, so the inventory and the worn items are looked at each tick, as are the
 * objects to mark; its world map point is OSRS's own clue marker and arrows. 530 has no STASH units, and its clues
 * need no light source.
 */
@PluginDescriptor(
	name = "Clue Scroll",
	description = "Show answers to clue scroll riddles, anagrams, ciphers, and cryptic clues",
	tags = {"arrow", "hints", "world", "map", "coordinates", "emotes"}
)
public class ClueScrollPlugin extends Plugin
{
	private static final Color HIGHLIGHT_BORDER_COLOR = Color.ORANGE;
	private static final Color HIGHLIGHT_HOVER_BORDER_COLOR = HIGHLIGHT_BORDER_COLOR.darker();
	private static final Color HIGHLIGHT_FILL_COLOR = new Color(0, 255, 0, 20);

	private static final int INVENTORY = 93;
	private static final int EQUIPMENT = 94;
	private static final int SPADE = 952;
	private static final String OVERLAY = "Clue Scroll overlay";
	private static final String CLUE_NOTE_KEY_PREFIX = "note_";

	@Getter
	private ClueScroll clue;

	@Getter
	private Item[] inventoryItems;

	@Getter
	private Item[] equippedItems;

	@Getter
	private final List<NPC> npcsToMark = new ArrayList<>();

	@Getter
	private final List<TileObject> objectsToMark = new ArrayList<>();

	@Inject
	@Getter
	private Client client;

	@Inject
	private ConfigManager configManager;

	@Inject
	private ChatboxPanelManager chatboxPanelManager;

	@Inject
	private ItemManager itemManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ClueScrollOverlay clueScrollOverlay;

	@Inject
	private ClueScrollEmoteOverlay clueScrollEmoteOverlay;

	@Inject
	private ClueScrollWorldOverlay clueScrollWorldOverlay;

	@Inject
	private ClueScrollConfig config;

	@Inject
	private WorldMapPointManager worldMapPointManager;

	private WorldMapPoint worldMapPoint;
	private BufferedImage[] worldMapArrows;

	private final TextComponent textComponent = new TextComponent();

	private BufferedImage emoteImage;
	private BufferedImage spadeImage;
	private BufferedImage clueScrollImage;
	private Integer clueItemId;

	@Override
	protected void startUp() throws Exception
	{
		overlayManager.add(clueScrollOverlay);
		overlayManager.add(clueScrollEmoteOverlay);
		overlayManager.add(clueScrollWorldOverlay);
	}

	@Override
	protected void shutDown() throws Exception
	{
		overlayManager.remove(clueScrollOverlay);
		overlayManager.remove(clueScrollEmoteOverlay);
		overlayManager.remove(clueScrollWorldOverlay);
		inventoryItems = null;
		equippedItems = null;
		resetClue(true);
	}

	@Subscribe
	public void onMenuOptionClicked(final MenuOptionClicked event)
	{
		if (!"Read".equals(event.getMenuOption()))
		{
			return;
		}

		final int itemId = event.getId();
		final ItemComposition item = itemManager.getItemComposition(itemId);
		if (item != null && item.getName() != null
			&& (item.getName().startsWith("Clue scroll") || item.getName().startsWith("Challenge scroll")))
		{
			clueItemId = itemId;
			updateClue(findClueScroll(itemId));
		}
	}

	@Subscribe
	public void onNpcSpawned(final NpcSpawned event)
	{
		checkClueNPCs(clue, Collections.singletonList(event.getNpc()));
	}

	@Subscribe
	public void onNpcDespawned(final NpcDespawned event)
	{
		final boolean removed = npcsToMark.remove(event.getNpc());

		if (removed)
		{
			if (npcsToMark.isEmpty() || !config.displayHintArrows())
			{
				client.clearHintArrow();
			}
			else
			{
				// Always set hint arrow to first seen NPC
				client.setHintArrow(npcsToMark.get(0));
			}
		}
	}

	@Subscribe
	public void onConfigChanged(final ConfigChanged event)
	{
		if (event.getGroup().equals(ClueScrollConfig.GROUP) && !config.displayHintArrows())
		{
			client.clearHintArrow();
		}
	}

	@Subscribe
	public void onGameStateChanged(final GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGIN_SCREEN)
		{
			resetClue(true);
		}
	}

	/** academy: RuneLite's onItemContainerChanged, looked at each tick, then its onGameTick. */
	@Subscribe
	public void onGameTick(final GameTick event)
	{
		ItemContainer equipment = client.getItemContainer(EQUIPMENT);
		equippedItems = equipment == null ? null : equipment.getItems();
		ItemContainer inventory = client.getItemContainer(INVENTORY);
		if (inventory != null)
		{
			inventoryChanged(inventory.getItems());
		}

		objectsToMark.clear();

		WorldPoint location = clue instanceof LocationClueScroll ? ((LocationClueScroll) clue).getLocation(this) : null;
		rt4.AcademyChat.clueDestination = location;
		showOnWorldMap(location);
		if (location == null)
		{
			return;
		}

		final boolean npcHintArrowMarked = client.getHintArrowNpc() != null && npcsToMark.contains(client.getHintArrowNpc());

		// Only set the location hint arrow if we do not already have more accurate location
		if (!npcHintArrowMarked)
		{
			if (config.displayHintArrows() && location.isInScene(client))
			{
				client.setHintArrow(location);
			}
			else
			{
				client.clearHintArrow();
			}
		}

		if (clue instanceof ObjectClueScroll && location.isInScene(client))
		{
			highlightObjectsForLocation(location, ((ObjectClueScroll) clue).getObjectIds());
		}
	}

	private void inventoryChanged(Item[] items)
	{
		final Item[] previousInventory = inventoryItems;
		inventoryItems = items;

		// Check if clue was removed from inventory
		if (clue != null && clueItemId != null && Arrays.stream(items).noneMatch(item -> item.getId() == clueItemId))
		{
			resetClue(true);
		}

		// Auto-identify clues in inventory, respecting already set clue
		for (final Item item : items)
		{
			if (findClueScroll(item.getId()) == null
				|| previousInventory != null && Arrays.stream(previousInventory).anyMatch(old -> old.getId() == item.getId()))
			{
				continue;
			}

			final ClueScrollConfig.IdentificationMode identificationMode = config.identify();
			if (identificationMode == ClueScrollConfig.IdentificationMode.ON_PICKUP
				|| identificationMode == ClueScrollConfig.IdentificationMode.IF_INACTIVE && clue == null && clueItemId == null)
			{
				clueItemId = item.getId();
				updateClue(findClueScroll(clueItemId));
			}
			break;
		}
	}

	private void highlightObjectsForLocation(final WorldPoint location, final int... objectIds)
	{
		for (TileObject object : client.getTileObjects())
		{
			for (int id : objectIds)
			{
				if (object.getId() == id && location.equals(object.getWorldLocation()))
				{
					objectsToMark.add(object);
				}
			}
		}
	}

	private void checkClueNPCs(ClueScroll clue, Iterable<? extends NPC> npcs)
	{
		if (!(clue instanceof NpcClueScroll))
		{
			return;
		}

		final NpcClueScroll npcClueScroll = (NpcClueScroll) clue;
		final Collection<Integer> clueNpcRegions = npcClueScroll.getNpcRegions();

		for (NPC npc : npcs)
		{
			if (npc == null || npc.getName() == null)
			{
				continue;
			}

			if (!clueNpcRegions.isEmpty() && !clueNpcRegions.contains(npc.getWorldLocation().getRegionID()))
			{
				continue;
			}

			for (String npcName : npcClueScroll.getNpcs(this))
			{
				if (npc.getName().equals(npcName))
				{
					npcsToMark.add(npc);
				}
			}
		}

		if (!npcsToMark.isEmpty() && config.displayHintArrows())
		{
			// Always set hint arrow to first seen NPC
			client.setHintArrow(npcsToMark.get(0));
		}
	}

	private void updateClue(final ClueScroll clue)
	{
		if (clue == null || clue == this.clue)
		{
			return;
		}

		resetClue(false);
		checkClueNPCs(clue, client.getNpcs());
		// If we have a clue, save that knowledge
		// so the clue window doesn't have to be open.
		this.clue = clue;

		updateOverlayMenuEntries();
	}

	/** academy: RuneLite's findClueScroll(itemId), over this world's kinds; a challenge scroll is its anagram's. */
	public static ClueScroll findClueScroll(int itemId)
	{
		ClueScroll clue = MapClue.forItemId(itemId);
		if (clue == null)
		{
			clue = CoordinateClue.forItemId(itemId);
		}
		if (clue == null)
		{
			clue = AnagramClue.forItemId(itemId);
		}
		if (clue == null)
		{
			clue = CrypticClue.forItemId(itemId);
		}
		if (clue == null)
		{
			clue = EmoteClue.forItemId(itemId);
		}
		return clue;
	}

	private void showOnWorldMap(WorldPoint location)
	{
		if (worldMapPoint == null ? location == null : worldMapPoint.getWorldPoint().equals(location))
		{
			return;
		}
		if (worldMapPoint != null)
		{
			worldMapPointManager.remove(worldMapPoint);
			worldMapPoint = null;
		}
		if (location != null)
		{
			if (worldMapArrows == null)
			{
				worldMapArrows = ArrowMapPoint.arrows(ImageUtil.loadImageResource(getClass(), "world_map_arrow.png"), ImageUtil.loadImageResource(getClass(), "world_map_arrow_corner.png"));
			}
			worldMapPoint = new ArrowMapPoint(location, "Clue Scroll", ImageUtil.loadImageResource(getClass(), "world_map_clue.png"), null, worldMapArrows);
			worldMapPointManager.add(worldMapPoint);
		}
		rt4.AcademyWorldMap.clue(location == null ? null : new int[] {location.getX(), location.getY(), location.getPlane()});
	}

	void resetClue(boolean withItemId)
	{
		if (withItemId)
		{
			clueItemId = null;
		}

		clue = null;
		rt4.AcademyChat.clueDestination = null;
		showOnWorldMap(null);
		npcsToMark.clear();
		objectsToMark.clear();
		client.clearHintArrow();
		updateOverlayMenuEntries();
	}

	private void updateOverlayMenuEntries()
	{
		clueScrollOverlay.removeMenuEntry(RUNELITE_OVERLAY, "Set note", OVERLAY);

		if (clue != null)
		{
			final int key = clue.getItemId();
			clueScrollOverlay.addMenuEntry(RUNELITE_OVERLAY, "Set note", OVERLAY, e ->
				chatboxPanelManager.openTextInput("Enter note")
					.value(Strings.nullToEmpty(getClueNote(key)))
					.onDone(note ->
					{
						if (Strings.isNullOrEmpty(note))
						{
							configManager.unsetConfiguration(ClueScrollConfig.GROUP, CLUE_NOTE_KEY_PREFIX + key);
						}
						else
						{
							configManager.setConfiguration(ClueScrollConfig.GROUP, CLUE_NOTE_KEY_PREFIX + key, note);
						}
					})
					.build());
		}
	}

	public String getClueNote(int key)
	{
		return configManager.getConfiguration(ClueScrollConfig.GROUP, CLUE_NOTE_KEY_PREFIX + key);
	}

	public BufferedImage getEmoteImage()
	{
		if (emoteImage != null)
		{
			return emoteImage;
		}

		emoteImage = ImageUtil.loadImageResource(getClass(), "emote.png");

		return emoteImage;
	}

	public BufferedImage getSpadeImage()
	{
		if (spadeImage == null)
		{
			spadeImage = itemManager.getImage(SPADE, 1, false);
		}
		return spadeImage;
	}

	/** academy: RuneLite shows the master clue's picture; here the clue being done. */
	public BufferedImage getClueScrollImage()
	{
		if (clueScrollImage == null)
		{
			clueScrollImage = itemManager.getImage(2677, 1, false);
		}
		return clueScrollImage;
	}

	/**
	 * academy: RuneLite's highlightWidget over component bounds: the part of a button its scrolling container shows,
	 * with a label over it.
	 */
	void highlightWidget(Graphics2D graphics, Rectangle toHighlight, Rectangle container, String text)
	{
		Rectangle visible = toHighlight.intersection(container);
		if (visible.isEmpty())
		{
			return;
		}

		OverlayUtil.renderHoverableArea(graphics, visible, client.getMouseCanvasPosition(),
			HIGHLIGHT_FILL_COLOR, HIGHLIGHT_BORDER_COLOR, HIGHLIGHT_HOVER_BORDER_COLOR);

		if (text == null)
		{
			return;
		}

		FontMetrics fontMetrics = graphics.getFontMetrics();

		textComponent.setPosition(new java.awt.Point(
			toHighlight.x + toHighlight.width / 2 - fontMetrics.stringWidth(text) / 2,
			toHighlight.y + fontMetrics.getHeight()));
		textComponent.setText(text);
		textComponent.render(graphics);
	}
}
