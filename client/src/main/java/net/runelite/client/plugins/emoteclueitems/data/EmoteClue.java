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
package net.runelite.client.plugins.emoteclueitems.data;

import com.google.common.collect.ImmutableSet;
import net.runelite.client.plugins.emoteclueitems.EmoteClueItemsPlugin;
import lombok.Getter;
import net.runelite.api.EquipmentInventorySlot;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.cluescrolls.ClueScrollPlugin;
import net.runelite.client.plugins.cluescrolls.clues.Enemy;
import net.runelite.client.plugins.cluescrolls.clues.LocationClueScroll;
import net.runelite.client.plugins.cluescrolls.clues.emote.Emote;
import net.runelite.client.plugins.cluescrolls.clues.item.ItemRequirement;

import java.util.Set;

import static net.runelite.client.plugins.emoteclueitems.data.EmoteClueDifficulty.*;
import static net.runelite.api.EquipmentInventorySlot.BODY;
import static net.runelite.api.EquipmentInventorySlot.LEGS;
import static net.runelite.client.plugins.cluescrolls.clues.item.ItemRequirements.emptySlot;

/**
 * academy: this world's emote clues (the server's content.clue.EmoteCluePlugin) with their difficulty and the items to wear as
 * {@link EmoteClueItem} entries to use in the {@link EmoteClueItemsPlugin}. The scroll's text, place, emotes and enemy are the Clue Scroll
 * plugin's, by the clue's item id. This world has no STASH units, and no beginner, elite or master clues.
 *
 * @since 2.0.0
 */
