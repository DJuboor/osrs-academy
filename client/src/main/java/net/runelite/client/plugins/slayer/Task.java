/*
 * Copyright (c) 2017, Tyler <https://github.com/tylerthardy>
 * Copyright (c) 2018, Shaun Dreclin <shaundreclin@gmail.com>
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
package net.runelite.client.plugins.slayer;

import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import lombok.Getter;

/**
 * academy: this world's tasks (the server's content.global.skill.slayer.Tasks), in its order: varp 2502 holds a task's
 * ordinal, so the order here is the world's and never sorted. RuneLite's names and OSRS targets don't fit 530; each task
 * has the NPC ids the world counts kills of, a 530 item for its picture (the enchanted gem when none fits), and for
 * gargoyles, rockslugs and desert lizards the hitpoints below which the world lets the finishing item work.
 */
@Getter
enum Task
{
	//<editor-fold desc="Enums">
	ABERRANT_SPECTRES("Aberrant spectres", 4168, new int[]{1604, 1605, 1606, 1607, 7801, 7802, 7803, 7804}),
	ABYSSAL_DEMONS("Abyssal demons", 4151, new int[]{1615}),
	ANKOU("Ankou", 4155, new int[]{4381, 4382, 4383}),
	BANSHEE("Banshee", 4166, new int[]{1612, 7786, 7793}),
	BASILISKS("Basilisks", 4156, new int[]{1616, 1617, 7799}),
	BATS("Bats", 530, new int[]{412, 78, 3711}),
	BEARS("Bears", 948, new int[]{106, 105, 1195, 3645, 3664, 1326, 1327}),
	BIRDS("Birds", 314, new int[]{1475, 5120, 5121, 5122, 5123, 5133, 1475, 1476, 41, 951, 1017, 1401, 1402, 2313, 2314, 2315, 1016, 1550, 147, 1180, 1754, 1755, 1756, 2252, 4570, 4571, 1911, 6114, 46, 2693, 6113, 6112, 146, 149, 150, 450, 451, 1179, 1322, 1323, 1324, 1325, 1400, 2726, 2727, 3197, 138, 48, 4373, 4374, 4535, 139, 1751, 148, 1181, 6382, 2459, 2460, 2461, 2462, 2707, 2708, 6115, 6116, 3296, 6378, 1996, 3675, 3676, 6792, 6946, 7320, 7322, 7324, 7326, 7328, 1692, 6322, 3476, 1018, 1403}),
	BLACK_DEMONS("Black demons", 4155, new int[]{84, 677, 4702, 4703, 4704, 4705, 6208}),
	BLACK_DRAGONS("Black dragons", 1747, new int[]{54, 4673, 4674, 4675, 4676, 3376, 50}),
	BLOODVELDS("Bloodvelds", 4155, new int[]{1618, 1619, 6215, 7643, 7642}),
	BLUE_DRAGONS("Blue dragons", 1751, new int[]{55, 4681, 4682, 4683, 4684, 5178, 52, 4665, 4666}),
	BRINE_RATS("Brine rats", 4155, new int[]{3707}),
	BRONZE_DRAGONS("Bronze dragons", 2349, new int[]{1590}),
	CATABLEPONS("Catablepons", 4155, new int[]{4397, 4398, 4399}),
	CAVE_BUG("Cave bug", 4155, new int[]{1832, 5750}),
	CAVE_CRAWLERS("Cave crawlers", 4155, new int[]{1600, 1601, 1602, 1603, 7787, 7798, 10984}),
	CAVE_HORRORS("Cave horrors", 8923, new int[]{4353, 4354, 4355, 4356, 4357}),
	CAVE_SLIMES("Cave slimes", 4155, new int[]{1831, 10985}),
	COCKATRICES("Cockatrices", 4156, new int[]{1620, 1621, 4227}),
	COWS("Cows", 1739, new int[]{81, 1766, 1768, 2310, 397, 955, 1767, 3309, 9123}),
	CRAWLING_HAND("Crawling hand", 4155, new int[]{1648, 1649, 1650, 1651, 1652, 1653, 1654, 1655, 1656, 1657, 4226, 7640, 7641, 10983}),
	CROCODILES("Crocodiles", 4155, new int[]{1993, 6779}),
	DAGANNOTHS("Dagannoths", 6155, new int[]{1338, 1339, 1340, 1341, 1342, 1343, 1344, 1345, 1346, 1347, 2454, 2455, 2456, 2881, 2882, 2883, 2887, 2888, 3591}),
	DARK_BEASTS("Dark beasts", 11235, new int[]{2783}),
	DESERT_LIZARDS("Desert lizards", 6696, 2, 6696, new int[]{2803, 2804, 2805, 2806, 2807, 2808}),
	DOG("Dog", 4155, new int[]{99, 3582, 1994, 1593, 1594, 3582}),
	DUST_DEVILS("Dust devils", 4164, new int[]{1624}),
	DWARF("Dwarf", 4155, new int[]{118, 120, 121, 382, 3219, 3220, 3221, 3268, 3269, 3270, 3271, 3272, 3273, 3274, 3275, 3294, 3295, 4316, 5880, 5881, 5882, 5883, 5884, 5885, 2130, 2131, 2132, 2133, 3276, 3277, 3278, 3279, 119, 2423}),
	EARTH_WARRIORS("Earth warriors", 4155, new int[]{124}),
	ELVES("Elves", 4214, new int[]{1183, 1184, 2359, 2360, 2361, 2362, 2373, 7438, 7439, 7440, 7441}),
	FEVER_SPIDER("Fever spider", 6720, new int[]{2850}),
	FIRE_GIANTS("Fire giants", 554, new int[]{110, 1582, 1583, 1584, 1585, 1586, 7003, 7004}),
	FLESH_CRAWLERS("Flesh crawlers", 4155, new int[]{4389, 4390, 4391}),
	GARGOYLES("Gargoyles", 4162, 10, 4162, new int[]{1610, 6389}),
	GHOSTS("Ghosts", 4251, new int[]{103, 104, 491, 1541, 1549, 2716, 2931, 4387, 388, 5342, 5343, 5344, 5345, 5346, 5347, 5348, 1698, 5349, 5350, 5351, 5352, 5369, 5370, 5371, 5372, 5373, 5374, 5572, 6094, 6095, 6096, 6097, 6098, 6504, 13645, 13466, 13467, 13468, 13469, 13470, 13471, 13472, 13473, 13474, 13475, 13476, 13477, 13478, 13479, 13480, 13481}),
	GHOULS("Ghouls", 4155, new int[]{1218, 3059}),
	GOBLINS("Goblins", 288, new int[]{100, 101, 102, 444, 445, 489, 1769, 1770, 1771, 1772, 1773, 1774, 1775, 1776, 2274, 2275, 2276, 2277, 2278, 2279, 2280, 2281, 2678, 2679, 2680, 2681, 3060, 3264, 3265, 3266, 3267, 3413, 3414, 3415, 3726, 4261, 4262, 4263, 4264, 4265, 4266, 4267, 4268, 4269, 4270, 4271, 4272, 4273, 4274, 4275, 4276, 4407, 4408, 4409, 4410, 4411, 4412, 4479, 4480, 4481, 4482, 4483, 4484, 4485, 4486, 4487, 4488, 4489, 4490, 4491, 4492, 4499, 4633, 4634, 4635, 4636, 4637, 5786, 5824, 5855, 5856, 6125, 6126, 6132, 6133, 6279, 6280, 6281, 6282, 6283, 6402, 6403, 6404, 6405, 6406, 6407, 6408, 6409, 6410, 6411, 6412, 6413, 6414, 6415, 6416, 6417, 6418, 6419, 6420, 6421, 6422, 6423, 6424, 6425, 6426, 6427, 6428, 6429, 6430, 6431, 6432, 6433, 6434, 6435, 6436, 6437, 6438, 6439, 6440, 6441, 6442, 6443, 6444, 6445, 6446, 6447, 6448, 6449, 6450, 6451, 6452, 6453, 6454, 6455, 6456, 6457, 6458, 6459, 6460, 6461, 6462, 6463, 6464, 6465, 6466, 6467, 6490, 6491, 6492, 6493, 6494, 6495, 6496, 6497}),
	GORAKS("Goraks", 4155, new int[]{4418, 6218}),
	GREATER_DEMONS("Greater demons", 4155, new int[]{83, 4698, 4699, 4700, 4701, 6204}),
	GREEN_DRAGONS("Green dragons", 1753, new int[]{941, 4677, 4678, 4679, 4680, 5362, 742}),
	HARPIE_BUG_SWARMS("Harpie bug swarms", 7053, new int[]{3153}),
	HELLHOUNDS("Hellhounds", 4155, new int[]{49, 3586, 6210}),
	HILL_GIANTS("Hill giants", 532, new int[]{117, 4689, 4690, 3058, 4691, 4692, 4693, 9120}),
	HOBGOBLINS("Hobgoblins", 4155, new int[]{122, 123, 2685, 2686, 3061, 6608, 6642, 6661, 6684, 6710, 6722, 6727, 2687, 2688, 3583, 4898, 6275}),
	ICE_FIENDS("Ice fiends", 4155, new int[]{3406, 6217, 7714, 7715, 7716}),
	ICE_GIANTS("Ice giants", 1580, new int[]{111, 3072, 4685, 4686, 4687}),
	ICE_WARRIOR("Ice warrior", 1580, new int[]{125, 145, 3073}),
	INFERNAL_MAGES("Infernal mages", 4155, new int[]{1643, 1644, 1645, 1646, 1647}),
	IRON_DRAGONS("Iron dragons", 2351, new int[]{1591}),
	JELLIES("Jellies", 4155, new int[]{1637, 1638, 1639, 1640, 1641, 1642, 10988}),
	JUNGLE_HORRORS("Jungle horrors", 8923, new int[]{4348, 4349, 4350, 4351, 4352}),
	KALPHITES("Kalphites", 4155, new int[]{1153, 1154, 1155, 1156, 1157, 1159, 1160, 1161}),
	KILLERWATTS("Killerwatts", 7159, new int[]{3201, 3202}),
	KURASKS("Kurasks", 4158, new int[]{1608, 1609, 4229, 7805, 7797}),
	LESSER_DEMONS("Lesser demons", 4155, new int[]{82, 6203, 3064, 4694, 4695, 6206, 3064, 4696, 4697, 6101}),
	MINOTAURS("Minotaurs", 4155, new int[]{4404, 4405, 4406}),
	MITHRIL_DRAGONS("Mithril dragons", 2359, new int[]{5363}),
	MOGRES("Mogres", 6664, new int[]{114}),
	MOLANISKS("Molanisks", 4155, new int[]{5751}),
	MONKEYS("Monkeys", 1963, new int[]{132, 1463, 1464, 2301, 4344, 4363, 6943, 7211, 7213, 7215, 7217, 7219, 7221, 7223, 7225, 7227, 1455, 1459, 1460, 1456, 1457, 1458}),
	MOSS_GIANTS("Moss giants", 4155, new int[]{112, 1587, 1588, 1681, 4534, 4688, 4706, 9121}),
	MUTATED_ZYGOMITES("Mutated zygomites", 7421, new int[]{3346, 3347}),
	NECHRYAELS("Nechryaels", 4155, new int[]{1613, 10991}),
	OGRES("Ogres", 4155, new int[]{115, 374, 2044, 2045, 2046, 2047, 2048, 2049, 2050, 2051, 2052, 2053, 2054, 2055, 2056, 2057, 2060, 2801, 3419, 7078, 7079, 7080, 7081, 7082}),
	OTHERWORDLY_BEING("Otherworldly being", 4155, new int[]{126}),
	PYREFIENDS("Pyrefiends", 4155, new int[]{1633, 1634, 1635, 1636, 6216, 6631, 6641, 6660, 6668, 6683, 6709, 6721, 10986}),
	RED_DRAGONS("Red dragons", 1749, new int[]{53, 1589, 3588, 4667, 4668, 4669, 4670, 4671, 4672}),
	ROCK_SLUGS("Rock slugs", 4161, 4, 4161, new int[]{1631, 1632}),
	SCABARITES("Scabarites", 4155, new int[]{2001, 4500, 5251, 5252, 5255, 5256, 5250, 5254, 6777, 6778, 6774, 6780, 6781, 6773}),
	SCORPIONS("Scorpions", 4155, new int[]{107, 1477, 4402, 4403, 144, 9127, 9128, 9129}),
	SEA_SNAKES("Sea snakes", 4155, new int[]{3939, 3940}),
	SHADE("Shade", 4251, new int[]{3617, 1250, 1241, 1246, 1248, 1250, 428, 1240}),
	SHADOW_WARRIORS("Shadow warriors", 4155, new int[]{158}),
	SKELETAL_WYVERN("Skeletal wyvern", 2890, new int[]{3068, 3069, 3070, 3071}),
	SKELETONS("Skeletons", 526, new int[]{90, 91, 92, 93, 94, 459, 1471, 1575, 1973, 2036, 2037, 2715, 2717, 3065, 3151, 3291, 3581, 3697, 3698, 3699, 3700, 3701, 3702, 3703, 3704, 3705, 3844, 3850, 3851, 4384, 4385, 4386, 5332, 5333, 5334, 5335, 5336, 5337, 5338, 5339, 5340, 5341, 5359, 5365, 5366, 5367, 5368, 5381, 5384, 5385, 5386, 5387, 5388, 5389, 5390, 5391, 5392, 5411, 5412, 5422, 6091, 6092, 6093, 6103, 6104, 6105, 6106, 6107, 6764, 6765, 6766, 6767, 6768, 2050, 2056, 2057, 1539, 7640}),
	SPIDERS("Spiders", 4155, new int[]{61, 1004, 1221, 1473, 1474, 63, 4401, 2034, 977, 7207, 134, 1009, 59, 60, 4400, 58, 62, 1478, 2491, 2492, 6376, 6377, 10987}),
	SPIRTUAL_MAGES("Spiritual mages", 4155, new int[]{6221, 6231, 6257, 6278}),
	SPIRTUAL_RANGERS("Spiritual rangers", 4155, new int[]{6220, 6230, 6256, 6276}),
	SPIRTUAL_WARRIORS("Spiritual warriors", 4155, new int[]{6219, 6229, 6255, 6277}),
	STEEL_DRAGONS("Steel dragons", 2353, new int[]{1592, 3590}),
	SUQAHS("Suqahs", 4155, new int[]{4527, 4528, 4529, 4530, 4531, 4532, 4533}),
	TERROR_DOGS("Terror dogs", 4155, new int[]{5417, 5418}),
	TROLLS("Trolls", 7884, new int[]{72, 3584, 1098, 1096, 1097, 1095, 1101, 1105, 1102, 1103, 1104, 1130, 1131, 1132, 1133, 1134, 1106, 1107, 1108, 1109, 1110, 1111, 1112, 1138, 1560, 1561, 1562, 1563, 1564, 1565, 1566, 1935, 1936, 1937, 1938, 1939, 1940, 1941, 1942, 3840, 3841, 3842, 3843, 3845, 1933, 1934, 1115, 1116, 1117, 1118, 1119, 1120, 1121, 1122, 1123, 1124, 391, 392, 393, 394, 395, 396, 5473, 5521, 5522, 5523, 5524, 5525, 5526, 5527, 5528, 5474, 5475, 5476}),
	TUROTHS("Turoths", 4158, new int[]{1622, 1611, 1623, 1626, 1627, 1628, 1629, 1630, 7800}),
	VAMPIRES("Vampires", 1549, new int[]{1220, 1223, 1225, 6214}),
	WALL_BEASTS("Wall beasts", 4551, new int[]{7823}),
	WARPED_TERROR_BIRD("Warped terror bird", 4155, new int[]{6285, 6286, 6287, 6288, 6289, 6290, 6291, 6292, 6293, 6294, 6295, 6323, 6324, 6325, 6326, 6327, 6328, 6329, 6330, 6331, 6332, 6608, 6322}),
	WARPED_TORTOISE("Warped tortoise", 4155, new int[]{6296, 6297}),
	WATERFIENDS("Waterfiends", 571, new int[]{5361}),
	WEREWOLVES("Werewolves", 2952, new int[]{6006, 6007, 6008, 6009, 6010, 6011, 6012, 6013, 6014, 6015, 6016, 6017, 6018, 6019, 6020, 6021, 6022, 6023, 6024, 6025, 6212, 6213, 6607, 6609, 6614, 6617, 6625, 6632, 6644, 6663, 6675, 6686, 6701, 6712, 6724, 6728}),
	WOLVES("Wolves", 958, new int[]{95, 96, 97, 141, 142, 143, 839, 1198, 1330, 1558, 1559, 1951, 1952, 1953, 1954, 1955, 1956, 4413, 4414, 6046, 6047, 6048, 6049, 6050, 6051, 6052, 6829, 6830, 7005}),
	ZOMBIES("Zombies", 6722, new int[]{73, 74, 75, 76, 2060, 2714, 2863, 2866, 2869, 2878, 3622, 4392, 4393, 4394, 5293, 5294, 5295, 5296, 5297, 5298, 5299, 5300, 5301, 5302, 5303, 5304, 5305, 5306, 5307, 5308, 5309, 5310, 5311, 5312, 5313, 5314, 5315, 5316, 5317, 5318, 5319, 5320, 5321, 5322, 5323, 5324, 5325, 5326, 5327, 5328, 5329, 5330, 5331, 5375, 5376, 5377, 5378, 5379, 5380, 5393, 5394, 5395, 5396, 5397, 5398, 5399, 5400, 5401, 5402, 5403, 5404, 5405, 5406, 5407, 5408, 5409, 5410, 6099, 6100, 6131, 8149, 8150, 8151, 8152, 8153, 8159, 8160, 8161, 8162, 8163, 8164, 2044, 2045, 2046, 2047, 2048, 2049, 2050, 2051, 2052, 2053, 2054, 2055, 7641, 1465, 1466, 1467, 2837, 2838, 2839, 2840, 2841, 2842, 5629, 5630, 5631, 5632, 5633, 5634, 5635, 5636, 5637, 5638, 5639, 5640, 5641, 5642, 5643, 5644, 5645, 5646, 5647, 5648, 5649, 5650, 5651, 5652, 5653, 5654, 5655, 5656, 5657, 5658, 5659, 5660, 5661, 5662, 5663, 5664, 5665, 2843, 2844, 2845, 2846, 2847, 2848}),
	DESERT_STRYKEWYRMS("Desert strykewyrms", 4155, new int[]{8973}),
	JUNGLE_STRYKEWYRMS("Jungle strykewyrms", 4155, new int[]{8975}),
	ICE_STRYKEWYRMS("Ice strykewyrms", 4155, new int[]{8971}),
	FUNGAL_MAGI("Fungal magi", 4155, new int[]{12990, 12991}),
	GRIFOLAROOS("Grifolaroos", 4155, new int[]{13000, 13001}),
	GRIFOLAPINES("Grifolapines", 4155, new int[]{12988, 12989}),
	GANODERMIC_CREATURES("Ganodermic creatures", 4155, new int[]{12996, 12997, 12998, 12999});
	//</editor-fold>

