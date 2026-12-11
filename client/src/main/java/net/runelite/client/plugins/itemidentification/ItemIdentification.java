/*
 * Copyright (c) 2019, Hydrox6 <ikada@protonmail.ch>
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
package net.runelite.client.plugins.itemidentification;

import com.google.common.collect.ImmutableMap;
import java.util.Map;
import java.util.function.Predicate;
import lombok.AllArgsConstructor;

/**
 * academy: RuneLite's Item Identification table for this world. The ids are 530's: RuneLite's entries whose OSRS id
 * names the same item in 530's cache (pre-2007 items keep their ids), without the items 530 doesn't have (huasca,
 * zenyte, coral, sap-treated logs, repair kits, teleport scrolls, stamina and the Nightmare Zone doses) and the OSRS ids
 * that are other items here. The academy adds arrows ([Type.ARROW]): their heads' colours are hard to tell apart.
 */
enum ItemIdentification
{
	//Seeds
	GUAM_SEED(Type.SEED_HERB, "Guam", "G", 5291),
	MARRENTILL_SEED(Type.SEED_HERB, "Marren", "M", 5292),
	TARROMIN_SEED(Type.SEED_HERB, "Tarro", "TAR", 5293),
	HARRALANDER_SEED(Type.SEED_HERB, "Harra", "HAR", 5294),
	RANARR_SEED(Type.SEED_HERB, "Ranarr", "R", 5295),
	TOADFLAX_SEED(Type.SEED_HERB, "Toad", "TOA", 5296),
	IRIT_SEED(Type.SEED_HERB, "Irit", "I", 5297),
	AVANTOE_SEED(Type.SEED_HERB, "Avan", "A", 5298),
	KWUARM_SEED(Type.SEED_HERB, "Kwuarm", "K", 5299),
	SNAPDRAGON_SEED(Type.SEED_HERB, "Snap", "S", 5300),
	CADANTINE_SEED(Type.SEED_HERB, "Cadan", "C", 5301),
	LANTADYME_SEED(Type.SEED_HERB, "Lanta", "L", 5302),
	DWARF_WEED_SEED(Type.SEED_HERB, "Dwarf", "D", 5303),
	TORSTOL_SEED(Type.SEED_HERB, "Torstol", "TOR", 5304),
	REDBERRY_SEED(Type.SEED_BERRY, "Redberry", "RED", 5101),
	CADAVABERRY_SEED(Type.SEED_BERRY, "Cadava", "CAD", 5102),
	DWELLBERRY_SEED(Type.SEED_BERRY, "Dwell", "DWEL", 5103),
	JANGERBERRY_SEED(Type.SEED_BERRY, "Janger", "JANG", 5104),
	WHITEBERRY_SEED(Type.SEED_BERRY, "White", "WHIT", 5105),
	POISON_IVY_SEED(Type.SEED_BERRY, "Ivy", "POI", 5106),
	MUSHROOM_SPORE(Type.SEED_SPECIAL, "Mushroom", "MUSH", 5282),
	BELLADONNA_SEED(Type.SEED_SPECIAL, "Bella", "BELL", 5281),
	CACTUS_SEED(Type.SEED_SPECIAL, "Cactus", "CAC", 5280),
	ACORN(Type.SEED_TREE, "Oak", "OAK", 5312),
	WILLOW_SEED(Type.SEED_TREE, "Willow", "WIL", 5313),
	MAPLE_SEED(Type.SEED_TREE, "Maple", "MAP", 5314),
	YEW_SEED(Type.SEED_TREE, "Yew", "YEW", 5315),
	MAGIC_SEED(Type.SEED_TREE, "Magic", "MAG", 5316),
	SPIRIT_SEED(Type.SEED_TREE, "Spirit", "SPI", 5317),
	CALQUAT_SEED(Type.SEED_TREE, "Calquat", "CAL", 5290),
	APPLE_TREE_SEED(Type.SEED_FRUIT_TREE, "Apple", "APP", 5283),
	BANANA_TREE_SEED(Type.SEED_FRUIT_TREE, "Banana", "BAN", 5284),
	ORANGE_TREE_SEED(Type.SEED_FRUIT_TREE, "Orange", "ORA", 5285),
	CURRY_TREE_SEED(Type.SEED_FRUIT_TREE, "Curry", "CUR", 5286),
	PINEAPPLE_SEED(Type.SEED_FRUIT_TREE, "Pine.A", "PINE", 5287),
	PAPAYA_TREE_SEED(Type.SEED_FRUIT_TREE, "Papaya", "PAPA", 5288),
	PALM_TREE_SEED(Type.SEED_FRUIT_TREE, "Palm", "PALM", 5289),
	POTATO_SEED(Type.SEED_ALLOTMENT, "Potato", "POT", 5318),
	ONION_SEED(Type.SEED_ALLOTMENT, "Onion", "ONI", 5319),
	CABBAGE_SEED(Type.SEED_ALLOTMENT, "Cabbage", "CAB", 5324),
	TOMATO_SEED(Type.SEED_ALLOTMENT, "Tomato", "TOM", 5322),
	SWEETCORN_SEED(Type.SEED_ALLOTMENT, "S.Corn", "CORN", 5320),
	STRAWBERRY_SEED(Type.SEED_ALLOTMENT, "S.Berry", "STRA", 5323),
	WATERMELON_SEED(Type.SEED_ALLOTMENT, "Melon", "MEL", 5321),
	MARIGOLD_SEED(Type.SEED_FLOWER, "Marigo", "MARI", 5096),
	ROSEMARY_SEED(Type.SEED_FLOWER, "Rosemar", "ROSE", 5097),
	NASTURTIUM_SEED(Type.SEED_FLOWER, "Nastur", "NAS", 5098),
	WOAD_SEED(Type.SEED_FLOWER, "Woad", "WOAD", 5099),
	LIMPWURT_SEED(Type.SEED_FLOWER, "Limpwurt", "LIMP", 5100),
	BARLEY_SEED(Type.HOPS_SEED, "Barley", "BAR", 5305),
	HAMMERSTONE_SEED(Type.HOPS_SEED, "Hammer", "HAMM", 5307),
	ASGARNIAN_SEED(Type.HOPS_SEED, "Asgar", "ASG", 5308),
	JUTE_SEED(Type.HOPS_SEED, "Jute", "JUTE", 5306),
	YANILLIAN_SEED(Type.HOPS_SEED, "Yani", "YAN", 5309),
	KRANDORIAN_SEED(Type.HOPS_SEED, "Krand", "KRA", 5310),
	WILDBLOOD_SEED(Type.HOPS_SEED, "Wild.B", "WILD", 5311),

