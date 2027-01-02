package rt4;

/**
 * academy: menu entry swapping. The client sorts the menu so that its last entry is the left click; after that sort,
 * the rules here may move another entry of the same target to the end:
 *  - the bank's quantity mode (AcademyBank);
 *  - in a house's building mode, the hovered hotspot's Build or furniture's Remove (AcademyHouseOptions);
 *  - a swap of this client's: Shift + right-click adds RuneLite's "Swap left-click" for the target under the cursor, a
 *    sub-menu of its options (a sub-menu's children under its name: a cape's Teleport places) and Reset once one is
 *    set; the choice is kept in menu-swaps.txt beside the jar (a target name, a tab, the op), as RuneLite's menu entry
 *    swapper does, and with the player's settings on the world (AcademySync), so the phone has the desktop's; a swap chosen on a player is every player's (ANY_PLAYER), as RuneLite's is every NPC's of that type;
 *  - otherwise, as OSRS's defaults, Bank and Exchange before Talk-to (bankers, Grand Exchange clerks), and Trade
 *    before Talk-to so a shopkeeper's left click opens the shop (a setting).
 */
public final class AcademyMenu {
	/** The action of the client's own entries (Swap left-click's choices, Drop all); above 1000 so the sort keeps them low in the menu. */
	public static final short ACTION = 1500;
	private static final String SHIFT_PREFIX = "shift:";
	private static final java.util.BitSet shiftChoices = new java.util.BitSet();
	static final String SWAP = "Swap left-click", SWAP_SHIFT = "Swap shift-click", RESET = "Reset";
	/** The full op each Swap left-click child chooses while the Shift menu is open (its key - 1 indexes this; Reset's is null). */
	static final java.util.List<String> choices = new java.util.ArrayList<>();
	/** The target every player's swap is kept under: Pickpocket chosen on one opponent is the left click on them all. */
	private static final String ANY_PLAYER = "(any player)";
	private static java.io.File file() {
		return net.runelite.client.config.SettingsFile.small("menu-swaps.txt");
	}

	private static java.util.Map<String, String> swaps;
	/** All Settings: Trade before Talk-to; Shift + right-click lists Swap entries. */
	public static boolean tradeFirst = true, shiftSwaps = true;

	private static final JagString RUN_ON = JagString.of("Turn run mode on"), RUN_OFF = JagString.of("Turn run mode off"), TOGGLE_RUN = JagString.of("Toggle Run");

	/** The run orb's "Turn run mode on" / "off" read "Toggle Run", as OSRS's. */
	static void renameRunOrb() {
		for (int i = 0; i < MiniMenu.size; i++) {
			if (MiniMenu.ops[i] != null && (MiniMenu.ops[i].equalsIgnoreCase(RUN_ON) || MiniMenu.ops[i].equalsIgnoreCase(RUN_OFF))) {
				MiniMenu.ops[i] = TOGGLE_RUN;
			}
		}
	}

	/** A row's place in the open menu, by kind, from the top. */
	private static final int DO = 0, EXAMINE = 1, SWAPS = 2, GROUND = 3, CANCEL = 4;

	private static int kind(int i) {
		String op = String.valueOf(MiniMenu.ops[i]);
		int action = MiniMenu.actions[i] >= 2000 ? MiniMenu.actions[i] - 2000 : MiniMenu.actions[i];
		if (action == 1005) {
			return CANCEL;
		}
		if (action == MiniMenu.WALK_HERE) {
			return GROUND;
		}
		return op.equals(SWAP) || op.equals(SWAP_SHIFT) ? SWAPS : op.equals("Examine") ? EXAMINE : DO;
	}

