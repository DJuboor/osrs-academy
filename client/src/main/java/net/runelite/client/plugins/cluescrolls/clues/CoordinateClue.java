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
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.cluescrolls.ClueScrollPlugin;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.PanelComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

/**
 * academy: RuneLite's CoordinateClue with this world's coordinate clues (the server's CoordinateCluePlugin): its clue
 * ids, the scroll's coordinates and the tile it digs on (the world's own: the coordinates' reading at 32 tiles a degree,
 * as RuneLite's), with RuneLite's directions where its OSRS clue digs within two tiles of it. Hard ones send a
 * wizard: Zamorak's in the wilderness, Saradomin's elsewhere. 530's world map can't show the clue, so the hint arrow
 * and the marked tile lead there instead of RuneLite's "click the clue scroll on your world map".
 */
@Getter
public class CoordinateClue extends ClueScroll implements LocationClueScroll
{
	public static final List<CoordinateClue> CLUES = List.of(
		new CoordinateClue(2807, "00 degrees 05 minutes south 01 degrees 13 minutes east", new WorldPoint(2479, 3158, 0), "South of fruit tree patch, west of Tree Gnome Village.", null),
		new CoordinateClue(2809, "00 degrees 13 minutes south 13 degrees 58 minutes east", new WorldPoint(2887, 3154, 0), "West of Banana plantation on Karamja.", null),
		new CoordinateClue(2811, "00 degrees 18 minutes south 09 degrees 28 minutes east", new WorldPoint(2743, 3151, 0), "Entrance of Brimhaven dungeon.", null),
		new CoordinateClue(2813, "00 degrees 20 minutes south 23 degrees 15 minutes east", new WorldPoint(3184, 3150, 0), "South of Lumbridge Swamp.", null),
		new CoordinateClue(2815, "00 degrees 30 minutes north 24 degrees 16 minutes east", new WorldPoint(3217, 3177, 0), "East of Lumbridge Swamp.", null),
		new CoordinateClue(2817, "00 degrees 31 minutes south 17 degrees 43 minutes east", new WorldPoint(3007, 3144, 0), "Near the entrance to the Asgarnian Ice Dungeon, south of Port Sarim (AIQ).", null),
		new CoordinateClue(2819, "01 degrees 18 minutes south 14 degrees 15 minutes east", new WorldPoint(2896, 3119, 0), "Near Karambwan fishing spot (DKP).", null),
		new CoordinateClue(2821, "01 degrees 26 minutes north 08 degrees 01 minutes east", new WorldPoint(2697, 3207, 0), "Centre of Moss Giant Island, west of Brimhaven.", null),
		new CoordinateClue(2823, "01 degrees 35 minutes south 07 degrees 28 minutes east", new WorldPoint(2679, 3110, 0), "North of Hazelmere's house (CLS).", null),
		new CoordinateClue(2825, "02 degrees 43 minutes south 33 degrees 26 minutes east", new WorldPoint(3510, 3074, 0), "East of Uzer (DLQ).", null),
		new CoordinateClue(2827, "02 degrees 48 minutes north 22 degrees 30 minutes east", new WorldPoint(3160, 3251, 0), "West of trapdoor leading to H.A.M Hideout.", null),
		new CoordinateClue(2829, "02 degrees 50 minutes north 06 degrees 20 minutes east", new WorldPoint(2643, 3252, 0), "South of Ardougne Zoo, North of Tower of Life (DJP).", null),
		new CoordinateClue(2831, "03 degrees 35 minutes south 13 degrees 35 minutes east", new WorldPoint(2875, 3046, 0), "North of nature altar, north of Shilo Village (CKR).", Enemy.SARADOMIN_WIZARD),
		new CoordinateClue(2833, "04 degrees 00 minutes south 12 degrees 46 minutes east", new WorldPoint(2849, 3033, 0), "West of nature altar, north of Shilo Village (CKR).", null),
		new CoordinateClue(2835, "03 degrees 45 minutes south 22 degrees 45 minutes east", new WorldPoint(3168, 3041, 0), "Bedabin Camp.", Enemy.SARADOMIN_WIZARD),
		new CoordinateClue(2839, "04 degrees 13 minutes north 12 degrees 45 minutes east", new WorldPoint(2848, 3296, 0), "North of Crandor island.", null),
		new CoordinateClue(2841, "05 degrees 43 minutes north 23 degrees 05 minutes east", new WorldPoint(3179, 3344, 0), "In the cow pen north of the Lumbridge windmill.", null),
		new CoordinateClue(2843, "05 degrees 50 minutes south 10 degrees 05 minutes east", new WorldPoint(2763, 2974, 0), "Cairn Isle, west of Shilo Village (CKR).", Enemy.SARADOMIN_WIZARD),
		new CoordinateClue(2845, "06 degrees 00 minutes south 21 degrees 48 minutes east", new WorldPoint(3138, 2969, 0), "West of Bandit Camp in Kharidian Desert.", Enemy.SARADOMIN_WIZARD),
		new CoordinateClue(2849, "06 degrees 31 minutes north 01 degrees 46 minutes west", new WorldPoint(2383, 3370, 0), "West of the outpost", null),
		new CoordinateClue(2851, "06 degrees 58 minutes north 21 degrees 16 minutes east", new WorldPoint(3121, 3384, 0), "North-east of Draynor Manor, near River Lum.", null),
		new CoordinateClue(2853, "07 degrees 05 minutes north 30 degrees 56 minutes east", new WorldPoint(3430, 3388, 0), "West of Mort Myre Swamp (BKR).", null),
		new CoordinateClue(2855, "07 degrees 33 minutes north 15 degrees 00 minutes east", new WorldPoint(2920, 3403, 0), "South-east of Taverley, near Lady of the Lake.", null),
		new CoordinateClue(2856, "08 degrees 03 minutes north 31 degrees 16 minutes east", new WorldPoint(3441, 3419, 0), "Mort Myre Swamp (BKR).", Enemy.SARADOMIN_WIZARD),
		new CoordinateClue(2857, "08 degrees 11 minutes south 4 degrees 48 minutes east", new WorldPoint(2594, 2899, 0), "South-east of Feldip Hills, by the crimson swifts (AKS).", null),
		new CoordinateClue(2858, "08 degrees 33 minutes north 01 degrees 39 minutes west", new WorldPoint(2387, 3435, 0), "West of Tree Gnome Stronghold, near the pen containing terrorbirds.", null),
		new CoordinateClue(3490, "09 degrees 35 minutes north 01 degrees 50 minutes west", new WorldPoint(2381, 3468, 0), "West of Tree Gnome Stronghold, north of the pen with terrorbirds.", null),
		new CoordinateClue(3491, "09 degrees 48 minutes north 17 degrees 39 minutes east", new WorldPoint(3005, 3475, 0), "Ice Mountain, west of Edgeville Monastery.", null),
		new CoordinateClue(3492, "10 degrees 45 minutes north 04 degrees 31 minutes east", new WorldPoint(2585, 3505, 0), "By the shore line north of the Coal Trucks.", null),
		new CoordinateClue(3493, "11 degrees 03 minutes north 31 degrees 20 minutes east", new WorldPoint(3443, 3515, 0), "South of Slayer Tower (CKS).", null),
		new CoordinateClue(3494, "11 degrees 05 minutes north 00 degrees 45 minutes west", new WorldPoint(2416, 3516, 0), "Tree Gnome Stronghold, west of Grand Tree, near swamp.", null),
		new CoordinateClue(3495, "11 degrees 33 minutes north 02 degrees 24 minutes west", new WorldPoint(2363, 3531, 0), "North-east of Eagles' Peak (AKQ).", null),
		new CoordinateClue(3496, "11 degrees 41 minutes north 14 degrees 58 minutes east", new WorldPoint(2919, 3535, 0), "East of Burthorpe pub.", null),
		new CoordinateClue(3497, "12 degrees 28 minutes north 34 degrees 37 minutes east", new WorldPoint(3548, 3560, 0), "Inside Fenkenstrain's Castle.", null),
		new CoordinateClue(3498, "13 degrees 46 minutes north 21 degrees 01 minutes east", new WorldPoint(3113, 3602, 0), "Wilderness. South-west of Ferox Enclave (level 11).", Enemy.ZAMORAK_WIZARD),
		new CoordinateClue(3499, "14 degrees 54 minutes north 9 degrees 13 minutes east", new WorldPoint(2735, 3638, 0), "East of Rellekka, north-west of Golden Apple Tree (AJR).", null),
		new CoordinateClue(3500, "15 degrees 22 minutes north 07 degrees 31 minutes east", new WorldPoint(2681, 3653, 0), "Rellekka, in the garden of the south-east house.", null),
		new CoordinateClue(3501, "16 degrees 03 minutes north 14 degrees 07 minutes east", new WorldPoint(2892, 3675, 0), "On the summit of Trollheim.", Enemy.SARADOMIN_WIZARD),
		new CoordinateClue(3502, "16 degrees 07 minutes north 22 degrees 45 minutes east", new WorldPoint(3168, 3677, 0), "Wilderness. Graveyard of Shadows.", Enemy.ZAMORAK_WIZARD),
		new CoordinateClue(3503, "16 degrees 31 minutes north 12 degrees 54 minutes east", new WorldPoint(2853, 3690, 0), "Entrance to the troll Stronghold.", Enemy.SARADOMIN_WIZARD),
		new CoordinateClue(3504, "16 degrees 35 minutes north 27 degrees 01 minutes east", new WorldPoint(3305, 3692, 0), "Wilderness. West of eastern green dragons.", Enemy.ZAMORAK_WIZARD),
		new CoordinateClue(3505, "16 degrees 43 minutes north 19 degrees 13 minutes east", new WorldPoint(3055, 3696, 0), "Wilderness. Bandit Camp.", Enemy.ZAMORAK_WIZARD),
		new CoordinateClue(3506, "16 degrees 43 minutes north 26 degrees 56 minutes east", new WorldPoint(3302, 3696, 0), "Wilderness. West of eastern green dragons.", Enemy.ZAMORAK_WIZARD),
		new CoordinateClue(3507, "17 degrees 50 minutes north 08 degrees 30 minutes east", new WorldPoint(2712, 3732, 0), "North-east of Rellekka (DKS).", Enemy.SARADOMIN_WIZARD),
		new CoordinateClue(3508, "18 degrees 22 minutes north 16 degrees 33 minutes east", new WorldPoint(2970, 3749, 0), "Wilderness. Forgotten Cemetery.", Enemy.ZAMORAK_WIZARD),
		new CoordinateClue(3509, "18 degrees 50 minutes north 20 degrees 26 minutes east", new WorldPoint(3094, 3764, 0), "Wilderness. Mining site north of Bandit Camp.", Enemy.ZAMORAK_WIZARD),
		new CoordinateClue(3510, "19 degrees 43 minutes north 25 degrees 07 minutes east", new WorldPoint(3244, 3792, 0), "Wilderness. South-east of Lava Dragon Isle by some Chaos Dwarves.", Enemy.ZAMORAK_WIZARD),
		new CoordinateClue(3512, "20 degrees 05 minutes north 21 degrees 52 minutes east", new WorldPoint(3140, 3804, 0), "Wilderness. North of black chinchompa hunter area.", Enemy.ZAMORAK_WIZARD),
		new CoordinateClue(3513, "21 degrees 24 minutes north 17 degrees 54 minutes east", new WorldPoint(3013, 3846, 0), "Wilderness. West of Lava Maze, before KBD's lair.", Enemy.ZAMORAK_WIZARD),
		new CoordinateClue(3514, "20 degrees 33 minutes north 15 degrees 48 minutes east", new WorldPoint(2946, 3819, 0), "Wilderness. Chaos Temple (level 38).", Enemy.ZAMORAK_WIZARD),
		new CoordinateClue(3515, "22 degrees 35 minutes north 19 degrees 18 minutes east", new WorldPoint(3058, 3884, 0), "Wilderness. Near runite ore north of Lava Maze.", Enemy.ZAMORAK_WIZARD),
		new CoordinateClue(3516, "22 degrees 45 minutes north 26 degrees 33 minutes east", new WorldPoint(3290, 3889, 0), "Wilderness. Demonic Ruins.", Enemy.ZAMORAK_WIZARD),
		new CoordinateClue(3518, "24 degrees 24 minutes north 26 degrees 24 minutes east", new WorldPoint(3285, 3942, 0), "Wilderness. Rogues' Castle.", Enemy.ZAMORAK_WIZARD),
		new CoordinateClue(3520, "24 degrees 56 minutes north 22 degrees 28 minutes east", new WorldPoint(3159, 3959, 0), "Wilderness. North of Deserted Keep, west of Resource Area.", Enemy.ZAMORAK_WIZARD),
		new CoordinateClue(3522, "24 degrees 58 minutes north 18 degrees 43 minutes east", new WorldPoint(3039, 3960, 0), "Wilderness. Pirates' Hideout.", Enemy.ZAMORAK_WIZARD),
		new CoordinateClue(3524, "25 degrees 03 minutes north 17 degrees 05 minutes east", new WorldPoint(2987, 3963, 0), "Wilderness. West of Wilderness Agility Course.", Enemy.ZAMORAK_WIZARD),
		new CoordinateClue(3525, "25 degrees 03 minutes north 23 degrees 24 minutes east", new WorldPoint(3189, 3963, 0), "Wilderness. North of Resource Area, near magic axe hut.", Enemy.ZAMORAK_WIZARD)
	);