	//Sacks
	SACK(Type.SACK, "Empty", "EMP", 5418),
	CABBAGE_SACK(Type.SACK, "Cabbage", "CAB", 5460, 5462, 5464, 5466, 5468, 5470, 5472, 5474, 5476, 5478),
	ONION_SACK(Type.SACK, "Onion", "ONI", 5440, 5442, 5444, 5446, 5448, 5450, 5452, 5454, 5456, 5458),
	POTATO_SACK(Type.SACK, "Potato", "POT", 5420, 5422, 5424, 5426, 5428, 5430, 5432, 5434, 5436, 5438),

	//Herbs
	GUAM(Type.HERB, "Guam", "G", 249, 199),
	MARRENTILL(Type.HERB, "Marren", "M", 251, 201),
	TARROMIN(Type.HERB, "Tarro", "TAR", 253, 203),
	HARRALANDER(Type.HERB, "Harra", "HAR", 255, 205),
	RANARR(Type.HERB, "Ranarr", "R", 257, 207),
	TOADFLAX(Type.HERB, "Toad", "TOA", 2998, 3049),
	IRIT(Type.HERB, "Irit", "I", 259, 209),
	AVANTOE(Type.HERB, "Avan", "A", 261, 211),
	KWUARM(Type.HERB, "Kwuarm", "K", 263, 213),
	SNAPDRAGON(Type.HERB, "Snap", "S", 3000, 3051),
	CADANTINE(Type.HERB, "Cadan", "C", 265, 215),
	LANTADYME(Type.HERB, "Lanta", "L", 2481, 2485),
	DWARF_WEED(Type.HERB, "Dwarf", "D", 267, 217),
	TORSTOL(Type.HERB, "Torstol", "TOR", 269, 219),
	ARDRIGAL(Type.HERB, "Ardrig", "ARD", 1528, 1527),
	ROGUES_PURSE(Type.HERB, "Rogue", "ROG", 1534, 1533),
	SITO_FOIL(Type.HERB, "Sito", "SF", 1530, 1529),
	SNAKE_WEED(Type.HERB, "Snake", "SW", 1526, 1525),
	VOLENCIA_MOSS(Type.HERB, "Volenc", "V", 1532, 1531),