	/**
	 * The menu is about to open: its rows in the order a player wants them. What the targets do comes first, each target's
	 * options together and the left click's target on top; then their Examines, the Swap rows, Walk here and Cancel. The
	 * sort behind the left click (530's) leaves Examine between Walk here and Cancel, and splits a target's options.
	 */
	public static void arrange() {
		int n = MiniMenu.size;
		java.util.Map<String, Integer> first = new java.util.HashMap<>();
		java.util.List<Integer> order = new java.util.ArrayList<>();
		for (int i = n - 1; i >= 0; i--) { // from the top of the menu down
			first.putIfAbsent(String.valueOf(MiniMenu.opBases[i]), order.size());
			order.add(i);
		}
		order.sort(java.util.Comparator.<Integer>comparingInt(AcademyMenu::kind).thenComparingInt(i -> first.get(String.valueOf(MiniMenu.opBases[i])))
			.thenComparingInt(i -> SWAP_SHIFT.equals(String.valueOf(MiniMenu.ops[i])) ? 1 : 0) // under Swap left-click
			.thenComparingInt(i -> i == n - 1 ? -1 : AcademyHouseTeleport.rank(MiniMenu.opBases[i], MiniMenu.ops[i]))); // the left click stays on top
		JagString[] ops = MiniMenu.ops.clone(), bases = MiniMenu.opBases.clone();
		short[] actions = MiniMenu.actions.clone();
		int[] cursors = MiniMenu.cursors.clone(), args1 = MiniMenu.intArgs1.clone(), args2 = MiniMenu.intArgs2.clone();
		long[] keys = MiniMenu.keys.clone();
		for (int k = 0; k < n; k++) {
			int from = order.get(k), to = n - 1 - k;
			MiniMenu.ops[to] = ops[from];
			MiniMenu.opBases[to] = bases[from];
			MiniMenu.actions[to] = actions[from];
			MiniMenu.cursors[to] = cursors[from];
			MiniMenu.intArgs1[to] = args1[from];
			MiniMenu.intArgs2[to] = args2[from];
			MiniMenu.keys[to] = keys[from];
		}
		AcademySubmenu.overflow(GameShell.canvasHeight); // a menu taller than the screen: its lowest rows under More options
	}

	/** Called every frame, after MiniMenu.sort; an open menu's rows stay as they are. */
	public static void apply() {
		if (Cs1ScriptRunner.isMenuOpen) {
			AcademyDriver.menuBuilt();
			return;
		}
		renameRunOrb();
		AcademySubmenu.fold(); // "Teleport>Rimmington" entries under one "Teleport" entry
		AcademyBankSetup.menu(); // academy: the bank's setup screen: a group's tabs, an item's own options
		AcademyBankPattern.menu(); // academy: the sorted bank: an item moved by hand
		if (MiniMenu.size < 2) {
			AcademyWiki.lookupMenu();
			AcademyWorldMap.menu(); // the full-screen map's Clear route: it has no rows of its own
			AcademyDriver.menuBuilt();
			return;
		}
		AcademyBank.swapQuantity();
		AcademyFamiliar.swapQuantity(); // academy: the familiar pane's quantity
		AcademySummoningOrb.menu(); // the summoning orb's chosen left click
		AcademyRunePouchWindow.swapQuantity();
		AcademySeedVault.swapQuantity();
		AcademyHouseOptions.firstOption(); // in building mode, Build and Remove are the house's left clicks
		addDropAll();
		swapLeftClick();
		if (Keyboard.pressedKeys[Keyboard.KEY_SHIFT] && shiftSwaps) {
			addSwapEntries();
		}
		AcademyWiki.lookupMenu();
		AcademyCopilot.menu();
		AcademySettings.menu();
		AcademyXpSetup.menu();
		AcademyStaff.menu();
		AcademyChat.menu();
		AcademyQuestingOrb.menu();
		AcademyWatchStrip.menu();
		AcademyWorldMap.menu();
		AcademyDriver.menuBuilt();
	}

	/** Drop all, in the Shift menu (above the Swap entries) and wherever it is the target's chosen left click. */
	static void addDropAll() {
		boolean shift = Keyboard.pressedKeys[Keyboard.KEY_SHIFT];
		if (shift || MiniMenu.size > 0 && AcademyDropAll.DROP_ALL.equals(swaps().get(target(MiniMenu.size - 1)))) {
			AcademyDropAll.addEntry();
		}
	}

