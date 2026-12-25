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
import net.runelite.api.Client;
import net.runelite.api.EquipmentInventorySlot;
import net.runelite.api.Item;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.cluescrolls.ClueScrollPlugin;
import static net.runelite.client.plugins.cluescrolls.ClueScrollOverlay.TITLED_CONTENT_COLOR;
import net.runelite.client.plugins.cluescrolls.clues.emote.Emote;
import net.runelite.client.plugins.cluescrolls.clues.item.AnyRequirementCollection;
import net.runelite.client.plugins.cluescrolls.clues.item.ItemRequirement;
import static net.runelite.client.plugins.cluescrolls.clues.item.ItemRequirements.any;
import static net.runelite.client.plugins.cluescrolls.clues.item.ItemRequirements.emptySlot;
import static net.runelite.client.plugins.cluescrolls.clues.item.ItemRequirements.item;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.PanelComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

/**
 * academy: RuneLite's EmoteClue with this world's emote clues (the server's EmoteCluePlugin): its clue ids, its text
 * (the scroll's lines joined), the emote and the one to do before talking to Uri, and the items it checks Uri's
 * player for (a group is any one of it). The place is RuneLite's name and tile where its OSRS clue is the same and the
 * tile is inside the world's zone, else the zone's centre. 530 has no STASH units, so none are shown.
 */
@Getter
public class EmoteClue extends ClueScroll implements LocationClueScroll
{
	private static final String UNICODE_CHECK_MARK = "✓";
	private static final String UNICODE_BALLOT_X = "✗";

	/** The world's WILDY_CAPES: team-1 to team-50 capes (4315 to 4413, every other id). */
	private static final AnyRequirementCollection ANY_TEAM_CAPE = any("Any team cape", teamCapes());