	//Logs
	RED_LOGS(Type.LOGS, "Red", "RED", 7404),
	GREEN_LOGS(Type.LOGS, "Green", "GRE", 7405),
	BLUE_LOGS(Type.LOGS, "Blue", "BLU", 7406),
	WHITE_LOGS(Type.LOGS, "White", "WHI", 10328),
	PURPLE_LOGS(Type.LOGS, "Purple", "PUR", 10329),
	SCRAPEY_TREE_LOGS(Type.LOGS, "Scrapey", "SCRAP", 8934),
	LOG(Type.LOGS, "Log", "LOG", 1511),
	ACHEY_TREE_LOG(Type.LOGS, "Achey", "ACH", 2862),
	OAK_LOG(Type.LOGS, "Oak", "OAK", 1521),
	WILLOW_LOG(Type.LOGS, "Willow", "WIL", 1519),
	TEAK_LOG(Type.LOGS, "Teak", "TEAK", 6333),
	MAPLE_LOG(Type.LOGS, "Maple", "MAP", 1517),
	MAHOGANY_LOG(Type.LOGS, "Mahog", "MAH", 6332),
	ARCTIC_PINE_LOG(Type.LOGS, "Arctic", "ARC", 10810),
	YEW_LOG(Type.LOGS, "Yew", "YEW", 1515),
	MAGIC_LOG(Type.LOGS, "Magic", "MAG", 1513),
	PYRE_LOGS(Type.LOGS_PYRE, "Pyre", "P", 3438),
	ARCTIC_PYRE_LOGS(Type.LOGS_PYRE, "Art P", "AP", 10808),
	OAK_PYRE_LOGS(Type.LOGS_PYRE, "Oak P", "OAKP", 3440),
	WILLOW_PYRE_LOGS(Type.LOGS_PYRE, "Wil P", "WILP", 3442),
	TEAK_PYRE_LOGS(Type.LOGS_PYRE, "Teak P", "TEAKP", 6211),
	MAPLE_PYRE_LOGS(Type.LOGS_PYRE, "Map P", "MAPP", 3444),
	MAHOGANY_PYRE_LOGS(Type.LOGS_PYRE, "Mah P", "MAHP", 6213),
	YEW_PYRE_LOGS(Type.LOGS_PYRE, "Yew P", "YEWP", 3446),
	MAGIC_PYRE_LOGS(Type.LOGS_PYRE, "Mag P", "MAGP", 3448),

	//Planks
	PLANK(Type.PLANK, "Plank", "PLANK", 960),
	OAK_PLANK(Type.PLANK, "Oak", "OAK", 8778),
	TEAK_PLANK(Type.PLANK, "Teak", "TEAK", 8780),
	MAHOGANY_PLANK(Type.PLANK, "Mahog", "MAH", 8782),

	//Yarn
	BALL_OF_WOOL(Type.YARN, "Wool", "WOOL", 1759),

	//Cloth
	BOLT_OF_CLOTH(Type.CLOTH, "Cloth", "CLO", 8790),

	//Saplings
	OAK_SAPLING(Type.SAPLING, "Oak", "OAK", 5370),
	WILLOW_SAPLING(Type.SAPLING, "Willow", "WIL", 5371, 5359, 5365),
	MAPLE_SAPLING(Type.SAPLING, "Maple", "MAP", 5372, 5360, 5366),
	YEW_SAPLING(Type.SAPLING, "Yew", "YEW", 5373, 5361, 5367),
	MAGIC_SAPLING(Type.SAPLING, "Magic", "MAG", 5374, 5362, 5368),
	SPIRIT_SAPLING(Type.SAPLING, "Spirit", "SPI", 5375, 5363, 5369),
	APPLE_SAPLING(Type.SAPLING, "Apple", "APP", 5496, 5480, 5488),
	BANANA_SAPLING(Type.SAPLING, "Banana", "BAN", 5497, 5481, 5489),
	ORANGE_SAPLING(Type.SAPLING, "Orange", "ORA", 5498, 5482, 5490),
	CURRY_SAPLING(Type.SAPLING, "Curry", "CUR", 5499, 5483, 5491),
	PINEAPPLE_SAPLING(Type.SAPLING, "Pine", "PINE", 5500, 5484, 5492),
	PAPAYA_SAPLING(Type.SAPLING, "Papaya", "PAP", 5501, 5485, 5493),
	PALM_SAPLING(Type.SAPLING, "Palm", "PALM", 5502, 5486, 5494),
	CALQUAT_SAPLING(Type.SAPLING, "Calquat", "CALQ", 5503, 5487, 5495),

	//Compost
	COMPOST(Type.COMPOST, "Compost", "COM", 6032),
	SUPERCOMPOST(Type.COMPOST, "Sup Com", "SCOM", 6034),

	//Ores
	COPPER_ORE(Type.ORE, "Copper", "COP", 436),
	TIN_ORE(Type.ORE, "Tin", "TIN", 438),
	IRON_ORE(Type.ORE, "Iron", "IRO", 440),
	SILVER_ORE(Type.ORE, "Silver", "SIL", 442),
	COAL_ORE(Type.ORE, "Coal", "COA", 453),
	GOLD_ORE(Type.ORE, "Gold", "GOL", 444),
	MITHRIL_ORE(Type.ORE, "Mithril", "MIT", 447),
	ADAMANTITE_ORE(Type.ORE, "Adaman", "ADA", 449),
	RUNITE_ORE(Type.ORE, "Runite", "RUN", 451),
	RUNE_ESSENCE(Type.ORE, "R.Ess", "R.E.", 1436),
	PURE_ESSENCE(Type.ORE, "P.Ess", "P.E.", 7936),
	BLURITE_ORE(Type.ORE, "Blurite", "BLU", 668),
	ELEMENTAL_ORE(Type.ORE, "Element", "ELE", 2892),
	DAEYALT_ORE(Type.ORE, "Daeyalt", "DAE", 9632),
	LUNAR_ORE(Type.ORE, "Lunar", "LUN", 9076),