	/** A shop's window and the backpack beside it, the Smuggler's too. */
	static final int SHOP = 620, SHOP_SIDE = 621;

	/** The left click: the top entry's target's swap, else OSRS's defaults, promoted to the top. */
	static void swapLeftClick() {
		int top = MiniMenu.size - 1;
		if (Keyboard.pressedKeys[Keyboard.KEY_SHIFT]) { // Shift puts the plugins' rows (Mark Tile, Label Tile) on top: a chosen shift-click is over them
			int under = top;
			while (under > 0 && MiniMenu.actions[under] == AcademyRuneLiteClient.ACTION) {
				under--;
			}
			String chosen = swaps().get(SHIFT_PREFIX + target(under));
			int i = chosen == null || under == top ? -1 : kept(MiniMenu.ops[under].toString()).equalsIgnoreCase(kept(chosen)) ? under : find(chosen, under);
			if (i >= 0) {
				promote(i);
				return;
			}
		}
		String target = target(top);
		if (!target.isEmpty() && MiniMenu.actions[top] != ACTION) {
			String chosen = choice(target, Keyboard.pressedKeys[Keyboard.KEY_SHIFT]);
			if (chosen != null && AcademySubmenu.separator(chosen) > 0) {
				// a child of a folded group (the construction cape's Teleport>Home): its own entry on top, one click
				AcademySubmenu.unfold(chosen, MiniMenu.opBases[top]);
				return;
			}
			int shop = MiniMenu.intArgs2[top] >>> 16;
			if (chosen == null && Keyboard.pressedKeys[Keyboard.KEY_SHIFT] && (shop == SHOP || shop == SHOP_SIDE)) {
				chosen = shop == SHOP ? "Buy 1" : "Sell 1"; // Shift + click in a shop: one bought, or one of yours sold
			}
			int i = chosen != null ? find(chosen, top) : MiniMenu.ops[top].toString().equals("Talk-to") ? talkToSwap(top) : AcademyFairyRing.lastDestinationEntry(top);
			if (i >= 0) {
				promote(i);
			}
		}
	}

	/** For a Talk-to left click: the target's Bank, Exchange, or (with the setting) Trade entry, or -1. */
	private static int talkToSwap(int top) {
		int i = find("Bank", top);
		if (i < 0) {
			i = find("Exchange", top);
		}
		if (i < 0 && tradeFirst) {
			i = find("Trade", top);
		}
		return i;
	}

	/** An option as a swap keeps it: Last-destination without its place, which changes with every trip. */
	static String kept(String op) {
		return op.startsWith(AcademyFairyRing.LAST_OP + " (") ? AcademyFairyRing.LAST_OP : op;
	}

	/** The entry of the top entry's target with this op, or -1. */
	private static int find(String op, int top) {
		for (int i = top - 1; i >= 0; i--) {
			if (String.valueOf(MiniMenu.opBases[i]).equals(String.valueOf(MiniMenu.opBases[top]))) {
				if (kept(MiniMenu.ops[i].toString()).equalsIgnoreCase(kept(op))) {
					return i;
				}
			}
		}
		return -1;
	}

	/** An entry's target as a swap names it: no colours, no combat level; ANY_PLAYER for a player. */
	private static String target(int i) {
		return MiniMenu.opBases[i] == null ? "" : target(MiniMenu.opBases[i].toString());
	}

	private static String target(String base) {
		String name = name(base);
		return !name.isEmpty() && isPlayer(base) ? ANY_PLAYER : name;
	}

	/** Whether a target's text is a player's: one of the menu's player options (MiniMenu.addPlayerEntries) has it. */
	private static boolean isPlayer(String base) {
		for (int i = 0; i < MiniMenu.size; i++) {
			int action = MiniMenu.actions[i] >= 2000 ? MiniMenu.actions[i] - 2000 : MiniMenu.actions[i];
			for (short code : MiniMenu.PLAYER_OPTION_ACTION_CODES) {
				if (action == code && base.equals(String.valueOf(MiniMenu.opBases[i]))) {
					return true;
				}
			}
		}
		return false;
	}