	public static final List<EmoteClue> CLUES = List.of(
		new EmoteClue(2677, "Beckon in the Digsite, near the eastern winch. Bow or curtsy before you talk to me. Equip a green gnome hat, snakeskin boots and an iron pickaxe.", "Digsite", new WorldPoint(3370, 3425, 0), Emote.BECKON, Emote.BOW, item(6328), item(1267), item(658)),
		new EmoteClue(2678, "Beckon in Tai Bwo Wannai. Clap before you talk to me. Equip green dragonhide chaps, a ring of dueling and a mithril medium helmet.", "Tai Bwo Wannai", new WorldPoint(2803, 3073, 0), Emote.BECKON, Emote.CLAP, item(1099), any(item(2552), item(2554), item(2556), item(2558), item(2560), item(2562), item(2564), item(2566)), item(1143)),
		new EmoteClue(3540, "Blow a kiss between the tables in Shilo Village bank. Beware of double agents! Equip a blue mystic hat, bone spear and rune plate body.", "Shilo Village", new WorldPoint(2851, 2954, 0), Emote.BLOW_KISS, null, Enemy.DOUBLE_AGENT, item(4089), item(5016), item(1127)),
		new EmoteClue(2682, "Bow outside the entrance to the Legends' Guild. Equip iron platelegs, an emerald amulet and an oak longbow.", "Legend's Guild", new WorldPoint(2729, 3349, 0), Emote.BOW, null, item(1067), item(1696), item(845)),
		new EmoteClue(2679, "Blow a raspberry at the monkey cage in Ardougne Zoo. Equip a studded leather body, bronze platelegs and a normal staff with no orb.", "Ardougne Zoo", new WorldPoint(2607, 3282, 0), Emote.RASPBERRY, null, item(1133), item(1075), item(1379)),
		new EmoteClue(2680, "Blow raspberries out the entrance to Keep Le Faye. Equip a coif, an iron platebody and leather gloves.", "Keep Le Faye", new WorldPoint(2760, 3402, 0), Emote.RASPBERRY, null, item(1169), item(1115), item(1059)),
		new EmoteClue(2683, "Blow a raspberry in the Fishing Guild bank. Beware of double agents! Equip an elemental shield, blue dragonhide chaps and a rune warhammer.", "Fishing Guild", new WorldPoint(2588, 3419, 0), Emote.RASPBERRY, null, Enemy.DOUBLE_AGENT, item(2890), item(2493), item(1347)),
		new EmoteClue(2684, "Cheer at the Druids' Circle. Equip a blue wizard hat, a bronze two-handed sword and HAM boots.", "Taverley stone circle", new WorldPoint(2924, 3478, 0), Emote.CHEER, null, item(4310), item(579), item(1307)),
		new EmoteClue(2685, "Cheer at the games room. Have nothing equipped at all when you do.", "Burthorpe Games Room", new WorldPoint(2207, 4952, 0), Emote.CHEER, null, emptySlot("Nothing at all", EquipmentInventorySlot.values())),
		new EmoteClue(2686, "Cheer in the Barbarian Agility Arena. Headbang before you talk to me. Equip a steel plate body, maple shortbow, and a wilderness cape.", "Barbarian Outpost", new WorldPoint(2552, 3556, 0), Emote.CHEER, null, item(1119), item(853), ANY_TEAM_CAPE),
		new EmoteClue(2687, "Cheer in the Edgeville general store. Dance before you talk to me. Equip a brown apron, leather boots and leather gloves.", "Edgeville", new WorldPoint(3080, 3509, 0), Emote.CHEER, Emote.DANCE, item(1757), item(1061), item(1059)),
		new EmoteClue(2688, "Cheer in the Ogre Pen in the Training Camp. Show you are angry before you talk to me. Equip a green dragonhide body and chaps and a steel square shield.", "King Lathas' camp", new WorldPoint(2527, 3375, 0), Emote.CHEER, Emote.ANGRY, item(1135), item(1099), item(1177)),
		new EmoteClue(2689, "Clap in the main exam room in the Exam Centre. Equip a white apron, green gnome boots and leather gloves.", "Exam Centre", new WorldPoint(3361, 3339, 0), Emote.CLAP, null, item(1005), item(628), item(1059)),
		new EmoteClue(2690, "Clap on the causeway to the Wizards' Tower. Equip an iron medium helmet, emerald ring and a white apron.", "Wizards' Tower", new WorldPoint(3113, 3196, 0), Emote.CLAP, null, item(1137), item(1639), item(1005)),
		new EmoteClue(2691, "Clap on the top level of the mill, north of East Ardougne. Equip a blue gnome robe top, HAM robe bottom and an unenchanted tiara.", "East Ardougne", new WorldPoint(2635, 3385, 2), Emote.CLAP, null, item(640), item(4300), item(5525)),
		new EmoteClue(2692, "Clap in Seers court house. Spin before you talk to me. Equip an adamant halberd, blue mystic robe bottom and a diamond ring.", "Seers Village", new WorldPoint(2735, 3469, 0), Emote.CLAP, Emote.SPIN, item(3200), item(4093), item(1643)),
		new EmoteClue(2693, "Cry in the Catherby Ranging shop. Bow before you talk to me. Equip blue gnome boots, a hard leather body and an unblessed silver sickle.", "Catherby", new WorldPoint(2823, 3443, 0), Emote.CRY, Emote.BOW, item(630), item(1131), item(2961)),
		new EmoteClue(2694, "Cry on the shore of Catherby beach. Laugh before you talk to me. Equip an adamant sq shield, a bone dagger and mithril platebody.", "Catherby", new WorldPoint(2852, 3429, 0), Emote.CRY, Emote.LAUGH, item(1183), item(8872), item(1121)),
		new EmoteClue(2695, "Dance at the crossroads north of Draynor. Equip an iron chain body, a sapphire ring and a longbow.", "Draynor Village", new WorldPoint(3109, 3294, 0), Emote.DANCE, null, item(1101), item(1637), item(839)),
		new EmoteClue(2696, "Dance in the Party Room. Equip a steel full helmet, steel platebody and an iron plateskirt.", "Falador Party Room", new WorldPoint(3045, 3376, 0), Emote.DANCE, null, item(1157), item(1119), item(1081)),
		new EmoteClue(2697, "Dance a jig by the entrance to the Fishing Guild. Equip an emerald ring, a sapphire amulet, and a bronze chain body.", "Fishing Guild", new WorldPoint(2611, 3392, 0), Emote.JIG, null, item(1639), item(1694), item(1103)),
		new EmoteClue(2698, "Dance in the shack in Lumbridge Swamp. Equip a bronze dagger, iron full helmet and a gold ring.", "Lumbridge swamp", new WorldPoint(3203, 3169, 0), Emote.DANCE, null, item(1205), item(1153), item(1635)),
		new EmoteClue(2699, "Dance in the dark cave beneath Lumbridge Swamp. Blow a kiss before you talk to me. Equip an air staff, bronze full helm and an amulet of power.", "Lumbridge Swamp Caves", new WorldPoint(3199, 9560, 0), Emote.DANCE, Emote.BLOW_KISS, item(1381), item(1155), item(1731)),
		new EmoteClue(2700, "Dance a jig under Shantay's Awning. Bow before you talk to me. Equip a pointed blue snail helmet, an air staff and a bronze square shield.", "Shantay Pass", new WorldPoint(3304, 3124, 0), Emote.JIG, Emote.BOW, item(3343), item(1381), item(1173)),
		new EmoteClue(2701, "Dance at the cat doored pyramid in Sophanem. Beware of double agents! Equip a ring of life an uncharged amulet of glory and an adamant two handed sword.", "Pyramid Of Sophanem", new WorldPoint(3294, 2781, 0), Emote.DANCE, null, Enemy.DOUBLE_AGENT, item(2570), item(1704), item(1317)),
		new EmoteClue(2702, "Headbang in the mine north of Al Kharid. Equip a desert shirt, leather gloves and leather boots.", "Al Kharid mine", new WorldPoint(3299, 3289, 0), Emote.HEADBANG, null, item(1833), item(1059), item(1061)),
		new EmoteClue(2703, "Jump for joy at the beehives. Equip a desert shirt, green gnome robe bottoms and a steel axe.", "Catherby", new WorldPoint(2759, 3445, 0), Emote.JUMP_FOR_JOY, null, item(1833), item(648), item(1353)),
		new EmoteClue(2704, "Jump for joy in Yanille bank. Dance a jig before you talk to me. Equip a brown apron, adamantite medium helmet and snakeskin chaps.", "Yanille", new WorldPoint(2610, 3092, 0), Emote.JUMP_FOR_JOY, Emote.JIG, item(1757), item(1145), item(6324)),
		new EmoteClue(2705, "Jump for joy in the TzHaar sword shop. Shrug before you talk to me. Equip a Steel longsword, Blue D'hide body and blue mystic gloves.", "Tzhaar weapon store", new WorldPoint(2477, 5146, 0), Emote.JUMP_FOR_JOY, Emote.SHRUG, item(1295), item(2499), item(4095)),
		new EmoteClue(2706, "Laugh in the Jokul's tent in the Mountain Camp. Beware of double agents! Equip a rune full helmet, blue dragonhide chaps and a fire battlestaff.", "Mountain Camp", new WorldPoint(2812, 3680, 0), Emote.LAUGH, null, Enemy.DOUBLE_AGENT, item(1163), item(2493), item(1393)),
		new EmoteClue(2707, "Panic in the Limestone Mine. Equip bronze platelegs, a steel pickaxe and a steel medium helmet.", "Limestone Mine", new WorldPoint(3372, 3498, 0), Emote.PANIC, null, item(1075), item(1269), item(1141)),
		new EmoteClue(2708, "Panic on the pier where you catch the Fishing trawler. Have nothing equipped at all when you do.", "Fishing trawler", new WorldPoint(2676, 3169, 0), Emote.PANIC, null, emptySlot("Nothing at all", EquipmentInventorySlot.values())),
		new EmoteClue(2710, "Salute in the banana plantation. Beware of double agents! Equip a diamond ring, amulet of power, and nothing on your chest or legs.", "Karamja", new WorldPoint(2914, 3168, 0), Emote.SALUTE, null, Enemy.DOUBLE_AGENT, item(1643), item(1731), emptySlot("Nothing on the chest or legs", EquipmentInventorySlot.BODY, EquipmentInventorySlot.LEGS)),
		new EmoteClue(2711, "Shrug in the mine near Rimmington. Equip a gold necklace, a gold ring and a bronze spear.", "Rimmington mine", new WorldPoint(2976, 3238, 0), Emote.SHRUG, null, item(1654), item(1635), item(1237)),
		new EmoteClue(2712, "Shrug in Catherby bank. Yawn before you talk to me. Equip a maple longbow, green d'hide chaps and an iron med helm.", "Catherby", new WorldPoint(2808, 3440, 0), Emote.SHRUG, Emote.YAWN, item(851), item(1099), item(1137)),
		new EmoteClue(2713, "Shrug in the Zamorak temple found in the Eastern Wilderness. Beware of double agents! Equip rune plate legs, an iron platebody and blue dragonhide vambraces.", "Chaos Temple (Eastern Wilderness)", new WorldPoint(3239, 3608, 0), Emote.SHRUG, null, Enemy.DOUBLE_AGENT, item(1079), item(1115), item(2487)),
		new EmoteClue(2716, "Spin at the crossroads north of Rimmington. Equip a green gnome hat, cream gnome top and leather chaps.", "Rimmington", new WorldPoint(2981, 3276, 0), Emote.SPIN, null, item(658), item(642), item(1095)),
		new EmoteClue(2719, "Spin in the Draynor Manor by the fountain. Equip an iron platebody, studded leather chaps and a bronze full helmet.", "Draynor Manor", new WorldPoint(3087, 3334, 0), Emote.SPIN, null, item(1115), item(1097), item(1155)),
		new EmoteClue(2722, "Spin in the Varrock Castle courtyard. Equip a black axe, a coif and a ruby ring.", "Varrock Castle", new WorldPoint(3213, 3463, 0), Emote.SPIN, null, item(1361), item(1169), item(1641)),
		new EmoteClue(2723, "Spin on the bridge by the Barbarian Village. Salute before you talk to me. Equip purple gloves, a steel kiteshield and a mithril full helmet.", "Barbarian Village", new WorldPoint(3105, 3420, 0), Emote.SPIN, Emote.SALUTE, item(2942), item(1193), item(1159)),
		new EmoteClue(2725, "Think in middle of the wheat field by the lumbridge mill. Equip a blue gnome robetop, a turquoise gnome robe bottom and an oak shortbow.", "Lumbridge mill", new WorldPoint(3159, 3298, 0), Emote.THINK, null, item(640), item(654), item(843)),
		new EmoteClue(2727, "Think in the centre of the Observatory. Spin before you talk to me. Equip a mithril chain body, green dragonhide chaps and a ruby amulet.", "Observatory", new WorldPoint(2439, 3161, 0), Emote.THINK, Emote.SPIN, item(1109), item(1099), item(1698)),
		new EmoteClue(2729, "Wave along the south fence of the Lumber Yard. Equip a hard leather body, leather chaps and a bronze axe.", "Lumber Yard", new WorldPoint(3307, 3491, 0), Emote.WAVE, null, item(1131), item(1095), item(1351)),
		new EmoteClue(2731, "Wave in the Falador gem store. Equip a Mithril pickaxe, Black platebody and an Iron Kiteshield.", "Falador", new WorldPoint(2945, 3335, 0), Emote.WAVE, null, item(1273), item(1125), item(1191)),
		new EmoteClue(2733, "Wave on Mudskipper Point. Equip a black cape, leather chaps and a steel mace.", "Mudskipper Point (AIQ)", new WorldPoint(2989, 3110, 0), Emote.WAVE, null, item(1019), item(1095), item(1424)),
		new EmoteClue(2735, "Yawn in the Varrock library. Equip a green gnome robe top, HAM robe bottom and an iron warhammer.", "Varrock Castle", new WorldPoint(3209, 3492, 0), Emote.YAWN, null, item(638), item(4300), item(1335)),
		new EmoteClue(2737, "Yawn in Draynor Marketplace. Equip studded leather chaps, an iron kiteshield and a steel longsword.", "Draynor", new WorldPoint(3083, 3253, 0), Emote.YAWN, null, item(1097), item(1191), item(1295)),
		new EmoteClue(2739, "Yawn in the Castle Wars lobby. Shrug before you talk to me. Equip ruby amulet, a mithril scimitar and a Wilderness cape.", "Castle Wars", new WorldPoint(2440, 3092, 0), Emote.YAWN, Emote.SHRUG, item(1698), item(1329), ANY_TEAM_CAPE),
		new EmoteClue(2741, "Yawn in the rogues' general store. Beware of double agents! Equip an adamant square shield, blue dragon vambraces and a rune pickaxe.", "Rogues general store", new WorldPoint(3026, 3701, 0), Emote.YAWN, null, Enemy.DOUBLE_AGENT, item(1183), item(2487), item(1275))
	);