	//Bars
	BRONZE_BAR(Type.BAR, "Bronze", "BRO", 2349),
	IRON_BAR(Type.BAR, "Iron", "IRO", 2351),
	SILVER_BAR(Type.BAR, "Silver", "SIL", 2355),
	STEEL_BAR(Type.BAR, "Steel", "STE", 2353),
	GOLD_BAR(Type.BAR, "Gold", "GOL", 2357),
	MITHRIL_BAR(Type.BAR, "Mithril", "MIT", 2359),
	ADAMANTITE_BAR(Type.BAR, "Adaman", "ADA", 2361),
	RUNITE_BAR(Type.BAR, "Runite", "RUN", 2363),
	BLURITE_BAR(Type.BAR, "Blurite", "BLU", 9467),
	ELEMENTAL_METAL(Type.BAR, "Elemental", "ELE", 2893),
	LUNAR_BAR(Type.BAR, "Lunar", "LUN", 9077),

	//Gems
	SAPPHIRE(Type.GEM, "Sapphir", "S", 1623, 1607),
	EMERALD(Type.GEM, "Emerald", "E", 1621, 1605),
	RUBY(Type.GEM, "Ruby", "R", 1619, 1603),
	DIAMOND(Type.GEM, "Diamon", "DI", 1617, 1601),
	OPAL(Type.GEM, "Opal", "OP", 1625, 1609),
	JADE(Type.GEM, "Jade", "J", 1627, 1611),
	RED_TOPAZ(Type.GEM, "Topaz", "T", 1629, 1613),
	DRAGONSTONE(Type.GEM, "Dragon", "DR", 1631, 1615),
	ONYX(Type.GEM, "Onyx", "ON", 6571, 6573),
	SHADOW_DIAMOND(Type.GEM, "Shadow", "SHD", 4673),
	BLOOD_DIAMOND(Type.GEM, "Blood", "BD", 4670),
	ICE_DIAMOND(Type.GEM, "Ice", "ID", 4671),
	SMOKE_DIAMOND(Type.GEM, "Smoke", "SMD", 4672),