	static String choice(String target, boolean shift) {
		String specific = shift ? swaps().get(SHIFT_PREFIX + target) : null;
		return specific != null ? specific : swaps().get(target);
	}

	// A numeric charge or dose suffix changes with use. Keep variant suffixes such as (i) or (t).
	private static final java.util.regex.Pattern TAGS = java.util.regex.Pattern.compile("<[^>]*>");
	private static final java.util.regex.Pattern LEVEL = java.util.regex.Pattern.compile("\\s*\\(level[^)]*\\)");
	private static final java.util.regex.Pattern CHARGES = java.util.regex.Pattern.compile("\\s*\\([0-9]+\\)\\s*$");

	static String name(String base) {
		if (base.indexOf('<') >= 0) base = TAGS.matcher(base).replaceAll("");
		if (base.indexOf('(') >= 0) {
			base = LEVEL.matcher(base).replaceAll("");
			base = CHARGES.matcher(base).replaceFirst("");
		}
		return base.trim().toLowerCase(java.util.Locale.ROOT);
	}

	/**
	 * Shift held: below the menu, for each target in it, RuneLite's Swap left-click: a sub-menu of its options and Reset
	 * once one is set. A folded group's children (the Max cape's Teleport places) are listed under the group's name, so
	 * each can be the left click; the plain options and Reset come first, as a header holds what follows it.
	 */
	static void addSwapEntries() {
		choices.clear();
		shiftChoices.clear();
		// by target text (JagString compares by identity): the target's text as drawn, then its ops
		java.util.LinkedHashMap<String, java.util.List<String>> targets = new java.util.LinkedHashMap<>();
		java.util.Map<String, JagString> bases = new java.util.HashMap<>();
		for (int i = MiniMenu.size - 1; i >= 0; i--) {
			JagString base = MiniMenu.opBases[i];
			boolean own = MiniMenu.actions[i] == ACTION && !AcademyDropAll.DROP_ALL.equals(String.valueOf(MiniMenu.ops[i])); // Drop all can be the left click
			if (base == null || own || MiniMenu.actions[i] == AcademyRuneLiteClient.ACTION || target(i).isEmpty()) { // not RuneLite plugins' rows
				continue;
			}
			String op = MiniMenu.ops[i].toString();
			java.util.List<String> ops = targets.computeIfAbsent(base.toString(), k -> new java.util.ArrayList<>());
			bases.putIfAbsent(base.toString(), base);
			if (AcademySubmenu.group(i)) {
				// a folded group (a cape's "Teleport"): each child can be the left click, by its full op ("Teleport>Home")
				for (String child : AcademySubmenu.childOps(i)) {
					if (!ops.contains(child)) {
						ops.add(child);
					}
				}
			} else if (!op.equals("Examine") && !ops.contains(kept(op))) {
				ops.add(kept(op));
			}
		}
		for (java.util.Map.Entry<String, java.util.List<String>> e : targets.entrySet()) {
			JagString base = bases.get(e.getKey());
			addSwapGroup(base, e.getKey(), e.getValue(), true);
			addSwapGroup(base, e.getKey(), e.getValue(), false);
		}
	}

	private static void addSwapGroup(JagString base, String raw, java.util.List<String> options, boolean shift) {
		boolean set = swaps().containsKey((shift ? SHIFT_PREFIX : "") + target(raw));
		java.util.List<String> ops = options.size() > 1 ? options : java.util.Collections.emptyList();
		if (ops.isEmpty() && !set) {
			return;
		}
		java.util.List<String> labels = new java.util.ArrayList<>(), grouped = new java.util.ArrayList<>();
		int first = choices.size();
		for (String op : ops) {
			if (AcademySubmenu.separator(op) < 0) {
				labels.add(op);
				choices.add(op);
			}
		}
		if (set) {
			labels.add(RESET);
			choices.add(null);
		}
		for (String op : ops) {
			int sep = AcademySubmenu.separator(op);
			if (sep >= 0) {
				String rest = op;
				for (int s = sep; s >= 0; s = AcademySubmenu.separator(rest)) {
					rest = rest.substring(s + 1); // the child's own name, past its group and category
				}
				grouped.add(op.substring(0, sep) + ">" + rest);
				choices.add(op);
			}
		}
		labels.addAll(grouped);
		if (shift) shiftChoices.set(first, choices.size());
		AcademySubmenu.addGroup(shift ? SWAP_SHIFT : SWAP, base, ACTION, labels, first);
	}

