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

	static {
		rebuild();
	}

	/** academy: (re)build the table; called again once config.json is read, in case the class loaded first. */
	public static void rebuild() {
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