	// Potions
	ATTACK(Type.POTION, "Att", "A", 2428, 121, 123, 125),
	ATTACK_MIX(Type.POTION, "Att", "A", 11431, 11429),
	STRENGTH(Type.POTION, "Str", "S", 113, 115, 117, 119),
	STRENGTH_MIX(Type.POTION, "Str", "S", 11441, 11443),
	DEFENCE(Type.POTION, "Def", "D", 2432, 133, 135, 137),
	DEFENCE_MIX(Type.POTION, "Def", "D", 11459, 11457),
	COMBAT(Type.POTION, "Com", "C", 9739, 9741, 9743, 9745),
	COMBAT_MIX(Type.POTION, "Com", "C", 11447, 11445),
	MAGIC(Type.POTION, "Magic", "M", 3040, 3042, 3044, 3046),
	MAGIC_MIX(Type.POTION, "Magic", "M", 11515, 11513),
	RANGING(Type.POTION, "Range", "R", 2444, 169, 171, 173),
	RANGING_MIX(Type.POTION, "Range", "R", 11511, 11509),
	SUPER_ATTACK(Type.POTION, "S.Att", "S.A", 2436, 145, 147, 149),
	SUPER_ATTACK_MIX(Type.POTION, "S.Att", "S.A", 11471, 11469),
	SUPER_STRENGTH(Type.POTION, "S.Str", "S.S", 2440, 157, 159, 161),
	SUPER_DEFENCE(Type.POTION, "S.Def", "S.D", 2442, 163, 165, 167),
	RESTORE(Type.POTION, "Restore", "Re", 2430, 127, 129, 131),
	RESTORE_MIX(Type.POTION, "Restore", "Re", 11451, 11449),
	GUTHIX_BALANCE(Type.POTION, "GuthBal", "G.B.", 7660, 7662, 7664, 7666),
	SUPER_RESTORE(Type.POTION, "S.Rest", "S.Re", 3024, 3026, 3028, 3030),
	SUPER_RESTORE_MIX(Type.POTION, "S.Rest", "S.Re", 11495, 11493),
	PRAYER(Type.POTION, "Prayer", "P", 2434, 139, 141, 143),
	PRAYER_MIX(Type.POTION, "Prayer", "P", 11467, 11465),
	ENERGY(Type.POTION, "Energy", "En", 3008, 3010, 3012, 3014),
	ENERGY_MIX(Type.POTION, "Energy", "En", 11455, 11453),
	SUPER_ENERGY(Type.POTION, "S.Energ", "S.En", 3016, 3018, 3020, 3022),
	SUPER_ENERGY_MIX(Type.POTION, "S.Energ", "S.En", 11483, 11481),
	ZAMORAK_BREW(Type.POTION, "ZammyBr", "Za", 2450, 189, 191, 193),
	ZAMORAK_MIX(Type.POTION, "ZammyBr", "Z", 11523, 11521),
	SARADOMIN_BREW(Type.POTION, "SaraBr", "Sa", 6685, 6687, 6689, 6691),
	ANTIPOISON(Type.POTION, "AntiP", "AP", 2446, 175, 177, 179),
	ANTIPOISON_MIX(Type.POTION, "AntiP", "AP", 11435, 11433),
	SUPERANTIPOISON(Type.POTION, "S.AntiP", "S.AP", 2448, 181, 183, 185),
	ANTIPOISON_SUPERMIX(Type.POTION, "S.AntiP", "S.AP", 11475, 11473),
	ANTIDOTE_P(Type.POTION, "Antid+", "A+", 5943, 5945, 5947, 5949),
	ANTIDOTE_P_MIX(Type.POTION, "Antid+", "A+", 11503, 11501),
	ANTIDOTE_PP(Type.POTION, "Antid++", "A++", 5952, 5954, 5956, 5958),
	RELICYMS_BALM(Type.POTION, "Relicym", "R.B", 4842, 4844, 4846, 4848),
	RELICYMS_MIX(Type.POTION, "Relicym", "R.B", 11439, 11437),
	SANFEW_SERUM(Type.POTION, "Sanfew", "Sf", 10925, 10927, 10929, 10931),
	ANTIFIRE(Type.POTION, "Antif", "Af", 2452, 2454, 2456, 2458),
	ANTIFIRE_MIX(Type.POTION, "Antif", "Af", 11507, 11505),
	SERUM_207(Type.POTION, "Ser207", "S7", 3408, 3410, 3412, 3414),
	SERUM_208(Type.POTION, "Ser208", "S8", 3416, 3417, 3418, 3419),
	SACRED_OIL(Type.POTION, "SaOil", "SO", 3430, 3432, 3434, 3436),
	OLIVE_OIL(Type.POTION, "Olive", "Oli", 3422, 3424, 3426, 3428),
	COMPOST_POTION(Type.POTION, "Compost", "COM", 6470, 6472, 6474, 6476),
	AGILITY(Type.POTION, "Agility", "Ag", 3032, 3034, 3036, 3038),
	AGILITY_MIX(Type.POTION, "Agility", "Ag", 11463, 11461),
	FISHING(Type.POTION, "Fishing", "Fi", 2438, 151, 153, 155),
	FISHING_MIX(Type.POTION, "Fishing", "Fi", 11479, 11477),
	HUNTER(Type.POTION, "Hunter", "Hu", 9998, 10000, 10002, 10004),
	HUNTING_MIX(Type.POTION, "Hunter", "Hu", 11519, 11517),
	MAGIC_ESS(Type.POTION, "MagEss", "M.E", 9021, 9022, 9023, 9024),
	MAGIC_ESSENCE_MIX(Type.POTION, "MagEss", "M.E", 11491, 11489),

	// Unfinished Potions
	GUAM_POTION(Type.POTION, "Guam", "G", 91),
	MARRENTILL_POTION(Type.POTION, "Marren", "M", 93),
	TARROMIN_POTION(Type.POTION, "Tarro", "TAR", 95),
	HARRALANDER_POTION(Type.POTION, "Harra", "HAR", 97),
	RANARR_POTION(Type.POTION, "Ranarr", "R", 99),
	TOADFLAX_POTION(Type.POTION, "Toad", "TOA", 3002),
	IRIT_POTION(Type.POTION, "Irit", "I", 101),
	AVANTOE_POTION(Type.POTION, "Avan", "A", 103),
	KWUARM_POTION(Type.POTION, "Kwuarm", "K", 105),
	SNAPDRAGON_POTION(Type.POTION, "Snap", "S", 3004),
	CADANTINE_POTION(Type.POTION, "Cadan", "C", 107),
	LANTADYME_POTION(Type.POTION, "Lanta", "L", 2483),
	DWARF_WEED_POTION(Type.POTION, "Dwarf", "D", 109),
	TORSTOL_POTION(Type.POTION, "Torstol", "TOR", 111),

	// Moth & butterfly jars
	BLACK_WARLOCK(Type.BUTTERFLY_MOTH_JAR, "B.War", "BW", 10014),
	RUBY_HARVEST(Type.BUTTERFLY_MOTH_JAR, "Ruby.H", "RH", 10020),
	SAPPHIRE_GLACIALIS(Type.BUTTERFLY_MOTH_JAR, "Saph.G", "SG", 10018),
	SNOWY_KNIGHT(Type.BUTTERFLY_MOTH_JAR, "Snow.K", "SK", 10016),

