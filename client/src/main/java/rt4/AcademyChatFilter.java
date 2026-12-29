package rt4;

import java.util.regex.Pattern;

/**
 * academy: OSRS's filter on the chat box's Game tab (530's tab bar, 751, has one on Public, Private and the rest but none
 * here): "Filter" hides the lines a skill, a meal or a potion says each time it is done, "On" shows them again, and the tab
 * says which, as its neighbours do. OSRS's world marks each such line (RuneLite's ChatMessageType.SPAM); 530's sends all
 * alike, so they are known by their words here, the ones RuneLite's plugins read as SPAM and this world's of the same
 * kind. A hidden line is kept: it only answers "no line" to the chat box's scripts, and On brings it back.
 */
public final class AcademyChatFilter {
	static final int IFACE = 751, BUTTON = 5, LABEL = 6;
	private static final int ON = 1, FILTER = 2; // the button's options after View
	/** Whether the filter is on; kept in the client's settings. */
	static boolean on;
	private static Component label;

	private static final Pattern TAGS = Pattern.compile("<[^>]*>");
	private static final Pattern ROUTINE = Pattern.compile("(?:"
		// woodcutting, mining, fishing
		+ "You swing your (?:axe|hatchet|pick|pickaxe) at |You get some [\\w' -]*(?:logs|bark|mushrooms)\\b|You get an? [\\w' -]*(?:logs?|root)\\b"
		+ "|You manage to mine |You (?:cast out|start harpooning|start to lure|attempt to catch) |You catch (?:an?|some) "
		// cooking, smithing, firemaking
		+ "|You (?:successfully (?:cook|bake|fry|scramble)|manage to cook|roast an?|spit-roast|half-cook|accidentally (?:burn|spoil)) |You cook (?:the|some) "
		+ "|You place the required ores|You retrieve a bar of |You hammer the |You attempt to light the |The fire catches and the "
		// thieving, prayer
		+ "|You (?:attempt|fail) to pick .*pocket|You pick .*pocket|You attempt to steal |You dig a hole in the ground|You bury the bones|You scatter the ashes"
		// herblore, crafting, fletching, runecrafting
		+ "|You (?:clean the dirt from|mix the|add the|put the) |You use a reel of your thread|You make (?:an?|the soft clay|a pair of) "
		+ "|You (?:attach|fletch) |You add a string to |You bind the temple's power "
		// eating and drinking
		+ "|You eat |It heals some health|You drink (?:some of your|the) |You have (?:\\w+) doses? |You have finished your potion"
		+ ").*");

	private AcademyChatFilter() {
	}

	/** Called when an interface's components are decoded: the Game tab gets its two options and its second line. */
	static void loaded(int id) {
		Component[] bar = id == IFACE ? InterfaceList.components[id] : null;
		if (bar == null || bar.length <= LABEL || bar[BUTTON] == null || bar[LABEL] == null || bar[BUTTON].ops == null || bar[BUTTON].ops.length == 0) {
			return;
		}
		bar[BUTTON].ops = new JagString[] {bar[BUTTON].ops[0], JagString.of("On"), JagString.of("Filter")};
		label = bar[LABEL];
		label.vpadding = 11; // the neighbours' two lines are 11 apart
		say();
	}

	private static void say() {
		if (label != null) {
			label.text = JagString.of("Game<br>" + (on ? "<col=ffff00>Filtered" : "<col=00ff00>On"));
			InterfaceList.redraw(label);
		}
	}

	/** Whether the [i]th line, a game message, is hidden from the chat box. */
	static boolean hides(int i) {
		return on && Chat.types[i] == 0 && routine(Chat.messages[i].toString());
	}

	static boolean routine(String message) {
		return ROUTINE.matcher(TAGS.matcher(message).replaceAll("")).matches();
	}

	/** On or Filter picked on the Game tab: the client's own, so the tab's script (which reads them as Public's) is not run. */
	static boolean doAction(int i) {
		if (MiniMenu.intArgs2[i] != (IFACE << 16 | BUTTON) || MiniMenu.keys[i] != ON + 1 && MiniMenu.keys[i] != FILTER + 1) {
			return false;
		}
		on = MiniMenu.keys[i] == FILTER + 1;
		say();
		Chat.transmitAt = InterfaceList.transmitTimer; // the chat box is laid out again
		AcademySettings.save();
		return true;
	}

	/** After the settings are read. */
	static void load(boolean saved) {
		on = saved;
		say();
	}
}