	private final int itemId;
	private final String text;
	private final WorldPoint location;
	private final String directions;

	private CoordinateClue(int itemId, String text, WorldPoint location, String directions, Enemy enemy)
	{
		this.itemId = itemId;
		this.text = text;
		this.location = location;
		this.directions = directions;
		setEnemy(enemy);
		setRequiresSpade(true);
	}

	@Override
	public WorldPoint getLocation(ClueScrollPlugin plugin)
	{
		return location;
	}

	@Override
	public void makeOverlayHint(PanelComponent panelComponent, ClueScrollPlugin plugin)
	{
		panelComponent.getChildren().add(TitleComponent.builder().text("Coordinate Clue").build());

		if (directions != null)
		{
			panelComponent.getChildren().add(LineComponent.builder()
				.left(directions)
				.build());
			panelComponent.getChildren().add(LineComponent.builder().build());
		}

		panelComponent.getChildren().add(LineComponent.builder()
			.left("Dig on the marked tile at " + location.getX() + ", " + location.getY() + ".")
			.build());
	}

	@Override
	public void makeWorldOverlayHint(Graphics2D graphics, ClueScrollPlugin plugin)
	{
		LocalPoint localLocation = LocalPoint.fromWorld(plugin.getClient(), location);

		if (localLocation != null)
		{
			OverlayUtil.renderTileOverlay(plugin.getClient(), graphics, localLocation, plugin.getSpadeImage(), Color.ORANGE);
		}
	}

	public static CoordinateClue forItemId(int itemId)
	{
		for (CoordinateClue clue : CLUES)
		{
			if (clue.itemId == itemId)
			{
				return clue;
			}
		}

		return null;
	}
}
