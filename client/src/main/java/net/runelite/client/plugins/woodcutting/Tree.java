package net.runelite.client.plugins.woodcutting;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * academy: this world's trees (the server's WoodcuttingNode): each tree, the loc it leaves when felled and the least
 * and most ticks before it grows back. The world replaces a felled tree with its stump for min + (max - min) * online
 * / 2000 ticks, its bots counted. Not here: farmed trees (a patch's varbit, not a new
 * loc) and the Dramen and swaying trees (never felled).
 */
final class Tree
{
	/** The server's ServerConstants.RESPAWN_FULL_WORLD. */
	private static final int FULL_WORLD = 2000;

	/** A tree's id: its stump's id, and its least and most respawn ticks. */
	private static final Map<Integer, int[]> STUMPS = new HashMap<>();
	private static final Set<Integer> IDS = new HashSet<>();

	static
	{
		// normal, dead, evergreen and jungle trees (jungle trees leave loc 0), jungle bushes, achey
		add(50, 100, 1276, 1342, 1277, 1343, 1278, 1342, 1279, 1345, 1280, 1343, 1330, 1341, 1331, 1341, 1332, 1341, 2409, 1342,
			3033, 1345, 3034, 1345, 3035, 1347, 3036, 1351, 3879, 3880, 3881, 3880, 3882, 3880, 3883, 3884, 10041, 1342,
			14308, 1342, 14309, 1342, 16264, 1342, 16265, 1342, 30132, 1342, 30133, 1342, 37477, 1342, 37478, 37653,
			37652, 37653);
		add(50, 100, 1282, 1347, 1283, 1347, 1284, 1348, 1285, 1349, 1286, 1351, 1289, 1353, 1290, 1354, 1291, 23054, 1365, 1352,
			1383, 1358, 1384, 1359, 5902, 1347, 5903, 1353, 5904, 1353, 32294, 1353, 37481, 1347, 37482, 1351, 37483, 1358,
			24168, 24169);
		add(50, 100, 1315, 1342, 1316, 1355, 1318, 1355, 1319, 1355);
		add(50, 100, 2887, 0, 2889, 0, 2890, 0, 4818, 0, 4820, 0);
		add(50, 100, 2892, 2894, 2893, 2895);
		add(50, 100, 2023, 3371);
		add(14, 22, 1281, 1356, 3037, 1357, 37479, 1356); // oak
		add(14, 22, 1308, 7399, 5551, 5554, 5552, 5554, 5553, 5554, 37480, 7399); // willow
		add(35, 60, 9036, 9037, 15062, 9037); // teak
		add(58, 100, 1307, 7400, 4674, 7400); // maple
		add(58, 100, 2289, 2310, 4060, 4061); // hollow
		add(62, 115, 9034, 9035); // mahogany
		add(75, 130, 21273, 21274); // arctic pine
		add(80, 140, 28951, 28954, 28952, 28955, 28953, 28956); // eucalyptus
		add(100, 162, 1309, 7402); // yew
		add(200, 317, 1306, 7401, 37823, 37824); // magic
		add(200, 317, 37821, 37822); // cursed magic
	}

	private Tree()
	{
	}

	private static void add(int least, int most, int... treeAndStump)
	{
		for (int i = 0; i < treeAndStump.length; i += 2)
		{
			STUMPS.putIfAbsent(treeAndStump[i], new int[]{treeAndStump[i + 1], least, most});
			IDS.add(treeAndStump[i]);
			IDS.add(treeAndStump[i + 1]);
		}
	}

	/** Whether a loc is one of these trees or stumps. */
	static boolean isTreeOrStump(int id)
	{
		return IDS.contains(id);
	}

	/** Whether a loc is one of these trees standing, not its stump. */
	static boolean isTree(int id)
	{
		return STUMPS.containsKey(id);
	}

	/**
	 * The ticks until a tree that has become this loc grows back with [online] players and bots on the world
	 * (WoodcuttingNode.getRespawnDuration), or -1 if the change is not its felling.
	 */
	static int respawnTicks(int treeId, int locId, int online)
	{
		int[] stump = STUMPS.get(treeId);
		return stump != null && stump[0] == locId ? stump[1] + (stump[2] - stump[1]) * Math.min(online, FULL_WORLD) / FULL_WORLD : -1;
	}
}
