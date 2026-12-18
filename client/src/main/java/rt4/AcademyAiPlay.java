package rt4;

/**
 * academy: whether players' own AIs play on this world: config.json's ai_play (deploy/config.py client, config.yaml's
 * defaults.ai_play), on unless it says false. Off, the world refuses AI play (the server's platform.agent.AiPlay) and the
 * client shows none of it: no co-pilot tab (its stone, last on the bottom row, shows the Ignore list: AcademySidePanel)
 * and its tab key is the Ignore list's, no co-pilot commands or settings, no AI Spectator plugin, no co-pilot fill in
 * the Group Finder, and no AI or RL on the bots' name chips, labels or the leaderboards. The world's own bots stay,
 * called bots.
 */
public final class AcademyAiPlay {
	private AcademyAiPlay() {
	}

	/** Whether this client shows AI play: read each time (the config loads at launch, a test sets it). */
	public static boolean on() {
		return GlobalJsonConfig.aiPlay();
	}

	/** [ai] while AI play is on, else [bots]: a word players read. */
	static <T> T says(T ai, T bots) {
		return on() ? ai : bots;
	}

	/** [commands] (AcademyChat.ALL's rows: name, args, description, runner, group) without the co-pilot's while off. */
	static String[][] commands(String[][] commands) {
		return on() ? commands : java.util.Arrays.stream(commands).filter(c -> !"Co-pilot".equals(c[4])).toArray(String[][]::new);
	}

	/** The Ignore list's tab, which shows on the co-pilot's freed stone (AcademySidePanel): its button's first op. */
	static final String IGNORE_TAB = "Ignore List";

	/** The tab a key row of AcademyHotkeys.TABS opens: off, the co-pilot's opens the Ignore list, the tab on its stone. */
	static String tabKey(String tab) {
		return on() || !AcademyCopilot.TAB_NAME.equals(tab) ? tab : IGNORE_TAB;
	}

	/** A leaderboard's kind label as the world sends it ("RL" is the trained bots'). */
	static String kindLabel(String kind) {
		return !on() && "RL".equals(kind) ? "trained bot" : kind;
	}

	/** Whether the Group Finder lists fill kind [k] (GroupFinder.Kind: 1 is co-pilots, players' AI; the world's bots stay). */
	static boolean kind(int k) {
		return on() || k != 1;
	}
}
