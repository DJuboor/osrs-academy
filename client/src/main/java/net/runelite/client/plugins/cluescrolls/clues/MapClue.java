/*
 * Copyright (c) 2018, Lotto <https://github.com/devLotto>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.plugins.cluescrolls.clues;

import java.awt.Color;
import java.awt.Graphics2D;
import java.util.List;
import lombok.Getter;
import net.runelite.api.ObjectComposition;
import net.runelite.api.TileObject;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.cluescrolls.ClueScrollPlugin;
import static net.runelite.client.plugins.cluescrolls.ClueScrollWorldOverlay.CLICKBOX_BORDER_COLOR;
import static net.runelite.client.plugins.cluescrolls.ClueScrollWorldOverlay.CLICKBOX_FILL_COLOR;
import static net.runelite.client.plugins.cluescrolls.ClueScrollWorldOverlay.CLICKBOX_HOVER_BORDER_COLOR;
import static net.runelite.client.plugins.cluescrolls.ClueScrollWorldOverlay.IMAGE_Z_OFFSET;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.PanelComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

/**
 * academy: RuneLite's MapClue with this world's map clues (the server's MapCluePlugin): its clue ids, the map's
 * interface, the tile it digs on or the crate it searches (its loc id) and RuneLite's description where its OSRS map
 * clue is within two tiles.
 */
@Getter
public class MapClue extends ClueScroll implements ObjectClueScroll
{
	public static final List<MapClue> CLUES = List.of(
		new MapClue(2743, 355, new WorldPoint(2658, 3488, 0), 357, "The crate in McGrubor's Wood. Fairy ring ALS"),
		new MapClue(2747, 361, new WorldPoint(2565, 3248, 0), 354, "The crate west of the Clocktower."),
		new MapClue(2773, 359, new WorldPoint(3026, 3628, 0), 354, "In a crate at the Dark Warriors' Fortress in level 14 Wilderness."),
		new MapClue(2774, 358, new WorldPoint(2457, 3182, 0), 18506, "In a crate by the stairs to the Observatory Dungeon."),
		new MapClue(2776, 340, new WorldPoint(2536, 3865, 0), -1, "Miscellania. Fairy ring CIP"),
		new MapClue(2778, 352, new WorldPoint(2906, 3294, 0), -1, "West of the Crafting Guild"),
		new MapClue(2745, 356, new WorldPoint(3110, 3152, 0), -1, "On the south side of the Wizards' Tower (DIS)"),
		new MapClue(2805, 360, new WorldPoint(2651, 3231, 0), -1, "North of the Tower of Life. Fairy ring DJP"),
		new MapClue(2780, 362, new WorldPoint(2924, 3209, 0), -1, "Behind the Chemist's house in Rimmington."),
		new MapClue(2782, 357, new WorldPoint(2488, 3308, 0), -1, "In the western section of West Ardougne."),
		new MapClue(2783, 353, new WorldPoint(2616, 3077, 0), -1, "Yanille anvils, south of the bank. You can dig from inside the building."),
		new MapClue(2785, 354, new WorldPoint(2611, 3481, 0), -1, "Brother Galahad's house, West of McGrubor's Wood."),
		new MapClue(2786, 351, new WorldPoint(3043, 3399, 0), -1, "At the standing stones north of Falador"),
		new MapClue(2788, 346, new WorldPoint(3166, 3360, 0), -1, "West of the Champions' Guild"),
		new MapClue(2790, 337, new WorldPoint(2970, 3415, 0), -1, "North of Falador."),
		new MapClue(2792, 347, new WorldPoint(3289, 3373, 0), -1, "Outside Varrock East Mine"),
		new MapClue(2793, 342, new WorldPoint(2455, 3230, 0), -1, "At the entrance to the Ourania Cave."),
		new MapClue(2794, 343, new WorldPoint(2578, 3597, 0), -1, "South-east of the Lighthouse. Fairy ring ALP"),
		new MapClue(2796, 344, new WorldPoint(2666, 3562, 0), -1, "Between Seers' Village and Rellekka. South-west of Fairy ring CJR"),
		new MapClue(2797, 339, new WorldPoint(2723, 3338, 0), -1, "South of the Legends' Guild. Fairy ring BLR"),
		new MapClue(2799, 338, new WorldPoint(3021, 3911, 0), -1, "South-east of the Wilderness Agility Course in level 50 Wilderness."),
		new MapClue(2801, 348, new WorldPoint(3092, 3227, 0), -1, "South of Draynor Village Bank"),
		new MapClue(2803, 341, new WorldPoint(3434, 3266, 0), -1, "Mort Myre Swamp, west of Mort'ton. Fairy ring BIP"),
		new MapClue(3536, 349, new WorldPoint(2702, 3429, 0), -1, null),
		new MapClue(3538, 350, new WorldPoint(3309, 3503, 0), 2620, "A crate in the Lumber Yard, north-east of Varrock.")
	);

