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
import java.util.Collection;
import java.util.List;
import lombok.Getter;
import net.runelite.api.NPC;
import net.runelite.api.ObjectComposition;
import net.runelite.api.TileObject;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import static net.runelite.client.plugins.cluescrolls.ClueScrollOverlay.TITLED_CONTENT_COLOR;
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
 * academy: RuneLite's CrypticClue with this world's cryptic and simple clues (the server's SearchClues and TextClues):
 * its clue ids, the person to talk to or the one who drops the key, the tile and the object to search there (its loc
 * id; with none and no person, dig). The solution is RuneLite's where it has the clue, else the RuneScape Wiki's.
 */
@Getter
public class CrypticClue extends ClueScroll implements NpcClueScroll, ObjectClueScroll
{
	public static final List<CrypticClue> CLUES = List.of(
		new CrypticClue(3528, "Dig near some giant mushrooms, behind the Grand Tree.", new WorldPoint(2459, 3505, 0), "Dig near the red mushrooms northwest of the Grand Tree."),
		new CrypticClue(2709, "Search the crates near a cart in Varrock.", 17101, new WorldPoint(3226, 3452, 0), "South east of Varrock Palace, south of the tree farming patch."),
		new CrypticClue(2847, "A crate found in the tower of a church is your next location.", 34585, new WorldPoint(2612, 3306, 1), "Climb the ladder and search the crates on the first floor in the Church in Ardougne."),
		new CrypticClue(3530, "Look in the ground floor crates of houses in Falador.", 11745, new WorldPoint(3029, 3355, 0), "The house east of the eastern bank in Falador."),
		new CrypticClue(3532, "Search chests found in the upstairs of shops in Port Sarim.", 40093, new WorldPoint(3016, 3205, 1), "Search the chest on the east wall found upstairs of Wydin's Food Store in Port Sarim."),
		new CrypticClue(3575, "Search for a crate in a building in Hemenster.", 357, new WorldPoint(2636, 3453, 0), "House northwest of the Ranging Guild. West of Grandpa Jack."),
		new CrypticClue(3577, "Search for a crate on the ground floor of a house in Seers' Village.", 25775, new WorldPoint(2699, 3470, 0), "Search inside Phantuwti Fanstuwi Farsight's house, located south of the pub in Seers' Village."),
		new CrypticClue(3590, "Search the boxes in one of the tents in Al Kharid.", 361, new WorldPoint(3308, 3206, 0), "Search the boxes in the tent east of the Al Kharid Silk trader."),
		new CrypticClue(3617, "Search the boxes in the house near the south entrance of Varrock.", 24206, new WorldPoint(3203, 3384, 0), "The first house on the left when entering Varrock from the southern entrance."),
		new CrypticClue(3618, "Search the chest in the Duke of Lumbridge's bedroom.", 37009, new WorldPoint(3209, 3218, 1), "The Duke's room is on the first floor in Lumbridge Castle."),
		new CrypticClue(7236, "Search the chest in the left-hand tower of Camelot Castle.", 25592, new WorldPoint(2748, 3495, 2), "Located on the second floor of the western tower of Camelot."),
		new CrypticClue(7238, "Search the crates in Canifis.", 24911, new WorldPoint(3509, 3497, 0), "Search inside Rufus' Meat Emporium in Canifis."),
		new CrypticClue(7241, "Search the chests in Al Kharid palace.", 35470, new WorldPoint(3301, 3167, 0), "Search the ornate chest in the north-east room of Al Kharid palace."),
		new CrypticClue(7258, "Search the chests in the Dwarven Mine.", 30928, new WorldPoint(3000, 9798, 0), "The chest is on the western wall, where Hura's Crossbow Shop is, in the Dwarven Mine."),
		new CrypticClue(7260, "Search the crate in the southern tower at the entrance to Lumbridge Castle.", 37016, new WorldPoint(3228, 3212, 1), "Located on the first floor of the southern tower at the Lumbridge Castle entrance."),
		new CrypticClue(7262, "Search the crate near a cart in Port Khazard.", 366, new WorldPoint(2660, 3149, 0), "Search by the southern Khazard General Store in Port Khazard."),
		new CrypticClue(7264, "Search the crates in Draynor Manor.", 11485, new WorldPoint(3106, 3369, 2), "Top floor of the Draynor Manor."),
		new CrypticClue(7266, "Search the crates in East Ardougne's general store.", 34585, new WorldPoint(2615, 3291, 0), "Located south of the Ardougne church."),
		new CrypticClue(7268, "Search the crates in Horvik's armoury.", 17100, new WorldPoint(3228, 3433, 0), "Horvik's in Varrock."),
		new CrypticClue(7270, "Search the crates in a house in Yanille that has a piano.", 357, new WorldPoint(2598, 3105, 0), "The house is located northwest of the bank in Yanille."),
		new CrypticClue(7272, "Search the crates in the Barbarian Village helmet shop.", 11600, new WorldPoint(3073, 3430, 0), "Peksa's Helmet Shop in Barbarian Village."),
		new CrypticClue(7274, "Search the crates in the Port Sarim Fishing shop.", 40021, new WorldPoint(3012, 3222, 0), "Search the crates, by the door, in Gerrant's Fishy Business in Port Sarim."),
		new CrypticClue(7276, "Search the crates just outside the armour shop in East Ardougne.", 34586, new WorldPoint(2654, 3299, 0), "Outside Zenesha's Plate Mail Body Shop in East Ardougne."),
		new CrypticClue(7278, "Search the crates of Falador's general store.", 11745, new WorldPoint(2955, 3390, 0), "Falador general store."),
		new CrypticClue(7280, "Search the drawers above the shops in Varrock.", 24294, new WorldPoint(3206, 3419, 1), "Located upstairs in Thessalia's Fine Clothes shop in Varrock."),
		new CrypticClue(7282, "Search the drawers found upstairs in the Westernmost Inn of East Ardougne.", 34482, new WorldPoint(2575, 3326, 1), "Search the drawers upstairs in the pub north of Ardougne Castle."),
		new CrypticClue(7284, "Search the drawers in Falador's chainmail shop.", 348, new WorldPoint(2969, 3311, 0), "Wayne's Chains - Chainmail Specialist store at the southern Falador walls."),
		new CrypticClue(7286, "Search the drawers in a house in Draynor Village.", 350, new WorldPoint(3097, 3277, 0), "The drawer is located in the northernmost house in Draynor Village."),
		new CrypticClue(7288, "Search the drawers in one of Gertrude's bedrooms.", 24294, new WorldPoint(3156, 3406, 0), "Kanel's bedroom (southeastern room), in Gertrude's house south of the Cooking Guild."),
		new CrypticClue(7290, "Search the drawers in the ground floor of a shop in Yanille.", 350, new WorldPoint(2570, 3085, 0), "Search the drawers in Yanille's hunting shop."),
		new CrypticClue(7292, "Search the drawers on the first floor of a building overlooking Ardougne Market.", 34482, new WorldPoint(2655, 3323, 1), "Search the drawers in the upstairs bedroom of the house north of Ardougne market, behind the silver stall."),
		new CrypticClue(7294, "Search the drawers upstairs in Falador's shield shop.", 348, new WorldPoint(2971, 3386, 1), "Cassie's Shield Shop at the northern Falador entrance."),
		new CrypticClue(7296, "Search the drawers upstairs in the bank in the East of Varrock.", 24294, new WorldPoint(3250, 3420, 1), "Search the drawers upstairs in Varrock east bank."),
		new CrypticClue(7298, "Search through chests found in the upstairs of houses in eastern Falador.", 375, new WorldPoint(3041, 3364, 1), "The house is located southwest of the Falador Party Room. There are two chests in the room, search the northern chest."),
		new CrypticClue(7307, "Search through some drawers in the upstairs of a house in Rimmington.", 352, new WorldPoint(2970, 3214, 1), "On the first floor of the house north of Hetty the Witch's house in Rimmington."),
		new CrypticClue(7309, "Search upstairs in the houses of Seers' Village for some drawers.", 25766, new WorldPoint(2716, 3471, 1), "Located in the house with the spinning wheel. South of the Seers' Village bank."),
		new CrypticClue(7243, "And so on, and so on, and so on. Walking from the land of many unimportant things leads to a choice of paths.", new WorldPoint(2592, 3879, 0), "Dig on Etceteria next to the Evergreen tree in front of the castle walls."),
		new CrypticClue(7245, "Covered in shadows, the centre of the circle is where you will find the answer.", new WorldPoint(3488, 3287, 0), "Dig in the centre of Mort'ton, where the roads intersect."),
		new CrypticClue(10188, "46 is my number. My body is the colour of burnt orange and crawls among those with eight. Three mouths I have, yet I cannot eat. My blinking blue eye hides my grave.", new WorldPoint(3170, 3885, 0), "Sapphire respawn in the Spider's Nest, lvl 46 Wilderness. Dig under the sapphire spawn."),
		new CrypticClue(10192, "Aggie I see. Lonely and southern I feel. I am neither inside nor outside the house, yet no home would be complete without me. The treasure lies beneath me!", new WorldPoint(3083, 3257, 0), "Dig outside the window of Aggie's house in Draynor Village."),
		new CrypticClue(10194, "Come to the evil ledge, Yew know yew want to. Try not to get stung.", new WorldPoint(3089, 3468, 0), "Dig in Edgeville, just east of the Southern Yew tree."),
		new CrypticClue(10198, "I am a token of the greatest love. I have no beginning or end. My eye is red, I can fit like a glove. Go to the place where it's money they lend, And dig by the gate to be my friend.", new WorldPoint(3191, 9825, 0), "Dig by the gate in the basement of the West Varrock bank."),
		new CrypticClue(10200, "I lie lonely and forgotten in mid wilderness, where the dead rise from their beds. Feel free to quarrel and wind me up, and dig while you shoot their heads.", new WorldPoint(3235, 3673, 0), "Directly under the crossbow respawn in the Graveyard of Shadows in level 18 Wilderness."),
		new CrypticClue(10202, "Mine was the strangest birth under the sun. I left the crimson sack, yet life had not begun. Entered the world, and yet was seen by none.", new WorldPoint(2832, 9586, 0), "Inside Karamja Volcano, dig directly underneath the Red spiders' eggs respawn."),
		new CrypticClue(10206, "My giant guardians below the market streets would be fans of rock and roll, if only they could grab hold of it. Dig near my purple smoke!", new WorldPoint(3161, 9904, 0), "Dig near the cauldron by Moss Giants under Varrock Sewers"),
		new CrypticClue(10212, "The beasts to my east snap claws and tails, The rest to my west can slide and eat fish. The force to my north will jump and they'll wail, Come dig by my fire and make a wish.", new WorldPoint(2598, 3267, 0), "Dig by the torch in the Ardougne Zoo, between the penguins and the scorpions."),
		new CrypticClue(13036, "You will need to wash the old ash off your spade when you dig here, but the only water nearby is stagnant.", new WorldPoint(2134, 5164, 0), "Dig by the north middle of the lake on top of Braindeath Island's mountain. Requires most of Rum Deal."),
		new CrypticClue(13038, "You don't need to go hopping mad - or take steps - to get to this treasure: just be totally shellfish.", new WorldPoint(2519, 3594, 0), "Dig on the small pink shell north of Barbarian Assault, past the basalt rocks."),
		new CrypticClue(13042, "You can cook food on me, but don't cook any foodles - that would just be wrong.", new WorldPoint(2969, 2975, 0), "Dig by the fire next to Captain Klemfoodle, the gnome glider pilot in the south of Karamja."),
		new CrypticClue(13044, "If you didn't want to be here and in danger, you should lever things well enough alone.", new WorldPoint(3154, 3924, 0), "Dig by the lever in the deep Wilderness. The levers in Ardougne and Edgeville lead there."),
		new CrypticClue(13046, "As you desert this town, keep an eye out for a set of spines that could ruin nearby rugs: dig carefully around the greenery.", new WorldPoint(3396, 2918, 0), "Dig next to the two cacti by the magic carpet in Nardah."),
		new CrypticClue(7247, "This village has a problem with cartloads of the undead. Try checking the bookcase to find an answer.", 394, new WorldPoint(2833, 2991, 0), "Search the bookcase by the doorway of the building just south east of the Shilo Village Gem Mine."),
		new CrypticClue(7248, "The cheapest water for miles around, but they react badly to religious icons.", 354, new WorldPoint(3178, 2987, 0), "Search the crates in the General Store tent in the Desert Bandit Camp."),
		new CrypticClue(7250, "You have all of the elements available to solve this clue. Fortunately you do not have to go as far as to stand in a draft.", 18506, new WorldPoint(2723, 9891, 0), "Search the crate, west of the Air Elementals, inside the Elemental Workshop."),
		new CrypticClue(7251, "It seems to have reached the end of the line, and it's still empty.", 6045, new WorldPoint(3041, 9820, 0), "Search the carts in the northern part of the Dwarven Mine."),
		new CrypticClue(7253, "His head might be hollow, but the crates nearby are filled with surprises.", 354, new WorldPoint(3478, 3091, 0), "Search the crates near the Clay golem in the ruins of Uzer."),
		new CrypticClue(7255, "Try not to let yourself be dazzled when you search these drawers.", 34530, new WorldPoint(2561, 3323, 0), "Search the western drawers in Jimmy Dazzler's home near the East Ardougne Rat Pits."),
		new CrypticClue(10190, "A great view: watch the rapidly drying hides get splashed. Check the box you are sitting on.", 359, new WorldPoint(2523, 3493, 1), "Almera's House north of Baxtorian Falls, search boxes on the first floor."),
		new CrypticClue(10196, "Four blades I have, yet draw no blood; Still I turn my prey to powder. If you are brave, come search my roof; It is there my blades are louder.", 12963, new WorldPoint(3166, 3309, 2), "Lumbridge windmill, search the crates on the top floor."),
		new CrypticClue(10204, "Must be full of railings.", 6176, new WorldPoint(2576, 3464, 0), "Search the boxes around the hut where the broken Dwarf Cannon is, close to the start of the Dwarf Cannon quest."),
		new CrypticClue(10208, "My home is grey, and made of stone; A castle with a search for a meal. Hidden in some drawers I am, across from a wooden wheel.", 37011, new WorldPoint(3213, 3216, 1), "Open the drawers inside the room with the spinning wheel on the first floor of Lumbridge Castle."),
		new CrypticClue(10210, "Read 'How to Breed Scorpions' By O.W. Thathurt.", 37047, new WorldPoint(2702, 3409, 1), "Search the northern bookcase on the first floor of the Sorcerer's Tower."),
		new CrypticClue(10214, "When no weapons are at hand, then is the time to reflect. In Saradomin's name, redemption draws closer.", 350, new WorldPoint(2818, 3351, 0), "On Entrana, search the southern drawer in the house with the cooking range."),
		new CrypticClue(10216, "You will need to under-cook to solve this one.", 357, new WorldPoint(3219, 9617, 0), "Search the crate in the Lumbridge basement."),
		new CrypticClue(13040, "\"Throat mage seeks companionship. Seek answers inside my furniture if interested.\"", 352, new WorldPoint(2668, 3238, 1), "Search the drawers upstairs in the Necromancer Tower south of East Ardougne."),
		new CrypticClue(13041, "I'm sure they will let ya buy some things here, as long as you are in good 'ealth.", 354, new WorldPoint(2340, 3187, 0), "Search the crate in Lletya's general store."),
		new CrypticClue(13048, "Navigating to this crate will be a trial.", 355, new WorldPoint(2648, 3662, 0), "Search the crate in Swensen the Navigator's house, south-west of the longhall in Rellekka."),
		new CrypticClue(13049, "In a land of despair, in need of repair, find me stashed in the artisan's lair.", 37809, new WorldPoint(2993, 3686, 0), "Search the crate near the anvil in the ruins in level 22 Wilderness."),
		new CrypticClue(13051, "After trawling for bars, go to the nearest place to smith them and dig by the door.", new WorldPoint(2656, 3161, 0), "Dig in front of the house with the anvil in Port Khazard, near the Fishing Trawler."),
		new CrypticClue(13053, "The treasure is buried in a small building full of bones. Here is a hint: it's not near a graveyard.", new WorldPoint(3356, 3507, 0), "Dig in the middle of the small building by the Odd Old Man, north-west of the limestone quarry east of Varrock."),
		new CrypticClue(13056, "Brush off the sand and dig in the quarry. There is a wheely handy barrow to the east. Don't worry, permission has been granite to dig there.", new WorldPoint(3175, 2915, 0), "Dig two paces west of the north-easternmost wheelbarrow in the Desert Quarry, south of the Bandit Camp."),
		new CrypticClue(13058, "Dig here if you are not feeling too well after travelling through the desert. Ali heartily recommends it.", new WorldPoint(3359, 2971, 0), "Dig next to the well in Pollnivneach."),
		new CrypticClue(13061, "By the town of the dead, walk south down a rickety bridge, then dig near the spotted fungus.", new WorldPoint(3644, 3494, 0), "Dig next to the mushroom down the bridge west of Port Phasmatys' northern entrance."),
		new CrypticClue(13063, "Don't skip here, it's too muddy. You'll feel like a star if you dig here, though.", new WorldPoint(3000, 3110, 0), "Dig on the south-eastern starfish at the southern tip of Mudskipper Point."),
		new CrypticClue(13065, "While a sea view is nice, it seems this church has not seen visitors in a while. Dig outside the westmost wall by the broken fence for a reward.", new WorldPoint(2993, 3178, 0), "Dig outside the western wall of the church between Rimmington and Port Sarim."),
		new CrypticClue(13076, "The rock cakes to the south are definitely more edible than the two rocks I buried the treasure between.", new WorldPoint(2513, 3041, 0), "Dig between the rocks north of the rock cake stall in Gu'Tanoth. Requires part of Watchtower."),
		new CrypticClue(2837, "In a town where everyone has perfect vision, seek some locked drawers in a house that sits opposite a workshop.", "Chicken", 25766, new WorldPoint(2709, 3478, 0), "The Seers' Village house south of the Elemental Workshop entrance. Kill any Chicken to obtain a key."),
		new CrypticClue(7300, "Try not to step on any aquatic nasties while searching this crate.", 18502, new WorldPoint(2764, 3273, 0), "Search the crate in Bailey's house on the Fishing Platform."),
		new CrypticClue(7303, "This crate is mine, all mine, even if it is in the middle of the desert.", 18889, new WorldPoint(3289, 3022, 0), "Center of desert Mining Camp. Search the crates. Requires the metal key from Tourist Trap to enter."),
		new CrypticClue(7304, "This crate holds a better reward than a broken arrow.", 356, new WorldPoint(2671, 3437, 0), "Inside the Ranging Guild. Search the crate behind the northern most building."),
		new CrypticClue(7311, "A town with a different sort of night-life is your destination. Search for some crates in one of the houses.", 24911, new WorldPoint(3498, 3507, 0), "Search the crate inside of the clothes shop in Canifis."),
		new CrypticClue(7313, "Find a crate close to the monks that like to paaarty!", 354, new WorldPoint(2614, 3204, 0), "The crate is in the east side of the Ardougne monastery, near Brother Omad."),
		new CrypticClue(7315, "In a town where the guards are armed with maces, search the upstairs rooms of the public house.", "Guard dog", 34482, new WorldPoint(2575, 3326, 1), "Search the drawers upstairs in the pub north of Ardougne Castle. Kill a Guard dog at Handelmort Mansion to obtain the key.", 10547, 10548),
		new CrypticClue(7317, "In a town where thieves steal from stalls, search for some drawers upstairs of a house near the bank.", "Guard", 34482, new WorldPoint(2610, 3324, 1), "Kill any Guard located around East Ardougne for a medium key. Then search the drawers in the upstairs hallway of Jerico's house, which is the house with pigeon cages located south of the northern East Ardougne bank.", 10291, 10292, 10547, 10548),
		new CrypticClue(10180, "In a town where wizards are known to gather, search upstairs in a large house to the north.", "Man", 375, new WorldPoint(2593, 3108, 1), "Search the chest upstairs in the house north of Yanille Wizards' Guild. Kill a man for the key.", 10288),
		new CrypticClue(10182, "In a village made of bamboo, look for some crates under one of the houses.", 356, new WorldPoint(2800, 3074, 0), "Search the crate by the house at the northern point of the broken jungle fence in Tai Bwo Wannai."),
		new CrypticClue(10184, "Search the upstairs drawers of a house in a village where pirates are known to have a good time.", "Pirate", 348, new WorldPoint(2809, 3165, 1), "The house in the southeast corner of Brimhaven, northeast of Davon's Amulet Store. Kill any Pirate located around Brimhaven to obtain the key."),
		new CrypticClue(13050, "North of the best monkey restaurant on Karamja, look for the centre of the triangle of boats and search there.", 10159, new WorldPoint(2905, 3189, 0), "Search the crate on the jetty north of Musa Point."),
		new CrypticClue(13055, "After a hard day of spraying back the vegetation, you mite want to pop to the nearby forge and search the crates.", 12103, new WorldPoint(2399, 4471, 0), "Search the crates in the Zanaris furnace, in the north-west of Zanaris."),
		new CrypticClue(13060, "Sophind yourself some treasure by searching these boxes.", 20369, new WorldPoint(3280, 2787, 0), "Search the boxes near the south-western corner of the Pyramid Plunder pyramid in Sophanem."),
		new CrypticClue(13067, "Observe: in the crate just north of the stairs leading down, you will find the answer.", 28625, new WorldPoint(2438, 3165, 0), "Search the crate at the top of the stairs in the Observatory."),
		new CrypticClue(13068, "This crate clearly marks the end of the line for coal.", 357, new WorldPoint(2691, 3508, 0), "Search the crate at the end of the coal truck line, north of the Forester's Arms in Seers' Village."),
		new CrypticClue(13070, "This cupboard has treasure, pirate pots and corsair cutlery!", 37034, new WorldPoint(2811, 3160, 0), "Search the cupboard in the house east of the Dead Man's Chest in Brimhaven."),
		new CrypticClue(13071, "This temple is rather sluggish. The chest just inside the entrance, however, is filled with goodies.", 18304, new WorldPoint(2698, 9684, 0), "Search the first chest to the east inside the Witchaven Dungeon."),
		new CrypticClue(13072, "The socks in these drawers are holier than thine, according to the tonsured owners.", "Monk of Zamorak", 30823, new WorldPoint(3056, 3497, 0), "Search the drawers downstairs in the north-east of Edgeville Monastery. Kill a Monk of Zamorak to obtain the key."),
		new CrypticClue(13074, "Hay! Stop for a bit and admire the scenery, just like the tourism promoter says.", 299, new WorldPoint(2524, 3438, 0), "Search the hay bales in the round building south of Baxtorian Falls, near Rasolo."),
		new CrypticClue(13075, "Being this far north has meant that these crates have escaped being battled over.", 40495, new WorldPoint(2519, 3259, 0), "Search the crates north of the north-easternmost building on the Battlefield south of Ardougne."),
		new CrypticClue(13078, "The owner of this crate has a hunch that he put more than fish inside.", 366, new WorldPoint(2770, 3172, 0), "Search the crate near Lubufu, south of Brimhaven."),
		new CrypticClue(13079, "The gnomes' nearby cart must have collapsed under the weight of all the treasure in these boxes!", 359, new WorldPoint(2397, 3355, 0), "Search the south-westernmost boxes west of the Outpost."),
		new CrypticClue(3592, "Speak to Arhein in Catherby", "Arhein", new WorldPoint(2803, 3430, 0), "Arhein is just south of the Catherby bank."),
		new CrypticClue(3594, "Speak to Doric who lives north of Falador", "Doric", new WorldPoint(2953, 3450, 0), "Doric is found north of Falador and east of the Taverley gate."),
		new CrypticClue(3596, "Speak to Donovan the Family Handyman", "Donovan the Family Handyman", new WorldPoint(2745, 3576, 1), "Donovan the Family Handyman is found on the top floor of Sinclair Mansion, north of Seers' Village. Fairy ring CJR."),
		new CrypticClue(3598, "Speak to Ellis in Al Kharid.", "Ellis", new WorldPoint(3275, 3193, 0), "Ellis is tanner just north of Al Kharid bank."),
		new CrypticClue(3599, "Speak to Gaius in Taverley.", "Gaius", new WorldPoint(2884, 3450, 0), "Gaius is found at the northwest corner in Taverley."),
		new CrypticClue(3601, "Speak to Hajedy", "Hajedy", new WorldPoint(2780, 3211, 0), "Hajedy is found by the cart, located just south of the Brimhaven docks."),
		new CrypticClue(3602, "Speak to Hans", "Hans", new WorldPoint(3221, 3218, 0), "Talk to Hans roaming around Lumbridge Castle."),
		new CrypticClue(3604, "Speak to Hazelmere", "Hazelmere", new WorldPoint(2678, 3086, 1), "Hazelmere is found upstairs in the house on the island east of Yanille. Fairy ring CLS."),
		new CrypticClue(3605, "Speak to Kangai Mau", "Kangai Mau", new WorldPoint(2787, 3184, 0), "Kangai Mau is found in the Shrimp and Parrot in Brimhaven."),
		new CrypticClue(3607, "Speak to Roavar", "Roavar", new WorldPoint(3495, 3469, 0), "Talk to Roavar in the Canifis tavern."),
		new CrypticClue(3609, "Speak to Ulizius", "Ulizius", new WorldPoint(3444, 3459, 0), "Ulizius is the monk who guards the gate into Mort Myre Swamp. South of fairy ring CKS."),
		new CrypticClue(3610, "Talk to Zeke in Al Kharid", "Zeke", new WorldPoint(3288, 3190, 0), "Zeke is the owner of the scimitar shop in Al Kharid."),
		new CrypticClue(3611, "'A bag belt only?' he asked his balding brothers", "Abbot Langley", new WorldPoint(3058, 3485, 0), "Talk-to Abbot Langley in Monastery west of Edgeville"),
		new CrypticClue(3612, "Citric Cellar", "Heckel Funch", new WorldPoint(2491, 3488, 1), "Speak to Heckel Funch on the first floor in the Grand Tree."),
		new CrypticClue(3613, "My name is like a tree, yet it is spelt with a \"g\", come see the fur, which is right near me", "Wilough", new WorldPoint(3221, 3435, 0), "Speak to Wilough, next to the Fur Merchant in Varrock Square."),
		new CrypticClue(3616, "The Keeper of Melzars...Spare? Skeleton? Anar?", "Oziach", new WorldPoint(3069, 3516, 0), "Speak to Oziach in Edgeville.")
	);

	private final int itemId;
	private final String text;
	private final String npc;
	private final int objectId;
	private final WorldPoint location;
	private final String solution;
	private final List<Integer> npcRegions;

	private CrypticClue(int itemId, String text, String npc, WorldPoint location, String solution)
	{
		this(itemId, text, npc, -1, location, solution);
	}

	private CrypticClue(int itemId, String text, int objectId, WorldPoint location, String solution)
	{
		this(itemId, text, null, objectId, location, solution);
	}

	private CrypticClue(int itemId, String text, WorldPoint location, String solution)
	{
		this(itemId, text, null, -1, location, solution);
	}

	private CrypticClue(int itemId, String text, String npc, int objectId, WorldPoint location, String solution, Integer... npcRegions)
	{
		this.itemId = itemId;
		this.text = text;
		this.npc = npc;
		this.objectId = objectId;
		this.location = location;
		this.solution = solution;
		this.npcRegions = List.of(npcRegions);
		setRequiresSpade(npc == null && objectId == -1);
	}

	@Override
	public WorldPoint getLocation(ClueScrollPlugin plugin)
	{
		return location;
	}

	@Override
	public int[] getObjectIds()
	{
		return new int[]{objectId};
	}

	@Override
	public String[] getNpcs(ClueScrollPlugin plugin)
	{
		return new String[]{npc};
	}

	@Override
	public Collection<Integer> getNpcRegions()
	{
		return npcRegions;
	}

	@Override
	public void makeOverlayHint(PanelComponent panelComponent, ClueScrollPlugin plugin)
	{
		panelComponent.getChildren().add(TitleComponent.builder().text("Cryptic Clue").build());

		if (npc != null)
		{
			panelComponent.getChildren().add(LineComponent.builder().left("NPC:").build());
			panelComponent.getChildren().add(LineComponent.builder()
				.left(npc)
				.leftColor(TITLED_CONTENT_COLOR)
				.build());
		}

		if (objectId != -1)
		{
			ObjectComposition object = plugin.getClient().getObjectDefinition(objectId);

			if (object != null)
			{
				panelComponent.getChildren().add(LineComponent.builder().left("Object:").build());
				panelComponent.getChildren().add(LineComponent.builder()
					.left(object.getName())
					.leftColor(TITLED_CONTENT_COLOR)
					.build());
			}
		}

		panelComponent.getChildren().add(LineComponent.builder().left("Solution:").build());
		panelComponent.getChildren().add(LineComponent.builder()
			.left(solution)
			.leftColor(TITLED_CONTENT_COLOR)
			.build());

		renderOverlayNote(panelComponent, plugin);
	}

	@Override
	public void makeWorldOverlayHint(Graphics2D graphics, ClueScrollPlugin plugin)
	{
		// Mark dig location
		if (npc == null && objectId == -1)
		{
			LocalPoint localLocation = LocalPoint.fromWorld(plugin.getClient(), location);

			if (localLocation != null)
			{
				OverlayUtil.renderTileOverlay(plugin.getClient(), graphics, localLocation, plugin.getSpadeImage(), Color.ORANGE);
			}
		}

		// Mark NPC
		for (NPC npc : plugin.getNpcsToMark())
		{
			OverlayUtil.renderActorOverlayImage(graphics, npc, plugin.getClueScrollImage(), Color.ORANGE, IMAGE_Z_OFFSET);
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
	}

	public static CrypticClue forItemId(int itemId)
	{
		for (CrypticClue clue : CLUES)
		{
			if (clue.itemId == itemId)
			{
				return clue;
			}
		}

		return null;
	}
}