@SuppressWarnings("SameParameterValue")
@Getter
public final class EmoteClue implements LocationClueScroll
{
	public static final Set<EmoteClue> CLUES = ImmutableSet.of(
			new EmoteClue(Medium, 2677, EmoteClueItem.SNAKESKIN_BOOTS, EmoteClueItem.IRON_PICKAXE, EmoteClueItem.GREEN_HAT),
			new EmoteClue(Medium, 2678, EmoteClueItem.GREEN_DHIDE_CHAPS, EmoteClueItem.ANY_RING_OF_DUELING, EmoteClueItem.MITHRIL_MED_HELM),
			new EmoteClue(Hard, 3540, EmoteClueItem.MYSTIC_HAT, EmoteClueItem.BONE_SPEAR, EmoteClueItem.RUNE_PLATEBODY),
			new EmoteClue(Easy, 2682, EmoteClueItem.IRON_PLATELEGS, EmoteClueItem.EMERALD_AMULET, EmoteClueItem.OAK_LONGBOW),
			new EmoteClue(Easy, 2679, EmoteClueItem.STUDDED_BODY, EmoteClueItem.BRONZE_PLATELEGS, EmoteClueItem.STAFF),
			new EmoteClue(Easy, 2680, EmoteClueItem.COIF, EmoteClueItem.IRON_PLATEBODY, EmoteClueItem.LEATHER_GLOVES),
			new EmoteClue(Hard, 2683, EmoteClueItem.ELEMENTAL_SHIELD, EmoteClueItem.BLUE_DHIDE_CHAPS, EmoteClueItem.RUNE_WARHAMMER),
			new EmoteClue(Easy, 2684, EmoteClueItem.HAM_BOOTS, EmoteClueItem.BLUE_WIZARD_HAT, EmoteClueItem.BRONZE_2H_SWORD),
			new EmoteClue(Easy, 2685, emptySlot("Nothing at all", EquipmentInventorySlot.values())),
			new EmoteClue(Medium, 2686, EmoteClueItem.STEEL_PLATEBODY, EmoteClueItem.MAPLE_SHORTBOW, EmoteClueItem.ANY_TEAM_CAPE),
			new EmoteClue(Medium, 2687, EmoteClueItem.BROWN_APRON, EmoteClueItem.LEATHER_BOOTS, EmoteClueItem.LEATHER_GLOVES),
			new EmoteClue(Medium, 2688, EmoteClueItem.GREEN_DHIDE_BODY, EmoteClueItem.GREEN_DHIDE_CHAPS, EmoteClueItem.STEEL_SQ_SHIELD),
			new EmoteClue(Easy, 2689, EmoteClueItem.WHITE_APRON, EmoteClueItem.GREEN_BOOTS, EmoteClueItem.LEATHER_GLOVES),
			new EmoteClue(Easy, 2690, EmoteClueItem.IRON_MED_HELM, EmoteClueItem.EMERALD_RING, EmoteClueItem.WHITE_APRON),
			new EmoteClue(Easy, 2691, EmoteClueItem.BLUE_ROBE_TOP, EmoteClueItem.HAM_ROBE, EmoteClueItem.TIARA),
			new EmoteClue(Medium, 2692, EmoteClueItem.ADAMANT_HALBERD, EmoteClueItem.MYSTIC_ROBE_BOTTOM, EmoteClueItem.DIAMOND_RING),
			new EmoteClue(Medium, 2693, EmoteClueItem.BLUE_BOOTS, EmoteClueItem.HARDLEATHER_BODY, EmoteClueItem.SILVER_SICKLE),
			new EmoteClue(Medium, 2694, EmoteClueItem.ADAMANT_SQ_SHIELD, EmoteClueItem.BONE_DAGGER, EmoteClueItem.MITHRIL_PLATEBODY),
			new EmoteClue(Easy, 2695, EmoteClueItem.IRON_CHAINBODY, EmoteClueItem.SAPPHIRE_RING, EmoteClueItem.LONGBOW),
			new EmoteClue(Easy, 2696, EmoteClueItem.STEEL_FULL_HELM, EmoteClueItem.STEEL_PLATEBODY, EmoteClueItem.IRON_PLATESKIRT),
			new EmoteClue(Easy, 2697, EmoteClueItem.EMERALD_RING, EmoteClueItem.SAPPHIRE_AMULET, EmoteClueItem.BRONZE_CHAINBODY),
			new EmoteClue(Easy, 2698, EmoteClueItem.BRONZE_DAGGER, EmoteClueItem.IRON_FULL_HELM, EmoteClueItem.GOLD_RING),
			new EmoteClue(Medium, 2699, EmoteClueItem.STAFF_OF_AIR, EmoteClueItem.BRONZE_FULL_HELM, EmoteClueItem.AMULET_OF_POWER),
			new EmoteClue(Medium, 2700, EmoteClueItem.BRUISE_BLUE_SNELM_POINTED, EmoteClueItem.STAFF_OF_AIR, EmoteClueItem.BRONZE_SQ_SHIELD),
			new EmoteClue(Hard, 2701, EmoteClueItem.RING_OF_LIFE, EmoteClueItem.AMULET_OF_GLORY, EmoteClueItem.ADAMANT_2H_SWORD),
			new EmoteClue(Easy, 2702, EmoteClueItem.DESERT_SHIRT, EmoteClueItem.LEATHER_GLOVES, EmoteClueItem.LEATHER_BOOTS),
			new EmoteClue(Easy, 2703, EmoteClueItem.DESERT_SHIRT, EmoteClueItem.GREEN_ROBE_BOTTOMS, EmoteClueItem.STEEL_AXE),
			new EmoteClue(Medium, 2704, EmoteClueItem.BROWN_APRON, EmoteClueItem.ADAMANT_MED_HELM, EmoteClueItem.SNAKESKIN_CHAPS),
			new EmoteClue(Medium, 2705, EmoteClueItem.STEEL_LONGSWORD, EmoteClueItem.BLUE_DHIDE_BODY, EmoteClueItem.MYSTIC_GLOVES),
			new EmoteClue(Hard, 2706, EmoteClueItem.RUNE_FULL_HELM, EmoteClueItem.BLUE_DHIDE_CHAPS, EmoteClueItem.FIRE_BATTLESTAFF),
			new EmoteClue(Easy, 2707, EmoteClueItem.BRONZE_PLATELEGS, EmoteClueItem.STEEL_PICKAXE, EmoteClueItem.STEEL_MED_HELM),
			new EmoteClue(Easy, 2708, emptySlot("Nothing at all", EquipmentInventorySlot.values())),
			new EmoteClue(Hard, 2710, EmoteClueItem.DIAMOND_RING, EmoteClueItem.AMULET_OF_POWER, emptySlot("Nothing on the chest or legs", BODY, LEGS)),
			new EmoteClue(Easy, 2711, EmoteClueItem.GOLD_NECKLACE, EmoteClueItem.GOLD_RING, EmoteClueItem.BRONZE_SPEAR),
			new EmoteClue(Medium, 2712, EmoteClueItem.MAPLE_LONGBOW, EmoteClueItem.GREEN_DHIDE_CHAPS, EmoteClueItem.IRON_MED_HELM),
			new EmoteClue(Hard, 2713, EmoteClueItem.RUNE_PLATELEGS, EmoteClueItem.IRON_PLATEBODY, EmoteClueItem.BLUE_DHIDE_VAMBRACES),
			new EmoteClue(Easy, 2716, EmoteClueItem.GREEN_HAT, EmoteClueItem.CREAM_ROBE_TOP, EmoteClueItem.LEATHER_CHAPS),
			new EmoteClue(Easy, 2719, EmoteClueItem.IRON_PLATEBODY, EmoteClueItem.STUDDED_CHAPS, EmoteClueItem.BRONZE_FULL_HELM),
			new EmoteClue(Easy, 2722, EmoteClueItem.BLACK_AXE, EmoteClueItem.COIF, EmoteClueItem.RUBY_RING),
			new EmoteClue(Medium, 2723, EmoteClueItem.PURPLE_GLOVES, EmoteClueItem.STEEL_KITESHIELD, EmoteClueItem.MITHRIL_FULL_HELM),
			new EmoteClue(Easy, 2725, EmoteClueItem.BLUE_ROBE_TOP, EmoteClueItem.TURQUOISE_ROBE_BOTTOMS, EmoteClueItem.OAK_SHORTBOW),
			new EmoteClue(Medium, 2727, EmoteClueItem.MITHRIL_CHAINBODY, EmoteClueItem.GREEN_DHIDE_CHAPS, EmoteClueItem.RUBY_AMULET),
			new EmoteClue(Easy, 2729, EmoteClueItem.HARDLEATHER_BODY, EmoteClueItem.LEATHER_CHAPS, EmoteClueItem.BRONZE_AXE),
			new EmoteClue(Easy, 2731, EmoteClueItem.MITHRIL_PICKAXE, EmoteClueItem.BLACK_PLATEBODY, EmoteClueItem.IRON_KITESHIELD),
			new EmoteClue(Easy, 2733, EmoteClueItem.BLACK_CAPE, EmoteClueItem.LEATHER_CHAPS, EmoteClueItem.STEEL_MACE),
			new EmoteClue(Easy, 2735, EmoteClueItem.GREEN_ROBE_TOP, EmoteClueItem.HAM_ROBE, EmoteClueItem.IRON_WARHAMMER),
			new EmoteClue(Easy, 2737, EmoteClueItem.STUDDED_CHAPS, EmoteClueItem.IRON_KITESHIELD, EmoteClueItem.STEEL_LONGSWORD),
			new EmoteClue(Medium, 2739, EmoteClueItem.RUBY_AMULET, EmoteClueItem.MITHRIL_SCIMITAR, EmoteClueItem.ANY_TEAM_CAPE),
			new EmoteClue(Hard, 2741, EmoteClueItem.ADAMANT_SQ_SHIELD, EmoteClueItem.BLUE_DHIDE_VAMBRACES, EmoteClueItem.RUNE_PICKAXE)
	);

	private final EmoteClueDifficulty emoteClueDifficulty;

	private final String text;
	private final String locationName;
	private final WorldPoint location;
	private final Emote firstEmote;
	private final Emote secondEmote;
	private final ItemRequirement[] itemRequirements;

	private final Enemy enemy;

	private EmoteClue(final EmoteClueDifficulty emoteClueDifficulty, final int clueId, final ItemRequirement... itemRequirements)
	{
		final net.runelite.client.plugins.cluescrolls.clues.EmoteClue clue = net.runelite.client.plugins.cluescrolls.clues.EmoteClue.forItemId(clueId);
		this.emoteClueDifficulty = emoteClueDifficulty;
		this.text = clue.getText();
		this.locationName = clue.getLocationName();
		this.location = clue.getLocation();
		this.firstEmote = clue.getFirstEmote();
		this.secondEmote = clue.getSecondEmote();
		this.itemRequirements = itemRequirements;
		this.enemy = clue.getEnemy();
	}

	@Override
	public WorldPoint getLocation(ClueScrollPlugin plugin) {
		return location;
	}
}
