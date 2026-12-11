package rt4;

/**
 * academy: 2009's summoning orb options on 530's orb (747), which has none. With a world that handles them (the server's
 * content.summoning.SummoningOrb sets VARP_STATE's HANDLED bit):
 *  - the frame (747:1) carries Follower Details, Call Follower, Dismiss, Take BoB, Renew Familiar, Select left-click
 *    option and, while the owner fights with a combat familiar, Attack (ops 1-7, in the world's FrameOp order); with a
 *    combat familiar and no fight, Attack is the frame's target verb, so a click then picks the NPC or player;
 *  - the layer (747:0, the orb's whole rectangle) carries the familiar's special as the Summoning tab (662) shows it:
 *    the tab's visible special button is copied, its name, "Cast" and target kinds. A special with no target is op 1;
 *    a targeted one is the target verb (the cursor picks the NPC, player, item or object), or op 2 on the owner's
 *    opponent while fighting when it targets NPCs or players (2009's orb cast on the current target).
 * VARP_LEFT_CLICK (the world's "Select left-click option") moves its entry to the left click (menu, after the sort).
 */
public final class AcademySummoningOrb {
	private static final int ORB = 747, TAB = 662, LAYER = 0, FRAME = 1;
	static final int VARP_STATE = 3498, VARP_LEFT_CLICK = 3499;
	static final int HANDLED = 1, FOLLOWER = 2, FAMILIAR = 4, COMBAT = 8, BOB = 16, FIGHTING = 32;
	/** Target kinds (ServerActiveProperties.getTargetMask): NPCs and players, the ones a fight's opponent can be. */
	private static final int TARGET_COMBAT = 2 | 8, TARGET_SHIFT = 11;
	/** The tab's special buttons run this script on load (its name, description and scroll). */
	private static final int SPECIAL_SCRIPT = 774;
	/** The familiar's pouch: the tab's scripts pick the special to show by it. */
	private static final int VARP_POUCH = 448;

	private static final JagString DETAILS = JagString.of("Follower Details"), CALL = JagString.of("Call Follower"), DISMISS = JagString.of("Dismiss"),
		TAKE_BOB = JagString.of("Take BoB"), RENEW = JagString.of("Renew Familiar"), SELECT = JagString.of("Select left-click option"),
		ATTACK = JagString.of("Attack"), CAST = JagString.of("Cast"), SPECIAL = JagString.of("Special Move");
	/** The left-click choices, in the world's Choice order: the op text and the component carrying it. */
	private static final String[] CHOICES = {"Follower Details", "Cast", "Attack", "Call Follower", "Dismiss", "Take BoB", "Renew Familiar"};
	private static final int[] CHOICE_PART = {FRAME, LAYER, FRAME, FRAME, FRAME, FRAME, FRAME};

	private static int lastState = -1;
	private static Component lastSpecial;
	private static int lastSpecialEvents;
	private static int scriptsState = -1, scriptsPouch = -1;

