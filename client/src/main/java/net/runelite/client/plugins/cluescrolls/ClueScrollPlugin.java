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

import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import lombok.Getter;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.TileObject;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.cluescrolls.clues.ClueScroll;
import net.runelite.client.plugins.cluescrolls.clues.CoordinateClue;
import net.runelite.client.plugins.cluescrolls.clues.EmoteClue;
import net.runelite.client.plugins.cluescrolls.clues.LocationClueScroll;
import net.runelite.client.plugins.cluescrolls.clues.MapClue;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.ui.overlay.worldmap.ArrowMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import net.runelite.client.ui.overlay.components.TextComponent;
import net.runelite.client.util.ImageUtil;

/**
 * academy: RuneLite's Clue Scroll for this world's treasure trails (the server's content.global.activity.ttrail), which
 * has emote, coordinate and map clues only: no anagrams, ciphers, cryptics, riddles with NPCs or objects, music,
 * hot-cold, Falo, skill challenges, three-step cryptics or beginner and master tiers, so those aren't ported. Every one
 * of its clues is its own item and a player holds one at a time, so the clue is the clue item in the inventory, looked
 * at each tick (RuneLite reads the clue interface's text, and needs its "identify" setting for that; there is nothing
 * to identify here). RuneLite's hint arrow is the game's own (Client.setHintArrow, 530's location marker); its
 * world map point is OSRS's own clue marker and arrows. STASH units, light sources, notes and the emote tab
 * scrolling to the emote aren't in this port.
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

	@Getter
	private ClueScroll clue;

	@Getter
	private Item[] inventoryItems;

	@Getter
	private Item[] equippedItems;

	@Getter
	private final List<TileObject> objectsToMark = new ArrayList<>();

	@Inject
	@Getter
	private Client client;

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
		resetClue();
	}

	@Subscribe
	public void onGameStateChanged(final GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGIN_SCREEN)
		{
			resetClue();
		}
	}

	/** academy: RuneLite's onItemContainerChanged and onGameTick in one: the clue is the clue item carried. */
	@Subscribe
	public void onGameTick(final GameTick event)
	{
		ItemContainer inventory = client.getItemContainer(INVENTORY);
		ItemContainer equipment = client.getItemContainer(EQUIPMENT);
		inventoryItems = inventory == null ? null : inventory.getItems();
		equippedItems = equipment == null ? null : equipment.getItems();

		ClueScroll carried = null;
		if (inventoryItems != null)
		{
			for (Item item : inventoryItems)
			{
				carried = findClueScroll(item.getId());
				if (carried != null)
				{
					break;
				}
			}
		}
		clue = carried;
		if (clue == null)
		{
			resetClue();
			return;
		}

		WorldPoint location = clue instanceof LocationClueScroll ? ((LocationClueScroll) clue).getLocation(this) : null;
		rt4.AcademyChat.clueDestination = location;
		showOnWorldMap(location);
		if (config.displayHintArrows() && location != null && location.getPlane() == client.getPlane())
		{
			client.setHintArrow(location);
		}
		else
		{
			client.clearHintArrow();
		}

		objectsToMark.clear();
		if (clue instanceof MapClue && ((MapClue) clue).getObjectId() != -1 && location.isInScene(client))
		{
			for (TileObject object : client.getTileObjects())
			{
				if (object.getId() == ((MapClue) clue).getObjectId() && location.equals(object.getWorldLocation()))
				{
					objectsToMark.add(object);
				}
			}
		}
	}

	/** academy: RuneLite's findClueScroll(itemId), over this world's three kinds. */
	public static ClueScroll findClueScroll(int itemId)
	{
		ClueScroll clue = MapClue.forItemId(itemId);
		if (clue == null)
		{
			clue = EmoteClue.forItemId(itemId);
		}
		if (clue == null)
		{
			clue = CoordinateClue.forItemId(itemId);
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

	private void resetClue()
	{
		clue = null;
		rt4.AcademyChat.clueDestination = null;
		showOnWorldMap(null);
		objectsToMark.clear();
		client.clearHintArrow();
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