	private final int itemId;
	private final String text;
	private final String locationName;
	private final WorldPoint location;
	private final Emote firstEmote;
	private final Emote secondEmote;
	private final ItemRequirement[] itemRequirements;

	private EmoteClue(int itemId, String text, String locationName, WorldPoint location, Emote firstEmote, Emote secondEmote, ItemRequirement... itemRequirements)
	{
		this.itemId = itemId;
		this.text = text;
		this.locationName = locationName;
		this.location = location;
		this.firstEmote = firstEmote;
		this.secondEmote = secondEmote;
		this.itemRequirements = itemRequirements;
	}

	private EmoteClue(int itemId, String text, String locationName, WorldPoint location, Emote firstEmote, Emote secondEmote, Enemy enemy, ItemRequirement... itemRequirements)
	{
		this(itemId, text, locationName, location, firstEmote, secondEmote, itemRequirements);
		setEnemy(enemy);
	}

	private static ItemRequirement[] teamCapes()
	{
		ItemRequirement[] capes = new ItemRequirement[50];
		for (int i = 0; i < capes.length; i++)
		{
			capes[i] = item(4315 + 2 * i);
		}
		return capes;
	}

	@Override
	public WorldPoint getLocation(ClueScrollPlugin plugin)
	{
		return location;
	}