	/** Every frame, before the interfaces draw: the orb's options from the state and the tab's special. */
	public static void update() {
		Component[] orb = InterfaceList.components[ORB];
		if (orb == null || orb.length <= FRAME || orb[LAYER] == null || orb[FRAME] == null) {
			return;
		}
		int state = VarpDomain.varp[VARP_STATE];
		Component special = null;
		if ((state & FAMILIAR) != 0) {
			special = special();
			int pouch = VarpDomain.varp[VARP_POUCH];
			if (special == null && (state != scriptsState || pouch != scriptsPouch)) {
				scriptsState = state;
				scriptsPouch = pouch;
				runTabScripts();
				special = special();
			}
		}
		int specialEvents = special == null ? 0 : InterfaceList.getServerActiveProperties(special).events;
		if (state == lastState && special == lastSpecial && specialEvents == lastSpecialEvents) {
			return;
		}
		lastState = state;
		lastSpecial = special;
		lastSpecialEvents = specialEvents;
		frame(orb[FRAME], state);
		layer(orb[LAYER], state, special, specialEvents);
	}

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id == ORB || id == TAB) {
			lastState = -1;
			scriptsState = -1;
		}
	}

	/**
	 * The tab shows a familiar's special from its own scripts, and a tab not looked at yet runs none (after a login, or
	 * with another tab open at the summon): run them here, so the orb has the special without the tab being opened.
	 */
	static void runTabScripts() {
		Component[] tab = InterfaceList.components[TAB];
		if (tab == null) {
			return;
		}
		for (Component c : tab) {
			if (c == null) {
				continue;
			}
			for (Object[] script : new Object[][] {c.onLoad, c.onVarpTransmit, c.onInvTransmit}) {
				if (script != null) {
					HookRequest request = new HookRequest();
					request.arguments = script;
					request.source = c;
					ScriptRunner.run(2000000, request);
				}
			}
		}
	}

	private static void frame(Component frame, int state) {
		frame.optionBase = JagString.EMPTY;
		frame.optionCircumfix = JagString.EMPTY;
		if ((state & HANDLED) == 0) {
			frame.ops = null;
			frame.properties = new ServerActiveProperties(0, -1);
			return;
		}
		boolean follower = (state & FOLLOWER) != 0, familiar = (state & FAMILIAR) != 0, combat = (state & COMBAT) != 0, fighting = (state & FIGHTING) != 0;
		JagString[] ops = {DETAILS, follower ? CALL : null, follower ? DISMISS : null, (state & BOB) != 0 ? TAKE_BOB : null, familiar ? RENEW : null, SELECT, combat && fighting ? ATTACK : null};
		int events = 0;
		for (int i = 0; i < ops.length; i++) {
			if (ops[i] != null) {
				events |= 1 << (i + 1);
			}
		}
		if (combat && !fighting) {
			events |= TARGET_COMBAT << TARGET_SHIFT;
			frame.optionCircumfix = ATTACK;
		}
		frame.ops = ops;
		frame.properties = new ServerActiveProperties(events, -1);
		InterfaceList.redraw(frame);
	}

	private static void layer(Component layer, int state, Component special, int specialEvents) {
		layer.ops = null;
		layer.optionCircumfix = JagString.EMPTY;
		layer.properties = new ServerActiveProperties(0, -1);
		if ((state & HANDLED) == 0 || (state & FAMILIAR) == 0) {
			return;
		}
		if (special == null) { // the tab not read yet: a plain Cast, the world casts without a target
			layer.optionBase = SPECIAL;
			layer.ops = new JagString[] {CAST};
			layer.properties = new ServerActiveProperties(1 << 1, -1);
			return;
		}
		layer.optionBase = special.optionBase == null || special.optionBase.trim().length() == 0 ? SPECIAL : special.optionBase;
		int mask = ServerActiveProperties.getTargetMask(specialEvents);
		if (mask == 0) {
			layer.ops = new JagString[] {CAST};
			layer.properties = new ServerActiveProperties(1 << 1, -1);
		} else if ((mask & TARGET_COMBAT) != 0 && (state & FIGHTING) != 0) {
			layer.ops = new JagString[] {null, CAST};
			layer.properties = new ServerActiveProperties(1 << 2, -1);
		} else {
			layer.optionCircumfix = special.optionCircumfix == null || special.optionCircumfix.trim().length() == 0 ? CAST : special.optionCircumfix;
			layer.targetCursor = special.targetCursor;
			layer.defaultTargetCursor = special.defaultTargetCursor;
			layer.properties = new ServerActiveProperties(mask << TARGET_SHIFT, InterfaceList.getServerActiveProperties(special).targetParam);
		}
		InterfaceList.redraw(layer);
	}

	/** The Summoning tab's special button now shown: one run by the special script, it and its layers not hidden. */
	static Component special() {
		Component[] tab = InterfaceList.components[TAB];
		if (tab == null) {
			return null;
		}
		for (Component c : tab) {
			if (c == null || c.onLoad == null || c.onLoad.length == 0 || !Integer.valueOf(SPECIAL_SCRIPT).equals(c.onLoad[0])) {
				continue;
			}
			if (shown(tab, c)) {
				return c;
			}
		}
		return null;
	}

	private static boolean shown(Component[] tab, Component c) {
		for (int depth = 0; c != null && depth < 32; depth++) {
			if (c.hidden) {
				return false;
			}
			if (c.overlayer == -1 || c.overlayer >> 16 != TAB) {
				return true;
			}
			int child = c.overlayer & 0xFFFF;
			c = child < tab.length ? tab[child] : null;
		}
		return true;
	}

	/** After the menu's sort (AcademyMenu.apply): with the orb under the cursor, the chosen option is the left click. */
	public static void menu() {
		if (Cs1ScriptRunner.isMenuOpen || MiniMenu.size < 2 || (VarpDomain.varp[VARP_STATE] & HANDLED) == 0) {
			return;
		}
		int top = MiniMenu.size - 1;
		if (MiniMenu.intArgs2[top] >> 16 != ORB) {
			return;
		}
		int choice = VarpDomain.varp[VARP_LEFT_CLICK];
		if (choice < 0 || choice >= CHOICES.length) {
			return;
		}
		int id = ORB << 16 | CHOICE_PART[choice];
		for (int i = top; i >= 0; i--) {
			if (MiniMenu.intArgs2[i] == id && MiniMenu.ops[i] != null && MiniMenu.ops[i].toString().equals(CHOICES[choice])) {
				AcademyMenu.promote(i);
				return;
			}
		}
	}

	private AcademySummoningOrb() {
	}
}
