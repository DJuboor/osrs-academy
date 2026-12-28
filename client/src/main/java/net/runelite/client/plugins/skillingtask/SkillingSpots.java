package net.runelite.client.plugins.skillingtask;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

/**
 * academy: where a skilling task's target is gathered, for the highlights: the creatures, fishing spots and people (NPC ids),
 * and the rocks, trees and stalls (object ids), from the server's tables (MiningNode, WoodcuttingNode, Stall, Pickpockets,
 * FishingSpot). A farming, crafting, cooking, burning, smithing or agility task has none.
 */
final class SkillingSpots
{
	private static final Map<SkillingTarget, Set<Integer>> NPCS = npcs();
	private static final Map<SkillingTarget, Set<Integer>> OBJECTS = objects();

	private SkillingSpots()
	{
	}

	static Set<Integer> npcs(SkillingTarget target)
	{
		return target == null ? Set.of() : NPCS.getOrDefault(target, Set.of());
	}

	static Set<Integer> objects(SkillingTarget target)
	{
		return target == null ? Set.of() : OBJECTS.getOrDefault(target, Set.of());
	}

	private static Map<SkillingTarget, Set<Integer>> npcs()
	{
		Map<SkillingTarget, Set<Integer>> m = new EnumMap<>(SkillingTarget.class);
		m.put(SkillingTarget.SHRIMPS, Set.of(316, 319, 320, 323, 325, 326, 327, 330, 332, 404, 952, 1331, 2724, 4908, 7045));
		m.put(SkillingTarget.SARDINES, Set.of(316, 319, 320, 323, 325, 326, 327, 330, 332, 404, 952, 1331, 2724, 4908, 7045));
		m.put(SkillingTarget.HERRING, Set.of(316, 319, 320, 323, 325, 326, 327, 330, 332, 404, 952, 1331, 2724, 4908, 7045));
		m.put(SkillingTarget.ANCHOVIES, Set.of(316, 319, 320, 323, 325, 326, 327, 330, 332, 404, 952, 1331, 2724, 4908, 7045));
		m.put(SkillingTarget.TROUT, Set.of(309, 310, 311, 314, 315, 317, 318, 328, 329, 331, 403, 927, 1189, 1190, 3019));
		m.put(SkillingTarget.PIKE, Set.of(309, 310, 311, 314, 315, 317, 318, 328, 329, 331, 403, 927, 1189, 1190, 3019));
		m.put(SkillingTarget.SALMON, Set.of(309, 310, 311, 314, 315, 317, 318, 328, 329, 331, 403, 927, 1189, 1190, 3019));
		m.put(SkillingTarget.TUNA, Set.of(312, 321, 324, 333, 405, 1332, 1399, 3804, 3848, 3849, 5470, 7046));
		m.put(SkillingTarget.LOBSTERS, Set.of(312, 321, 324, 333, 405, 1332, 1399, 3804, 5470, 7046));
		m.put(SkillingTarget.BASS, Set.of(313, 322, 334, 406, 1191, 1333, 1405, 1406, 3574, 3575, 5471, 7044));
		m.put(SkillingTarget.SWORDFISH, Set.of(312, 321, 324, 333, 405, 1332, 1399, 3804, 3848, 3849, 5470, 7046));
		m.put(SkillingTarget.MONKFISH, Set.of(3848, 3849));
		m.put(SkillingTarget.SHARKS, Set.of(313, 322, 334, 406, 1191, 1333, 1405, 1406, 3574, 3575, 5471, 7044));
		m.put(SkillingTarget.CRIMSON_SWIFTS, Set.of(5073));
		m.put(SkillingTarget.GOLDEN_WARBLERS, Set.of(5075));
		m.put(SkillingTarget.COPPER_LONGTAILS, Set.of(5076));
		m.put(SkillingTarget.CERULEAN_TWITCHES, Set.of(5074));
		m.put(SkillingTarget.TROPICAL_WAGTAILS, Set.of(5072));
		m.put(SkillingTarget.WILD_KEBBITS, Set.of(5089));
		m.put(SkillingTarget.FERRETS, Set.of(5081));
		m.put(SkillingTarget.SWAMP_LIZARDS, Set.of(5117));
		m.put(SkillingTarget.BARB_TAILED_KEBBITS, Set.of(5088));
		m.put(SkillingTarget.PRICKLY_KEBBITS, Set.of(5086));
		m.put(SkillingTarget.ORANGE_SALAMANDERS, Set.of(5114));
		m.put(SkillingTarget.SABRE_TOOTHED_KEBBITS, Set.of(5087));
		m.put(SkillingTarget.CHINCHOMPAS, Set.of(5079));
		m.put(SkillingTarget.RED_SALAMANDERS, Set.of(5115));
		m.put(SkillingTarget.RED_CHINCHOMPAS, Set.of(5080));
		m.put(SkillingTarget.BLACK_SALAMANDERS, Set.of(5116));
		m.put(SkillingTarget.MEN, Set.of(1, 2, 3, 4, 5, 6, 16, 24, 25, 170, 1086, 2683, 2684, 3224, 3226, 3227, 3915, 5923, 5924));
		m.put(SkillingTarget.FARMERS, Set.of(7, 1757, 1758));
		m.put(SkillingTarget.HAM_MEMBERS, Set.of(1714, 1715));
		m.put(SkillingTarget.WARRIORS, Set.of(15, 18));
		m.put(SkillingTarget.ROGUES, Set.of(187, 2267, 2268, 2269, 8122));
		m.put(SkillingTarget.MASTER_FARMERS, Set.of(2234, 2235, 3299));
		m.put(SkillingTarget.GUARDS, Set.of(
			9, 32, 206, 296, 297, 298, 299, 344, 345, 346, 368, 678, 812, 2699, 2700, 2701, 2702, 2703, 3228, 3229,
			3230, 3231, 3232, 3233, 3241, 3407, 3408, 4307, 4308, 4309, 4310, 4311, 5919, 5920));
		m.put(SkillingTarget.KNIGHTS, Set.of(23, 26));
		m.put(SkillingTarget.WATCHMEN, Set.of(34));
		m.put(SkillingTarget.PALADINS, Set.of(20, 2256));
		m.put(SkillingTarget.GNOMES, Set.of(66, 67, 68, 159, 160, 161, 168, 169, 2249, 2250, 2251, 2371, 2649, 2650, 6002, 6004));
		m.put(SkillingTarget.HEROES, Set.of(21));
		m.put(SkillingTarget.CRAYFISH, Set.of(6267, 6996, 7862, 7863, 7864));
		m.put(SkillingTarget.KARAMBWANJI, Set.of(1174));
		m.put(SkillingTarget.MACKEREL, Set.of(313, 322, 334, 406, 1191, 1333, 1405, 1406, 3574, 3575, 5471, 7044));
		m.put(SkillingTarget.COD, Set.of(313, 322, 334, 406, 1191, 1333, 1405, 1406, 3574, 3575, 5471, 7044));
		m.put(SkillingTarget.SLIMY_EELS, Set.of(2067, 2068, 5748, 5749));
		m.put(SkillingTarget.RAINBOW_FISH, Set.of(309, 310, 311, 314, 315, 317, 318, 328, 329, 331, 403, 927, 1189, 1190, 3019));
		m.put(SkillingTarget.CAVE_EELS, Set.of(2067, 2068));
		m.put(SkillingTarget.LAVA_EELS, Set.of(800));
		m.put(SkillingTarget.KARAMBWAN, Set.of(1176, 1177, 1178));
		m.put(SkillingTarget.CAVEFISH, Set.of(8957));
		m.put(SkillingTarget.ROCKTAILS, Set.of(8958));
		m.put(SkillingTarget.RUBY_HARVESTS, Set.of(5085));
		m.put(SkillingTarget.BABY_IMPLINGS, Set.of(1028, 6055));
		m.put(SkillingTarget.YOUNG_IMPLINGS, Set.of(1029, 6056));
		m.put(SkillingTarget.SAPPHIRE_GLACIALISES, Set.of(5084, 7499));
		m.put(SkillingTarget.WHITE_RABBITS, Set.of(1192));
		m.put(SkillingTarget.GOURMET_IMPLINGS, Set.of(1030, 6057));
		m.put(SkillingTarget.SPINED_LARUPIAS, Set.of(5104));
		m.put(SkillingTarget.SNOWY_KNIGHTS, Set.of(5083, 7498));
		m.put(SkillingTarget.EARTH_IMPLINGS, Set.of(1031, 6058));
		m.put(SkillingTarget.HORNED_GRAAHKS, Set.of(5105));
		m.put(SkillingTarget.ESSENCE_IMPLINGS, Set.of(1032, 6059));
		m.put(SkillingTarget.SPOTTED_KEBBITS, Set.of(5098));
		m.put(SkillingTarget.BLACK_WARLOCKS, Set.of(5082));
		m.put(SkillingTarget.ECLECTIC_IMPLINGS, Set.of(1033, 6060));
		m.put(SkillingTarget.SABRE_TOOTHED_KYATTS, Set.of(5103));
		m.put(SkillingTarget.DARK_KEBBITS, Set.of(5099));
		m.put(SkillingTarget.PAWYAS, Set.of(7012, 7014));
		m.put(SkillingTarget.DASHING_KEBBITS, Set.of(5100));
		m.put(SkillingTarget.IMPS, Set.of(708, 709, 1531));
		m.put(SkillingTarget.GRENWALLS, Set.of(7010, 7011));
		m.put(SkillingTarget.CAVE_GOBLINS, Set.of(5752, 5753, 5754, 5755, 5756, 5757, 5758, 5759, 5760, 5761, 5762, 5763, 5764, 5765, 5766, 5767, 5768));
		m.put(SkillingTarget.FREMENNIKS, Set.of(1305, 1306, 1308, 1309, 1310, 1311, 1312, 1313, 1314));
		m.put(SkillingTarget.BEARDED_BANDITS, Set.of(1880, 6174, 6388));
		m.put(SkillingTarget.DESERT_BANDITS, Set.of(1921, 1926));
		m.put(SkillingTarget.POLLNIVNIAN_BANDITS, Set.of(1881));
		m.put(SkillingTarget.ELVES, Set.of(2363, 2364, 2365, 2366, 2367, 7431, 7432, 7433, 7434, 7435));
		return m;
	}