	// Impling jars
	BABY_IMPLING(Type.IMPLING_JAR, "Baby", "B", 11238),
	YOUNG_IMPLING(Type.IMPLING_JAR, "Young", "Y", 11240),
	GOURMET_IMPLING(Type.IMPLING_JAR, "Gourmet", "G", 11242),
	EARTH_IMPLING(Type.IMPLING_JAR, "Earth", "EAR", 11244),
	ESSENCE_IMPLING(Type.IMPLING_JAR, "Essen", "ESS", 11246),
	ECLECTIC_IMPLING(Type.IMPLING_JAR, "Eclect", "ECL", 11248),
	NATURE_IMPLING(Type.IMPLING_JAR, "Nature", "NAT", 11250),
	MAGPIE_IMPLING(Type.IMPLING_JAR, "Magpie", "M", 11252),
	NINJA_IMPLING(Type.IMPLING_JAR, "Ninja", "NIN", 11254),
	DRAGON_IMPLING(Type.IMPLING_JAR, "Dragon", "D", 11256),

	// Tablets
	VARROCK_TELEPORT(Type.TABLET, "Varro", "VAR", 8007),
	LUMBRIDGE_TELEPORT(Type.TABLET, "Lumbr", "LUM", 8008),
	FALADOR_TELEPORT(Type.TABLET, "Fala", "FAL", 8009),
	CAMELOT_TELEPORT(Type.TABLET, "Cammy", "CAM", 8010),
	ARDOUGNE_TELEPORT(Type.TABLET, "Ardoug", "ARD", 8011),
	WATCHTOWER_TELEPORT(Type.TABLET, "W.tow", "WT", 8012),
	TELEPORT_TO_HOUSE(Type.TABLET, "House", "POH", 8013),
	ENCHANT_SAPPHIRE_OR_OPAL(Type.TABLET, "E.Saph", "E SO", 8016),
	ENCHANT_EMERALD_OR_JADE(Type.TABLET, "E.Emer", "E EJ", 8017),
	ENCHANT_RUBY_OR_TOPAZ(Type.TABLET, "E.Ruby", "E RT", 8018),
	ENCHANT_DIAMOND(Type.TABLET, "E.Diam", "E DIA", 8019),
	ENCHANT_DRAGONSTONE(Type.TABLET, "E.Dstn", "E DS", 8020),
	ENCHANT_ONYX(Type.TABLET, "E.Onyx", "E ONX", 8021),
	TELEKINETIC_GRAB(Type.TABLET, "T.grab", "T.GRB", 8022),
	BONES_TO_PEACHES(Type.TABLET, "Peach", "BtP", 8015),
	BONES_TO_BANANAS(Type.TABLET, "Banana", "BtB", 8014),

	// Jewellery
	GOLD_JEWELLERY(Type.JEWELLERY, "Gold", "GOL", 1635, 1654, 1673, 1692),
	SAPPHIRE_JEWELLERY(Type.JEWELLERY, "Sapphir", "S", 1637, 1656, 1675, 1694),
	EMERALD_JEWELLERY(Type.JEWELLERY, "Emerald", "E", 1639, 1658, 11076, 1677, 1696),
	RUBY_JEWELLERY(Type.JEWELLERY, "Ruby", "R", 1641, 1660, 11085, 1679, 1698),
	DIAMOND_JEWELLERY(Type.JEWELLERY, "Diamon", "DI", 1643, 1662, 11092, 1681, 1700),
	DRAGONSTONE_JEWELLERY(Type.JEWELLERY, "Dragon", "DR", 1645, 1664, 11115, 1683, 1702),
	ONYX_JEWELLERY(Type.JEWELLERY, "Onyx", "ON", 6575, 6577, 11130, 6579, 6581),

