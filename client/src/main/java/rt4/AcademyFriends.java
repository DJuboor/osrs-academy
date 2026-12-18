package rt4;

/**
 * academy: OSRS's Friends and Ignore lists on one tab. 530 gave each list a tab; the Ignore list's stone went to the
 * co-pilot (AcademySidePanel), which left no way to mute anyone. As OSRS has it, each list (550, 551) gets a face in its
 * title's right corner that switches to the other: the red face on the Friends list ("View Ignore List"), the yellow
 * one on the Ignore list ("View Friends List"). The click runs as a click on 746's own (hidden) tab button, so the
 * cache's tab script and the world see what 530 sent; the Friends stone stays lit while the Ignore list shows, and
 * opens whichever list was viewed last, as OSRS's does. A Share button beside Add Friend and Del Friend copies an invite
 * (the website's download page, or the world's own download links and config.json's invite_note) to the clipboard.
 */
public final class AcademyFriends {
	private static final int RESIZABLE = 746, FRIENDS = 550, IGNORE = 551, TITLE = 3;
	private static final int FRIENDS_TAB = 49, IGNORE_TAB = 50, TAB_SELECTED = 1030;
	private static final int RED_FACE = SpriteLoader.OSRS_BASE + 1800, YELLOW_FACE = SpriteLoader.OSRS_BASE + 1801;
	private static Component toIgnore, toFriends;
	/** The list the Friends stone opens: the one viewed last. */
	private static boolean viewIgnore;
	private static boolean lit; // the Friends stone's selected look is ours

	/** The client's zips on the agent layer this client reaches (config.json's copilot_url; ClientJar on the world). */
	static String downloads() {
		return GlobalJsonConfig.agentUrl() + "/api/client/download/";
	}
	/** The Friends list's bottom row: Add Friend's and Del Friend's buttons (layers their onLoad scripts fill) and labels. */
	private static final int ADD = 9, DEL = 10, ADD_LABEL = 4, DEL_LABEL = 5;
	/** Three buttons where 530 has two of 72 (x 15 and 103). */
	private static final int ADD_X = 5, DEL_X = 72, BUTTON_W = 64, SHARE_X = 139, SHARE_W = 46, ROW_Y = 226, ROW_H = 32;
	private static final int SHARE_FACE = 29050, STONE = 913; // OSRS's plain stone button, Add Friend's pieces
	private static Component share;

	/** What Share copies: the website's download page (config.json's site_url); without one, the two zips on the world's
	 *  own agent layer and the world's own note (config.json's invite_note) when it has one. */
	static String invite() {
		String note = GlobalJsonConfig.instance != null ? GlobalJsonConfig.instance.invite_note : null;
		return invite(GlobalJsonConfig.siteUrl(), GlobalJsonConfig.agentUrl(), note);
	}

	static String invite(String site, String agent, String note) {
		if (site != null) {
			return "Play " + GlobalJsonConfig.brand() + " with me: " + site + "/download";
		}
		return "Play " + GlobalJsonConfig.brand() + " with me:\n"
			+ "Windows: " + agent + "/api/client/download/windows\n"
			+ "Mac: " + agent + "/api/client/download/mac\n"
			+ (note != null && !note.isEmpty() ? note : "");
	}

	/** Called when an interface's components are decoded: the face joins the list's title. */
	public static void loaded(int id) {
		if (id != FRIENDS && id != IGNORE) {
			return;
		}
		Component[] old = InterfaceList.components[id];
		if (old == null || old.length <= TITLE || old[TITLE] == null) {
			return;
		}
		Component face = new Component();
		face.if3 = true;
		face.type = 5;
		face.id = id << 16 | old.length;
		face.overlayer = -1;
		face.spriteId = id == FRIENDS ? RED_FACE : YELLOW_FACE;
		face.baseX = face.x = 171;
		face.baseY = face.y = 1;
		face.baseWidth = face.width = 16;
		face.baseHeight = face.height = 16;
		face.ops = new JagString[] {JagString.of(id == FRIENDS ? "View Ignore List" : "View Friends List")};
		face.properties = new ServerActiveProperties(1 << 1, -1);
		boolean row = id == FRIENDS && old.length > DEL && old[ADD] != null && old[DEL] != null && old[ADD_LABEL] != null && old[DEL_LABEL] != null;
		Component[] all = java.util.Arrays.copyOf(old, old.length + (row ? 3 : 1));
		all[old.length] = face;
		if (row) { // Share beside Add Friend and Del Friend, the three in the row 530's two had
			place(old[ADD], ADD_X, BUTTON_W);
			place(old[ADD_LABEL], ADD_X, BUTTON_W);
			place(old[DEL], DEL_X, BUTTON_W);
			place(old[DEL_LABEL], DEL_X, BUTTON_W);
			share = part(id, all, old.length + 1, 5);
			share.spriteId = SHARE_FACE;
			share.ops = new JagString[] {JagString.of("Share")};
			share.properties = new ServerActiveProperties(1 << 1, -1);
			Component label = part(id, all, old.length + 2, 4);
			label.text = JagString.of("Share");
			label.font = old[ADD_LABEL].font;
			label.color = old[ADD_LABEL].color;
			label.halign = old[ADD_LABEL].halign;
			label.valign = old[ADD_LABEL].valign;
			label.shadowed = old[ADD_LABEL].shadowed;
		}
		InterfaceList.components[id] = all;
		Component title = old[TITLE]; // centred in what the face leaves, as OSRS's
		title.baseX = title.x = 0;
		title.baseWidth = title.width = 170;
		if (id == FRIENDS) {
			toIgnore = face;
		} else {
			toFriends = face;
		}
	}