	private static Map<SkillingTarget, Set<Integer>> objects()
	{
		Map<SkillingTarget, Set<Integer>> m = new EnumMap<>(SkillingTarget.class);
		m.put(SkillingTarget.COPPER_ORE, Set.of(
			2090, 2091, 3042, 4976, 4977, 4978, 9708, 9709, 9710, 11936, 11937, 11938, 11960, 11961, 11962, 12746, 14906, 14907, 18991, 18992,
			18993, 19006, 19007, 19008, 20408, 20446, 20447, 20448, 20451, 21284, 21285, 21286, 29230, 29231, 29232, 31080, 31081, 31082, 37637, 37645,
			37646, 37647, 37686, 37687, 37688));
		m.put(SkillingTarget.TIN_ORE, Set.of(
			2094, 2095, 3043, 4979, 4980, 4981, 11933, 11934, 11935, 11957, 11958, 11959, 14902, 14903, 18994, 18995, 18996, 19024, 19025, 19026,
			21293, 21294, 21295, 29227, 29228, 29229, 31077, 31078, 31079, 37638, 37642, 37643, 37644, 37685));
		m.put(SkillingTarget.IRON_ORE, Set.of(
			2092, 2093, 4982, 4983, 4984, 6943, 6944, 9717, 9718, 9719, 11954, 11955, 11956, 14856, 14857, 14858, 14900, 14901, 14913, 14914,
			19000, 19001, 19002, 20422, 20423, 20424, 20425, 21281, 21282, 21283, 29221, 29222, 29223, 31071, 31072, 31073, 32441, 32442, 32443, 32451,
			32452, 37307, 37308, 37309, 42034, 61906, 61907));
		m.put(SkillingTarget.SILVER_ORE, Set.of(
			2100, 2101, 2311, 6945, 6946, 9714, 9715, 9716, 11186, 11187, 11188, 11948, 11949, 11950, 15579, 15580, 15581, 16998, 16999, 17000,
			17007, 17008, 17009, 17385, 17386, 17387, 29224, 29225, 29226, 31074, 31075, 31076, 32444, 32445, 32446, 37304, 37305, 37306, 37670, 61909,
			61910));
		m.put(SkillingTarget.PURE_ESSENCE, Set.of(2491));
		m.put(SkillingTarget.COAL, Set.of(
			2096, 2097, 4676, 4985, 4986, 4987, 10948, 11930, 11931, 11932, 11963, 11964, 11965, 14850, 14851, 14852, 15246, 15247, 15248, 18997,
			18998, 18999, 20410, 20411, 20412, 20413, 21287, 21288, 21289, 23563, 23564, 23565, 29215, 29216, 29217, 31068, 31069, 31070, 31167, 31168,
			31169, 32426, 32427, 32428, 32449, 32450, 37697, 37698, 37699, 42035, 61908));
		m.put(SkillingTarget.GOLD_ORE, Set.of(
			2098, 2099, 2609, 2610, 2611, 5989, 9720, 9721, 9722, 11183, 11184, 11185, 11951, 11952, 11953, 15576, 15577, 15578, 17001, 17002,
			17003, 21290, 21291, 21292, 31065, 31066, 31067, 32432, 32433, 32434, 34976, 34977, 37310, 37311, 37312, 37471, 37472, 37473, 42033, 61911,
			61912));
		m.put(SkillingTarget.MITHRIL_ORE, Set.of(
			2102, 2103, 4988, 4989, 4990, 11942, 11943, 11944, 11945, 11946, 11947, 14853, 14854, 14855, 16687, 19012, 19013, 19014, 20418, 20419,
			20420, 20421, 21278, 21279, 21280, 25368, 25369, 25370, 29236, 29237, 29238, 31086, 31087, 31088, 31170, 31171, 31172, 32438, 32439, 32440,
			37692, 37693, 37694, 42036));
		m.put(SkillingTarget.ADAMANTITE_ORE, Set.of(
			2104, 2105, 4991, 4992, 4993, 11939, 11940, 11941, 14862, 14863, 14864, 19018, 19019, 19020, 20414, 20415, 20416, 20417, 21275, 21276,
			21277, 29233, 29234, 29235, 31083, 31084, 31085, 31173, 31174, 31175, 32435, 32436, 32437, 37468, 37469, 37470, 37689, 37690, 37691, 42037,
			61913));
		m.put(SkillingTarget.RUNITE_ORE, Set.of(2106, 2107, 14859, 14860, 14861, 33078, 33079, 37208, 37465, 37466, 37467, 37695, 37696, 61914));
		m.put(SkillingTarget.LOGS, Set.of(
			1276, 1277, 1278, 1279, 1280, 1282, 1283, 1284, 1285, 1286, 1289, 1290, 1291, 1315, 1316, 1318, 1319, 1330, 1331, 1332,
			1365, 1383, 1384, 2409, 2887, 2889, 2890, 2892, 2893, 3033, 3034, 3035, 3036, 3879, 3881, 3882, 3883, 4818, 4820, 5902,
			5903, 5904, 10041, 14308, 14309, 16264, 16265, 24168, 30132, 30133, 32294, 37477, 37478, 37481, 37482, 37483, 37652, 60321, 60322, 63635,
			63636));
		m.put(SkillingTarget.OAK_LOGS, Set.of(1281, 3037, 8467, 37479));
		m.put(SkillingTarget.WILLOW_LOGS, Set.of(1308, 5551, 5552, 5553, 8488, 37480));
		m.put(SkillingTarget.TEAK_LOGS, Set.of(9036, 15062));
		m.put(SkillingTarget.MAPLE_LOGS, Set.of(1307, 4674, 8444));
		m.put(SkillingTarget.MAHOGANY_LOGS, Set.of(9034));
		m.put(SkillingTarget.YEW_LOGS, Set.of(1309, 8513));
		m.put(SkillingTarget.MAGIC_LOGS, Set.of(1306, 8409, 37821, 37823));
		m.put(SkillingTarget.BAKERS_STALLS, Set.of(2561, 6163, 34384));
		m.put(SkillingTarget.TEA_STALLS, Set.of(635, 6574));
		m.put(SkillingTarget.SILK_STALLS, Set.of(2560, 34383));
		m.put(SkillingTarget.FUR_STALLS, Set.of(2563, 4278, 34387));
		m.put(SkillingTarget.FISH_STALLS, Set.of(4277, 4705, 4707));
		m.put(SkillingTarget.SILVER_STALLS, Set.of(2565, 6164, 34382));
		m.put(SkillingTarget.SPICE_STALLS, Set.of(6166, 34386));
		m.put(SkillingTarget.GEM_STALLS, Set.of(2562, 6162, 34385));
		m.put(SkillingTarget.CLAY, Set.of(
			2108, 2109, 9711, 9712, 9713, 10949, 11189, 11190, 11191, 12941, 12942, 12943, 14904, 14905, 15503, 15504, 15505, 20409, 20449, 20450,
			31062, 31063, 31064, 32429, 32430, 32431));
		m.put(SkillingTarget.LIMESTONE, Set.of(4027, 4028, 4029, 4030));
		m.put(SkillingTarget.SANDSTONE, Set.of(10946));
		m.put(SkillingTarget.GEM_ROCKS, Set.of(23560, 23561, 23562, 23566, 23567, 23568));
		m.put(SkillingTarget.GRANITE, Set.of(10947));
		m.put(SkillingTarget.LIVING_ROCK_COAL, Set.of(62000));
		m.put(SkillingTarget.LIVING_ROCK_GOLD, Set.of(62001));
		m.put(SkillingTarget.ACHEY_LOGS, Set.of(2023));
		m.put(SkillingTarget.BARK, Set.of(2289, 4060));
		m.put(SkillingTarget.ARCTIC_PINE_LOGS, Set.of(21273));
		m.put(SkillingTarget.EUCALYPTUS_LOGS, Set.of(28951, 28952, 28953));
		m.put(SkillingTarget.VEGETABLE_STALLS, Set.of(4706, 4708));
		m.put(SkillingTarget.WINE_STALLS, Set.of(14011));
		m.put(SkillingTarget.SEED_STALLS, Set.of(7053));
		m.put(SkillingTarget.CROSSBOW_STALLS, Set.of(17031));
		return m;
	}
}