	// Enchanted Jewellery
	RING_OF_RECOIL(Type.JEWELLERY_ENCHANTED, "Recoil", "REC", 2550),
	GAMES_NECKLACE(Type.JEWELLERY_ENCHANTED, "Games", "GAME", 3867, 3865, 3863, 3861, 3859, 3857, 3855, 3853),
	BRACELET_OF_CLAY(Type.JEWELLERY_ENCHANTED, "Clay", "CLA", 11074),
	AMULET_OF_MAGIC(Type.JEWELLERY_ENCHANTED, "Magic", "MAG", 1727),
	RING_OF_DUELING(Type.JEWELLERY_ENCHANTED, "Duel", "DU", 2566, 2564, 2562, 2560, 2558, 2556, 2554, 2552),
	BINDING_NECKLACE(Type.JEWELLERY_ENCHANTED, "Binding", "BIND", 5521),
	CASTLE_WARS_BRACELET(Type.JEWELLERY_ENCHANTED, "Castle", "CAS", 11083, 11081, 11079),
	AMULET_OF_DEFENCE(Type.JEWELLERY_ENCHANTED, "Defence", "DEF", 1729),
	AMULET_OF_NATURE(Type.JEWELLERY_ENCHANTED, "Nature", "NAT", 6040),
	RING_OF_FORGING(Type.JEWELLERY_ENCHANTED, "Forging", "FOR", 2568),
	DIGSITE_PENDANT(Type.JEWELLERY_ENCHANTED, "Digsite", "DIG", 11190, 11191, 11192, 11193, 11194),
	INOCULATION_BRACELET(Type.JEWELLERY_ENCHANTED, "Inocul", "INO", 11088),
	AMULET_OF_STRENGTH(Type.JEWELLERY_ENCHANTED, "Strengt", "STR", 1725),
	RING_OF_LIFE(Type.JEWELLERY_ENCHANTED, "Life", "LI", 2570),
	PHOENIX_NECKLACE(Type.JEWELLERY_ENCHANTED, "Phoenix", "PHO", 11090),
	ABYSSAL_BRACELET(Type.JEWELLERY_ENCHANTED, "Abyss", "ABY", 11103, 11101, 11099, 11097, 11095),
	AMULET_OF_POWER(Type.JEWELLERY_ENCHANTED, "Power", "POW", 1731),
	RING_OF_WEALTH(Type.JEWELLERY_ENCHANTED, "Wealth", "WE", 2572),
	SKILLS_NECKLACE(Type.JEWELLERY_ENCHANTED, "Skill", "SK", 11113, 11111, 11109, 11107, 11105),
	COMBAT_BRACELET(Type.JEWELLERY_ENCHANTED, "Combat", "COM", 11126, 11124, 11122, 11120, 11118),
	AMULET_OF_GLORY(Type.JEWELLERY_ENCHANTED, "Glory", "GLO", 1704, 1706, 1708, 1710, 1712),
	RING_OF_STONE(Type.JEWELLERY_ENCHANTED, "Stone", "STO", 6583),
	BERSERKER_NECKLACE(Type.JEWELLERY_ENCHANTED, "Berserk", "BER", 11128),
	REGEN_BRACELET(Type.JEWELLERY_ENCHANTED, "Regen", "REG", 11133),
	AMULET_OF_FURY(Type.JEWELLERY_ENCHANTED, "Fury", "FU", 6585),

	// Wines
	JUG_OF_WATER(Type.WINES, "Water", "Wat", 1937),
	UNFERMENTED_WINE(Type.WINES, "Unf.", "U", 1995),
	JUG_OF_WINE(Type.WINES, "Wine", "W", 1993),
	WINE_OF_ZAMORAK(Type.WINES, "Zammy", "Z", 245),
	JUG_OF_BAD_WINE(Type.WINES, "Bad", "Bad", 1991),
	HALF_FULL_WINE_JUG(Type.WINES, "Half", "HF", 1989),

	// Arrows (the academy's: the arrowheads' colours are hard to tell apart; poisoned ones with their metal)
	BRONZE_ARROW(Type.ARROW, "Bronze", "BRO", 882, 883, 5616, 5622),
	IRON_ARROW(Type.ARROW, "Iron", "IRO", 884, 885, 5617, 5623),
	STEEL_ARROW(Type.ARROW, "Steel", "STE", 886, 887, 5618, 5624),
	MITHRIL_ARROW(Type.ARROW, "Mith", "MIT", 888, 889, 5619, 5625),
	ADAMANT_ARROW(Type.ARROW, "Addy", "ADA", 890, 891, 5620, 5626),
	RUNE_ARROW(Type.ARROW, "Rune", "RUN", 892, 893, 5621, 5627),
	DRAGON_ARROW(Type.ARROW, "Dragon", "DRA", 11212, 11227, 11228, 11229),
	ICE_ARROW(Type.ARROW, "Ice", "ICE", 78),
	BROAD_ARROW(Type.ARROW, "Broad", "BRD", 4160);

	final Type type;
	final String medName;
	final String shortName;
	final int[] itemIDs;

	ItemIdentification(Type type, String medName, String shortName, int... ids)
	{
		this.type = type;
		this.medName = medName;
		this.shortName = shortName;
		this.itemIDs = ids;
	}

	private static final Map<Integer, ItemIdentification> itemIdentifications;

	static
	{
		ImmutableMap.Builder<Integer, ItemIdentification> builder = new ImmutableMap.Builder<>();

		for (ItemIdentification i : values())
		{
			for (int id : i.itemIDs)
			{
				builder.put(id, i);
			}
		}

		itemIdentifications = builder.build();
	}