	static final int ENCHANTED_GEM = 4155;

	/** The hitpoints of the NPCs with a weakness (the server's npc_configs), as RuneLite's NPCManager.getHealth. */
	private static final Map<Integer, Integer> MAX_HEALTH = new HashMap<>();

	static
	{
		for (int id : new int[]{1610, 6389})
		{
			MAX_HEALTH.put(id, 105);
		}
		for (int id : new int[]{1631, 1632})
		{
			MAX_HEALTH.put(id, 30);
		}
		MAX_HEALTH.put(2803, 40);
		for (int id : new int[]{2804, 2805, 2806})
		{
			MAX_HEALTH.put(id, 25);
		}
		for (int id : new int[]{2807, 2808})
		{
			MAX_HEALTH.put(id, 15);
		}
	}

	private final String name;
	private final int itemSpriteId;
	private final int weaknessThreshold;
	private final int weaknessItem;
	private final int[] npcIds;

	Task(String name, int itemSpriteId, int[] npcIds)
	{
		this(name, itemSpriteId, -1, -1, npcIds);
	}

	Task(String name, int itemSpriteId, int weaknessThreshold, int weaknessItem, int[] npcIds)
	{
		this.name = name;
		this.itemSpriteId = itemSpriteId;
		this.weaknessThreshold = weaknessThreshold;
		this.weaknessItem = weaknessItem;
		this.npcIds = npcIds;
	}

	boolean isTarget(int npcId)
	{
		for (int id : npcIds)
		{
			if (id == npcId)
			{
				return true;
			}
		}
		return false;
	}

	/** The task of a varp 2502 ordinal, null past the table. */
	@Nullable
	static Task getTask(int ordinal)
	{
		Task[] tasks = values();
		return ordinal >= 0 && ordinal < tasks.length ? tasks[ordinal] : null;
	}

	@Nullable
	static Task getTask(String taskName)
	{
		for (Task task : values())
		{
			if (task.name.equalsIgnoreCase(taskName))
			{
				return task;
			}
		}
		return null;
	}

	@Nullable
	static Integer getMaxHealth(int npcId)
	{
		return MAX_HEALTH.get(npcId);
	}
}