	static void insertAtBottom(String op, JagString base) {
		if (MiniMenu.size >= MiniMenu.ops.length) {
			return;
		}
		for (int j = MiniMenu.size; j > 0; j--) {
			MiniMenu.ops[j] = MiniMenu.ops[j - 1];
			MiniMenu.opBases[j] = MiniMenu.opBases[j - 1];
			MiniMenu.actions[j] = MiniMenu.actions[j - 1];
			MiniMenu.cursors[j] = MiniMenu.cursors[j - 1];
			MiniMenu.intArgs1[j] = MiniMenu.intArgs1[j - 1];
			MiniMenu.intArgs2[j] = MiniMenu.intArgs2[j - 1];
			MiniMenu.keys[j] = MiniMenu.keys[j - 1];
		}
		MiniMenu.ops[0] = JagString.of(op);
		MiniMenu.opBases[0] = base;
		MiniMenu.actions[0] = ACTION;
		MiniMenu.cursors[0] = -1;
		MiniMenu.intArgs1[0] = 0;
		MiniMenu.intArgs2[0] = 0;
		MiniMenu.keys[0] = 0L;
		MiniMenu.size++;
	}

	/** Whether entry i is Drop all itself (on a backpack slot), not Swap left-click's choice of it. */
	static boolean dropsAll(int i) {
		return AcademyDropAll.DROP_ALL.equals(String.valueOf(MiniMenu.ops[i])) && MiniMenu.intArgs2[i] >> 16 == AcademyDropAll.BACKPACK;
	}

	/** One of the client's own entries was chosen: Drop all, or a Swap left-click choice (Reset among them). */
	public static void run(int i) {
		if ("Report Bug".equals(String.valueOf(MiniMenu.ops[i]))) {
			AcademyBugReport.reportBot((int) MiniMenu.keys[i], String.valueOf(MiniMenu.opBases[i]));
			return;
		}
		if (AcademyGroupFinder.run(i)) { // academy: Invite and Find match
			return;
		}
		String target = target(i);
		if (dropsAll(i)) {
			AcademyDropAll.start(MiniMenu.intArgs1[i], MiniMenu.intArgs2[i], MiniMenu.keys[i]);
			return;
		}
		int k = (int) MiniMenu.keys[i] - 1;
		if (k < 0 || k >= choices.size()) {
			return;
		}
		boolean shift = shiftChoices.get(k);
		if (shift) target = SHIFT_PREFIX + target;
		String click = shift ? "shift" : "left";
		String chosen = choices.get(k), name = String.valueOf(MiniMenu.opBases[i]).replaceAll("<[^>]*>", "").replaceAll("\\s*\\(level[^)]*\\)", "").trim();
		if (chosen == null) {
			swaps().remove(target);
		} else {
			swaps().put(target, chosen);
		}
		save();
		// RuneLite's line for it
		Chat.add(JagString.EMPTY, 0, JagString.of(chosen == null ? "The default " + click + " click option for '" + name + "' has been reset."
			: "The default " + click + " click option for '" + name + "' has been set to '" + chosen.substring(chosen.lastIndexOf('>') + 1) + "'."));
	}

