/*
 * Copyright (c) 2019, Adam <Adam@sigterm.info>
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
package net.runelite.client.plugins.mining;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;

/**
 * academy: 530's rocks are all of the one kind (no veins, amethyst, Daeyalt or barronite). The table is this world's
 * rocks (the server's MiningNode): each rock, the loc it leaves when mined out and the least and most ticks before its
 * ore comes back. The world swaps a mined rock for its empty one for min + (max - min) * online / 2000 ticks, its bots
 * counted. Rune essence never runs out.
 */
enum Rock
{
	ROCK(0),
	;

	@Getter(AccessLevel.PACKAGE)
	private final int zOffset;

	Rock(int zOffset)
	{
		this.zOffset = zOffset;
	}

	/** The server's ServerConstants.RESPAWN_FULL_WORLD. */
	private static final int FULL_WORLD = 2000;

	/** A rock's id: its empty rock's id, and its least and most respawn ticks. */
	private static final Map<Integer, int[]> EMPTIES = new HashMap<>();
	private static final Set<Integer> IDS = new HashSet<>();

	static
	{
		add(4, 8, 2090, 450, 2091, 452, 4976, 4994, 4977, 4995, 4978, 4996, 9710, 18954, 9709, 32448, 9708, 32447, 11960, 11555,
			11961, 11556, 11962, 11557, 11937, 11553, 11936, 11552, 11938, 11554, 12746, 450, 14906, 14894, 14907, 14895,
			20448, 20445, 20451, 20445, 20446, 20443, 20447, 20444, 20408, 20407, 18993, 19005, 18992, 19004, 19007, 19016,
			19006, 19021, 18991, 19003, 19008, 19017, 21285, 21297, 21284, 21296, 21286, 21298, 29231, 29219, 29230, 29218,
			29232, 29220, 31082, 37650, 31081, 37649, 31080, 37639, 37647, 37650, 37646, 37649, 37645, 37639, 37637, 37639,
			37688, 21298, 37686, 21296, 37687, 21297, 3042, 11552); // copper
		add(4, 8, 2094, 450, 2095, 452, 3043, 11552, 4979, 4994, 4980, 4995, 4981, 4996, 11957, 11555, 11958, 11556, 11959, 11557,
			11934, 11553, 11935, 11554, 11933, 11552, 14902, 14894, 14903, 14895, 18995, 19004, 18994, 19003, 18996, 19005,
			19025, 19016, 19024, 19021, 19026, 19017, 21293, 21296, 21295, 21298, 21294, 21297, 29227, 29218, 29229, 29220,
			29228, 29219, 31079, 37650, 31078, 37649, 31077, 37639, 37644, 37650, 37643, 37649, 37642, 37639, 37638, 37639,
			37685, 21298); // tin
		add(1, 1, 2109, 452, 2108, 450, 9712, 32448, 9713, 18954, 9711, 32447, 10949, 10945, 11190, 21297, 11191, 21298, 11189,
			21296, 12942, 4995, 12943, 4996, 12941, 4994, 14904, 14894, 14905, 14895, 15505, 11557, 15504, 11556, 15503,
			11555, 20449, 20443, 20450, 20444, 20409, 20407, 32429, 33400, 32430, 33401, 32431, 33402, 31062, 37639, 31063,
			37649, 31064, 37650); // clay
		add(10, 20, 4027, 12564, 4028, 12565, 4029, 12566, 4030, 12567); // limestone
		add(10, 20, 33220, 33222, 33221, 33223); // blurite
		add(15, 25, 2092, 450, 2093, 452, 4982, 4994, 4983, 4995, 4984, 4996, 6943, 21296, 6944, 21297, 9718, 32448, 9719, 18954,
			9717, 32447, 11956, 11557, 11954, 11555, 11955, 11556, 14914, 14895, 14913, 14894, 14858, 25373, 14857, 25372,
			14856, 25371, 14900, 14894, 14901, 14895, 20423, 20444, 20422, 20443, 20425, 20407, 20424, 20445, 19002, 19005,
			19001, 19004, 19000, 19003, 21281, 21296, 21283, 21298, 21282, 21297, 29221, 29218, 29223, 29220, 29222, 29219,
			32441, 33400, 32443, 33402, 32442, 33401, 32452, 32448, 32451, 32447, 31073, 37650, 31072, 37649, 31071, 37639,
			37307, 11552, 37309, 11554, 37308, 11553, 42034, 450); // iron
		add(100, 200, 2101, 452, 2100, 450, 6945, 21296, 6946, 21297, 9716, 18954, 9714, 32447, 9715, 32448, 11188, 21298, 11186,
			21296, 11187, 21297, 15581, 14834, 15580, 14833, 15579, 14832, 16998, 14915, 16999, 14916, 17007, 14915, 17000,
			31061, 17009, 31061, 17008, 14916, 17385, 32447, 17387, 18954, 17386, 32448, 29225, 29219, 29224, 29218, 29226,
			29220, 32445, 33401, 32444, 33400, 32446, 33402, 31075, 37649, 31074, 37639, 31076, 37650, 37305, 11553, 37304,
			11552, 37306, 11554, 37670, 11552, 11948, 11555, 11949, 11556, 11950, 11557, 2311, 11552); // silver
		add(50, 100, 2097, 452, 2096, 450, 4985, 4994, 4986, 4995, 4987, 4996, 4676, 450, 10948, 10944, 11964, 11556, 11965, 11557,
			11963, 11555, 11932, 11554, 11930, 11552, 11931, 11553, 15246, 15249, 15247, 15250, 15248, 15251, 14852, 25373,
			14851, 25372, 14850, 25371, 20410, 20443, 20411, 20444, 20412, 20445, 20413, 20407, 18999, 19005, 18998, 19004,
			18997, 19003, 21287, 21296, 21289, 21298, 21288, 21297, 23565, 21298, 23564, 21297, 23563, 21296, 29215, 29218,
			29217, 29220, 29216, 29219, 32426, 33400, 32427, 33401, 32428, 33402, 32450, 32448, 32449, 32447, 31068, 37639,
			31069, 37649, 31070, 37650, 31168, 14833, 31169, 14834, 31167, 14832, 37699, 21298, 37698, 21297, 37697, 21296,
			42035, 452); // coal
		add(100, 200, 2099, 452, 2098, 450, 2611, 21298, 2610, 21297, 2609, 21296, 9722, 18954, 9720, 32447, 9721, 32448, 11183,
			21296, 11184, 21297, 11185, 21298, 11952, 11556, 11953, 11557, 11951, 11555, 15578, 14834, 15577, 14833, 15576,
			14832, 17002, 14916, 17003, 31061, 17001, 14915, 21291, 21297, 21290, 21296, 21292, 21298, 32433, 33401, 32432,
			33400, 32434, 33402, 31065, 37639, 31066, 37649, 31067, 37650, 37311, 11553, 37310, 11552, 37312, 11554, 37471,
			15249, 37473, 15251, 37472, 15250, 42033, 452); // gold
		add(200, 400, 2103, 452, 2102, 450, 4988, 4994, 4989, 4995, 4990, 4996, 11943, 11553, 11942, 11552, 11945, 11555, 11944,
			11554, 11947, 11557, 11946, 11556, 14855, 25373, 14854, 25372, 14853, 25371, 16687, 450, 20421, 20407, 20420,
			20445, 20419, 20444, 20418, 20443, 19012, 19021, 19013, 19016, 19014, 19017, 21278, 21296, 21279, 21297, 21280,
			21298, 25369, 10586, 25368, 10585, 25370, 10587, 29236, 29218, 29237, 29219, 29238, 29220, 32439, 33401, 32438,
			33400, 32440, 33402, 31087, 37649, 31086, 37639, 31088, 37650, 31170, 14832, 31171, 14833, 31172, 14834, 37692,
			21296, 37693, 21297, 37694, 21298, 42036, 452); // mithril
		add(400, 800, 2105, 452, 2104, 450, 4991, 4994, 4992, 4995, 4993, 4996, 11941, 11554, 11940, 11553, 11939, 11552, 14864,
			25373, 14863, 25372, 14862, 25371, 20417, 20407, 20416, 20445, 20414, 20443, 20415, 20444, 19020, 19017, 19018,
			19021, 19019, 19016, 21275, 21296, 21276, 21297, 21277, 21298, 29233, 29218, 29234, 29219, 29235, 29220, 32435,
			33400, 32437, 33402, 32436, 33401, 31083, 37639, 31085, 37650, 31084, 37649, 31173, 14832, 31174, 14833, 31175,
			14834, 37468, 15249, 37469, 15250, 37470, 15251, 37689, 21296, 37690, 21297, 37691, 21298, 42037, 452); // adamantite
		add(1250, 2500, 2107, 452, 2106, 450, 14861, 25373, 14860, 25372, 14859, 25371, 33079, 33401, 33078, 33400, 37208, 21296,
			37465, 15249, 37466, 15250, 37467, 15251, 37695, 21297, 37696, 21298); // runite
		add(166, 175, 23567, 21297, 23566, 21296, 23568, 21298, 23560, 25371, 23561, 25372, 23562, 21298); // gem rocks
		add(30, 60, 10946, 10944); // sandstone
		add(10, 20, 10947, 10945); // granite
		add(50, 100, 29746, 29747); // rubium
		add(100, 200, 6669, 21296, 6671, 21298, 6670, 21297); // magic stone (Tears of Guthix)
	}

	private static void add(int least, int most, int... rockAndEmpty)
	{
		for (int i = 0; i < rockAndEmpty.length; i += 2)
		{
			EMPTIES.putIfAbsent(rockAndEmpty[i], new int[]{rockAndEmpty[i + 1], least, most});
			IDS.add(rockAndEmpty[i]);
			IDS.add(rockAndEmpty[i + 1]);
		}
	}

	/** Whether a loc is one of these rocks or empty rocks. */
	static boolean isRockOrEmpty(int id)
	{
		return IDS.contains(id);
	}

	/** Whether a loc is one of these rocks with ore, not its empty rock. */
	static boolean isRock(int id)
	{
		return EMPTIES.containsKey(id);
	}

	/**
	 * The ticks until a rock that has become this loc has ore again with [online] players and bots on the world
	 * (MiningNode.getRespawnDuration), or -1 if the change is not its mining.
	 */
	static int respawnTicks(int rockId, int locId, int online)
	{
		int[] empty = EMPTIES.get(rockId);
		return empty != null && empty[0] == locId ? empty[1] + (empty[2] - empty[1]) * Math.min(online, FULL_WORLD) / FULL_WORLD : -1;
	}
}