	private static void place(Component c, int x, int w) {
		c.baseX = c.x = x;
		c.baseWidth = c.width = w;
	}

	private static Component part(int id, Component[] all, int index, int type) {
		Component c = new Component();
		c.if3 = true;
		c.type = type;
		c.id = id << 16 | index;
		c.overlayer = -1;
		c.baseX = c.x = SHARE_X;
		c.baseY = c.y = ROW_Y;
		c.baseWidth = c.width = SHARE_W;
		c.baseHeight = c.height = ROW_H;
		all[index] = c;
		return c;
	}

	/** Share's click copies the invite here and says so in chat; the world never hears of it. */
	public static boolean doAction(int i) {
		if (share == null || MiniMenu.intArgs2[i] != share.id) {
			return false;
		}
		String said;
		try {
			java.awt.datatransfer.StringSelection text = new java.awt.datatransfer.StringSelection(invite());
			java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(text, text);
			said = "Invite copied: paste it to a friend. It has the Windows and Mac downloads.";
		} catch (Exception e) {
			said = "Could not copy the invite: " + e.getMessage();
		}
		Chat.add(JagString.EMPTY, 0, JagString.of(said));
		return true;
	}

	/** A menu row is about to run: a face's click, or the Friends stone's, goes as the click of the list's own tab button. */
	public static void retarget(int i) {
		int target = MiniMenu.intArgs2[i];
		if (toIgnore != null && target == toIgnore.id) {
			viewIgnore = true;
		} else if (toFriends != null && target == toFriends.id) {
			viewIgnore = false;
		} else if (target != (RESIZABLE << 16 | FRIENDS_TAB)) {
			return;
		}
		MiniMenu.intArgs2[i] = tabButton(RESIZABLE << 16 | FRIENDS_TAB);
	}

	/** The tab button a click on this one goes to: the Friends stone stands for the list viewed last. */
	static int tabButton(int button) {
		return button == (RESIZABLE << 16 | FRIENDS_TAB) && viewIgnore && AcademyCopilot.on() ? RESIZABLE << 16 | IGNORE_TAB : button;
	}

	private static final int HINT = 8; // the list's own text over its rows
	private static final String EMPTY = "You may ignore users by using the button below, or by right-clicking on a message from them and selecting to add them to your ignore list.";

	/** The tutorial's flashing tab stone (varbit 3756), and its value for the Ignore list's (Brother Brace's step). */
	private static final int FLASH = 3756, FLASH_IGNORE = 10, FADED = 200;

	/** Every frame, before the co-pilot tab's state: the Friends stone is lit while the Ignore list shows; an empty Ignore list says how to fill it, as OSRS's does. */
	public static void update() {
		if (share != null) { // Share's face, made again if the sprite cache has let it go
			AcademyOsrsUi.face(SHARE_FACE, SHARE_W, ROW_H, s -> AcademyOsrsUi.stoneButton(s, STONE, -1));
		}
		if (toIgnore != null) { // the Ignore list's stone is the co-pilot's: where the tutorial flashes it, the face that opens the list flashes
			int alpha = VarpDomain.getVarbit(FLASH) == FLASH_IGNORE && client.loop % 20 >= 10 ? FADED : 0;
			if (toIgnore.alpha != alpha) {
				toIgnore.alpha = alpha;
				InterfaceList.redraw(toIgnore);
			}
		}
		Component[] ignore = InterfaceList.components[IGNORE];
		if (ignore != null && ignore.length > HINT && ignore[HINT] != null && ignore[HINT].type == 4) {
			Component hint = ignore[HINT];
			boolean ours = hint.text != null && EMPTY.equals(hint.text.toString());
			if (IgnoreList.size == 0 && FriendsList.state == 2 && (hint.text == null || hint.text.length() == 0)) {
				hint.text = JagString.of(EMPTY);
				hint.halign = 1;
				hint.valign = 0;
				InterfaceList.redraw(hint);
			} else if (ours && IgnoreList.size > 0) {
				hint.text = JagString.of("");
				InterfaceList.redraw(hint);
			}
		}
		Component[] top = InterfaceList.topLevelInterface == RESIZABLE ? InterfaceList.components[RESIZABLE] : null;
		if (top == null || top.length <= IGNORE_TAB || AcademyCopilot.active || !AcademyCopilot.on()) { // off, the Ignore list has its own stone
			return;
		}
		Component friends = top[FRIENDS_TAB];
		if (top[IGNORE_TAB].spriteId == TAB_SELECTED) {
			if (friends.spriteId != TAB_SELECTED) {
				friends.spriteId = TAB_SELECTED;
				lit = true;
				InterfaceList.redraw(friends);
			}
		} else if (lit) {
			lit = false;
			if (!viewIgnore) { // the tab script lit it itself when the face went back to the Friends list
				return;
			}
			friends.spriteId = -1;
			InterfaceList.redraw(friends);
		}
	}

	private AcademyFriends() {
	}
}
