/*
 * BSD 2-Clause License
 *
 * Copyright (c) 2020, Lars van Soest
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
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

package net.runelite.client.plugins.emoteclueitems.data;

import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.client.plugins.cluescrolls.clues.EmoteClue;
import net.runelite.client.plugins.cluescrolls.clues.item.ItemRequirement;
import net.runelite.client.plugins.cluescrolls.clues.item.ItemRequirements;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Contains and wraps all {@link ItemRequirement} used by {@link EmoteClue}, integrated in vendored {@link net.runelite.client.plugins.emoteclueitems.data.EmoteClue} class.
 *
 * @author Lars van Soest
 * @since 2.0.0
 */
public enum EmoteClueItem implements ItemRequirement
{
	// academy: the items this world's emote clues ask for (content.clue.EmoteCluePlugin), under the plugin's own names
	ADAMANT_2H_SWORD("Adamant 2h sword", 1317),
	ADAMANT_HALBERD("Adamant halberd", 3200),
	ADAMANT_MED_HELM("Adamant med helm", 1145),
	ADAMANT_SQ_SHIELD("Adamant sq shield", 1183),
	AMULET_OF_GLORY("Amulet of glory", 1704),
	AMULET_OF_POWER("Amulet of power", 1731),
	BLACK_AXE("Black axe", 1361),
	BLACK_CAPE("Black cape", 1019),
	BLACK_PLATEBODY("Black platebody", 1125),
	BLUE_BOOTS("Blue boots", 630),
	BLUE_DHIDE_BODY("Blue dhide body", 2499),
	BLUE_DHIDE_CHAPS("Blue dhide chaps", 2493),
	BLUE_DHIDE_VAMBRACES("Blue dhide vambraces", 2487),
	BLUE_ROBE_TOP("Blue robe top", 640),
	BLUE_WIZARD_HAT("Blue wizard hat", 579),
	BONE_DAGGER("Bone dagger", 8872),
	BONE_SPEAR("Bone spear", 5016),
	BRONZE_2H_SWORD("Bronze 2h sword", 1307),
	BRONZE_AXE("Bronze axe", 1351),
	BRONZE_CHAINBODY("Bronze chainbody", 1103),
	BRONZE_DAGGER("Bronze dagger", 1205),
	BRONZE_FULL_HELM("Bronze full helm", 1155),
	BRONZE_PLATELEGS("Bronze platelegs", 1075),
	BRONZE_SPEAR("Bronze spear", 1237),
	BRONZE_SQ_SHIELD("Bronze sq shield", 1173),
	BROWN_APRON("Brown apron", 1757),
	BRUISE_BLUE_SNELM_POINTED("Bruise blue snelm (pointed)", 3343),
	COIF("Coif", 1169),
	CREAM_ROBE_TOP("Cream robe top", 642),
	DESERT_SHIRT("Desert shirt", 1833),
	DIAMOND_RING("Diamond ring", 1643),
	ELEMENTAL_SHIELD("Elemental shield", 2890),
	EMERALD_AMULET("Emerald amulet", 1696),
	EMERALD_RING("Emerald ring", 1639),
	FIRE_BATTLESTAFF("Fire battlestaff", 1393),
	GOLD_NECKLACE("Gold necklace", 1654),
	GOLD_RING("Gold ring", 1635),
	GREEN_BOOTS("Green boots", 628),
	GREEN_DHIDE_BODY("Green dhide body", 1135),
	GREEN_DHIDE_CHAPS("Green dhide chaps", 1099),
	GREEN_HAT("Green hat", 658),
	GREEN_ROBE_BOTTOMS("Green robe bottoms", 648),
	GREEN_ROBE_TOP("Green robe top", 638),
	HAM_BOOTS("Ham boots", 4310),
	HAM_ROBE("Ham robe", 4300),
	HARDLEATHER_BODY("Hardleather body", 1131),
	IRON_CHAINBODY("Iron chainbody", 1101),
	IRON_FULL_HELM("Iron full helm", 1153),
	IRON_KITESHIELD("Iron kiteshield", 1191),
	IRON_MED_HELM("Iron med helm", 1137),
	IRON_PICKAXE("Iron pickaxe", 1267),
	IRON_PLATEBODY("Iron platebody", 1115),
	IRON_PLATELEGS("Iron platelegs", 1067),
	IRON_PLATESKIRT("Iron plateskirt", 1081),
	IRON_WARHAMMER("Iron warhammer", 1335),
	LEATHER_BOOTS("Leather boots", 1061),
	LEATHER_CHAPS("Leather chaps", 1095),
	LEATHER_GLOVES("Leather gloves", 1059),
	LONGBOW("Longbow", 839),
	MAPLE_LONGBOW("Maple longbow", 851),
	MAPLE_SHORTBOW("Maple shortbow", 853),
	MITHRIL_CHAINBODY("Mithril chainbody", 1109),
	MITHRIL_FULL_HELM("Mithril full helm", 1159),
	MITHRIL_MED_HELM("Mithril med helm", 1143),
	MITHRIL_PICKAXE("Mithril pickaxe", 1273),
	MITHRIL_PLATEBODY("Mithril platebody", 1121),
	MITHRIL_SCIMITAR("Mithril scimitar", 1329),
	MYSTIC_GLOVES("Mystic gloves", 4095),
	MYSTIC_HAT("Mystic hat", 4089),
	MYSTIC_ROBE_BOTTOM("Mystic robe bottom", 4093),
	OAK_LONGBOW("Oak longbow", 845),
	OAK_SHORTBOW("Oak shortbow", 843),
	PURPLE_GLOVES("Purple gloves", 2942),
	RING_OF_DUELING1("Ring of dueling1", 2566),
	RING_OF_DUELING2("Ring of dueling2", 2564),
	RING_OF_DUELING3("Ring of dueling3", 2562),
	RING_OF_DUELING4("Ring of dueling4", 2560),
	RING_OF_DUELING5("Ring of dueling5", 2558),
	RING_OF_DUELING6("Ring of dueling6", 2556),
	RING_OF_DUELING7("Ring of dueling7", 2554),
	RING_OF_DUELING8("Ring of dueling8", 2552),
	RING_OF_LIFE("Ring of life", 2570),
	RUBY_AMULET("Ruby amulet", 1698),
	RUBY_RING("Ruby ring", 1641),
	RUNE_FULL_HELM("Rune full helm", 1163),
	RUNE_PICKAXE("Rune pickaxe", 1275),
	RUNE_PLATEBODY("Rune platebody", 1127),
	RUNE_PLATELEGS("Rune platelegs", 1079),
	RUNE_WARHAMMER("Rune warhammer", 1347),
	SAPPHIRE_AMULET("Sapphire amulet", 1694),
	SAPPHIRE_RING("Sapphire ring", 1637),
	SILVER_SICKLE("Silver sickle", 2961),
	SNAKESKIN_BOOTS("Snakeskin boots", 6328),
	SNAKESKIN_CHAPS("Snakeskin chaps", 6324),
	STAFF_OF_AIR("Staff of air", 1381),
	STAFF("Staff", 1379),
	STEEL_AXE("Steel axe", 1353),
	STEEL_FULL_HELM("Steel full helm", 1157),
	STEEL_KITESHIELD("Steel kiteshield", 1193),
	STEEL_LONGSWORD("Steel longsword", 1295),
	STEEL_MACE("Steel mace", 1424),
	STEEL_MED_HELM("Steel med helm", 1141),
	STEEL_PICKAXE("Steel pickaxe", 1269),
	STEEL_PLATEBODY("Steel platebody", 1119),
	STEEL_SQ_SHIELD("Steel sq shield", 1177),
	STUDDED_BODY("Studded body", 1133),
	STUDDED_CHAPS("Studded chaps", 1097),
	TEAM1_CAPE("Team1 cape", 4315),
	TEAM10_CAPE("Team10 cape", 4333),
	TEAM11_CAPE("Team11 cape", 4335),
	TEAM12_CAPE("Team12 cape", 4337),
	TEAM13_CAPE("Team13 cape", 4339),
	TEAM14_CAPE("Team14 cape", 4341),
	TEAM15_CAPE("Team15 cape", 4343),
	TEAM16_CAPE("Team16 cape", 4345),
	TEAM17_CAPE("Team17 cape", 4347),
	TEAM18_CAPE("Team18 cape", 4349),
	TEAM19_CAPE("Team19 cape", 4351),
	TEAM2_CAPE("Team2 cape", 4317),
	TEAM20_CAPE("Team20 cape", 4353),
	TEAM21_CAPE("Team21 cape", 4355),
	TEAM22_CAPE("Team22 cape", 4357),
	TEAM23_CAPE("Team23 cape", 4359),
	TEAM24_CAPE("Team24 cape", 4361),
	TEAM25_CAPE("Team25 cape", 4363),
	TEAM26_CAPE("Team26 cape", 4365),
	TEAM27_CAPE("Team27 cape", 4367),
	TEAM28_CAPE("Team28 cape", 4369),
	TEAM29_CAPE("Team29 cape", 4371),
	TEAM3_CAPE("Team3 cape", 4319),
	TEAM30_CAPE("Team30 cape", 4373),
	TEAM31_CAPE("Team31 cape", 4375),
	TEAM32_CAPE("Team32 cape", 4377),
	TEAM33_CAPE("Team33 cape", 4379),
	TEAM34_CAPE("Team34 cape", 4381),
	TEAM35_CAPE("Team35 cape", 4383),
	TEAM36_CAPE("Team36 cape", 4385),
	TEAM37_CAPE("Team37 cape", 4387),
	TEAM38_CAPE("Team38 cape", 4389),
	TEAM39_CAPE("Team39 cape", 4391),
	TEAM4_CAPE("Team4 cape", 4321),
	TEAM40_CAPE("Team40 cape", 4393),
	TEAM41_CAPE("Team41 cape", 4395),
	TEAM42_CAPE("Team42 cape", 4397),
	TEAM43_CAPE("Team43 cape", 4399),
	TEAM44_CAPE("Team44 cape", 4401),
	TEAM45_CAPE("Team45 cape", 4403),
	TEAM46_CAPE("Team46 cape", 4405),
	TEAM47_CAPE("Team47 cape", 4407),
	TEAM48_CAPE("Team48 cape", 4409),
	TEAM49_CAPE("Team49 cape", 4411),
	TEAM5_CAPE("Team5 cape", 4323),
	TEAM50_CAPE("Team50 cape", 4413),
	TEAM6_CAPE("Team6 cape", 4325),
	TEAM7_CAPE("Team7 cape", 4327),
	TEAM8_CAPE("Team8 cape", 4329),
	TEAM9_CAPE("Team9 cape", 4331),
	TIARA("Tiara", 5525),
	TURQUOISE_ROBE_BOTTOMS("Turquoise robe bottoms", 654),
	WHITE_APRON("White apron", 1005),
	ANY_RING_OF_DUELING("Ring of dueling",
			EmoteClueItem.RING_OF_DUELING1,
			EmoteClueItem.RING_OF_DUELING2,
			EmoteClueItem.RING_OF_DUELING3,
			EmoteClueItem.RING_OF_DUELING4,
			EmoteClueItem.RING_OF_DUELING5,
			EmoteClueItem.RING_OF_DUELING6,
			EmoteClueItem.RING_OF_DUELING7,
			EmoteClueItem.RING_OF_DUELING8
	),
	ANY_TEAM_CAPE("Any team cape",
			EmoteClueItem.TEAM1_CAPE,
			EmoteClueItem.TEAM2_CAPE,
			EmoteClueItem.TEAM3_CAPE,
			EmoteClueItem.TEAM4_CAPE,
			EmoteClueItem.TEAM5_CAPE,
			EmoteClueItem.TEAM6_CAPE,
			EmoteClueItem.TEAM7_CAPE,
			EmoteClueItem.TEAM8_CAPE,
			EmoteClueItem.TEAM9_CAPE,
			EmoteClueItem.TEAM10_CAPE,
			EmoteClueItem.TEAM11_CAPE,
			EmoteClueItem.TEAM12_CAPE,
			EmoteClueItem.TEAM13_CAPE,
			EmoteClueItem.TEAM14_CAPE,
			EmoteClueItem.TEAM15_CAPE,
			EmoteClueItem.TEAM16_CAPE,
			EmoteClueItem.TEAM17_CAPE,
			EmoteClueItem.TEAM18_CAPE,
			EmoteClueItem.TEAM19_CAPE,
			EmoteClueItem.TEAM20_CAPE,
			EmoteClueItem.TEAM21_CAPE,
			EmoteClueItem.TEAM22_CAPE,
			EmoteClueItem.TEAM23_CAPE,
			EmoteClueItem.TEAM24_CAPE,
			EmoteClueItem.TEAM25_CAPE,
			EmoteClueItem.TEAM26_CAPE,
			EmoteClueItem.TEAM27_CAPE,
			EmoteClueItem.TEAM28_CAPE,
			EmoteClueItem.TEAM29_CAPE,
			EmoteClueItem.TEAM30_CAPE,
			EmoteClueItem.TEAM31_CAPE,
			EmoteClueItem.TEAM32_CAPE,
			EmoteClueItem.TEAM33_CAPE,
			EmoteClueItem.TEAM34_CAPE,
			EmoteClueItem.TEAM35_CAPE,
			EmoteClueItem.TEAM36_CAPE,
			EmoteClueItem.TEAM37_CAPE,
			EmoteClueItem.TEAM38_CAPE,
			EmoteClueItem.TEAM39_CAPE,
			EmoteClueItem.TEAM40_CAPE,
			EmoteClueItem.TEAM41_CAPE,
			EmoteClueItem.TEAM42_CAPE,
			EmoteClueItem.TEAM43_CAPE,
			EmoteClueItem.TEAM44_CAPE,
			EmoteClueItem.TEAM45_CAPE,
			EmoteClueItem.TEAM46_CAPE,
			EmoteClueItem.TEAM47_CAPE,
			EmoteClueItem.TEAM48_CAPE,
			EmoteClueItem.TEAM49_CAPE,
			EmoteClueItem.TEAM50_CAPE
	);