	/** /swap target=option sets (no option removes) a swap; null lists them. Returns what to tell the player. */
	public static String command(String args) {
		if (args == null) {
			if (swaps().isEmpty()) {
				return "No left-click swaps. Shift + right-click something to set one, or type /swap target=option.";
			}
			StringBuilder b = new StringBuilder("Swaps: ");
			for (java.util.Map.Entry<String, String> e : swaps().entrySet()) {
				b.append(e.getKey()).append(" = ").append(e.getValue()).append("; ");
			}
			return b.toString();
		}
		int eq = args.indexOf('=');
		if (eq <= 0) {
			return "Use /swap target=option, e.g. /swap banker=Bank.";
		}
		String target = name(args.substring(0, eq)), option = args.substring(eq + 1).trim();
		if (option.isEmpty()) {
			swaps().remove(target);
			save();
			return "Swap for " + target + " removed.";
		}
		swaps().put(target, option);
		save();
		return "Left click on " + target + " is now " + option + ".";
	}

	/** The swaps as AcademySync keeps them on the world. */
	static java.util.Map<String, String> swapsCopy() {
		return new java.util.TreeMap<>(swaps());
	}

	/** AcademySync's swaps in place of these, and kept in menu-swaps.txt. */
	static void takeSwaps(java.util.Map<?, ?> copy) {
		java.util.Map<String, String> taken = new java.util.TreeMap<>();
		for (java.util.Map.Entry<?, ?> e : copy.entrySet()) {
			if (e.getValue() instanceof String) {
				taken.put(name(String.valueOf(e.getKey())), (String) e.getValue());
			}
		}
		if (!taken.equals(swaps())) {
			swaps = taken;
			save();
		}
	}

	static java.util.Map<String, String> swaps() {
		if (swaps == null) {
			swaps = new java.util.TreeMap<>();
			try {
				java.io.File file = file();
				if (file.isFile()) {
					for (String line : java.nio.file.Files.readAllLines(file.toPath())) {
						int tab = line.indexOf('\t');
						if (tab > 0) {
							swaps.put(name(line.substring(0, tab)), line.substring(tab + 1));
						}
					}
				}
			} catch (Exception e) {
				System.err.println("menu-swaps.txt not read: " + e);
			}
		}
		return swaps;
	}

	private static void save() {
		StringBuilder b = new StringBuilder();
		for (java.util.Map.Entry<String, String> e : swaps().entrySet()) {
			b.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
		}
		try {
			net.runelite.client.config.SettingsFile.write(file(), b.toString().getBytes("UTF-8"));
		} catch (Exception e) {
			System.err.println("menu-swaps.txt not written: " + e);
		}
		AcademySync.changed();
	}

	/** Moves entry i to the end of the menu, where it is the left click; the entries after it move up one. */
	public static void promote(int i) {
		int last = MiniMenu.size - 1;
		if (i < 0 || i >= last) {
			return;
		}
		JagString op = MiniMenu.ops[i], base = MiniMenu.opBases[i];
		short action = MiniMenu.actions[i];
		if (action == MiniMenu.UNKNOWN_1003) {
			// a component's ops 6-10: the same click as ops 1-5 (doAction), but a left click on 1003 opens the menu instead
			action = MiniMenu.UNKNOWN_9;
		}
		int cursor = MiniMenu.cursors[i], arg1 = MiniMenu.intArgs1[i], arg2 = MiniMenu.intArgs2[i];
		long key = MiniMenu.keys[i];
		for (int j = i; j < last; j++) {
			MiniMenu.ops[j] = MiniMenu.ops[j + 1];
			MiniMenu.opBases[j] = MiniMenu.opBases[j + 1];
			MiniMenu.actions[j] = MiniMenu.actions[j + 1];
			MiniMenu.cursors[j] = MiniMenu.cursors[j + 1];
			MiniMenu.intArgs1[j] = MiniMenu.intArgs1[j + 1];
			MiniMenu.intArgs2[j] = MiniMenu.intArgs2[j + 1];
			MiniMenu.keys[j] = MiniMenu.keys[j + 1];
		}
		MiniMenu.ops[last] = op;
		MiniMenu.opBases[last] = base;
		MiniMenu.actions[last] = action;
		MiniMenu.cursors[last] = cursor;
		MiniMenu.intArgs1[last] = arg1;
		MiniMenu.intArgs2[last] = arg2;
		MiniMenu.keys[last] = key;
	}