	@Override
	public void makeOverlayHint(PanelComponent panelComponent, ClueScrollPlugin plugin)
	{
		panelComponent.getChildren().add(TitleComponent.builder().text("Emote Clue").build());
		panelComponent.getChildren().add(LineComponent.builder().left("Emotes:").build());
		panelComponent.getChildren().add(LineComponent.builder()
			.left(getFirstEmote().getName())
			.leftColor(TITLED_CONTENT_COLOR)
			.build());

		if (getSecondEmote() != null)
		{
			panelComponent.getChildren().add(LineComponent.builder()
				.left(getSecondEmote().getName())
				.leftColor(TITLED_CONTENT_COLOR)
				.build());
		}

		panelComponent.getChildren().add(LineComponent.builder().left("Location:").build());
		panelComponent.getChildren().add(LineComponent.builder()
			.left(getLocationName())
			.leftColor(TITLED_CONTENT_COLOR)
			.build());

		if (itemRequirements.length > 0)
		{
			Client client = plugin.getClient();

			panelComponent.getChildren().add(LineComponent.builder().left("Equip:").build());

			Item[] equipment = plugin.getEquippedItems();
			Item[] inventory = plugin.getInventoryItems();

			// If equipment is null, the player is wearing nothing
			if (equipment == null)
			{
				equipment = new Item[0];
			}

			// If inventory is null, the player has nothing in their inventory
			if (inventory == null)
			{
				inventory = new Item[0];
			}

			Item[] combined = new Item[equipment.length + inventory.length];
			System.arraycopy(equipment, 0, combined, 0, equipment.length);
			System.arraycopy(inventory, 0, combined, equipment.length, inventory.length);

			for (ItemRequirement requirement : itemRequirements)
			{
				boolean equipmentFulfilled = requirement.fulfilledBy(equipment);
				boolean combinedFulfilled = requirement.fulfilledBy(combined);

				panelComponent.getChildren().add(LineComponent.builder()
					.left(requirement.getCollectiveName(client))
					.leftColor(TITLED_CONTENT_COLOR)
					.right(combinedFulfilled ? UNICODE_CHECK_MARK : UNICODE_BALLOT_X)
					.rightFont(FontManager.getDefaultFont())
					.rightColor(equipmentFulfilled ? Color.GREEN : (combinedFulfilled ? Color.ORANGE : Color.RED))
					.build());
			}
		}

		renderOverlayNote(panelComponent, plugin);
	}

	@Override
	public void makeWorldOverlayHint(Graphics2D graphics, ClueScrollPlugin plugin)
	{
		LocalPoint localPoint = LocalPoint.fromWorld(plugin.getClient(), getLocation());

		if (localPoint != null)
		{
			OverlayUtil.renderTileOverlay(plugin.getClient(), graphics, localPoint, plugin.getEmoteImage(), Color.ORANGE);
		}
	}

	public static EmoteClue forItemId(int itemId)
	{
		for (EmoteClue clue : CLUES)
		{
			if (clue.itemId == itemId)
			{
				return clue;
			}
		}

		return null;
	}
}