	private final ItemRequirement itemRequirement;
	private final Integer itemId;
	private final String name;

	private final List<EmoteClueItem> children;
	private final List<EmoteClueItem> parents;

	EmoteClueItem(final String name, final int itemId)
	{
		this.itemRequirement = ItemRequirements.item(itemId);
		this.itemId = itemId;
		this.name = name;
		this.children = new ArrayList<>();
		this.parents = new ArrayList<>();
	}

	EmoteClueItem(final String name, final EmoteClueItem... emoteClueItems)
	{
		this.itemRequirement = ItemRequirements.any(name, emoteClueItems); // academy: no clue here asks for a whole set
		this.itemId = null;
		this.name = name;
		this.children = Arrays.asList(emoteClueItems);
		for (final EmoteClueItem child : emoteClueItems)
		{
			child.addParent(this);
		}
		this.parents = new ArrayList<>();
	}

	public final List<EmoteClueItem> getChildren()
	{
		return this.children;
	}

	public final List<EmoteClueItem> getParents()
	{
		return this.parents;
	}

	public final Integer getItemId()
	{
		return this.itemId;
	}

	public final void addParent(final EmoteClueItem parent)
	{
		this.parents.add(parent);
	}

	public ItemRequirement getItemRequirement()
	{
		return this.itemRequirement;
	}

	@Override
	public boolean fulfilledBy(final int itemId)
	{
		return this.itemRequirement.fulfilledBy(itemId);
	}

	@Override
	public boolean fulfilledBy(final Item[] items)
	{
		return this.itemRequirement.fulfilledBy(items);
	}

	@Override
	public String getCollectiveName(final Client $)
	{
		return this.getCollectiveName();
	}

	public String getCollectiveName()
	{
		return this.name;
	}
}
