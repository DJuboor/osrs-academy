package rt4;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * academy: the skill tooltip's "Next level at" and "Remaining XP" figures come out of the cache's scripts on RuneScape's
 * own curve. When the world runs another curve (config.json xp_curve_divisor), the figures are mapped onto it here as
 * the script sets the text: the standard figure names the level, the level names the world's figure; the remainder is
 * the world's next threshold above the tooltip's Current Xp.
 */
public final class AcademyXp {
	// the 2009 tooltip reads "Next level: N" and "Remainder: R"; OSRS wording is accepted too
	private static final Pattern NEXT = Pattern.compile("(Next level(?: at)?:?\\s*)([0-9][0-9,]*)", Pattern.CASE_INSENSITIVE);
	private static final Pattern REMAINING = Pattern.compile("((?:Remainder|Remaining XP):?\\s*)([0-9][0-9,]*)", Pattern.CASE_INSENSITIVE);
	private static final int[] STANDARD = new int[120]; // to 120, Dungeoneering's top level
	private static final Pattern CURRENT = Pattern.compile("Current Xp:?\\s*([0-9][0-9,]*)", Pattern.CASE_INSENSITIVE);
	private static String pendingLabel; // a label set on its own component ("Next level:"), the number follows
	private static int currentXp = -1; // the tooltip's Current Xp, set before its Remainder
	private static final java.util.Map<String, String> mapped = new java.util.HashMap<>(); // this tooltip's figures, standard -> world
	private static final boolean TRACE = false; // logs every tooltip text the rewrite sees

	static {
		int total = 0;
		for (int level = 0; level < 120; level++) {
			int next = level + 1;
			total += (int) (Math.pow(2.0D, next / 7.0D) * 300.0D + next);
			STANDARD[level] = total / 4;
		}
	}

	public static JagString rewrite(JagString text) {
		if (GlobalJsonConfig.xpCurveDivisor() == 7.0 || text == null || text.length() < 1) {
			return text;
		}
		String s = text.toString();
		if (TRACE && (s.indexOf("level") >= 0 || s.indexOf("Xp") >= 0 || s.indexOf("Remainder") >= 0 || s.matches("[0-9][0-9,]*"))) {
			System.out.println("academy xp: settext " + s.replace("<br>", " | "));
		}
		// the label and the number on separate components: remember the label, map the next bare number
		if (s.matches("[0-9][0-9,]*")) {
			if (pendingLabel == null) {
				// the script sets some figures again without their label: repeat what this tooltip mapped them to
				String again = mapped.get(s);
				if (again == null) {
					again = refreshed(s);
				}
				return again == null ? text : JagString.of(again);
			}
			String label = pendingLabel;
			pendingLabel = null;
			String whole = rewrite(JagString.of(label + " " + s)).toString();
			if (!whole.startsWith(label + " ")) {
				return text;
			}
			String figure = whole.substring(label.length() + 1);
			mapped.put(s, figure);
			return JagString.of(figure);
		}
		if (s.matches("(?i)(Current Xp|Next level( at)?|Remainder|Remaining XP):?\\s*")) {
			pendingLabel = s.trim();
			if (pendingLabel.regionMatches(true, 0, "Current Xp", 0, 10)) {
				mapped.clear(); // a new tooltip starts with its Current Xp
			}
			return text;
		}
		if (s.indexOf("XP") < 0 && s.indexOf("Xp") < 0 && s.indexOf("level") < 0 && s.indexOf("Remainder") < 0) {
			return text;
		}
		Matcher cur = CURRENT.matcher(s);
		if (cur.find()) {
			currentXp = parse(cur.group(1));
		}
		String out = s;
		Matcher m = NEXT.matcher(out);
		if (m.find()) {
			int standard = parse(m.group(2));
			int level = levelAt(standard);
			if (level > 0) {
				out = out.substring(0, m.start(2)) + format(PlayerSkillXpTable.xpLevelLookup[level - 1], m.group(2)) + out.substring(m.end(2));
			}
		}
		m = REMAINING.matcher(out);
		if (m.find() && currentXp >= 0) {
			// the script's remainder is on the standard curve; the world's is its next threshold above the current XP
			for (int i = 0; i < 120; i++) {
				if (PlayerSkillXpTable.xpLevelLookup[i] > currentXp) {
					out = out.substring(0, m.start(2)) + format(PlayerSkillXpTable.xpLevelLookup[i] - currentXp, m.group(2)) + out.substring(m.end(2));
					break;
				}
			}
		}
		return out.equals(s) ? text : JagString.of(out);
	}

	private static int refreshedXp = -1; // the last bare figure set without a label

	/**
	 * The open tooltip follows the skill's XP (script 548, on a stat's change with the level the same): it sets the XP
	 * and then the remainder again, bare and with new values, so neither is in this tooltip's map. The remainder is known
	 * by the XP set just before it: a skill's own XP, then that skill's remainder on the standard curve; the world's
	 * remainder is returned for it, null for any other figure.
	 */
	static String refreshed(String s) {
		int value = parse(s), xp = refreshedXp;
		refreshedXp = value;
		if (value < 0 || xp < 0) {
			return null;
		}
		for (int skill = 0; skill < PlayerSkillXpTable.experience.length; skill++) {
			int level = PlayerSkillXpTable.baseLevels[skill];
			if (PlayerSkillXpTable.experience[skill] == xp && level >= 1 && level < 120 && STANDARD[level - 1] - xp == value) {
				currentXp = xp;
				return format(PlayerSkillXpTable.xpLevelLookup[level - 1] - xp, s);
			}
		}
		return null;
	}

	/** The level whose threshold is this standard-curve figure, or 0. */
	private static int levelAt(int standard) {
		for (int i = 0; i < 120; i++) {
			if (STANDARD[i] == standard) {
				return i + 1;
			}
		}
		return 0;
	}

	private static int parse(String digits) {
		try {
			return Integer.parseInt(digits.replace(",", ""));
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	private static String format(int value, String like) {
		return like.indexOf(',') >= 0 ? String.format("%,d", value) : Integer.toString(value);
	}

	private AcademyXp() {
	}
}
