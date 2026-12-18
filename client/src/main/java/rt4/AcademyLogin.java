package rt4;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * academy: the OSRS-style login in place of 530's title scroll (Log In / Create Account / World / SD / HD / Options / Quit),
 * which never loads. One box, as OSRS's, in these states:
 * - Welcome ("Welcome to RuneScape": New User / Existing User), a fresh install's first screen;
 * - Existing User (name, password, OSRS's round "Remember me" tick, "New here? Create an account.");
 * - the two-factor code, where the account has it on: asked once the password was right, and once a computer (the world's
 *   token for this one is kept with the accounts, AcademyAccounts.computer, Remember me or not);
 * - Create (name, password, confirm) on 530's own register calls (CreateManager), with the world's suggestions,
 *   clickable, when a name is taken; a made account logs straight in;
 * - Welcome back: one click for the last account this computer remembers, its arrow opening 530's right-click menu
 *   with the others ("Play as <name> ×", "Add account"), and "Not you?" under it;
 * - the confirm the × opens, which says plainly that the account itself is not deleted;
 * - the account's characters (another remembered account picked from the menu): its characters on every world with
 *   their world, combat and total level (AcademyCharacters); a click hops to the character's world and logs it in with the
 *   account's token; New character makes one on a chosen world; deleting is the website's account page, linked. Welcome
 *   back's own dropdown chooses among its account's characters.
 * "Remember me" keeps a per-device token from the world (AcademyLoginToken), never the password; the accounts are kept
 * per world address in title/accounts.json (AcademyAccounts). Worlds are the World Hopper's, graphics and audio the in-game
 * settings'. Login goes through LoginManager.startLogin.
 * At the bottom left, OSRS's "World N / Click to switch" opens its world select (AcademyWorldSelect); picking a world
 * sets the world the login goes to. With a remembered account, a line under the box says what the account's AIs are
 * doing (AcademyAgents: "Your AI is playing Kestrel on Quest (world 8)"); when an AI plays the character about to log in
 * on another world, the selector moves to that world once (logging in there takes over as co-pilot), and a world the
 * player picks instead gets "Go to world N". At the bottom right, the same button opens the Discord (GlobalJsonConfig.discordUrl).
 * The title art in title/ is optional: without it the box and
 * buttons are drawn plain on black.
 *
 * The screen is drawn at the 2004 title's size (766x503) into an offscreen frame, flames and all, and that frame
 * is scaled to cover the canvas, so the art, the torches and the box stay together at any window size. Clicks are
 * mapped back through the same transform.
 */
public final class AcademyLogin {
	private static final int W = 766, H = 503;
	private static final int YELLOW = 0xffff00, WHITE = 0xffffff, X_RED = 0xff3030, MENU = 0x5d5447;
	private static final int BOX_X = 203, BOX_Y = 170, CX = W / 2, LEFT_X = 303, RIGHT_X = 463, FIELD_X = 298;
	private static final int BOX_W = 360, BOX_H = 200, BUTTON_W = 147, BUTTON_H = 41; // the plain box and buttons, without the art
	private static final int PLAY_W = 300, PLAY_H = 56, ARROW_W = 32; // Welcome back's button and its dropdown end
	// rows from the box's top (the mockups' geometry: /private/tmp/claude-501/login-design)
	private static final int BTN_Y = 148, WELCOME_BTN_Y = 120, LINK_Y = 182, USER_Y = 76, PASS_Y = 94, TICK_Y = 104;
	private static final int CREATE_Y = 66, CREATE_ROW = 17, HINT_Y = 118, PLAY_Y = 96, NOT_YOU_Y = 152, MENU_Y = 124;
	private static final String TICK_LABEL = "Remember me", NOT_YOU = "Not you?";
	private static final String NAME_RULE = "Names: 1-12 letters, numbers and spaces.";
	/** The longest password: the world's core.net.registry.AccountRegister.PASSWORD_MAX (what the login's block carries). */
	static final int PASSWORD_MAX = 50;
	private static final int STARS = 16; // the most stars a password is drawn as: 20 and the caret ran past the box

	/** The box's state (tc login sets it to WELCOME, then clicks Existing User). */
	static final int WELCOME = 0, FORM = 1, CREATE = 2, BACK = 3, CONFIRM = 4, CHARS = 5, NEWCHAR = 6, ADDCHAR = 7, CODE = 8;
	// the account's characters (AcademyCharacters): their rows, a page of them at a time
	private static final String SITE_LINK_A = "Manage or delete characters ", SITE_LINK_B = "on the website.";
	private static final int PAGE_X = 160;
	// the character list: an inset panel of rows as the world switcher draws its
	// list, a character a row with its combat and total by the game's icons and its worlds as chips, the main one first
	static final int LIST_TOP = 54, LIST_W = 336, ROW_H = 18, CHAR_ROWS = 4;
	static final int COL_NAME = 8, COL_CB = 190, COL_TOTAL = 256;
	// the account that owns the list, and how its characters log in
	static final String EXPLAIN_A = "Log in with this account's name and password", EXPLAIN_B = "to play any of these characters.";
	static final String NO_NEW_PASSWORD = "Uses this account's password; no new password needed.";
	private static final String ADD_LINK_A = "Have one already? ", ADD_LINK_B = "Add a character.";
	private static final int SITE_Y = 196;
	private static String charsAccount, charsToken; // the remembered account the list is for, and its token
	private static int charsPage, worldPick;
	private static String pendingName, charLogin, charName; // a character waiting for its world's hop, the account a character login is for, and its name
	private static int pendingWorld;
	static int screen = WELCOME;
	private static int cancelTo = WELCOME; // where Existing User's and Create's Cancel go

	private static boolean loaded;
	private static SoftwareSprite bg, logo, box, button, frame, play, tickOn, tickOff, arrow, combatIcon, totalIcon;
	private static AcademyAccounts accounts;
	private static final StringBuilder user = new StringBuilder(), pass = new StringBuilder(), confirm = new StringBuilder();
	private static final StringBuilder code = new StringBuilder(); // CODE's field; the password it goes with stays in [pass]
	private static boolean codeByGame; // the code was asked by the game login, not the sign-in
	private static int field = 0; // FORM: 0 name, 1 password; CREATE: 0 name, 1 password, 2 confirm
	private static long handledClick = -1L;
	private static String status = "";
	private static String[] suggestions = new String[0];
	private static boolean creating; // a register call is out (CreateManager)
	private static String removing; // CONFIRM's account
	private static AcademyAccountMenu menu;
	private static String tokenLogin, passwordLogin; // the account a login in flight is for, by how it logs in
	// the login a client update interrupted (AcademyUpdate.handoff: a session the world dropped, a login it refused), picked
	// up by the client the update started: tried again, with a growing wait, while the world restarts
	private static AcademyRelaunch.Handoff resume;
	private static boolean resumeRead;
	private static long resumeAt, resumeUntil;
	private static int resumeTries;
	private static final long RESUME_MS = 5 * 60_000L;
	private static boolean loginRemember;
	private static int dx, dy, dw = W, dh = H; // where the scenery frame landed on the canvas last draw
	private static int ox, oy; // where the native-size UI (logo, box, text) sits on the canvas
	// academy: the phone's "World N / Tap to switch" at the bottom left, as OSRS's phone app's login has it: it opens the
	// phone's world switcher (AcademyPhoneWorlds)
	private static final int WORLD_X = 14, WORLD_W = 110, WORLD_H = 38;

	private static void init() {
		if (loaded) {
			return;
		}
		loaded = true;
		bg = load("title/titlebg.png");
		logo = load("title/logo.png");
		box = load("title/titlebox.png");
		button = load("title/titlebutton.png");
		tickOn = resource("/academy/login/tick-on.png");
		tickOff = resource("/academy/login/tick-off.png");
		arrow = resource("/academy/login/arrow.png");
		combatIcon = resource("/academy/login/combat.png"); // the quest tab's own icons (sprites/academy/questtab): crossed swords, the stats bars
		totalIcon = resource("/academy/login/total.png");
		play = button == null ? null : wideButton(PLAY_W, PLAY_H);
		frame = new SoftwareSprite(W, H);
		accounts = AcademyAccounts.load(AcademyAccounts.dir(), world());
		home();
	}

	/** The account this computer last played with Remember me here (its token logs in its characters), or null. */
	public static AcademyAccounts.Account remembered() {
		synchronized (AcademyLogin.class) {
			List<AcademyAccounts.Account> one = accounts == null ? null : accounts.oneClick(world());
			return one == null || one.isEmpty() ? null : one.get(0);
		}
	}

	/** The character Welcome back shows and plays, and the World Hopper's tab plays (character first,
	 *  then the world): the remembered account's chosen one, else its own name; null with no account remembered. */
	public static String selected() {
		AcademyAccounts.Account a = remembered();
		return a == null ? null : a.character != null ? a.character : AcademyAccounts.key(a.name);
	}

	/** The world [selected] was last played or chosen on; 0 when none is known. */
	public static int selectedWorld() {
		AcademyAccounts.Account a = remembered();
		return a == null ? 0 : a.world;
	}

	/** Chooses [character] (a name the world keys) for the remembered account, last on world [id] (0 keeps the world). */
	public static void select(String character, int id) {
		synchronized (AcademyLogin.class) {
			AcademyAccounts.Account a = accounts == null ? null : accounts.oneClick(world()).stream().findFirst().orElse(null);
			if (a == null) {
				return;
			}
			accounts.setCharacter(world(), a.name, character, id);
			save();
		}
	}

	/** The world's address the accounts are kept under: the login server and the world, as a hop leaves them. */
	static String world() {
		return client.hostname + ":" + AcademyHop.currentWorld();
	}

	private static List<AcademyHop.HopWorld> learnedFrom;

	/** A world list read since: the worlds that take the same logins keep one list of accounts (AcademyAccounts.group). */
	private static void learnGroup() {
		List<AcademyHop.HopWorld> list = AcademyHop.worlds();
		if (list == learnedFrom) {
			return;
		}
		learnedFrom = list;
		List<String> group = new java.util.ArrayList<>();
		for (int id : AcademyHop.loginGroup(list)) {
			group.add(client.hostname + ":" + id);
		}
		boolean changed;
		synchronized (AcademyLogin.class) {
			changed = accounts.group(group);
			if (changed) {
				save();
			}
		}
		if (changed && screen == WELCOME) {
			home();
		}
	}

	/** The screen to start from: the last account in one click, else its name in the form, else the Welcome box. */
	private static void home() {
		menu = null;
		if (!accounts.oneClick(world()).isEmpty()) {
			screen = BACK;
			return;
		}
		List<AcademyAccounts.Account> all = accounts.all(world());
		if (all.isEmpty()) {
			screen = WELCOME;
		} else {
			openForm(all.get(0).name, WELCOME);
		}
	}

	private static void openForm(String name, int back) {
		user.setLength(0);
		user.append(name);
		pass.setLength(0);
		field = name.isEmpty() ? 0 : 1;
		screen = FORM;
		cancelTo = back;
	}

	private static void openCreate(int back) {
		user.setLength(0);
		pass.setLength(0);
		confirm.setLength(0);
		suggestions = new String[0];
		field = 0;
		screen = CREATE;
		cancelTo = back;
	}

	private static SoftwareSprite load(String path) {
		try {
			java.awt.image.BufferedImage img = AcademyBundled.image(path);
			return img != null ? sprite(img) : null;
		} catch (Exception e) {
			System.err.println("academy login: " + path + ": " + e);
			return null;
		}
	}

	/** One of the jar's own images: what a friend's client, which updates only its jar, needs to draw the box. */
	static SoftwareSprite resource(String path) {
		try (InputStream in = AcademyLogin.class.getResourceAsStream(path)) {
			return in == null ? null : sprite(ImageIO.read(in));
		} catch (Exception e) {
			System.err.println("academy login: " + path + ": " + e);
			return null;
		}
	}

	private static SoftwareSprite sprite(BufferedImage img) {
		SoftwareSprite s = new SoftwareSprite(img.getWidth(), img.getHeight());
		img.getRGB(0, 0, img.getWidth(), img.getHeight(), s.pixels, 0, img.getWidth());
		for (int i = 0; i < s.pixels.length; i++) {
			int p = s.pixels[i];
			s.pixels[i] = (p >>> 24) < 128 ? 0 : Math.max(p & 0xffffff, 1);
		}
		return s;
	}

	/** [src] stretched to w x h by 9-slice: the corners kept, the edges and middle tiled. */
	static int[] nine(int[] src, int sw, int sh, int w, int h, int e) {
		int[] out = new int[w * h];
		int mw = sw - 2 * e, mh = sh - 2 * e;
		for (int y = 0; y < h; y++) {
			int sy = y < e ? y : y >= h - e ? sh - (h - y) : e + (y - e) % mh;
			for (int x = 0; x < w; x++) {
				int sx = x < e ? x : x >= w - e ? sw - (w - x) : e + (x - e) % mw;
				out[x + y * w] = src[sx + sy * sw];
			}
		}
		return out;
	}

	/**
	 * The title button at any size: its border 9-sliced, its face cut from the login box's stone and toned to the
	 * button's own (each colour's mean and spread), so a wide button keeps the stone's grain without tiling seams.
	 */
	private static SoftwareSprite wideButton(int w, int h) {
		SoftwareSprite out = new SoftwareSprite(w, h);
		System.arraycopy(nine(button.pixels, button.width, button.height, w, h, 5), 0, out.pixels, 0, w * h);
		if (box == null || box.width < w + 20 || box.height < h + 20) {
			return out;
		}
		double[][] src = stats(button.pixels, button.width, 6, 6, button.width - 12, button.height - 12);
		double[][] stone = stats(box.pixels, box.width, 30, 30, w - 10, h - 10);
		for (int y = 0; y < h - 10; y++) {
			for (int x = 0; x < w - 10; x++) {
				int p = box.pixels[30 + x + (30 + y) * box.width], rgb = 0;
				for (int c = 0; c < 3; c++) {
					int v = (p >> (16 - 8 * c)) & 0xff;
					double k = stone[1][c] == 0 ? 1 : src[1][c] / stone[1][c];
					rgb |= Math.max(0, Math.min(255, (int) ((v - stone[0][c]) * k + src[0][c]))) << (16 - 8 * c);
				}
				out.pixels[5 + x + (5 + y) * w] = Math.max(rgb, 1);
			}
		}
		return out;
	}

	/** Each colour's mean and standard deviation over a region. */
	private static double[][] stats(int[] px, int stride, int x0, int y0, int w, int h) {
		double[] sum = new double[3], sq = new double[3];
		for (int y = y0; y < y0 + h; y++) {
			for (int x = x0; x < x0 + w; x++) {
				int p = px[x + y * stride];
				for (int c = 0; c < 3; c++) {
					int v = (p >> (16 - 8 * c)) & 0xff;
					sum[c] += v;
					sq[c] += v * v;
				}
			}
		}
		double n = (double) w * h;
		double[][] out = new double[2][3];
		for (int c = 0; c < 3; c++) {
			out[0][c] = sum[c] / n;
			out[1][c] = Math.sqrt(Math.max(0, sq[c] / n - out[0][c] * out[0][c]));
		}
		return out;
	}

	private static JagString text(String s) {
		return JagString.of(s); // not parse(): parse treats bytes 40-45 ('(' to '-', '*' among them) as escapes
	}

	private static int width(String s, Font f) {
		return f.getStringWidth(text(s));
	}

	/** Every client update loop in the login state, after the client drained the keyboard: input lives here. */
	public static void update() {
		if (GlRenderer.enabled) {
			leaveHd();
		}
		init();
		learnGroup();
		if (screen == BACK && accounts.oneClick(world()).isEmpty()) { // a hop to a world this computer has no token for
			home();
		}
		if (screen == BACK) {
			charactersOf(accounts.oneClick(world()).get(0)); // the dropdown's characters, asked for once
		}
		handleCreateReply();
		handleSignIn();
		handleCharacters();
		handleResume();
		handleRejoin();
		handleAi();
		if (AcademyFleet.onTitle()) { // the Fleet view covers the box: its keys and clicks
			AcademyFleet.titleInput();
		} else {
			handleKeys();
			handleClick();
		}
	}

	/** The login a client update interrupted goes on by itself, if this computer holds the account's token (Remember me). */
	private static void handleResume() {
		if (!resumeRead) {
			resumeRead = true;
			AcademyRelaunch.Handoff h = AcademyUpdate.handoff;
			if (h != null && h.resumes()) {
				resume = h;
				resumeUntil = System.currentTimeMillis() + RESUME_MS;
			}
		}
		long now = System.currentTimeMillis();
		if (resume == null || busy() || LoginManager.step != 0 || AcademyHop.hopping() || now < resumeAt) {
			return;
		}
		AcademyAccounts.Account a = accounts.find(world(), resume.account);
		if (a == null || a.token == null || now > resumeUntil) {
			resume = null; // no token here (Remember me was off), or the world stayed away: the title screen, as a start leaves it
			return;
		}
		resumeAt = now + Math.min(15_000L, 2_000L << Math.min(resumeTries++, 3)); // the next try, if this one is refused: 2, 4, 8, 15 s
		playAs(a, resume.character, resume.world);
	}

	/** The login a ship's restart interrupted goes on by itself (AcademyRejoin): the one this client already holds, as a hop's. */
	private static void handleRejoin() {
		long now = System.currentTimeMillis();
		switch (AcademyRejoin.tick(now, busy() || resume != null || LoginManager.step != 0 || AcademyHop.hopping(), AcademyUpdate.staged(), AcademyHop.currentWorld())) {
			case TRY:
				AcademyHop.checked(() -> {
					if (AcademyRejoin.on()) { // not cancelled while its new game files loaded
						tokenLogin = passwordLogin = charLogin = null;
						LoginManager.startLogin(Player.usernameInput, Player.password, 16);
					}
				}, true);
				break;
			case GIVE_UP:
				status = AcademyRejoin.GAVE_UP;
				break;
			default:
				break;
		}
		if (AcademyRejoin.on()) {
			status = AcademyRejoin.LINE;
		}
	}

	/** Back on the title screen: a session the update timer ran out under rejoins by itself, if this client still holds its login. */
	private static void rejoinAfterUpdate() {
		if (!AcademyRejoin.updateEnded(Player.rebootTimer) || Player.usernameInput == null) {
			return;
		}
		if (loginGivenBack) {
			status = AcademyRejoin.NO_LOGIN;
			return;
		}
		AcademyRejoin.start(AcademyHop.currentWorld(), System.currentTimeMillis());
		status = AcademyRejoin.LINE;
		AcademyUpdate.dropped(playing()); // a client update staged for this ship relaunches and logs back in itself (handleResume)
	}

	private static boolean loginGivenBack; // the session's login was a sign-in's one-time token, given back once in (Remember me off)

	/** A sign-in, a create or a character's hop is under way: no time for a client update to start (AcademyUpdate.tick). */
	static boolean busy() {
		return signingIn || creating || pendingName != null;
	}

	/**
	 * The login the game is in with, for a client update's relaunch to pick up: the remembered account, the character's
	 * name, the world's id; null when this computer holds no token (the title screen is where the relaunch ends then).
	 */
	static String[] playing() {
		AcademyAccounts.Account a = remembered();
		JagString name = Player.usernameInput;
		return a == null || a.token == null || name == null ? null
			: new String[]{a.name, AcademyAccounts.key(name.toString()), String.valueOf(AcademyHop.currentWorld())};
	}

	/** A character just made is played; a character waiting for its world's hop logs in once the hop is done. */
	private static void handleCharacters() {
		AcademyCharacters.Char made = AcademyCharacters.made;
		if (made != null) {
			AcademyCharacters.made = null;
			playChar(made);
		}
		if (pendingName != null && !AcademyHop.hopping()) {
			String name = pendingName;
			pendingName = null;
			if (AcademyHop.currentWorld() == pendingWorld && LoginManager.step == 0) {
				charLogin = charsAccount;
				charName = name;
				tokenLogin = passwordLogin = null;
				status = "Connecting to server...";
				startLogin(name, charsToken);
			}
		}
	}

	/**
	 * The dropdown's pick: the remembered account [shownName] goes first and its characters show, as the Characters list
	 * and the World Hopper's tab show them (one list of accounts, one of characters); without a token, its password.
	 */
	private static void pickAccount(String shownName) {
		AcademyAccounts.Account a = accounts.find(world(), shownName);
		if (a == null || a.token == null) {
			openForm(shownName, BACK);
			return;
		}
		synchronized (AcademyLogin.class) {
			accounts.played(world(), a.name, System.currentTimeMillis());
			save();
		}
		openChars(a);
	}

	/**
	 * [account]'s characters came ([chars]): a remembered login that is one of them (joined to this account) is no longer
	 * an account of its own here, so the dropdown and the lists agree; its token is given back. From any thread.
	 */
	static void forgetJoined(String account, List<AcademyCharacters.Char> chars) {
		List<String> revoked = new java.util.ArrayList<>();
		synchronized (AcademyLogin.class) {
			if (accounts == null) {
				return;
			}
			String me = AcademyAccounts.key(account);
			for (AcademyAccounts.Account a : new java.util.ArrayList<>(accounts.all(world()))) {
				String k = AcademyAccounts.key(a.name);
				if (k.equals(me)) {
					continue;
				}
				for (AcademyCharacters.Char c : chars) {
					if (c.name.equals(k)) {
						String token = accounts.remove(world(), a.name);
						if (token != null) {
							revoked.add(k + "\0" + token);
						}
						break;
					}
				}
			}
			save();
		}
		for (String r : revoked) {
			AcademyLoginToken.revokeLater(GlobalJsonConfig.agentUrl(), r.substring(0, r.indexOf('\0')), r.substring(r.indexOf('\0') + 1));
		}
	}

	/** [a]'s characters as loaded for it (asked for once, the first time it is shown); none before they come. */
	private static List<AcademyCharacters.Group> charactersOf(AcademyAccounts.Account a) {
		if (a.token == null) {
			return java.util.Collections.emptyList();
		}
		if (!AcademyAccounts.key(a.name).equals(AcademyCharacters.account) && !AcademyCharacters.busy && !AcademyAccounts.key(a.name).equals(askedFor)) {
			askedFor = AcademyAccounts.key(a.name);
			charsAccount = a.name;
			charsToken = a.token;
			AcademyCharacters.load(GlobalJsonConfig.agentUrl(), AcademyAccounts.key(a.name), a.token);
		}
		return AcademyAccounts.key(a.name).equals(AcademyCharacters.account) ? AcademyCharacters.groups(AcademyCharacters.list) : java.util.Collections.emptyList();
	}

	private static String askedFor;

	/** [name]'s group in the loaded list, or null. */
	private static AcademyCharacters.Group group(String name) {
		for (AcademyCharacters.Group g : AcademyCharacters.groups(AcademyCharacters.list)) {
			if (g.name.equals(name)) {
				return g;
			}
		}
		return null;
	}

	/** Click to play: [a]'s chosen character on its last world (or its main one, or this one); the account's own on this
	 *  world logs in as ever. */
	private static void playSelected(AcademyAccounts.Account a) {
		String ch = a.character != null ? a.character : AcademyAccounts.key(a.name);
		AcademyCharacters.Group g = group(ch);
		playAs(a, ch, a.world > 0 ? a.world : g != null ? g.main().worldId : AcademyHop.currentWorld());
	}

	/** [a]'s character [ch] on world [w], by the account's token. */
	private static void playAs(AcademyAccounts.Account a, String ch, int w) {
		if (a.token == null || (ch.equals(AcademyAccounts.key(a.name)) && w == AcademyHop.currentWorld())) {
			play(a.name);
			return;
		}
		charsAccount = a.name;
		charsToken = a.token;
		playChar(new AcademyCharacters.Char(ch, "", w, AcademyHop.number(w), 0, 0, false, "nobody"));
	}

	/** The account's character list, for the remembered [a] (its token is the proof). */
	private static void openChars(AcademyAccounts.Account a) {
		charsAccount = a.name;
		charsToken = a.token;
		charsPage = 0;
		status = "";
		screen = CHARS;
		AcademyCharacters.list = java.util.Collections.emptyList();
		AcademyCharacters.load(GlobalJsonConfig.agentUrl(), AcademyAccounts.key(a.name), a.token);
	}

	/** Plays [c]: on its world, a hop there first (on the login screen a hop only changes the world), then its login. */
	private static void playChar(AcademyCharacters.Char c) {
		if (c.worldId != AcademyHop.currentWorld()) {
			String why = AcademyHop.hop(c.worldId);
			if (why != null) {
				status = why;
				return;
			}
		}
		pendingName = c.name;
		pendingWorld = c.worldId;
		status = "Connecting to World " + (c.number > 0 ? c.number : c.worldId) + "...";
	}

	/** Drawn every frame of the login state. */
	public static void render() {
		if (GlRenderer.enabled) {
			return; // no software raster in HD: the next update leaves it (leaveHd)
		}
		init();
		GameShell.fullRedraw = true;
		int cw = GameShell.canvasWidth, ch = GameShell.canvasHeight;
		int[] canvasPixels = SoftwareRaster.pixels;
		int canvasW = SoftwareRaster.width, canvasH = SoftwareRaster.height;
		if (AcademyPhone.on && bg == null && TitleScreen.titleBg != null) {
			// academy: the phone has no title/ art of its own: the game's own title picture (the cache's, as the loading
			// screen draws it) covers the screen, its logo over the box
			SoftwareRaster.clear();
			int tw = Math.max(cw, ch * 956 / 503), th = tw * 503 / 956;
			TitleScreen.titleBg.renderResized((cw - tw) / 2, (ch - th) / 2, tw, th);
			ox = cw / 2 - W / 2;
			oy = Math.max(0, ch / 2 - H / 2);
			if (TitleScreen.logo != null) {
				TitleScreen.logo.renderTransparent(cw / 2 - TitleScreen.logo.width / 2, oy + 18);
			}
			SoftwareRaster.fillRectAlpha(ox + W / 2 - BOX_W / 2, oy + BOX_Y, BOX_W, BOX_H, 0x14110d, 200);
			SoftwareRaster.drawRect(ox + W / 2 - BOX_W / 2, oy + BOX_Y, BOX_W, BOX_H, 0x6b5f4e);
			drawScreen();
			return;
		}
		// 1. the 2004-sized frame
		SoftwareRaster.setSize(frame.pixels, W, H);
		SoftwareRaster.clear();
		if (bg != null) {
			bg.renderResized(0, 0, W, H);
		}
		AcademyFlames.update();
		AcademyFlames.draw(frame.pixels, W, H);
		// 2. the frame onto the canvas, covering it at the art's aspect
		SoftwareRaster.setSize(canvasPixels, canvasW, canvasH);
		SoftwareRaster.clear();
		dw = Math.max(cw, ch * W / H);
		dh = dw * H / W;
		dx = (cw - dw) / 2;
		dy = (ch - dh) / 2;
		if (dw == W && dh == H) {
			frame.render(dx, dy);
		} else {
			frame.renderResized(dx, dy, dw, dh);
		}
		// 3. the logo, the box and the text at native size, centred on the canvas
		ox = cw / 2 - W / 2;
		oy = Math.max(0, ch / 2 - H / 2);
		if (logo != null) {
			logo.render(ox + W / 2 - logo.width / 2, oy + 18);
		}
		if (box != null) {
			box.render(ox + BOX_X, oy + BOX_Y);
		} else {
			SoftwareRaster.fillRect(ox + W / 2 - BOX_W / 2, oy + BOX_Y, BOX_W, BOX_H, 0x3a3a3a);
			SoftwareRaster.drawRect(ox + W / 2 - BOX_W / 2, oy + BOX_Y, BOX_W, BOX_H, WHITE);
		}
		drawScreen();
	}

	/** The box's contents (and the phone's world button), at ox, oy. */
	private static void drawScreen() {
		int mx = Mouse.lastMouseX - ox, my = Mouse.lastMouseY - oy;
		if (!AcademyPhone.on && AcademyWorldSelect.open) { // academy: OSRS's world select over the whole title screen, its bar at the top
			AcademyWorldSelect.draw(ox, mx, Mouse.lastMouseY);
			return;
		}
		drawWorldButton();
		if (!AcademyPhone.on) {
			stone(discordX(), worldButtonY(), "Discord", "Click to open");
		}
		drawAi();
		switch (screen) {
			case FORM: drawForm(); break;
			case CREATE: drawCreate(mx, my); break;
			case BACK: drawBack(mx, my); break;
			case CONFIRM: drawConfirm(); break;
			case CHARS: drawChars(mx, my); break;
			case NEWCHAR: drawNewChar(); break;
			case ADDCHAR: drawAddChar(); break;
			case CODE: drawCode(); break;
			default: drawWelcome(); break;
		}
		String updating = AcademyUpdate.banner(); // a client update's progress, under the box
		if (updating != null) {
			Fonts.b12Full.renderCenter(text(updating), ox + CX, oy + BOX_Y + BOX_H + 22, WHITE, 0);
		}
	}

	/** The account's characters, a page of [CHAR_ROWS]: each its name, world, combat and total level; a click plays it. */
	private static void drawChars(int mx, int my) {
		List<AcademyCharacters.Group> groups = AcademyCharacters.groups(AcademyCharacters.list);
		String wait = AcademyCharacters.state;
		String owner = AcademyCharacters.account.isEmpty() ? charsAccount : AcademyCharacters.account;
		title(wait.isEmpty() ? "Account: " + shown(owner == null ? "" : owner) : wait, wait.isEmpty() ? 22 : 76);
		if (wait.isEmpty()) {
			Fonts.p11Full.renderCenter(text(EXPLAIN_A), ox + CX, y(34), WHITE, 0);
			Fonts.p11Full.renderCenter(text(EXPLAIN_B), ox + CX, y(45), WHITE, 0);
		}
		int pages = Math.max(1, (groups.size() + CHAR_ROWS - 1) / CHAR_ROWS);
		charsPage = Math.min(charsPage, pages - 1);
		if (wait.isEmpty()) {
			int lx = ox + CX - LIST_W / 2, top = y(LIST_TOP);
			// the inset: a dark well with the box's own edge colours, as the world switcher's list sits in its frame
			SoftwareRaster.fillRectAlpha(lx - 2, top - 2, LIST_W + 4, CHAR_ROWS * ROW_H + 4, 0x000000, 90);
			SoftwareRaster.drawRect(lx - 2, top - 2, LIST_W + 4, CHAR_ROWS * ROW_H + 4, 0x2e2a24);
			if (groups.isEmpty()) {
				Fonts.p12Full.renderCenter(text("No characters yet: make one."), ox + CX, top + 2 * ROW_H - 4, WHITE, 0);
			}
			int hover = charAt(mx, my);
			for (int i = 0; i < CHAR_ROWS && charsPage * CHAR_ROWS + i < groups.size(); i++) {
				drawRow(groups.get(charsPage * CHAR_ROWS + i), lx, top + i * ROW_H, i, hover == i);
			}
			if (pages > 1) {
				Fonts.b12Full.renderCenter(text("<"), ox + CX - PAGE_X, y(22), charsPage > 0 ? WHITE : MENU, 0);
				Fonts.b12Full.renderCenter(text(">"), ox + CX + PAGE_X, y(22), charsPage < pages - 1 ? WHITE : MENU, 0);
			}
		}
		button(ox + LEFT_X, y(BTN_Y), "New character");
		button(ox + RIGHT_X, y(BTN_Y), "Back");
		link(LINK_Y, ADD_LINK_A, ADD_LINK_B);
		if (GlobalJsonConfig.siteUrl() != null) {
			link(SITE_Y, SITE_LINK_A, SITE_LINK_B);
		}
	}

	/** One character's row at (x, y): its name, combat and total (its most progressed world's); [hot] when the mouse is
	 *  on it, the chosen character's name yellow. A click chooses it; the world is chosen after, in the world list. */
	private static void drawRow(AcademyCharacters.Group g, int x, int y, int i, boolean hot) {
		SoftwareRaster.fillRectAlpha(x, y, LIST_W, ROW_H - 1, hot ? 0x5d5447 : 0x000000, hot ? 200 : i % 2 == 0 ? 70 : 30);
		if (hot) {
			SoftwareRaster.drawRect(x, y, LIST_W, ROW_H - 1, 0x8a7d63);
		}
		boolean chosen = g.name.equals(selected());
		AcademyCharacters.Char main = g.main();
		int base = y + 13;
		Fonts.b12Full.renderLeft(text(shown(g.name) + (chosen ? "  (chosen)" : "")), x + COL_NAME, base, hot || chosen ? YELLOW : WHITE, 0);
		if (combatIcon != null) {
			combatIcon.render(x + COL_CB, y);
		}
		Fonts.p12Full.renderLeft(text(String.valueOf(main.combat)), x + COL_CB + 20, base, YELLOW, 0);
		if (totalIcon != null) {
			totalIcon.render(x + COL_TOTAL, y);
		}
		Fonts.p12Full.renderLeft(text(main.total > 0 ? String.valueOf(main.total) : "-"), x + COL_TOTAL + 20, base, YELLOW, 0);
	}

	/** A character made before accounts held several joins this one: its name and its own password, once. */
	private static void drawAddChar() {
		Font font = Fonts.b12Full;
		String said = AcademyCharacters.state;
		title(said.isEmpty() ? "Add a character you already have" : said, 46);
		String u = "Name: " + user, p = "Its password: " + stars(pass.length());
		font.renderLeft(text(u), ox + FIELD_X, y(USER_Y), WHITE, 0);
		font.renderLeft(text(p), ox + FIELD_X, y(PASS_Y), WHITE, 0);
		caret(font, ox + FIELD_X + width(field == 0 ? u : p, font), y(field == 0 ? USER_Y : PASS_Y));
		Fonts.p11Full.renderCenter(text("Its own password, once: then this account's plays it."), ox + CX, y(HINT_Y), YELLOW, 0);
		button(ox + LEFT_X, y(BTN_Y), AcademyCharacters.busy ? "Adding..." : "Add");
		button(ox + RIGHT_X, y(BTN_Y), "Cancel");
	}

	private static void addChar() {
		String name = user.toString().trim();
		if (AcademyCharacters.busy) {
			return;
		}
		if (!name.matches("[A-Za-z0-9 _]{1,12}") || pass.length() == 0) {
			AcademyCharacters.state = "Enter its name and its own password.";
			return;
		}
		String password = pass.toString();
		pass.setLength(0);
		AcademyCharacters.link(GlobalJsonConfig.agentUrl(), AcademyAccounts.key(charsAccount), charsToken, name, password, why -> {
			if (why == null) {
				screen = CHARS; // it is in the list now
			}
		});
	}

	/** The row of the list under (x, y) in the box's frame, or -1. */
	private static int charAt(int x, int y) {
		int top = BOX_Y + LIST_TOP, left = CX - LIST_W / 2;
		if (y < top || y >= top + CHAR_ROWS * ROW_H || x < left || x >= left + LIST_W) {
			return -1;
		}
		int i = (y - top) / ROW_H;
		return charsPage * CHAR_ROWS + i < AcademyCharacters.groups(AcademyCharacters.list).size() ? i : -1;
	}

	/** A new character: its name, typed, and its world, a click on the line choosing the next. */
	private static void drawNewChar() {
		Font font = Fonts.b12Full;
		String wait = AcademyCharacters.busy ? AcademyCharacters.state : "";
		title(wait.isEmpty() ? (AcademyCharacters.state.isEmpty() ? "Make a new character" : AcademyCharacters.state) : wait, 46);
		String u = "Name: " + user;
		font.renderLeft(text(u), ox + FIELD_X, y(USER_Y), WHITE, 0);
		caret(font, ox + FIELD_X + width(u, font), y(USER_Y));
		List<AcademyCharacters.World> ws = AcademyCharacters.worlds;
		AcademyCharacters.World w = ws.isEmpty() ? null : ws.get(Math.floorMod(worldPick, ws.size()));
		font.renderLeft(text("World: " + (w == null ? "-" : "< World " + w.number + " " + w.key + " >")), ox + FIELD_X, y(PASS_Y), WHITE, 0);
		Fonts.p11Full.renderCenter(text("Click the world to change it."), ox + CX, y(HINT_Y - 12), WHITE, 0);
		Fonts.p11Full.renderCenter(text(NO_NEW_PASSWORD), ox + CX, y(HINT_Y + 2), YELLOW, 0);
		button(ox + LEFT_X, y(BTN_Y), AcademyCharacters.busy ? "Creating..." : "Create");
		button(ox + RIGHT_X, y(BTN_Y), "Cancel");
	}

	private static void createChar() {
		List<AcademyCharacters.World> ws = AcademyCharacters.worlds;
		String name = user.toString().trim();
		if (AcademyCharacters.busy || ws.isEmpty()) {
			return;
		}
		if (!name.matches("[A-Za-z0-9 _]{1,12}")) {
			AcademyCharacters.state = NAME_RULE;
			return;
		}
		AcademyCharacters.create(GlobalJsonConfig.agentUrl(), AcademyAccounts.key(charsAccount), charsToken, ws.get(Math.floorMod(worldPick, ws.size())), name);
	}

	private static int y(int row) {
		return oy + BOX_Y + row;
	}

	// academy: the desktop's world button is OSRS's login screen's, at the window's bottom left
	private static int worldButtonX() {
		return AcademyPhone.on ? AcademyPhone.insetLeft + WORLD_X : 5;
	}

	private static int worldButtonY() {
		return GameShell.canvasHeight - WORLD_H - (AcademyPhone.on ? 12 : 5);
	}

	private static void drawWorldButton() {
		stone(worldButtonX(), worldButtonY(), "World " + AcademyHop.number(AcademyHop.currentWorld()), AcademyPhone.on ? "Tap to switch" : "Click to switch");
	}

	/** The world button's stone at (x, y): what it is, and under it what a click does. */
	private static void stone(int x, int y, String what, String does) {
		SoftwareRaster.fillRect(x, y, WORLD_W, WORLD_H, 0x463d31);
		SoftwareRaster.drawRect(x, y, WORLD_W, WORLD_H, 0x1e1a14);
		SoftwareRaster.drawRect(x + 1, y + 1, WORLD_W - 2, WORLD_H - 2, 0x6b5f4e);
		Fonts.b12Full.renderCenter(text(what), x + WORLD_W / 2, y + 16, WHITE, 0);
		Fonts.p11Full.renderCenter(text(does), x + WORLD_W / 2, y + 31, 0xc8c8c8, 0);
	}

	/** The desktop's Discord button, the world button's twin at the window's bottom right. */
	private static int discordX() {
		return GameShell.canvasWidth - WORLD_W - 5;
	}

	private static boolean clickDiscord(int cx, int cy) {
		if (AcademyPhone.on || cx < discordX() || cx >= discordX() + WORLD_W || cy < worldButtonY() || cy >= worldButtonY() + WORLD_H) {
			return false;
		}
		AcademyWiki.browse(GlobalJsonConfig.discordUrl());
		return true;
	}

	/** A click the world button could take (the phone's sheet, the desktop's world select): whether it did. */
	private static boolean clickWorlds(int cx, int cy) {
		int bx = worldButtonX();
		if (cx >= bx && cx < bx + WORLD_W && cy >= worldButtonY() && cy < worldButtonY() + WORLD_H) {
			if (AcademyPhone.on) {
				AcademyPhoneWorlds.toggle();
			} else {
				AcademyWorldSelect.show();
			}
			return true;
		}
		return false;
	}

	// ---- academy: the account's AIs before the login (AcademyAgents) ----

	/** Whether the player picked a world on this title screen (the AI's world no longer chosen for them). */
	private static boolean worldPicked;
	/** The AI-played character whose world the selector last moved to: once each. */
	private static String defaultedFor;
	private static final int AI_Y = BOX_H + 40;
	private static final String GO_A = "Logging in here is refused while it plays there: ";

	/** A world picked (the world select, the AI line's Go to): this login goes there, the remembered character too. */
	private static void pickWorld(int id) {
		worldPicked = true;
		String ch = selected();
		if (ch != null) {
			select(ch, id); // before the hop: the accounts are kept by the world they were picked on
		}
		if (id != AcademyHop.currentWorld()) {
			String why = AcademyHop.hop(id);
			if (why != null) {
				status = why;
			}
		}
	}

	/** Every loop: the remembered account's AIs asked for now and then, and the selector moved to the world an AI plays
	 *  the character about to log in on, once, unless the player picked a world. */
	private static void handleAi() {
		AcademyAccounts.Account a = remembered();
		String token = a == null ? null : a.token;
		AcademyAgents.poll(token == null ? null : AcademyAccounts.key(a.name), token);
		AcademyAgents.Char c = token == null ? null : AcademyAgents.aiPlays(AcademyAgents.last, selected());
		if (c == null || worldPicked || c.character.equals(defaultedFor) || AcademyHop.hopping() || LoginManager.step != 0 || AcademyWorldSelect.open) {
			return;
		}
		defaultedFor = c.character;
		if (c.worldId != AcademyHop.currentWorld() && AcademyHop.find(c.worldId) != null) {
			select(selected(), c.worldId);
			AcademyHop.hop(c.worldId);
		}
	}

	/** What the account's AIs are doing, under the box; for the character about to log in, what logging in does. */
	private static void drawAi() {
		AcademyAccounts.Account a = remembered();
		if (a == null || a.token == null) {
			return;
		}
		String said = AcademyAgents.summary(AcademyAgents.last, selected());
		if (said == null) {
			return;
		}
		Fonts.b12Full.renderCenter(text(said), ox + CX, y(AI_Y), 0x40e040, 0);
		AcademyAgents.Char c = AcademyAgents.aiPlays(AcademyAgents.last, selected());
		if (c == null) {
			return;
		}
		if (c.worldId == AcademyHop.currentWorld()) {
			Fonts.p12Full.renderCenter(text("Logging in takes over from it: it goes on as your co-pilot."), ox + CX, y(AI_Y + 15), WHITE, 0);
		} else {
			link(AI_Y + 15, GO_A, "Go to world " + c.number);
		}
	}

	/** A click on the AI line's "Go to world N": whether it was one. */
	private static boolean clickAi(int x, int y) {
		AcademyAgents.Char c = AcademyAgents.aiPlays(AcademyAgents.last, selected());
		if (c == null || c.worldId == AcademyHop.currentWorld() || remembered() == null || !onLink(AI_Y + 15, GO_A, "Go to world " + c.number, x, y)) {
			return false;
		}
		pickWorld(c.worldId);
		return true;
	}

	/** The box's top line: the server's or hopper's answer when there is one, else the screen's own. */
	private static void title(String own, int row) {
		String s = status.isEmpty() ? own : status;
		String[] lines = s.split("\n");
		int top = lines.length > 1 ? row - 8 * (lines.length - 1) : row;
		for (int i = 0; i < lines.length; i++) {
			Fonts.b12Full.renderCenter(text(lines[i]), ox + CX, y(top + 15 * i), YELLOW, 0);
		}
	}

	private static void drawWelcome() {
		title("Welcome to RuneScape", 80);
		button(ox + LEFT_X, y(WELCOME_BTN_Y), "New User");
		button(ox + RIGHT_X, y(WELCOME_BTN_Y), "Existing User");
	}

	private static void caret(Font f, int x, int y) {
		if ((System.currentTimeMillis() / 500) % 2 == 0) {
			f.renderLeft(text("|"), x, y, YELLOW, 0);
		}
	}

	private static void drawForm() {
		Font font = Fonts.b12Full;
		title("Enter your username & password.", 50);
		String u = "Username: " + user, p = "Password: " + stars(pass.length());
		font.renderLeft(text(u), ox + FIELD_X, y(USER_Y), WHITE, 0);
		font.renderLeft(text(p), ox + FIELD_X, y(PASS_Y), WHITE, 0);
		caret(font, ox + FIELD_X + width(field == 0 ? u : p, font), y(field == 0 ? USER_Y : PASS_Y));
		SoftwareSprite tick = accounts.remember() ? tickOn : tickOff;
		if (tick != null) {
			tick.render(ox + FIELD_X, y(TICK_Y));
		} else { // without the image: a small box in the plain buttons' colours, a yellow centre when ticked
			SoftwareRaster.fillRect(ox + FIELD_X + 2, y(TICK_Y) + 2, 11, 11, 0x202020);
			SoftwareRaster.drawRect(ox + FIELD_X + 2, y(TICK_Y) + 2, 11, 11, WHITE);
			if (accounts.remember()) {
				SoftwareRaster.fillRect(ox + FIELD_X + 5, y(TICK_Y) + 5, 5, 5, YELLOW);
			}
		}
		Fonts.p11Full.renderLeft(text(TICK_LABEL), ox + FIELD_X + 19, y(TICK_Y + 12), YELLOW, 0);
		button(ox + LEFT_X, y(BTN_Y), "Login");
		button(ox + RIGHT_X, y(BTN_Y), "Cancel");
		link(LINK_Y, "New here? ", "Create an account.");
	}

	// ---- the two-factor code ----

	private static final String LOST_A = "Lost the app and the codes? ", LOST_B = "Get back in.";
	/** The longest code: a recovery code's eleven characters, and a little room for spaces. */
	private static final int CODE_MAX = 16;

	private static final String CODE_TITLE = "Enter the code from your\nauthenticator app.";

	private static void drawCode() {
		title(CODE_TITLE, 50);
		String c = "Code: " + code;
		Fonts.b12Full.renderLeft(text(c), ox + FIELD_X, y(USER_Y + 8), WHITE, 0);
		caret(Fonts.b12Full, ox + FIELD_X + width(c, Fonts.b12Full), y(USER_Y + 8));
		Fonts.p11Full.renderCenter(text("Or a recovery code. Asked once on this computer."), ox + CX, y(HINT_Y - 8), WHITE, 0);
		button(ox + LEFT_X, y(BTN_Y), "Login");
		button(ox + RIGHT_X, y(BTN_Y), "Cancel");
		if (GlobalJsonConfig.siteUrl() != null) {
			link(LINK_Y, LOST_A, LOST_B);
		}
	}

	/** The world wants the account's code, or says [said] of the one it got; [byGame]: the game login asked. */
	private static void askCode(String said, boolean byGame) {
		codeByGame = byGame;
		status = screen == CODE ? said : "";
		code.setLength(0);
		screen = CODE;
	}

	private static void giveCode() {
		String c = code.toString().trim();
		if (c.isEmpty()) {
			status = CODE_TITLE;
		} else if (codeByGame) {
			gameLogin(user.toString(), pass.toString(), c);
		} else {
			login(user.toString(), pass.toString(), c);
		}
	}

	private static void clickCode(int x, int y) {
		if (hit(LEFT_X, BOX_Y + BTN_Y, x, y)) {
			giveCode();
		} else if (hit(RIGHT_X, BOX_Y + BTN_Y, x, y)) {
			code.setLength(0);
			status = "";
			openForm(user.toString(), cancelTo);
		} else if (GlobalJsonConfig.siteUrl() != null && onLink(LINK_Y, LOST_A, LOST_B, x, y)) {
			AcademyWiki.browse(GlobalJsonConfig.siteUrl() + "/forgot");
		}
	}

	/** Whether the key [c] goes into a code of [length] characters: an app's digits, or a recovery code's letters and its dash. */
	static boolean codeKey(int c, int length) {
		return length < CODE_MAX && (c >= '0' && c <= '9' || c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '-' || c == ' ');
	}

	/** OSRS's link line: [a] in yellow, [b] in white, centred. */
	private static void link(int row, String a, String b) {
		Font f = Fonts.p11Full;
		int x = ox + CX - (width(a, f) + width(b, f)) / 2;
		f.renderLeft(text(a), x, y(row), YELLOW, 0);
		f.renderLeft(text(b), x + width(a, f), y(row), WHITE, 0);
	}

	private static boolean onLink(int row, String a, String b, int x, int y) {
		int w = width(a, Fonts.p11Full) + width(b, Fonts.p11Full);
		return y >= BOX_Y + row - 11 && y <= BOX_Y + row + 3 && Math.abs(x - CX) <= w / 2 + 2;
	}

	private static void drawCreate(int mx, int my) {
		Font font = Fonts.b12Full;
		title("Create a free account", 38);
		int col = ox + CX - 38;
		String[] labels = {"Username:", "Password:", "Confirm:"};
		String[] values = {user.toString(), stars(pass.length()), stars(confirm.length())};
		for (int i = 0; i < 3; i++) {
			int yy = y(CREATE_Y + i * CREATE_ROW);
			font.renderRight(text(labels[i]), col, yy, WHITE, 0);
			font.renderLeft(text(values[i]), col + 4, yy, WHITE, 0);
			if (i == field) {
				caret(font, col + 4 + width(values[i], font), yy);
			}
		}
		if (suggestions.length > 0) {
			int hover = suggestionAt(mx, my);
			int x = ox + suggestionsLeft();
			for (int i = 0; i < suggestions.length; i++) {
				int w = width(suggestions[i], Fonts.p11Full), color = i == hover ? YELLOW : WHITE;
				Fonts.p11Full.renderLeft(text(suggestions[i]), x, y(HINT_Y), color, 0);
				SoftwareRaster.drawHorizontalLine(x, y(HINT_Y + 2), w - 1, color);
				x += w + 12;
			}
		} else {
			Fonts.p11Full.renderCenter(text(NAME_RULE), ox + CX, y(HINT_Y), WHITE, 0);
		}
		button(ox + LEFT_X, y(BTN_Y), creating ? "Creating..." : "Create");
		button(ox + RIGHT_X, y(BTN_Y), "Cancel");
		link(LINK_Y, "Already have an account? ", "Log in.");
		link(TERMS_Y, TERMS_A, TERMS_B);
	}

	// the terms a new account accepts (App Store guideline 1.2): the website's /terms page, opened by its link
	static final int TERMS_Y = 196;
	static final String TERMS_A = "Players must be 13+. By creating an account you agree to the ", TERMS_B = "Terms.";

	/** The terms page: the website's when the config names one, else none (a home world has no terms page). */
	static String termsUrl() {
		String site = GlobalJsonConfig.siteUrl();
		return site == null ? null : site + "/terms";
	}

	/** The suggestions' left edge, from the box's: they are centred together, 12 px apart. */
	private static int suggestionsLeft() {
		int w = 12 * (suggestions.length - 1);
		for (String s : suggestions) {
			w += width(s, Fonts.p11Full);
		}
		return CX - w / 2;
	}

	private static int suggestionAt(int x, int y) {
		if (y < BOX_Y + HINT_Y - 10 || y > BOX_Y + HINT_Y + 3) {
			return -1;
		}
		int left = suggestionsLeft();
		for (int i = 0; i < suggestions.length; i++) {
			int w = width(suggestions[i], Fonts.p11Full);
			if (x >= left && x < left + w) {
				return i;
			}
			left += w + 12;
		}
		return -1;
	}

	private static void drawBack(int mx, int my) {
		List<AcademyAccounts.Account> one = accounts.oneClick(world());
		if (one.isEmpty()) {
			return;
		}
		title("Welcome back", 44);
		int cx = ox + CX, cy = y(PLAY_Y);
		if (play != null) {
			play.render(cx - PLAY_W / 2, cy - PLAY_H / 2);
		} else {
			SoftwareRaster.fillRect(cx - PLAY_W / 2, cy - PLAY_H / 2, PLAY_W, PLAY_H, 0x202020);
			SoftwareRaster.drawRect(cx - PLAY_W / 2, cy - PLAY_H / 2, PLAY_W, PLAY_H, WHITE);
		}
		int tx = cx - 15;
		String who = one.get(0).character != null ? one.get(0).character : one.get(0).name;
		Fonts.b12Full.renderCenter(text(shown(who)), tx, cy + 1, WHITE, 0);
		Fonts.p11Full.renderCenter(text("Click to play"), tx, cy + 16, YELLOW, 0);
		// the dropdown's end of the button: a groove in the button's border colours and OSRS's dropdown arrow (788)
		int ax = cx + PLAY_W / 2 - ARROW_W;
		for (int j = cy - PLAY_H / 2 + 5; j < cy + PLAY_H / 2 - 5; j++) {
			SoftwareRaster.drawHorizontalLine(ax, j, 1, 0x000001);
			SoftwareRaster.drawHorizontalLine(ax + 1, j, 1, 0x303034);
		}
		if (arrow != null) {
			arrow.render(ax + 8, cy - 8);
		}
		int nx = ox + CX - width(NOT_YOU, Fonts.p12Full) / 2;
		Fonts.p12Full.renderLeft(text(NOT_YOU), nx, y(NOT_YOU_Y), WHITE, 0);
		SoftwareRaster.drawHorizontalLine(nx, y(NOT_YOU_Y + 2), width(NOT_YOU, Fonts.p12Full) - 1, WHITE);
		if (menu != null) {
			drawMenu(mx, my);
		}
	}

	/** 530's right-click menu (MiniMenu): 0x5d5447 fill, a black title bar, b12 rows 15 px apart, the hovered one yellow. */
	private static void drawMenu(int mx, int my) {
		AcademyAccountMenu m = menu;
		int x = ox + m.x, y = oy + m.y;
		SoftwareRaster.fillRect(x, y, m.w, m.h, MENU);
		SoftwareRaster.fillRect(x + 1, y + 1, m.w - 2, 16, 0x000001);
		SoftwareRaster.drawRect(x + 1, y + 18, m.w - 2, m.h - 19, 0x000001);
		Fonts.b12Full.renderLeft(text(m.title), x + 3, y + 14, MENU, -1);
		int hover = m.rowAt(mx, my);
		boolean onX = m.onX(mx, my);
		for (int i = 0; i < m.rows(); i++) {
			int base = oy + m.baseline(i);
			Fonts.b12Full.renderLeft(text(m.text(i)), x + 3, base, i == hover && !onX ? YELLOW : WHITE, 0);
			if (m.removable && i < m.names.size()) {
				Fonts.b12Full.renderLeft(text(AcademyAccountMenu.X), ox + m.xLeft(), base, i == hover && onX ? X_RED : WHITE, 0);
			}
		}
	}

	private static void drawConfirm() {
		title("Remove " + removing + " from this computer?", 50);
		Fonts.b12Full.renderCenter(text("Your account and character are not deleted;"), ox + CX, y(76), WHITE, 0);
		Fonts.b12Full.renderCenter(text("you can log in again with your password."), ox + CX, y(92), WHITE, 0);
		button(ox + LEFT_X, y(BTN_Y), "Remove");
		button(ox + RIGHT_X, y(BTN_Y), "Cancel");
	}

	private static void button(int cx, int y, String label) {
		if (button != null) {
			button.render(cx - button.width / 2, y - button.height / 2);
		} else {
			SoftwareRaster.fillRect(cx - BUTTON_W / 2, y - BUTTON_H / 2, BUTTON_W, BUTTON_H, 0x202020);
			SoftwareRaster.drawRect(cx - BUTTON_W / 2, y - BUTTON_H / 2, BUTTON_W, BUTTON_H, WHITE);
		}
		Fonts.b12Full.renderCenter(text(label), cx, y + 5, WHITE, 0);
	}

	private static boolean hit(int cx, int cy, int x, int y) {
		return Math.abs(x - cx) <= 73 && Math.abs(y - cy) <= 20;
	}

	private static void handleClick() {
		if (Mouse.clickButton != 1 || Mouse.clickTime == handledClick) {
			return;
		}
		handledClick = Mouse.clickTime;
		if (!AcademyPhone.on && AcademyWorldSelect.open) { // academy: the world select takes every click while it shows
			int id = AcademyWorldSelect.click(Mouse.clickX - ox, Mouse.clickY);
			if (id > 0) {
				pickWorld(id);
			}
			return;
		}
		if (clickWorlds(Mouse.clickX, Mouse.clickY) || clickDiscord(Mouse.clickX, Mouse.clickY) || clickAi(Mouse.clickX - ox, Mouse.clickY - oy)) {
			return;
		}
		click(Mouse.clickX - ox, Mouse.clickY - oy);
	}

	/** A click at (x, y) in the box's frame. */
	private static void click(int x, int y) {
		resume = null; // the player's own hand: no login goes on by itself
		AcademyRejoin.stop();
		AcademyUpdate.touched();
		switch (screen) {
			case WELCOME:
				if (hit(LEFT_X, BOX_Y + WELCOME_BTN_Y, x, y)) {
					status = "";
					openCreate(WELCOME);
				} else if (hit(RIGHT_X, BOX_Y + WELCOME_BTN_Y, x, y)) {
					status = "";
					openForm("", WELCOME);
				}
				break;
			case FORM:
				if (hit(LEFT_X, BOX_Y + BTN_Y, x, y)) {
					login(user.toString(), pass.toString());
				} else if (hit(RIGHT_X, BOX_Y + BTN_Y, x, y)) {
					status = "";
					if (cancelTo == BACK && !accounts.oneClick(world()).isEmpty()) {
						screen = BACK;
					} else {
						screen = WELCOME;
					}
				} else if (onLink(LINK_Y, "New here? ", "Create an account.", x, y)) {
					status = "";
					openCreate(cancelTo);
				} else if (y >= BOX_Y + TICK_Y - 2 && y <= BOX_Y + TICK_Y + 17
					&& x >= FIELD_X - 3 && x <= FIELD_X + 19 + width(TICK_LABEL, Fonts.p11Full) + 3) {
					accounts.setRemember(!accounts.remember());
					save();
				} else if (y > BOX_Y + USER_Y - 14 && y < BOX_Y + PASS_Y + 6) {
					field = y < BOX_Y + USER_Y + 5 ? 0 : 1;
				}
				break;
			case CREATE:
				if (hit(LEFT_X, BOX_Y + BTN_Y, x, y)) {
					create();
				} else if (hit(RIGHT_X, BOX_Y + BTN_Y, x, y)) {
					status = "";
					suggestions = new String[0];
					screen = cancelTo == BACK && !accounts.oneClick(world()).isEmpty() ? BACK : WELCOME;
				} else if (onLink(LINK_Y, "Already have an account? ", "Log in.", x, y)) {
					status = "";
					suggestions = new String[0];
					openForm("", cancelTo);
				} else if (onLink(TERMS_Y, TERMS_A, TERMS_B, x, y) && termsUrl() != null) {
					AcademyWiki.browse(termsUrl());
				} else if (suggestionAt(x, y) >= 0) {
					user.setLength(0);
					user.append(suggestions[suggestionAt(x, y)]);
					suggestions = new String[0];
					status = "";
					field = 1;
				} else if (y > BOX_Y + CREATE_Y - 14 && y < BOX_Y + CREATE_Y + 2 * CREATE_ROW + 4) {
					field = Math.max(0, Math.min(2, (y - (BOX_Y + CREATE_Y - 14)) / CREATE_ROW));
				}
				break;
			case BACK:
				clickBack(x, y);
				break;
			case CHARS:
				clickChars(x, y);
				break;
			case NEWCHAR:
				clickNewChar(x, y);
				break;
			case ADDCHAR:
				clickAddChar(x, y);
				break;
			case CODE:
				clickCode(x, y);
				break;
			case CONFIRM:
				if (hit(LEFT_X, BOX_Y + BTN_Y, x, y)) {
					String token = accounts.remove(world(), removing);
					save();
					if (token != null) {
						AcademyLoginToken.revokeLater(GlobalJsonConfig.agentUrl(), AcademyAccounts.key(removing), token);
					}
					removing = null;
					status = "";
					home();
				} else if (hit(RIGHT_X, BOX_Y + BTN_Y, x, y)) {
					removing = null;
					home();
				}
				break;
		}
	}

	private static void clickBack(int x, int y) {
		List<AcademyAccounts.Account> one = accounts.oneClick(world());
		if (menu != null) {
			AcademyAccountMenu m = menu;
			menu = null;
			int row = m.rowAt(x, y);
			if (row < 0) {
				return; // a click off the menu closes it, as 530's does
			}
			if (row == m.names.size()) {
				status = "";
				openForm("", BACK);
			} else if (row == m.names.size() + 1) { // Remove <account> from this computer
				removing = one.get(0).name;
				status = "";
				screen = CONFIRM;
			} else { // a character: chosen, shown on the button, played by Click to play
				String ch = AcademyAccounts.key(m.names.get(row));
				AcademyCharacters.Group g = group(ch);
				select(ch, g == null ? 0 : g.main().worldId);
			}
			return;
		}
		int top = BOX_Y + PLAY_Y - PLAY_H / 2;
		if (y >= top && y < top + PLAY_H && Math.abs(x - CX) <= PLAY_W / 2) {
			if (x >= CX + PLAY_W / 2 - ARROW_W) {
				// the account's characters (character first, then the world), then Add account and its removal
				List<String> names = new java.util.ArrayList<>();
				for (AcademyCharacters.Group g : charactersOf(one.get(0))) {
					names.add(shown(g.name));
				}
				if (names.isEmpty()) {
					names.add(shown(one.get(0).name));
				}
				menu = new AcademyAccountMenu(AcademyAccountMenu.CHARACTER_TITLE, names, n -> n,
					java.util.Arrays.asList(AcademyAccountMenu.ADD, "Remove " + shown(one.get(0).name)), false, CX + PLAY_W / 2, BOX_Y + MENU_Y, s -> width(s, Fonts.b12Full));
			} else {
				playSelected(one.get(0));
			}
		} else if (y >= BOX_Y + NOT_YOU_Y - 12 && y <= BOX_Y + NOT_YOU_Y + 4 && Math.abs(x - CX) <= width(NOT_YOU, Fonts.p12Full) / 2 + 2) {
			status = "";
			screen = WELCOME;
		}
	}

	private static void clickChars(int x, int y) {
		List<AcademyCharacters.Group> groups = AcademyCharacters.groups(AcademyCharacters.list);
		int pages = Math.max(1, (groups.size() + CHAR_ROWS - 1) / CHAR_ROWS);
		int row = charAt(x, y);
		if (row >= 0 && AcademyCharacters.state.isEmpty()) {
			// a row chooses the character; Welcome back plays it, or a world chosen in the world list does
			AcademyCharacters.Group g = groups.get(charsPage * CHAR_ROWS + row);
			select(g.name, g.main().worldId);
			status = "";
			home();
		} else if (hit(LEFT_X, BOX_Y + BTN_Y, x, y) && !AcademyCharacters.busy) {
			user.setLength(0);
			AcademyCharacters.state = "";
			worldPick = Math.max(0, indexOfWorld(AcademyHop.currentWorld()));
			status = "";
			screen = NEWCHAR;
		} else if (hit(RIGHT_X, BOX_Y + BTN_Y, x, y)) {
			status = "";
			home();
		} else if (Math.abs(y - (BOX_Y + 18)) <= 10 && Math.abs(x - (CX - PAGE_X)) <= 10) {
			charsPage = Math.max(0, charsPage - 1);
		} else if (Math.abs(y - (BOX_Y + 18)) <= 10 && Math.abs(x - (CX + PAGE_X)) <= 10) {
			charsPage = Math.min(pages - 1, charsPage + 1);
		} else if (onLink(LINK_Y, ADD_LINK_A, ADD_LINK_B, x, y) && !AcademyCharacters.busy) {
			user.setLength(0);
			pass.setLength(0);
			field = 0;
			AcademyCharacters.state = "";
			status = "";
			screen = ADDCHAR;
		} else if (onLink(SITE_Y, SITE_LINK_A, SITE_LINK_B, x, y) && GlobalJsonConfig.siteUrl() != null) {
			AcademyWiki.browse(GlobalJsonConfig.siteUrl() + "/account"); // deletion is the website's (App Store 5.1.1(v))
		}
	}

	private static int indexOfWorld(int id) {
		List<AcademyCharacters.World> ws = AcademyCharacters.worlds;
		for (int i = 0; i < ws.size(); i++) {
			if (ws.get(i).id == id) {
				return i;
			}
		}
		return -1;
	}

	private static void clickAddChar(int x, int y) {
		if (hit(LEFT_X, BOX_Y + BTN_Y, x, y)) {
			addChar();
		} else if (hit(RIGHT_X, BOX_Y + BTN_Y, x, y)) {
			AcademyCharacters.state = "";
			pass.setLength(0);
			screen = CHARS;
		} else if (y > BOX_Y + USER_Y - 14 && y < BOX_Y + PASS_Y + 6) {
			field = y < BOX_Y + USER_Y + 5 ? 0 : 1;
		}
	}

	private static void clickNewChar(int x, int y) {
		if (hit(LEFT_X, BOX_Y + BTN_Y, x, y)) {
			createChar();
		} else if (hit(RIGHT_X, BOX_Y + BTN_Y, x, y)) {
			AcademyCharacters.state = "";
			screen = CHARS;
		} else if (y > BOX_Y + PASS_Y - 14 && y < BOX_Y + PASS_Y + 6) {
			worldPick++;
		}
	}

	private static void handleKeys() {
		// the client has already drained the keyboard into InterfaceList's per-loop queue; read it and clear it
		int n = InterfaceList.keyQueueSize;
		InterfaceList.keyQueueSize = 0;
		if (n > 0) {
			AcademyRejoin.stop(); // the person's own typing: no login goes on by itself
		}
		for (int i = 0; i < n; i++) {
			key(InterfaceList.keyCodes[i], InterfaceList.keyChars[i]);
		}
	}

	private static void key(int code, int c) {
		if (code > 0 && code == AcademyBugReport.keyCode()) { // Report a bug works here too: unsigned, from the login screen
			AcademyBugReport.key();
			return;
		}
		if (screen == BACK) {
			if (code == Keyboard.KEY_ENTER && menu == null && !accounts.oneClick(world()).isEmpty()) {
				playSelected(accounts.oneClick(world()).get(0));
			}
			return;
		}
		if (screen == NEWCHAR) { // the new character's name: typed, Enter makes it
			if (code == Keyboard.KEY_ENTER) {
				createChar();
			} else if (code == Keyboard.KEY_BACK_SPACE) {
				if (user.length() > 0) {
					user.setLength(user.length() - 1);
				}
			} else if (typeable(c, user.length(), true)) {
				user.append((char) c);
			}
			return;
		}
		if (screen == CODE) {
			if (code == Keyboard.KEY_ENTER) {
				giveCode();
			} else if (code == Keyboard.KEY_BACK_SPACE) {
				if (AcademyLogin.code.length() > 0) {
					AcademyLogin.code.setLength(AcademyLogin.code.length() - 1);
				}
			} else if (AcademyChat.shortcut()) {
				if (code == AcademyChat.KEY_V) {
					for (char p : AcademyChat.clipboard.get().toCharArray()) {
						if (codeKey(p, AcademyLogin.code.length())) {
							AcademyLogin.code.append(p);
						}
					}
				}
			} else if (codeKey(c, AcademyLogin.code.length())) {
				AcademyLogin.code.append((char) c);
			}
			return;
		}
		if (screen != FORM && screen != CREATE && screen != ADDCHAR) {
			return;
		}
		int fields = screen == CREATE ? 3 : 2;
		StringBuilder target = field == 0 ? user : field == 1 ? pass : confirm;
		if (code == Keyboard.KEY_ENTER) {
			if (screen == ADDCHAR) {
				if (field == 0) {
					field = 1;
				} else {
					addChar();
				}
			} else if (screen == FORM) {
				if (field == 0 && pass.length() == 0) {
					field = 1;
				} else {
					login(user.toString(), pass.toString());
				}
			} else if (field < 2) {
				field++;
			} else {
				create();
			}
		} else if (code == Keyboard.KEY_BACK_SPACE) {
			if (target.length() > 0) {
				target.setLength(target.length() - 1);
			}
		} else if (c == 9) {
			field = (field + 1) % fields;
		} else if (AcademyChat.shortcut() && (code == AcademyChat.KEY_V || c == 'v' || c == 'V' || c == 22)) {
			if (code == AcademyChat.KEY_V) { // the key's press pastes (a password manager's copy); its typed character goes nowhere
				paste(target, AcademyChat.clipboard.get(), field == 0);
			}
		} else if (typeable(c, target.length(), field == 0)) {
			target.append((char) c);
		}
	}

	/** The clipboard's [text] at the end of [target], each character as if typed: what a field would not take is left out. */
	static void paste(StringBuilder target, String text, boolean name) {
		for (int i = 0; i < text.length(); i++) {
			if (typeable(text.charAt(i), target.length(), name)) {
				target.append(text.charAt(i));
			}
		}
	}

	/** Whether the key [c] goes into a field holding [length] characters: printable ASCII, a name to 12, a password to [PASSWORD_MAX]. */
	static boolean typeable(int c, int length, boolean name) {
		return c >= 32 && c < 127 && length < (name ? 12 : PASSWORD_MAX);
	}

	/** A one-click login: the account's token in the password field. */
	private static void play(String name) {
		AcademyAccounts.Account a = accounts.find(world(), name);
		if (a == null || a.token == null) {
			openForm(name, BACK);
			return;
		}
		status = "Connecting to server...";
		tokenLogin = a.name;
		passwordLogin = null;
		startLogin(a.name, a.token);
	}

	/** The login, once the loaded archives are the world's (AcademyHop.checked). */
	private static void startLogin(String username, String password) {
		AcademyHop.checked(() -> LoginManager.startLogin(JagString.of(username), JagString.of(password), 16), false);
	}

	/**
	 * The login form: the account signs in over the world's HTTPS (/api/login-token/password) and its characters show,
	 * character first, then the world; none enters the world until one is picked. A world that does
	 * not answer the sign-in (an older one) takes the password as a game login, as before.
	 */
	private static void login(String username, String password) {
		login(username, password, "");
	}

	/** [login] with the two-factor [code] ("": none asked yet). */
	private static void login(String username, String password, String code) {
		if (username.trim().isEmpty() || password.isEmpty()) {
			status = "Please enter a username and password.";
			return;
		}
		if (signingIn) {
			return;
		}
		if (!privateLink(GlobalJsonConfig.agentUrl())) {
			gameLogin(username, password, code); // the password crosses the network only encrypted: the game login's RSA block
			return;
		}
		String name = username.trim();
		boolean remember = accounts.remember();
		String computer = accounts.computer();
		signingIn = true;
		status = "Logging in...";
		Thread t = new Thread(() -> {
			Map<?, ?> m = AcademyCharacters.post(GlobalJsonConfig.agentUrl() + "/api/login-token/password",
				AcademyCharacters.map("player", AcademyAccounts.key(name), "password", password, "device", System.getProperty("os.name", ""),
					"code", code, "computer", computer)); // the field, empty too, says this client asks for a code
			signedIn = new Object[]{name, password, remember, m};
		}, "sign-in");
		t.setDaemon(true);
		t.start();
	}

	/** Whether [url] keeps a password private on the way: https, or this machine. */
	static boolean privateLink(String url) {
		return url != null && (url.startsWith("https://") || url.startsWith("http://127.0.0.1") || url.startsWith("http://localhost"));
	}

	private static volatile boolean signingIn;
	private static volatile Object[] signedIn; // the sign-in's answer: name, password, Remember me, the world's reply (null: no answer)
	private static String forgetAfter; // an account signed in without Remember me: its token goes once its character is in

	/** The sign-in's answer, on the game thread: the account's characters, or why not. */
	private static void handleSignIn() {
		Object[] r = signedIn;
		if (r == null) {
			return;
		}
		signedIn = null;
		signingIn = false;
		String typed = (String) r[0];
		Map<?, ?> m = (Map<?, ?>) r[3];
		// a refusal with a "kind" is the world's word (wrong password, disabled, wait); anything else, or no sign-in on
		// this world at all, and the password is the game login, as before
		if (m == null || (m.get("token") == null && m.get("kind") == null)) {
			gameLogin(typed, (String) r[1], "");
			return;
		}
		if ("code".equals(m.get("kind"))) { // the password is right, and kept for the code to go with
			askCode(String.valueOf(m.get("error")), false);
			return;
		}
		pass.setLength(0);
		code.setLength(0);
		if (m.get("token") == null) {
			String why = String.valueOf(m.get("error"));
			if (screen == CODE) {
				openForm(typed, cancelTo);
			}
			status = why;
			field = 1;
			return;
		}
		if (m.get("computer") != null) { // a code was given: the world knows this computer from here
			synchronized (AcademyLogin.class) {
				accounts.setComputer(String.valueOf(m.get("computer")));
				save();
			}
		}
		// a joined character's name signs its account in: the account is the one remembered
		String name = m.get("account") != null ? shown(String.valueOf(m.get("account"))) : typed;
		String token = String.valueOf(m.get("token"));
		boolean remember = Boolean.TRUE.equals(r[2]);
		AcademyAccounts.Account a;
		if (remember) {
			synchronized (AcademyLogin.class) {
				accounts.played(world(), name, System.currentTimeMillis());
				a = accounts.find(world(), name);
				String old = a.token;
				accounts.setToken(world(), name, token);
				save();
				if (old != null) {
					AcademyLoginToken.revokeLater(GlobalJsonConfig.agentUrl(), AcademyAccounts.key(name), old);
				}
			}
			forgetAfter = null;
		} else {
			// Remember me off: the token lives in memory for this pick only, never on disk; given back once a character is in
			a = new AcademyAccounts.Account(name, token, System.currentTimeMillis());
			forgetAfter = AcademyAccounts.key(name);
			forgetToken = token;
		}
		openChars(a);
	}

	private static String forgetToken; // the in-memory token of a sign-in without Remember me

	/** The game login with the typed password, and after it the two-factor [code] if one was asked ("": none). */
	private static void gameLogin(String username, String password, String code) {
		status = "Connecting to server...";
		tokenLogin = null;
		passwordLogin = username.trim();
		loginRemember = accounts.remember();
		startLogin(username.trim(), code.isEmpty() ? password : password + CODE_AFTER + code);
	}

	/** Between the password and the code in the game login (server TwoFactor.SEPARATOR): no password holds it. */
	private static final char CODE_AFTER = '\n';

	/** The client's own check of a new account, as the world checks it (core.net.registry.AccountRegister); null when it passes. */
	static String createProblem(String name, String password, String again) {
		if (!name.trim().matches("[A-Za-z0-9 _]{1,12}")) {
			return "That username is not valid.\n" + NAME_RULE;
		}
		String problem = passwordProblem(createReply(name, password));
		if (problem != null) {
			return problem;
		}
		return password.equals(again) ? null : "The passwords do not match.";
	}

	/** The world's password rules (AccountRegister.passwordProblem) as the reply code they would earn: 30 length, 31 characters, 33 the name; 2 passes. */
	static int createReply(String name, String password) {
		if (password.length() < 5 || password.length() > PASSWORD_MAX) {
			return 30;
		}
		if (!password.matches("[!-~]([ -~]*[!-~])?")) {
			return 31;
		}
		String plain = name.trim().toLowerCase().replace("_", "").replace(" ", "");
		return password.toLowerCase().replace("_", "").replace(" ", "").equals(plain) ? 33 : 2;
	}

	/** The login box's line for the world's reply [reply] (core.auth.AuthResponse, by its position); [refused] for 6, an
	 *  older client the world turns away. */
	static String loginMessage(int reply, String refused) {
		switch (reply) {
			case 3: return "Invalid username or password.";
			// a ban's reason and end are the website's Account page's to say (Account.view): 530's answer is one byte
			case 4: return "Your account or address is banned.\nWhy, and until when: the website's Account page.";
			case 5: return "Your account is already logged in.";
			case 6: return refused; // academy: the world refuses an older client (a required ship): AcademyUpdate fetches the new one and starts it
			case 7: return "This world is full.";
			// academy: every reply the server sends (core.auth.AuthResponse, by its position): a bare code told a player nothing
			case 8: return "Login server offline. Please try again.";
			case 9: return "Too many connections from your address. Please try again later.";
			case 10: return "Bad session. Please try again.";
			case 11: return "Your password is too weak: change it on the website.";
			case 12: return "You need a members account to login to this world.";
			case 13: return "Could not complete the login. Please try again.";
			case 14: return "The world is being updated. Try again in a minute.";
			case 15: return "Too many incorrect logins from your address. Wait a few minutes.";
			case 16: return "You are standing in a members' area: log in on a members' world.";
			case 17: return "Staff accounts need two-factor: turn it\non at the website's Account page.";
			case 18: return "This world is in closed beta.";
			case 19: return "Invalid login server. Please try a different world.";
			case 20: return "You have just left another world. Try again in a few seconds.";
			case 21: return "Your character could not be loaded. Please try again shortly.";
			case 24: return CODE_TITLE;
			case 25: return "That code is not right.\nEach works once: try the next one.";
			default: return reply > 2 ? "Login failed, code " + reply + "." : "Connecting to server...";
		}
	}

	private static String passwordProblem(int reply) {
		switch (reply) {
			case 30: return "Passwords must be 5 to " + PASSWORD_MAX + " characters.";
			case 31: return "Passwords may use letters, numbers, symbols and\nspaces, but not start or end with a space.";
			case 33: return "Your password can't be your username.";
			default: return null;
		}
	}

	/** The world's answer to a register call, as the box shows it; null for a made account. */
	static String createMessage(int reply) {
		String p = passwordProblem(reply);
		if (p != null) {
			return p;
		}
		switch (reply) {
			case 2: return null;
			case 20: return "That username is not available.\nPlease choose another.";
			case 22: return "That username is not valid.\n" + NAME_RULE;
			case 38: return "Too many new accounts from here today.\nPlease try again tomorrow.";
			case 7: return "The server is busy.\nPlease try again.";
			case -4: case -5: return "Could not reach the server.\nPlease try again.";
			default: return "The account could not be created.\nPlease try again.";
		}
	}

	private static void create() {
		if (creating) {
			return;
		}
		String name = user.toString().trim(), problem = createProblem(name, pass.toString(), confirm.toString());
		suggestions = new String[0];
		if (problem != null) {
			status = problem;
			return;
		}
		status = "Creating your account...";
		creating = true;
		CreateManager.createAccount(0, 0, 0, JagString.of(pass.toString()), JagString.of(name).encode37(), 0);
	}

	/** The register call's answer, once CreateManager has it: a made account logs straight in. */
	private static void handleCreateReply() {
		if (!creating || CreateManager.step != 0 || CreateManager.reply == -3) {
			return;
		}
		creating = false;
		int reply = CreateManager.reply;
		CreateManager.reply = -2;
		if (reply == 21 && CreateManager.suggestedNames != null) {
			suggestions = new String[CreateManager.suggestedNames.length];
			for (int i = 0; i < suggestions.length; i++) {
				suggestions[i] = CreateManager.suggestedNames[i].toTitleCase().toString();
			}
			CreateManager.suggestedNames = null;
			status = "That username is not available.\nChoose another, or one of these:";
			field = 0;
			return;
		}
		String message = createMessage(reply);
		if (message != null) {
			status = message;
			return;
		}
		login(user.toString(), pass.toString());
	}

	/** What this client takes beyond 530's protocol, a letter each, sent at login (server Login.capabilities): P, the
	 *  public chat its filter hid, replayed into the chat box when shown (AcademyChatReplay, server ChatFilter); L, a
	 *  player's look as a patch of the one it holds (AcademyLook, server UpdateMasks.lookPatch); C, a two-factor code
	 *  asked by a login's reply (24, 25: server TwoFactor.game). */
	static final String CAPABILITIES = "PLC";

	/** The login says it comes from the phone's client: the world draws the mobile name icon (LoginManager, server Login.mobile).
	 *  -Dacademy.phone, as the phone's layout in a desktop client, lets the test client log in as one. */
	static boolean mobile() {
		return AcademyPhone.on;
	}

	/** The server's login reply, from LoginManager: a message for the player, or nothing when login proceeds. */
	public static void onReply(int reply) {
		String watching = AcademyWatch.onReply(reply); // a watch's login (AcademyWatch): its own line, and it tries again
		if (watching != null) {
			status = watching;
			return;
		}
		String refused = null;
		if (reply == 6) { // the world takes only a newer client (a required ship): it is fetched now and this login picked up by it
			String account = charLogin != null ? charLogin : tokenLogin;
			refused = AcademyUpdate.refused(account, account == null ? null : charLogin != null ? charName : AcademyAccounts.key(account), AcademyHop.currentWorld());
		}
		if (reply == 3 || reply == 4 || reply == 6) {
			resume = null; // not a wait: the token is not taken, or the account is disabled, or this build is refused
		}
		if (charLogin != null) { // a character played from the account's list: the account goes first in the list
			if (reply == 2) {
				status = "";
				synchronized (AcademyLogin.class) {
					accounts.played(world(), charLogin, System.currentTimeMillis());
					accounts.setCharacter(world(), charLogin, charName, AcademyHop.currentWorld()); // Welcome back shows it next time
					save();
				}
				loginGivenBack = forgetToken != null && AcademyAccounts.key(charLogin).equals(forgetAfter);
				if (loginGivenBack) { // signed in without Remember me
					AcademyLoginToken.revokeLater(GlobalJsonConfig.agentUrl(), forgetAfter, forgetToken);
				}
				forgetAfter = forgetToken = null;
				charLogin = null;
				return;
			}
			if (reply == 3) {
				status = "That character does not take this account's login.\nLog in with its own name and password.";
				charLogin = null;
				return;
			}
			if (reply != 1 && reply != 21 && reply != 29) {
				charLogin = null;
			}
		}
		if (reply == 2) {
			status = "";
			loginGivenBack = false;
			if (tokenLogin != null || passwordLogin != null) {
				loggedIn(tokenLogin != null ? tokenLogin : passwordLogin, tokenLogin == null);
			}
			tokenLogin = passwordLogin = null;
			return;
		}
		String message = loginMessage(reply, refused);
		AcademyRejoin.answered(reply);
		if ((reply == 24 || reply == 25) && passwordLogin != null) { // the password is right: its two-factor code, or another one
			askCode(message, true);
			passwordLogin = null;
			return;
		}
		status = AcademyRejoin.on() ? AcademyRejoin.LINE : message;
		if (reply == 3 && tokenLogin != null) { // the world no longer takes this computer's token (revoked, or a new password)
			synchronized (AcademyLogin.class) {
				accounts.setToken(world(), tokenLogin, null);
				save();
			}
			openForm(tokenLogin, WELCOME);
			status = "Please log in again with your password.";
		} else if (reply == 3) {
			if (screen == CODE) { // the password is no longer right
				openForm(user.toString(), cancelTo);
			}
			pass.setLength(0);
			field = 1;
		}
		if (reply != 1 && reply != 21 && reply != 29) { // those three are waits; the login is still under way
			tokenLogin = passwordLogin = null;
		}
	}

	/** A login went through: the account goes first in the list; a password login with Remember me asks for a token. */
	private static void loggedIn(String name, boolean viaPassword) {
		String world = world(), base = GlobalJsonConfig.agentUrl();
		String old;
		synchronized (AcademyLogin.class) {
			accounts.played(world, name, System.currentTimeMillis());
			accounts.setCharacter(world, name, AcademyAccounts.key(name), AcademyHop.currentWorld()); // its own character, on this world
			AcademyAccounts.Account a = accounts.find(world, name);
			old = a == null ? null : a.token;
			if (viaPassword && !loginRemember) {
				accounts.setToken(world, name, null);
			}
			save();
		}
		if (!viaPassword) {
			return;
		}
		if (!loginRemember) {
			if (old != null) {
				AcademyLoginToken.revokeLater(base, AcademyAccounts.key(name), old);
			}
			return;
		}
		AcademyLoginToken.issueWhenKeyed(base, AcademyAccounts.key(name), AcademySession.key(), token -> {
			if (token == null) {
				return;
			}
			synchronized (AcademyLogin.class) {
				accounts.setToken(world, name, token);
				save();
			}
			if (Player.password != null && Player.password.toString().indexOf(CODE_AFTER) >= 0) {
				Player.password = JagString.of(token); // a code works once: a hop or a rejoin logs in with the token
			}
			if (old != null) {
				AcademyLoginToken.revoke(base, AcademyAccounts.key(name), old);
			}
		});
	}

	private static synchronized void save() {
		accounts.save(AcademyAccounts.dir());
	}

	/** A name as the game shows it, 530's title case ("woox" is "Woox"); the accounts are found by it as by the typed one. */
	private static String shown(String name) {
		return JagString.of(name).toBase37Name().toTitleCase().toString();
	}

	/** A password of [n] characters as the box draws it: a star each, to [STARS] (a longer one is all there, drawn no wider). */
	static String stars(int n) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < Math.min(n, STARS); i++) {
			b.append('*');
		}
		return b.toString();
	}

	private AcademyLogin() {
	}

	/** The HD window mode the login screen left for software (it draws only there), restored at the next login; 0 when none. */
	private static int hdMode;

	/** In HD (a logout, a start in HD): to software, as ::wm0 and the test client's "hd off" switch, remembering the mode. */
	private static void leaveHd() {
		hdMode = DisplayMode.getWindowMode();
		DisplayMode.resizableSD = true;
		DisplayMode.setWindowMode(false, 0, -1, -1);
	}

	/** In the game again: back to the HD mode the login screen left, as the test client's "hd on" switches. */
	static void loggedIn() {
		resume = null; // the login a client update interrupted is back in: the next logout stays one
		AcademyRejoin.stop();
		if (hdMode == 0 || GlRenderer.enabled) {
			return;
		}
		int mode = hdMode;
		hdMode = 0;
		DisplayMode.resizableSD = false;
		DisplayMode.setWindowMode(false, mode, mode == 3 ? Preferences.fullScreenWidth : -1, mode == 3 ? Preferences.fullScreenHeight : -1);
	}

	/** Back from the game (a logout, a hop's logout): the typed password goes and the box starts from its home screen. */
	static void toTitle() {
		worldPicked = false; // academy: a new visit to the title screen: the AI's world may be chosen again
		defaultedFor = null;
		pass.setLength(0);
		confirm.setLength(0);
		code.setLength(0);
		if (loaded) {
			home();
		}
		rejoinAfterUpdate();
	}

	/** The line at the top of the box: the server's answer, or the world hopper's (AcademyHop). */
	static String status() {
		return status;
	}

	/** The box's bottom edge on the canvas: the phone moves the game up so its keyboard leaves the box in sight. */
	public static int boxBottom() {
		return oy + BOX_Y + BOX_H;
	}

	public static void setStatus(String s) {
		status = s;
	}
}