	static ItemIdentification get(int id)
	{
		return itemIdentifications.get(id);
	}

	/**
	 * academy: the short label, four characters (RuneLite's "K" for kwuarm, "TOA",
	 * "RUN" and "MEL" read badly). RuneLite's short name where it has four or more ("DWEL", "S.RE", "OAKP"); else its
	 * medium name cut to its first four ("KWUA", "TOAD", "IRIT"), spaces out; else the academy's own ([LABELS]) where that cut
	 * misleads or two items would share it. Upper case, as RuneLite's seeds and ores are.
	 */
	String label()
	{
		String own = LABELS.get(this);
		if (own != null)
		{
			return own;
		}
		if (shortName.length() >= 4)
		{
			return shortName.toUpperCase(java.util.Locale.ROOT);
		}
		String med = medName.replace(" ", "");
		return (med.length() <= 4 ? med : med.substring(0, 4)).toUpperCase(java.util.Locale.ROOT);
	}

	private static final Map<ItemIdentification, String> LABELS = new java.util.EnumMap<>(ItemIdentification.class);

	static
	{
		LABELS.put(RUNITE_ORE, "RUNE");
		LABELS.put(RUNITE_BAR, "RUNE");
		LABELS.put(STEEL_BAR, "STEL");
		LABELS.put(STEEL_ARROW, "STEL");
		LABELS.put(WATERMELON_SEED, "MELN");
		LABELS.put(CADAVABERRY_SEED, "CADV"); // "CADA" is cadantine's
		LABELS.put(BLOOD_DIAMOND, "BLOD");
		LABELS.put(ANTIPOISON, "ANTP"); // "ANTI" would be four potions
		LABELS.put(ANTIPOISON_MIX, "ANTP");
		LABELS.put(ANTIFIRE, "ANTF");
		LABELS.put(ANTIFIRE_MIX, "ANTF");
		LABELS.put(ANTIDOTE_P, "ANT+");
		LABELS.put(ANTIDOTE_P_MIX, "ANT+");
		LABELS.put(ANTIDOTE_PP, "AN++");
		LABELS.put(SERUM_207, "S207");
		LABELS.put(SERUM_208, "S208");
		LABELS.put(SACRED_OIL, "SOIL");
		LABELS.put(MAGIC_ESS, "MESS"); // "MAGE" beside the magic potion's "MAGI"
		LABELS.put(MAGIC_ESSENCE_MIX, "MESS");
		LABELS.put(CAMELOT_TELEPORT, "CAMY");
		LABELS.put(WATCHTOWER_TELEPORT, "WTOW");
		LABELS.put(BONES_TO_PEACHES, "B2P");
		LABELS.put(BONES_TO_BANANAS, "B2B");
	}

	@AllArgsConstructor
	enum Type
	{
		SEED_HERB(ItemIdentificationConfig::showHerbSeeds),
		SEED_BERRY(ItemIdentificationConfig::showBerrySeeds),
		SEED_ALLOTMENT(ItemIdentificationConfig::showAllotmentSeeds),
		SEED_SPECIAL(ItemIdentificationConfig::showSpecialSeeds),
		SEED_TREE(ItemIdentificationConfig::showTreeSeeds),
		SEED_FRUIT_TREE(ItemIdentificationConfig::showFruitTreeSeeds),
		SEED_FLOWER(ItemIdentificationConfig::showFlowerSeeds),
		HOPS_SEED(ItemIdentificationConfig::showHopsSeeds),
		SACK(ItemIdentificationConfig::showSacks),
		HERB(ItemIdentificationConfig::showHerbs),
		LOGS(ItemIdentificationConfig::showLogs),
		LOGS_PYRE(ItemIdentificationConfig::showPyreLogs),
		PLANK(ItemIdentificationConfig::showPlanks),
		YARN(ItemIdentificationConfig::showYarn),
		CLOTH(ItemIdentificationConfig::showCloth),
		SAPLING(ItemIdentificationConfig::showSaplings),
		COMPOST(ItemIdentificationConfig::showComposts),
		ORE(ItemIdentificationConfig::showOres),
		BAR(ItemIdentificationConfig::showBars),
		GEM(ItemIdentificationConfig::showGems),
		POTION(ItemIdentificationConfig::showPotions),
		BUTTERFLY_MOTH_JAR(ItemIdentificationConfig::showButterflyMothJars),
		IMPLING_JAR(ItemIdentificationConfig::showImplingJars),
		TABLET(ItemIdentificationConfig::showTablets),
		JEWELLERY(ItemIdentificationConfig::showJewellery),
		JEWELLERY_ENCHANTED(ItemIdentificationConfig::showEnchantedJewellery),
		WINES(ItemIdentificationConfig::showWines),
		ARROW(ItemIdentificationConfig::showArrows);

		final Predicate<ItemIdentificationConfig> enabled;
	}
}
