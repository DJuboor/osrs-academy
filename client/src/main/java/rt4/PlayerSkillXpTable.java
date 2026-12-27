package rt4;

import org.openrs2.deob.annotation.OriginalMember;
import org.openrs2.deob.annotation.Pc;

public class PlayerSkillXpTable {

	@OriginalMember(owner = "client!ud", name = "T", descriptor = "[I")
	public static final int[] updatedStats = new int[32];

	@OriginalMember(owner = "client!lb", name = "p", descriptor = "[I")
	public static final int[] baseLevels = new int[25];

	@OriginalMember(owner = "client!hk", name = "fb", descriptor = "[I")
	public static final int[] boostedLevels = new int[25];

	@OriginalMember(owner = "client!sg", name = "b", descriptor = "[I")
	public static final int[] experience = new int[25];

	@OriginalMember(owner = "client!h", name = "S", descriptor = "[I")
	public static final int[] xpLevelLookup = new int[120]; // academy: to 120, Dungeoneering's top level

	@OriginalMember(owner = "client!oj", name = "z", descriptor = "[Z")
	public static final boolean[] ENABLED_SKILLS = new boolean[]{true, true, true, true, true, true, true, true, true, true, true, true, true, true, true, true, true, true, true, true, true, true, true, true, true}; // academy: Dungeoneering (24) counts in the total

	@OriginalMember(owner = "client!ha", name = "m", descriptor = "I")
	public static int updatedStatsWriterIndex = 0;

	private static double curve; // academy: the curve the table is for

	static {
		rebuild();
	}

	/** academy: the table on the curve of the world played, and the levels the player's XP is worth on it. */
	static void follow() {
		if (curve == GlobalJsonConfig.xpCurveDivisor()) {
			return;
		}
		rebuild();
		net.runelite.api.Experience.rebuild();
		for (int skill = 0; skill < baseLevels.length; skill++) {
			if (baseLevels[skill] > 0) { // 0: the world has not sent it yet
				baseLevels[skill] = level(skill, experience[skill]);
				updatedStats[updatedStatsWriterIndex++ & 0x1F] = skill;
			}
		}
	}

	/** academy: the level [xp] is worth in [skill]: Dungeoneering goes to 120, every other skill to 99. */
	static int level(int skill, int xp) {
		int level = 1, top = skill == 24 ? 119 : 98;
		for (int i = 0; i < top; i++) {
			if (xpLevelLookup[i] <= xp) {
				level = i + 2;
			}
		}
		return level;
	}

	/** academy: (re)build the table; called again once config.json is read, in case the class loaded first. */
	public static void rebuild() {
		curve = GlobalJsonConfig.xpCurveDivisor();
		@Pc(4) int totalXp = 0;
		for (@Pc(6) int level = 0; level < 120; level++) {
			@Pc(13) int nextLevel = level + 1;
			// academy: the curve's divisor follows the world (config.json xp_curve_divisor; 7 is RuneScape's, 10 LostCity's)
			@Pc(26) int xpForLevel = (int) (Math.pow(2.0D, (double) nextLevel / GlobalJsonConfig.xpCurveDivisor()) * 300.0D + (double) nextLevel);
			totalXp += xpForLevel;
			PlayerSkillXpTable.xpLevelLookup[level] = totalXp / 4;
		}
	}

}