	/** Adds an entry of the client's own at the top, where it is the left click. */
	public static void addTop(String op, JagString base, short action) {
		if (MiniMenu.size >= MiniMenu.ops.length) {
			return;
		}
		int i = MiniMenu.size++;
		MiniMenu.ops[i] = JagString.of(op);
		MiniMenu.opBases[i] = base;
		MiniMenu.actions[i] = action;
		MiniMenu.cursors[i] = -1;
		MiniMenu.intArgs1[i] = 0;
		MiniMenu.intArgs2[i] = 0;
		MiniMenu.keys[i] = 0L;
	}

	/** Removes entry i; the entries after it move up one. */
	public static void remove(int i) {
		for (int j = i; j < MiniMenu.size - 1; j++) {
			MiniMenu.ops[j] = MiniMenu.ops[j + 1];
			MiniMenu.opBases[j] = MiniMenu.opBases[j + 1];
			MiniMenu.actions[j] = MiniMenu.actions[j + 1];
			MiniMenu.cursors[j] = MiniMenu.cursors[j + 1];
			MiniMenu.intArgs1[j] = MiniMenu.intArgs1[j + 1];
			MiniMenu.intArgs2[j] = MiniMenu.intArgs2[j + 1];
			MiniMenu.keys[j] = MiniMenu.keys[j + 1];
		}
		MiniMenu.size--;
	}

	private AcademyMenu() {
	}

	/** Pirate's Treasure's varp and its finished value (the server's PiratesTreasure). */
	private static final int PIRATES_TREASURE = 71, PIRATES_TREASURE_DONE = 4;

	/**
	 * Whether an NPC's cache option belongs on the menu: Pay-fare on the Port Sarim seamen (376-378) and the customs
	 * officers (380, 381) only once Pirate's Treasure is done, the only time the world sails with it.
	 */
	public static boolean npcOpShown(int npcId, JagString op) {
		if ((npcId >= 376 && npcId <= 378 || npcId == 380 || npcId == 381) && op.toString().equalsIgnoreCase("Pay-fare")) {
			return VarpDomain.varp[PIRATES_TREASURE] >= PIRATES_TREASURE_DONE;
		}
		return true;
	}

	/** The index of the player's own random event that can be dismissed (the server's OptionalEvents), and Dismiss's place. */
	static final int EVENT_VARP = 3987, DISMISS = 4;
	private static final JagString DISMISS_TEXT = JagString.of("Dismiss"), TALK_TEXT = JagString.of("Talk-to");

	/** An NPC's options, with Dismiss on the player's own random event where the world lets them be ignored, and Talk-to if it has no first option. */
	public static JagString[] npcOps(JagString[] ops, int npcIndex) {
		if (npcIndex == 0 || VarpDomain.varp[EVENT_VARP] != npcIndex || ops != null && ops[DISMISS] != null) return ops;
		JagString[] with = ops == null ? new JagString[5] : ops.clone();
		with[DISMISS] = DISMISS_TEXT;
		if (with[0] == null) with[0] = TALK_TEXT;
		return with;
	}

	/** The seed box's place in GearTiers.VARP (the server's Gear order) and the tier that adds a patch's Plant (SeedBoxPlanting.PLANT_TIER). */
	private static final int SEED_BOX_GEAR = 2, SEED_BOX_PLANT_TIER = 3;

	/**
	 * Whether a loc's cache option belongs on the menu: Plant, which the server's cache puts on every empty farming patch,
	 * only from the Grand seed box, which plants it from the box (the server's SeedBoxPlanting).
	 */
	public static boolean locOpShown(JagString op) {
		if (op.toString().equalsIgnoreCase("Plant")) {
			return (VarpDomain.varp[AcademyObjIcons.VARP] >>> (SEED_BOX_GEAR * AcademyObjIcons.BITS) & 7) >= SEED_BOX_PLANT_TIER;
		}
		return true;
	}
}
