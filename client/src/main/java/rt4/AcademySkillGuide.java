package rt4;

/**
 * academy: the skill guide (interface 499) lists the academy's additions. 530's guide rows are written into one client script
 * per skill (script14 picks it by the skill in varbit 3288), called with a sub-tab and a row number and returning the
 * row's level, item, text and level-up message; the guide asks for rows 0, 1, 2... until one has no item. So a row
 * goes in at that call: the client answers the row's own number itself and asks the script for the row before it
 * for every number after it, which moves the script's later rows down one.
 */
public final class AcademySkillGuide {
	static final int DEFENCE = 978, ATTACK = 982, HERBLORE = 1002, MINING = 1016; // the skills' row scripts

	static final class Row {
		final int script, tab, index, level, obj;
		final JagString text, message;

		Row(int script, int tab, int index, int level, int obj, String text, String message) {
			this.script = script;
			this.tab = tab;
			this.index = index;
			this.level = level;
			this.obj = obj;
			this.text = JagString.of(text);
			this.message = JagString.of(message);
		}
	}

	/** Each at its place in its tab's list as shown, in level order; a tab's rows by index. */
	static final Row[] ROWS = {
		// Attack, Special: after the Zamorakian spear (70), before the godswords (75)
		new Row(ATTACK, 10, 51, 70, 14671, "Members: Avernic defender<br> (with 70 Defence)",
			"Members now have the Attack level required to wield <col=000080>avernic defenders</col>. (They also need level 70 Defence.)"),
		// Defence, Dragon: after the dragon boots, as the rune defender follows the rune boots
		new Row(DEFENCE, 8, 9, 60, 14670, "Members: Dragon defender", "Members can now wield <col=000080>dragon defenders</col>."),
		// Defence, Equipment: after the blessed spirit shield (70), before the dragonfire shield (75)
		new Row(DEFENCE, 11, 93, 70, 14671, "Members: Avernic defender<br> (with 70 Attack)",
			"Members now have the Defence level required to wield <col=000080>avernic defenders</col>. (They also need level 70 Attack.)"),
		// Herblore, Potions: after weapon poison++ (82), the last
		new Row(HERBLORE, 0, 39, 96, 14713, "Overload<br>Torstol potion (unf) with super attack, strength, defence, ranging and magic potions",
			"You can now make <col=000080>overloads</col>."),
		// Mining, Pickaxes: after the rune pickaxe and the Inferno Adze (41), the last
		new Row(MINING, 1, 7, 61, 14680, "Dragon pickaxe<br> (requires 60 Attack to wield)",
			"You now have the Mining level required to use <col=000080>dragon pickaxes</col>. (You also need level 60 Attack.)"),
	};

	/** The added row at (script, tab, index) as shown, or null. */
	public static Row row(int script, int tab, int index) {
		for (Row r : ROWS) {
			if (r.script == script && r.tab == tab && r.index == index) {
				return r;
			}
		}
		return null;
	}

	/** The script's own row number for a row shown at [index] that isn't an added one. */
	public static int index(int script, int tab, int index) {
		int original = index;
		for (Row r : ROWS) {
			if (r.script == script && r.tab == tab && r.index < index) {
				original--;
			}
		}
		return original;
	}

	public static boolean guide(int script) {
		return script == ATTACK || script == DEFENCE || script == HERBLORE || script == MINING;
	}

	private AcademySkillGuide() {
	}
}