	private final int itemId;
	/** The map the scroll opens (one of 337 to 362). */
	private final int interfaceId;
	private final WorldPoint location;
	private final int objectId;
	private final String description;

	private MapClue(int itemId, int interfaceId, WorldPoint location, int objectId, String description)
	{
		this.itemId = itemId;
		this.interfaceId = interfaceId;
		this.location = location;
		this.objectId = objectId;
		this.description = description;
		setRequiresSpade(objectId == -1);
	}

	@Override
	public WorldPoint getLocation(ClueScrollPlugin plugin)
	{
		return location;
	}

	@Override
	public void makeOverlayHint(PanelComponent panelComponent, ClueScrollPlugin plugin)
	{
		panelComponent.getChildren().add(TitleComponent.builder().text("Map Clue").build());

		panelComponent.getChildren().add(LineComponent.builder()
			.left("Click the clue scroll along the edge of your world map to see your destination.")
			.build());

		if (objectId != -1)
		{
			ObjectComposition objectToClick = plugin.getClient().getObjectDefinition(getObjectId());

			String objectName = "N/A";

			if (objectToClick != null)
			{
				objectName = objectToClick.getName();
			}

			panelComponent.getChildren().add(LineComponent.builder()
				.left("Travel to the destination and click the " + objectName + ".")
				.build());
		}
		else
		{
			panelComponent.getChildren().add(LineComponent.builder()
				.left("Travel to the destination and dig on the marked tile.")
				.build());
		}

		if (description != null)
		{
			panelComponent.getChildren().add(LineComponent.builder().build());
			panelComponent.getChildren().add(LineComponent.builder()
				.left(description)
				.build());
		}

		renderOverlayNote(panelComponent, plugin);
	}

	@Override
	public void makeWorldOverlayHint(Graphics2D graphics, ClueScrollPlugin plugin)
	{
		LocalPoint localLocation = LocalPoint.fromWorld(plugin.getClient(), getLocation());

		if (localLocation == null)
		{
			return;
		}

		// Mark game object
		if (objectId != -1)
		{
			net.runelite.api.Point mousePosition = plugin.getClient().getMouseCanvasPosition();

			for (TileObject gameObject : plugin.getObjectsToMark())
			{
				OverlayUtil.renderHoverableArea(graphics, gameObject.getClickbox(), mousePosition,
					CLICKBOX_FILL_COLOR, CLICKBOX_BORDER_COLOR, CLICKBOX_HOVER_BORDER_COLOR);

				OverlayUtil.renderImageLocation(plugin.getClient(), graphics, gameObject.getLocalLocation(), plugin.getClueScrollImage(), IMAGE_Z_OFFSET);
			}
		}
		// Mark tile
		else
		{
			OverlayUtil.renderTileOverlay(plugin.getClient(), graphics, localLocation, plugin.getSpadeImage(), Color.ORANGE);
		}
	}

	@Override
	public int[] getObjectIds()
	{
		return new int[]{objectId};
	}

	public static MapClue forItemId(int itemId)
	{
		for (MapClue clue : CLUES)
		{
			if (clue.itemId == itemId)
			{
				return clue;
			}
		}

		return null;
	}
}
