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
 * - Welcome back (PLAY), where the client starts with a remembered account: one click (or Enter) for the character last
 *   played, and "Different character" for the list;
 * - the list (HOME): the account's characters on every world (AcademyCharacters), the last chosen first, each with its
 *   world, combat and total level; a click hops to the character's world and logs it in with the account's token, the ×
 *   of a hovered row deletes it (DELETE: the account's password, and its code where two-factor is on), New character
 *   makes one on the world the World button has selected, Switch account lists the accounts this computer remembers
 *   (ACCOUNTS), each with a × that removes it from this computer after a confirm saying the account itself is not deleted.
 * Every typed field sits in a well (a dark inset in the box's own colours), its label right-aligned beside it. The title of
 * a screen stays; what the world or the hopper answers is a line under it (two where the text needs them), in orange.
 * "Remember me" keeps a per-device token from the world (AcademyLoginToken), never the password; the accounts are kept
 * per world address in title/accounts.json (AcademyAccounts). Worlds are the World Hopper's, graphics and audio the in-game
 * settings'. Login goes through LoginManager.startLogin.
 * At the bottom left, OSRS's "World N / Click to switch" opens its world select (AcademyWorldSelect); picking a world
 * sets the world the login goes to. With a remembered account, a line under the box says what the account's AIs are
 * doing (AcademyAgents: "Your AI is playing Kestrel on Quest (world 8)"); when an AI plays the character about to log in
 * on another world, the selector moves to that world once (logging in there takes over as co-pilot), and a world the
 * player picks instead gets "Go to world N". At the bottom right, the same button opens the Discord (GlobalJsonConfig.discordUrl).
 * While the selected world has a holiday event on, its line shows at the bottom centre over its own background (AcademySeason).
 * The title art in title/ is optional: without it the box and
 * buttons are drawn plain on black.
 *
 * The screen is drawn at the 2004 title's size (766x503) into an offscreen frame, flames and all, and that frame
 * is scaled to cover the canvas, so the art, the torches and the box stay together at any window size. Clicks are
 * mapped back through the same transform.
 */
public final class AcademyLogin {
	static final int W = 766, H = 503;
	private static final int YELLOW = 0xffff00, WHITE = 0xffffff, X_RED = 0xff3030, ORANGE = 0xff981f, GREY = 0xc8c8c8;
	private static final int BOX_X = 203, BOX_Y = 170, CX = W / 2, LEFT_X = 303, RIGHT_X = 463;
	private static final int BOX_W = 360, BOX_H = 200, BUTTON_W = 147, BUTTON_H = 41; // the plain box and buttons, without the art
	// rows from the box's top (the approved mocks' geometry)
	private static final int BTN_Y = 148, WELCOME_BTN_Y = 120, LINK_Y = 184, USER_Y = 70, PASS_Y = 92, TICK_Y = 103;
	private static final int CREATE_Y = 62, CREATE_ROW = 22;
	/** A field's label column on the login and create screens: labels end here, their wells start 8 px on. */
	private static final int LABEL_X = CX - 52, WELL_W = 170;
	private static final int PLAY_W = 300, PLAY_H = 56, PLAY_Y = 94, OTHER_Y = 150; // Welcome back's two buttons (their middles)
	private static final String OTHER = "Different character";
	private static final String TICK_LABEL = "Remember me";
	private static final String NAME_RULE = "Names are 1-12 letters, numbers and spaces.";
	/** The widest line under a title: wider text wraps to a second line. */
	private static final int LINE_W = 340;
	/** The longest password: the world's core.net.registry.AccountRegister.PASSWORD_MAX (what the login's block carries). */
	static final int PASSWORD_MAX = 50;
	private static final int STARS = 16; // the most stars a password is drawn as: 20 and the caret ran past the box

	/** The box's state (tc login sets it to WELCOME, then clicks Existing User, then the first row of HOME). */
	static final int WELCOME = 0, FORM = 1, CREATE = 2, HOME = 3, CONFIRM = 4, ACCOUNTS = 5, NEWCHAR = 6, DELETE = 7, CODE = 8, PLAY = 9;
	// HOME's and ACCOUNTS' list: an inset of rows as the world switcher draws its list, scrolled by the wheel and a slim bar
	static final int LIST_TOP = 32, LIST_W = 336, ROW_H = 18, ROWS = 5, BAR_W = 6;
	static final int COL_NAME = 8, COL_WORLD = 120, COL_CB = 186, COL_TOTAL = 246, COL_COUNT = 150;
	private static String charsAccount, charsToken; // the account a character login is for, and its token
	static String pendingName; // a character waiting for its world's hop
	private static String charLogin, charName; // the account a character login is for, and its name
	private static int pendingWorld;
	static int screen = WELCOME;
	private static int cancelTo = WELCOME; // where Existing User's and Create's Cancel go
	static int scroll; // the first row HOME's or ACCOUNTS' list shows
	private static boolean dragging; // the list's bar is held
	/** An account signed in without Remember me: its token is in memory only, and HOME plays from it. */
	static AcademyAccounts.Account memory;
	/** DELETE's character, and the account's own words when the world asks for a code there too. */
	static AcademyCharacters.Group deleting;
	private static boolean deleteCode, deleteBusy;
	private static final java.util.Map<String, Integer> counts = new java.util.HashMap<>(); // ACCOUNTS' character counts, as each account's list came
	private static List<AcademyCharacters.Char> counted;

	private static boolean loaded;
	private static SoftwareSprite bg, logo, box, button, play, frame, tickOn, tickOff, combatIcon, totalIcon;
	static AcademyAccounts accounts;
	private static final StringBuilder user = new StringBuilder(), pass = new StringBuilder(), confirm = new StringBuilder();
	private static final StringBuilder code = new StringBuilder(); // CODE's field; the password it goes with stays in [pass]
	private static boolean codeByGame; // the code was asked by the game login, not the sign-in
	static int field = 0; // FORM: 0 name, 1 password; CREATE: 0 name, 1 password, 2 confirm; DELETE: 0 password, 1 code
	private static long handledClick = -1L;
	static String status = "";
	private static String[] suggestions = new String[0];
	private static boolean creating; // a register call is out (CreateManager)
	private static String removing; // CONFIRM's account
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
		play = button == null ? null : wideButton(PLAY_W, PLAY_H);
		tickOn = resource("/academy/login/tick-on.png");
		tickOff = resource("/academy/login/tick-off.png");
		combatIcon = resource("/academy/login/combat.png"); // the quest tab's own icons (sprites/academy/questtab): crossed swords, the stats bars
		totalIcon = resource("/academy/login/total.png");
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

	/** The screen to start from: Welcome back's one click (PLAY) for the last account, else its name in the form, else the
	 *  Welcome box. */
	private static void home() {
		if (homeAccount() != null) {
			openHome();
			screen = PLAY;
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

	static SoftwareSprite load(String path) {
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
		AcademySeason.poll();
		if (screen == HOME || screen == PLAY) {
			AcademyAccounts.Account a = homeAccount();
			if (a == null) { // a hop to a world this computer has no token for
				home();
			} else {
				charactersOf(a);
				if (screen == PLAY && !AcademyCharacters.busy && AcademyCharacters.state.isEmpty() && AcademyCharacters.list.isEmpty()
						&& AcademyAccounts.key(a.name).equals(AcademyCharacters.account)) {
					openHome(); // no character to play yet: the list says so, with New character
				}
			}
		}
		handleCreateReply();
		handleSignIn();
		handleCharacters();
		handleDelete();
		handleList();
		handleResume();
		handleRejoin();
		if (!busy() && LoginManager.step == 0 && !AcademyHop.hopping()) {
			AcademyHandover.title();
		}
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
						if (rememberedPlays() && AcademyRejoin.anew.test(playing())) {
							return;
						}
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
		} else if (AcademyRejoin.covering()) { // refused, or given up: the title screen says why
			AcademyRejoin.uncover();
			AcademyRejoin.titleMusic();
		}
	}

	/**
	 * Whether a session that ends now ends for the world's update and is one to go back into: not the person's own logout
	 * or hop in the timer's last seconds, nor one this client holds no login for.
	 */
	static boolean rejoins() {
		return AcademyRejoin.updateEnded(Player.rebootTimer) && Player.usernameInput != null && !loginGivenBack
			&& Protocol.logoutOnDisconnectTimer == 0 && !AcademyHop.hopping();
	}

	/** Back on the title screen: a session the update timer ran out under rejoins by itself, if this client still holds its login. */
	private static void rejoinAfterUpdate() {
		if (AcademyRejoin.updateEnded(Player.rebootTimer) && loginGivenBack) {
			status = AcademyRejoin.NO_LOGIN;
			return;
		}
		if (!rejoins()) {
			return;
		}
		AcademyRejoin.start(AcademyHop.currentWorld(), System.currentTimeMillis());
		status = AcademyRejoin.LINE;
		AcademyUpdate.dropped(playing()); // a client update staged for this ship relaunches and logs back in itself (handleResume)
	}

	static boolean givenBack() {
		return loginGivenBack;
	}

	static void givenBack(boolean is) {
		loginGivenBack = is;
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

	/** Whether the character in the game is the remembered account's, which a client or a page started anew can log back in; a watch is not a login of it. */
	private static boolean rememberedPlays() {
		String[] who = playing();
		return who != null && who[1].equals(selected()) && !AcademyWatch.on();
	}

	/** Whether the login an update interrupted is still to go on by itself in this client, the one started anew. */
	public static boolean resuming() {
		return resume != null || !resumeRead && AcademyUpdate.handoff != null && AcademyUpdate.handoff.resumes();
	}

	/** The person ended that login, on the page's picture of the game they left. */
	public static void forgetResume() {
		resume = null;
		resumeRead = true;
		pendingName = null;
		AcademyHop.forget();
		AcademyRejoin.cancel();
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
		List<AcademyCharacters.Char> list = AcademyCharacters.list;
		if (list != counted && !AcademyCharacters.account.isEmpty()) { // ACCOUNTS' count for the account whose list came
			counted = list;
			counts.put(AcademyCharacters.account, AcademyCharacters.groups(list).size());
		}
	}

	/** HOME's account: one signed in without Remember me (its token in memory only), else the last remembered one with a
	 *  token; null when there is none. */
	static AcademyAccounts.Account homeAccount() {
		if (memory != null) {
			return memory;
		}
		List<AcademyAccounts.Account> one = accounts.oneClick(world());
		return one.isEmpty() ? null : one.get(0);
	}

	/** The in-memory account's token is given back: another account is HOME's now. */
	private static void forgetMemory() {
		if (memory != null) {
			AcademyLoginToken.revokeLater(GlobalJsonConfig.agentUrl(), AcademyAccounts.key(memory.name), memory.token);
			memory = null;
		}
	}

	private static void openHome() {
		status = "";
		screen = HOME;
		scroll = 0;
	}

	/** An ACCOUNTS row's account becomes HOME's; one without a token asks for its password. */
	private static void pickAccount(AcademyAccounts.Account a) {
		forgetMemory();
		if (a.token == null) {
			status = "";
			openForm(shown(a.name), ACCOUNTS);
			return;
		}
		synchronized (AcademyLogin.class) {
			accounts.played(world(), a.name, System.currentTimeMillis());
			save();
		}
		openHome();
	}

	/** Cancel's way back to [to]: HOME or ACCOUNTS while they have something to show, else the start. */
	private static void back(int to) {
		status = "";
		suggestions = new String[0];
		if (to == HOME && homeAccount() != null) {
			openHome();
		} else if (to == ACCOUNTS && !accounts.all(world()).isEmpty()) {
			screen = ACCOUNTS;
			scroll = 0;
		} else if (to == HOME || to == ACCOUNTS) {
			home();
		} else {
			screen = to;
		}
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

	/** [a]'s characters, asked for once each visit to the title screen (AcademyCharacters.list holds them once they come). */
	private static void charactersOf(AcademyAccounts.Account a) {
		String k = AcademyAccounts.key(a.name);
		if (a.token != null && !k.equals(askedFor) && !AcademyCharacters.busy) {
			askedFor = k;
			AcademyCharacters.load(GlobalJsonConfig.agentUrl(), k, a.token);
		}
	}

	private static String askedFor;

	/** The character [a] last chose or played: its name as the world keys it. */
	private static String chosen(AcademyAccounts.Account a) {
		return a.character != null ? a.character : AcademyAccounts.key(a.name);
	}

	/** HOME's rows: [chars] a row a character, [chosen] (the account's last chosen) first, then the rest by progress. */
	static List<AcademyCharacters.Group> homeOrder(List<AcademyCharacters.Char> chars, String chosen) {
		List<AcademyCharacters.Group> rows = new java.util.ArrayList<>(AcademyCharacters.groups(chars));
		for (int i = 0; i < rows.size(); i++) {
			if (rows.get(i).name.equals(chosen)) {
				rows.add(0, rows.remove(i));
				break;
			}
		}
		return rows;
	}

	/** HOME's rows for its account; none before its list came. */
	private static List<AcademyCharacters.Group> homeRows() {
		AcademyAccounts.Account a = homeAccount();
		return a == null || !AcademyAccounts.key(a.name).equals(AcademyCharacters.account) ? java.util.Collections.emptyList()
			: homeOrder(AcademyCharacters.list, chosen(a));
	}

	/** The world a click on [g]'s row plays: the chosen character's chosen world where it has a save there (the world
	 *  select's pick, an AI's world), else its most progressed one. */
	static AcademyCharacters.Char worldOf(AcademyAccounts.Account a, AcademyCharacters.Group g) {
		if (g.name.equals(chosen(a))) {
			for (AcademyCharacters.Char c : g.worlds) {
				if (c.worldId == a.world) {
					return c;
				}
			}
		}
		return g.main();
	}

	/** [a]'s character [ch] on world [w], by the account's token. */
	private static void playAs(AcademyAccounts.Account a, String ch, int w) {
		if (a.token == null || (a != memory && ch.equals(AcademyAccounts.key(a.name)) && w == AcademyHop.currentWorld())) {
			play(a.name);
			return;
		}
		charsAccount = a.name;
		charsToken = a.token;
		playChar(new AcademyCharacters.Char(ch, "", w, AcademyHop.number(w), 0, 0, false, "nobody"));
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
		SoftwareSprite art = AcademySeason.background(bg);
		if (art != null) {
			art.renderResized(0, 0, W, H);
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
		String event = AcademySeason.line();
		if (event != null) { // a holiday event is on: its line at the bottom, between the two buttons
			Fonts.b12Full.renderCenter(text(event), ox + CX, worldButtonY() + 21, AcademySeason.colour(), 0);
		}
		switch (screen) {
			case FORM: drawForm(); break;
			case CREATE: drawCreate(mx, my); break;
			case PLAY: drawPlay(); break;
			case HOME: drawHome(mx, my); break;
			case ACCOUNTS: drawAccounts(mx, my); break;
			case CONFIRM: drawConfirm(); break;
			case NEWCHAR: drawNewChar(); break;
			case DELETE: drawDelete(); break;
			case CODE: drawCode(); break;
			default: drawWelcome(); break;
		}
		String updating = AcademyUpdate.banner(); // a client update's progress, under the box
		if (updating != null) {
			Fonts.b12Full.renderCenter(text(updating), ox + CX, oy + BOX_Y + BOX_H + 22, WHITE, 0);
		}
	}

	// ---- the lists: HOME's characters, ACCOUNTS' accounts ----

	/** The list's first row, from the box's top: under the title, or under the message when there is one. */
	private static int listTop() {
		int n = lines(message()).size();
		return n == 0 ? LIST_TOP : LIST_TOP + 12 + 13 * (n - 1);
	}

	/** The rows the list shows: five, fewer while a message takes their room. */
	private static int listRows() {
		return ROWS - (listTop() - LIST_TOP + ROW_H - 1) / ROW_H;
	}

	private static int listSize() {
		return screen == HOME ? homeRows().size() : accounts.all(world()).size();
	}

	private static int clampScroll(int s, int total) {
		return Math.max(0, Math.min(s, total - listRows()));
	}

	/** The list's inset (a dark well in the box's own edge colours, as the world switcher's list sits in its frame) and,
	 *  with more rows than it shows, the slim bar at its right. */
	private static void drawList(int total) {
		int lx = ox + CX - LIST_W / 2, top = y(listTop()), n = listRows(), h = n * ROW_H;
		SoftwareRaster.fillRectAlpha(lx - 2, top - 2, LIST_W + 4, h + 4, 0x000000, 90);
		SoftwareRaster.drawRect(lx - 2, top - 2, LIST_W + 4, h + 4, 0x2e2a24);
		SoftwareRaster.drawRect(lx - 1, top - 1, LIST_W + 2, h + 2, 0x726451);
		if (total > n) {
			int bx = lx + LIST_W - BAR_W, th = thumb(n, total), ty = top + 1 + (h - th - 2) * scroll / (total - n);
			SoftwareRaster.fillRect(bx, top, BAR_W, h, 0x1e1a14);
			SoftwareRaster.fillRect(bx + 1, ty, BAR_W - 2, th, 0x6b5f4e);
			SoftwareRaster.drawRect(bx, ty - 1, BAR_W, th + 2, 0x2e2a24);
		}
	}

	private static int thumb(int rows, int total) {
		return Math.max(12, rows * ROW_H * rows / total);
	}

	/** The list's row under (x, y) in the box's frame (an index into the whole list), or -1. */
	private static int rowAt(int x, int y, int total) {
		int top = BOX_Y + listTop(), left = CX - LIST_W / 2, n = listRows();
		if (y < top || y >= top + n * ROW_H || x < left || x >= rowRight(total)) {
			return -1;
		}
		int i = scroll + (y - top) / ROW_H;
		return i < total ? i : -1;
	}

	/** The rows' right end, in the box's frame: the bar's left edge when there is one. */
	private static int rowRight(int total) {
		return CX + LIST_W / 2 - (total > listRows() ? BAR_W + 1 : 0);
	}

	/** Where a row's × starts, in the box's frame: HOME's on a hovered row, ACCOUNTS' on every row. */
	private static int xLeft(int total) {
		return rowRight(total) - (screen == HOME ? 15 : 18);
	}

	private static boolean onX(int x, int total) {
		return x >= xLeft(total) - 4 && x < xLeft(total) + 12;
	}

	/** A click on the list's bar: the list goes to where it was clicked, and follows the mouse while it is held. */
	private static boolean clickBar(int x, int y, int total) {
		int top = BOX_Y + listTop(), right = CX + LIST_W / 2;
		if (total <= listRows() || x < right - BAR_W || x >= right || y < top || y >= top + listRows() * ROW_H) {
			return false;
		}
		dragging = true;
		scrollTo(y, total);
		return true;
	}

	private static void scrollTo(int y, int total) {
		int n = listRows(), th = thumb(n, total), track = Math.max(1, n * ROW_H - th - 2);
		scroll = clampScroll(Math.round((y - (BOX_Y + listTop()) - th / 2f) * (total - n) / track), total);
	}

	/** Every loop on a list: the wheel over it scrolls it, a held bar drags it. */
	private static void handleList() {
		if (screen != HOME && screen != ACCOUNTS) {
			dragging = false;
			return;
		}
		int total = listSize();
		if (dragging) {
			if (Mouse.pressedButton == 1) {
				scrollTo(Mouse.lastMouseY - oy, total);
			} else {
				dragging = false;
			}
		}
		int mx = Mouse.lastMouseX - ox, my = Mouse.lastMouseY - oy, top = BOX_Y + listTop();
		if (MouseWheel.wheelRotation != 0 && Math.abs(mx - CX) <= LIST_W / 2 && my >= top && my < top + listRows() * ROW_H) {
			scroll += MouseWheel.wheelRotation;
		}
		scroll = clampScroll(scroll, total);
	}

	/** PLAY: the character last played, in one click. */
	private static void drawPlay() {
		AcademyAccounts.Account a = homeAccount();
		if (a == null) {
			return;
		}
		title("Welcome back", 34);
		say(message(), 49);
		int cx = ox + CX, cy = y(PLAY_Y), w = AcademyHop.number(lastWorld(a));
		if (play != null) {
			play.render(cx - PLAY_W / 2, cy - PLAY_H / 2);
		} else {
			SoftwareRaster.fillRect(cx - PLAY_W / 2, cy - PLAY_H / 2, PLAY_W, PLAY_H, 0x202020);
			SoftwareRaster.drawRect(cx - PLAY_W / 2, cy - PLAY_H / 2, PLAY_W, PLAY_H, WHITE);
		}
		Fonts.b12Full.renderCenter(text("Play as " + shown(last(a))), cx, cy + 1, WHITE, 0);
		Fonts.p11Full.renderCenter(text(w > 0 ? "World " + w : "Click to play"), cx, cy + 16, YELLOW, 0);
		button(cx, y(OTHER_Y), OTHER);
	}

	/** The character PLAY plays: the account's last chosen, or its first where the list has come without that one. */
	static String last(AcademyAccounts.Account a) {
		List<AcademyCharacters.Group> rows = homeRows();
		return rows.isEmpty() ? chosen(a) : rows.get(0).name;
	}

	private static int lastWorld(AcademyAccounts.Account a) {
		List<AcademyCharacters.Group> rows = homeRows();
		return !rows.isEmpty() ? worldOf(a, rows.get(0)).worldId : a.world > 0 ? a.world : AcademyHop.currentWorld();
	}

	private static void playLast() {
		AcademyAccounts.Account a = homeAccount();
		if (a != null) {
			status = "";
			playAs(a, last(a), lastWorld(a));
		}
	}

	/** HOME: the account's characters, a row each with its world, combat and total; a click plays one, a hovered row's ×
	 *  deletes it. */
	private static void drawHome(int mx, int my) {
		AcademyAccounts.Account a = homeAccount();
		if (a == null) {
			return;
		}
		String said = message();
		title("Welcome back, " + shown(a.name), 24);
		say(said, 38);
		List<AcademyCharacters.Group> rows = homeRows();
		drawList(rows.size());
		int lx = ox + CX - LIST_W / 2, top = y(listTop()), n = listRows();
		if (rows.isEmpty()) {
			String empty = AcademyCharacters.busy || !AcademyAccounts.key(a.name).equals(AcademyCharacters.account) ? "Loading your characters..." : "No characters yet: make one.";
			Fonts.p12Full.renderCenter(text(empty), ox + CX, top + n * ROW_H / 2 + 4, WHITE, 0);
		}
		int hover = rowAt(mx, my, rows.size()), w = rowRight(rows.size()) - (CX - LIST_W / 2);
		String first = chosen(a);
		for (int i = scroll; i < rows.size() && i < scroll + n; i++) {
			AcademyCharacters.Group g = rows.get(i);
			boolean chosen = i == 0 && g.name.equals(first), hot = i == hover;
			int ry = top + (i - scroll) * ROW_H, base = ry + 13;
			if (chosen || hot) {
				SoftwareRaster.fillRectAlpha(lx, ry, w, ROW_H - 1, 0x5d5447, hot ? 200 : 140);
			} else if (i % 2 == 0) {
				SoftwareRaster.fillRectAlpha(lx, ry, w, ROW_H - 1, 0x000000, 50);
			}
			AcademyCharacters.Char c = worldOf(a, g);
			Fonts.b12Full.renderLeft(text(shown(g.name)), lx + COL_NAME, base, chosen || hot ? YELLOW : WHITE, 0);
			Fonts.p11Full.renderLeft(text(AcademyCharacters.shownName(c.world)), lx + COL_WORLD, base, GREY, 0);
			if (combatIcon != null) {
				combatIcon.render(lx + COL_CB, ry);
			}
			Fonts.p12Full.renderLeft(text(String.valueOf(c.combat)), lx + COL_CB + 20, base, YELLOW, 0);
			if (totalIcon != null) {
				totalIcon.render(lx + COL_TOTAL, ry);
			}
			Fonts.p12Full.renderLeft(text(c.total > 0 ? String.valueOf(c.total) : "-"), lx + COL_TOTAL + 20, base, YELLOW, 0);
			if (hot) {
				Fonts.b12Full.renderLeft(text("\u00d7"), ox + xLeft(rows.size()), base, onX(mx, rows.size()) ? X_RED : WHITE, 0);
			}
		}
		button(ox + LEFT_X, y(BTN_Y), "New character");
		button(ox + RIGHT_X, y(BTN_Y), "Switch account");
	}

	private static void clickHome(int x, int y) {
		AcademyAccounts.Account a = homeAccount();
		if (a == null) {
			return;
		}
		List<AcademyCharacters.Group> rows = homeRows();
		if (clickBar(x, y, rows.size())) {
			return;
		}
		int row = rowAt(x, y, rows.size());
		if (row >= 0) {
			AcademyCharacters.Group g = rows.get(row);
			if (onX(x, rows.size())) {
				openDelete(g);
			} else {
				status = "";
				playAs(a, g.name, worldOf(a, g).worldId);
			}
		} else if (hit(LEFT_X, BOX_Y + BTN_Y, x, y) && !AcademyCharacters.busy) {
			charsAccount = a.name;
			charsToken = a.token;
			user.setLength(0);
			AcademyCharacters.state = "";
			status = "";
			screen = NEWCHAR;
		} else if (hit(RIGHT_X, BOX_Y + BTN_Y, x, y)) {
			status = "";
			screen = ACCOUNTS;
			scroll = 0;
		}
	}

	/** ACCOUNTS: the accounts this computer remembers, HOME's first; a click makes one HOME's, its × removes it from here. */
	private static void drawAccounts(int mx, int my) {
		List<AcademyAccounts.Account> all = accounts.all(world());
		title("Accounts on this computer", 24);
		say(message(), 38);
		drawList(all.size());
		int lx = ox + CX - LIST_W / 2, top = y(listTop()), n = listRows();
		if (all.isEmpty()) {
			Fonts.p12Full.renderCenter(text("None yet: log in to one."), ox + CX, top + n * ROW_H / 2 + 4, WHITE, 0);
		}
		int hover = rowAt(mx, my, all.size()), w = rowRight(all.size()) - (CX - LIST_W / 2);
		boolean xHot = onX(mx, all.size());
		for (int i = scroll; i < all.size() && i < scroll + n; i++) {
			AcademyAccounts.Account a = all.get(i);
			boolean home = i == 0 && memory == null && a.token != null, hot = i == hover && !xHot;
			int ry = top + (i - scroll) * ROW_H, base = ry + 13;
			if (home || hot) {
				SoftwareRaster.fillRectAlpha(lx, ry, w, ROW_H - 1, 0x5d5447, hot ? 200 : 140);
			} else if (i % 2 == 0) {
				SoftwareRaster.fillRectAlpha(lx, ry, w, ROW_H - 1, 0x000000, 50);
			}
			Fonts.b12Full.renderLeft(text(shown(a.name)), lx + COL_NAME, base, home || hot ? YELLOW : WHITE, 0);
			Integer count = counts.get(AcademyAccounts.key(a.name));
			if (count != null) {
				Fonts.p11Full.renderLeft(text(count + (count == 1 ? " character" : " characters")), lx + COL_COUNT, base, GREY, 0);
			}
			Fonts.b12Full.renderLeft(text("\u00d7"), ox + xLeft(all.size()), base, i == hover && xHot ? X_RED : WHITE, 0);
		}
		button(ox + LEFT_X, y(BTN_Y), "Log in to another");
		button(ox + RIGHT_X, y(BTN_Y), "Back");
	}

	private static void clickAccounts(int x, int y) {
		List<AcademyAccounts.Account> all = accounts.all(world());
		if (clickBar(x, y, all.size())) {
			return;
		}
		int row = rowAt(x, y, all.size());
		if (row >= 0) {
			if (onX(x, all.size())) {
				removing = all.get(row).name;
				status = "";
				screen = CONFIRM;
			} else {
				pickAccount(all.get(row));
			}
		} else if (hit(LEFT_X, BOX_Y + BTN_Y, x, y)) {
			status = "";
			openForm("", ACCOUNTS);
		} else if (hit(RIGHT_X, BOX_Y + BTN_Y, x, y)) {
			back(HOME);
		}
	}

	// ---- a typed field: its label right-aligned, a well beside it with the value and, focused, the caret ----

	private static void field(String label, String value, int row, boolean focused, int labelX, int w) {
		Font f = Fonts.b12Full;
		int yy = y(row), x = ox + labelX;
		f.renderRight(text(label), x, yy, WHITE, 0);
		SoftwareRaster.fillRectAlpha(x + 8, yy - 13, w, 17, 0x000000, 110);
		SoftwareRaster.drawRect(x + 7, yy - 14, w + 2, 19, 0x2e2a24);
		SoftwareRaster.drawRect(x + 8, yy - 13, w, 17, 0x726451);
		f.renderLeft(text(value), x + 13, yy, WHITE, 0);
		if (focused) {
			caret(f, x + 13 + width(value, f), yy);
		}
	}

	/** The label column that centres [label] and a well [w] wide together in the box. */
	private static int pairX(String label, int w) {
		int lw = width(label, Fonts.b12Full);
		return CX - (lw + 8 + w) / 2 + lw;
	}

	/** Whether a tap at x, y is on a line typed into: the browser client opens the phone's keyboard there. */
	public static boolean typesAt(int x, int y) {
		return Math.abs(x - ox - W / 2) <= BOX_W / 2 && fieldAt(y, fieldRows()) >= 0;
	}

	/** The middle of the line being typed on, on the canvas, or -1 with none: a phone's keyboard must leave it in sight. */
	public static int typedLine() {
		int[] rows = fieldRows();
		return rows.length == 0 ? -1 : y(rows[field >= 0 && field < rows.length ? field : 0]) - 5;
	}

	/** The screen's typed fields, as rows from the box's top. */
	private static int[] fieldRows() {
		int top = createTop();
		switch (screen) {
			case FORM: return new int[] {USER_Y, PASS_Y};
			case CREATE: return new int[] {top, top + CREATE_ROW, top + 2 * CREATE_ROW};
			case NEWCHAR: case CODE: return new int[] {82};
			case DELETE: return deleteCode ? new int[] {76, 98} : new int[] {82};
			default: return new int[0];
		}
	}

	/** Which of the fields at [rows] (from the box's top) a click at [y] is on, or -1. */
	private static int fieldAt(int y, int... rows) {
		for (int i = 0; i < rows.length; i++) {
			if (y >= BOX_Y + rows[i] - 15 && y < BOX_Y + rows[i] + 6) {
				return i;
			}
		}
		return -1;
	}

	/** NEWCHAR: the new character's name; it is made on the world the World button has selected, and played. */
	private static void drawNewChar() {
		String said = message();
		boolean two = lines(said).size() > 1;
		title("New character", two ? 32 : 40);
		say(said, two ? 47 : 56);
		field("Name:", user.toString(), 82, true, pairX("Name:", 200), 200);
		button(ox + LEFT_X, y(BTN_Y), AcademyCharacters.busy ? "Creating..." : "Create");
		button(ox + RIGHT_X, y(BTN_Y), "Cancel");
	}

	/** The world a new character is made on: the one selected ([current]) where it takes new characters; null where not. */
	static AcademyCharacters.World newCharWorld(List<AcademyCharacters.World> worlds, int current) {
		for (AcademyCharacters.World w : worlds) {
			if (w.id == current) {
				return w;
			}
		}
		return null;
	}

	private static void createChar() {
		String name = user.toString().trim();
		if (AcademyCharacters.busy) {
			return;
		}
		if (!name.matches("[A-Za-z0-9 _]{1,12}")) {
			AcademyCharacters.state = NAME_RULE;
			return;
		}
		AcademyCharacters.World w = newCharWorld(AcademyCharacters.worlds, AcademyHop.currentWorld());
		if (w == null) {
			AcademyCharacters.state = "World " + AcademyHop.number(AcademyHop.currentWorld()) + " takes no new characters: pick another.";
			return;
		}
		status = "";
		AcademyCharacters.create(GlobalJsonConfig.agentUrl(), AcademyAccounts.key(charsAccount), charsToken, w, name);
	}

	private static void clickNewChar(int x, int y) {
		if (hit(LEFT_X, BOX_Y + BTN_Y, x, y)) {
			createChar();
		} else if (hit(RIGHT_X, BOX_Y + BTN_Y, x, y)) {
			AcademyCharacters.state = "";
			back(HOME);
		}
	}

	// ---- DELETE: a character of HOME's account, with the account's password (and its code where two-factor is on) ----

	private static volatile Map<?, ?> deleted; // the world's answer to a delete (an empty map: no answer)

	private static void openDelete(AcademyCharacters.Group g) {
		deleting = g;
		deleteCode = false;
		pass.setLength(0);
		code.setLength(0);
		field = 0;
		status = "";
		screen = DELETE;
	}

	private static void drawDelete() {
		String said = message();
		List<String> l = lines(said);
		title("Delete " + shown(deleting.name) + "?", 30);
		if (l.isEmpty()) {
			Fonts.p12Full.renderCenter(text("Its levels, items and bank go for good."), ox + CX, y(50), WHITE, 0);
		} else {
			say(said, l.size() > 1 ? 46 : 50);
		}
		int lx = pairX("Password:", 180);
		field("Password:", stars(pass.length()), deleteCode ? 76 : 82, field == 0, lx, 180);
		if (deleteCode) {
			field("Code:", code.toString(), 98, field == 1, lx, 180);
		}
		Fonts.p11Full.renderCenter(text(deleteCode ? "Your account's password and code, to confirm." : "Your account's password, to confirm."), ox + CX, y(deleteCode ? 118 : 106), GREY, 0);
		button(ox + LEFT_X, y(BTN_Y), deleteBusy ? "Deleting..." : "Delete");
		button(ox + RIGHT_X, y(BTN_Y), "Cancel");
	}

	private static void clickDelete(int x, int y) {
		int f = deleteCode ? fieldAt(y, 76, 98) : fieldAt(y, 82);
		if (hit(LEFT_X, BOX_Y + BTN_Y, x, y)) {
			deleteChar();
		} else if (hit(RIGHT_X, BOX_Y + BTN_Y, x, y) && !deleteBusy) {
			deleting = null;
			pass.setLength(0);
			code.setLength(0);
			back(HOME);
		} else if (f >= 0) {
			field = f;
		}
	}

	private static void deleteChar() {
		AcademyAccounts.Account a = homeAccount();
		if (deleteBusy || a == null || a.token == null) {
			return;
		}
		if (pass.length() == 0) {
			status = "Enter your account's password.";
			field = 0;
			return;
		}
		if (deleteCode && code.toString().trim().isEmpty()) {
			status = "Enter the code from your authenticator app.";
			field = 1;
			return;
		}
		if (!privateLink(GlobalJsonConfig.agentUrl())) { // the password crosses the network only where it stays private
			status = "This world has no secure link: delete it on the website's Account page.";
			return;
		}
		deleteBusy = true;
		status = "Deleting " + shown(deleting.name) + "...";
		AcademyCharacters.delete(GlobalJsonConfig.agentUrl(), AcademyAccounts.key(a.name), a.token, deleting, pass.toString(), code.toString().trim(),
			m -> deleted = m == null ? java.util.Collections.emptyMap() : m);
	}

	/** The world's answer to a delete, on the game thread: HOME without the character, else why not under the title. */
	private static void handleDelete() {
		Map<?, ?> m = deleted;
		if (m == null) {
			return;
		}
		deleted = null;
		deleteBusy = false;
		String why = deleteMessage(m);
		if (why == null) {
			deleting = null;
			pass.setLength(0);
			code.setLength(0);
			openHome();
			return;
		}
		status = why;
		if ("code".equals(m.get("error")) || "code_wrong".equals(m.get("error"))) {
			deleteCode = true;
			code.setLength(0);
			field = 1;
		} else if ("login".equals(m.get("error"))) {
			pass.setLength(0);
			field = 0;
		}
	}

	/** What the box says of the world's answer [m] to a delete; null when the character went. */
	static String deleteMessage(Map<?, ?> m) {
		if (Boolean.TRUE.equals(m.get("ok"))) {
			return null;
		}
		Object e = m.get("error");
		if (e == null) {
			return "The world did not answer. Try again.";
		}
		switch (String.valueOf(e)) {
			case "login": return "That password is not right.";
			case "code": return "Enter the code from your authenticator app.";
			case "code_wrong": return "That code is not right. Each works once: try the next one.";
			case "code_wait": return "Too many codes tried. Wait a minute.";
			case "limit": return "Too many tries. Wait a few minutes.";
			case "refused": return String.valueOf(m.get("why"));
			default: return String.valueOf(e);
		}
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

	/** The screen's title, yellow, centred at [row]; a message goes under it ([say]), never over it. */
	private static void title(String own, int row) {
		Fonts.b12Full.renderCenter(text(own), ox + CX, y(row), YELLOW, 0);
	}

	/** What the box says under the title: the world's or the hopper's answer, else the character list's own. */
	private static String message() {
		if (!status.isEmpty()) {
			return status;
		}
		String said = AcademyCharacters.state;
		return screen == NEWCHAR || (screen == HOME || screen == PLAY) && !AcademyCharacters.busy ? said : "";
	}

	/** [said] as the lines under a title: sentence case, a long line wrapped at a space, two at most. */
	static List<String> lines(String said, java.util.function.ToIntFunction<String> width) {
		List<String> out = new java.util.ArrayList<>();
		String s = said == null ? "" : said.trim();
		if (s.isEmpty()) {
			return out;
		}
		s = Character.toUpperCase(s.charAt(0)) + s.substring(1);
		if (Character.isLetterOrDigit(s.charAt(s.length() - 1))) {
			s += ".";
		}
		for (String line : s.split("\n")) {
			while (width.applyAsInt(line) > LINE_W) {
				int cut = line.lastIndexOf(' ');
				while (cut > 0 && width.applyAsInt(line.substring(0, cut)) > LINE_W) {
					cut = line.lastIndexOf(' ', cut - 1);
				}
				if (cut <= 0) {
					break;
				}
				out.add(line.substring(0, cut));
				line = line.substring(cut + 1);
			}
			out.add(line);
		}
		return out.size() > 2 ? out.subList(0, 2) : out;
	}

	private static List<String> lines(String said) {
		return lines(said, s -> width(s, Fonts.p12Full));
	}

	/** [said] in orange under the title, its first line at [row]. */
	private static void say(String said, int row) {
		List<String> l = lines(said);
		for (int i = 0; i < l.size(); i++) {
			Fonts.p12Full.renderCenter(text(l.get(i)), ox + CX, y(row + 13 * i), ORANGE, 0);
		}
	}

	private static void drawWelcome() {
		String said = message();
		boolean two = lines(said).size() > 1;
		title("Welcome to RuneScape", two ? 66 : 80);
		say(said, two ? 82 : 96);
		button(ox + LEFT_X, y(WELCOME_BTN_Y), "New User");
		button(ox + RIGHT_X, y(WELCOME_BTN_Y), "Existing User");
	}

	private static void caret(Font f, int x, int y) {
		if ((System.currentTimeMillis() / 500) % 2 == 0) {
			f.renderLeft(text("|"), x, y, YELLOW, 0);
		}
	}

	private static void drawForm() {
		String said = message();
		boolean two = lines(said).size() > 1;
		title("Enter your username & password.", two ? 22 : 30);
		say(said, two ? 37 : 46);
		field("Username:", user.toString(), USER_Y, field == 0, LABEL_X, WELL_W);
		field("Password:", stars(pass.length()), PASS_Y, field == 1, LABEL_X, WELL_W);
		SoftwareSprite tick = accounts.remember() ? tickOn : tickOff;
		int tx = ox + tickX();
		if (tick != null) {
			tick.render(tx, y(TICK_Y));
		} else { // without the image: a small box in the plain buttons' colours, a yellow centre when ticked
			SoftwareRaster.fillRect(tx + 2, y(TICK_Y) + 2, 11, 11, 0x202020);
			SoftwareRaster.drawRect(tx + 2, y(TICK_Y) + 2, 11, 11, WHITE);
			if (accounts.remember()) {
				SoftwareRaster.fillRect(tx + 5, y(TICK_Y) + 5, 5, 5, YELLOW);
			}
		}
		Fonts.p11Full.renderLeft(text(TICK_LABEL), tx + 19, y(TICK_Y + 12), YELLOW, 0);
		button(ox + LEFT_X, y(BTN_Y), "Login");
		button(ox + RIGHT_X, y(BTN_Y), "Cancel");
		link(LINK_Y, "New here? ", "Create an account.");
	}

	private static int tickX() {
		return CX - 44;
	}

	// ---- the two-factor code ----

	private static final String LOST_A = "Lost the app and the codes? ", LOST_B = "Get back in.";
	/** The longest code: a recovery code's eleven characters, and a little room for spaces. */
	private static final int CODE_MAX = 16;

	private static final String CODE_TITLE = "Enter the code from your authenticator app.";

	private static void drawCode() {
		String said = message();
		boolean two = lines(said).size() > 1;
		title(CODE_TITLE, two ? 22 : 30);
		say(said, two ? 37 : 46);
		field("Code:", code.toString(), 82, true, pairX("Code:", 140), 140);
		Fonts.p11Full.renderCenter(text("Or a recovery code. Asked once on this computer."), ox + CX, y(106), WHITE, 0);
		button(ox + LEFT_X, y(BTN_Y), "Login");
		button(ox + RIGHT_X, y(BTN_Y), "Cancel");
		if (GlobalJsonConfig.siteUrl() != null) {
			link(LINK_Y, LOST_A, LOST_B);
		}
	}

	/** The world wants the account's code, or says [said] of the one it got; [byGame]: the game login asked. */
	private static void askCode(String said, boolean byGame) {
		codeByGame = byGame;
		status = screen == CODE && !CODE_TITLE.equals(said) ? said : "";
		code.setLength(0);
		screen = CODE;
	}

	private static void giveCode() {
		String c = code.toString().trim();
		if (c.isEmpty()) {
			status = "Enter a code.";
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

	/** OSRS's link line: [a] in yellow, [b] in white, then [c] in yellow, centred. */
	private static void link(int row, String a, String b, String c) {
		Font f = Fonts.p11Full;
		int x = ox + CX - (width(a, f) + width(b, f) + width(c, f)) / 2;
		f.renderLeft(text(a), x, y(row), YELLOW, 0);
		f.renderLeft(text(b), x + width(a, f), y(row), WHITE, 0);
		f.renderLeft(text(c), x + width(a, f) + width(b, f), y(row), YELLOW, 0);
	}

	private static void link(int row, String a, String b) {
		link(row, a, b, "");
	}

	private static boolean onLink(int row, String a, String b, int x, int y) {
		int w = width(a, Fonts.p11Full) + width(b, Fonts.p11Full);
		return y >= BOX_Y + row - 11 && y <= BOX_Y + row + 3 && Math.abs(x - CX) <= w / 2 + 2;
	}

	/** CREATE's first field row: under the title and its message, a little lower when the message takes two lines. */
	private static int createTop() {
		return lines(message()).size() > 1 || suggestions.length > 0 ? CREATE_Y + 6 : CREATE_Y;
	}

	private static void drawCreate(int mx, int my) {
		String said = message();
		boolean two = createTop() > CREATE_Y;
		title("Create a free account", two ? 20 : 24);
		say(suggestions.length > 0 ? said.split("\n")[0] : said, two ? 35 : 40);
		if (suggestions.length > 0) {
			int hover = suggestionAt(mx, my);
			int x = ox + suggestionsLeft();
			for (int i = 0; i < suggestions.length; i++) {
				int w = width(suggestions[i], Fonts.p11Full), color = i == hover ? YELLOW : WHITE;
				Fonts.p11Full.renderLeft(text(suggestions[i]), x, y(SUGGEST_Y), color, 0);
				SoftwareRaster.drawHorizontalLine(x, y(SUGGEST_Y + 2), w - 1, color);
				x += w + 12;
			}
		}
		String[] labels = {"Username:", "Password:", "Confirm:"};
		String[] values = {user.toString(), stars(pass.length()), stars(confirm.length())};
		for (int i = 0; i < 3; i++) {
			field(labels[i], values[i], createTop() + i * CREATE_ROW, i == field, LABEL_X, WELL_W);
		}
		button(ox + LEFT_X, y(BTN_Y), creating ? "Creating..." : "Create");
		button(ox + RIGHT_X, y(BTN_Y), "Cancel");
		link(LINK_Y, TERMS_A, TERMS_B, ".");
	}

	/** The row a taken name's suggestions are drawn on: the message's second line. */
	private static final int SUGGEST_Y = 48;
	// the terms a new account accepts: the website's /terms page, opened by its link
	static final String TERMS_A = "13+ only. Creating an account accepts the ", TERMS_B = "Terms";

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
		if (y < BOX_Y + SUGGEST_Y - 10 || y > BOX_Y + SUGGEST_Y + 3) {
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

	private static void drawConfirm() {
		title("Remove " + shown(removing) + " from this computer?", 50);
		Fonts.p12Full.renderCenter(text("Your account and its characters are not deleted:"), ox + CX, y(78), WHITE, 0);
		Fonts.p12Full.renderCenter(text("you can log in again with your password."), ox + CX, y(94), WHITE, 0);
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
	static void click(int x, int y) {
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
			case FORM: {
				int f = fieldAt(y, USER_Y, PASS_Y);
				if (hit(LEFT_X, BOX_Y + BTN_Y, x, y)) {
					login(user.toString(), pass.toString());
				} else if (hit(RIGHT_X, BOX_Y + BTN_Y, x, y)) {
					back(cancelTo);
				} else if (onLink(LINK_Y, "New here? ", "Create an account.", x, y)) {
					status = "";
					openCreate(cancelTo);
				} else if (y >= BOX_Y + TICK_Y - 2 && y <= BOX_Y + TICK_Y + 17
					&& x >= tickX() - 3 && x <= tickX() + 19 + width(TICK_LABEL, Fonts.p11Full) + 3) {
					accounts.setRemember(!accounts.remember());
					save();
				} else if (f >= 0) {
					field = f;
				}
				break;
			}
			case CREATE: {
				int top = createTop(), f = fieldAt(y, top, top + CREATE_ROW, top + 2 * CREATE_ROW);
				if (hit(LEFT_X, BOX_Y + BTN_Y, x, y)) {
					create();
				} else if (hit(RIGHT_X, BOX_Y + BTN_Y, x, y)) {
					back(cancelTo);
				} else if (onLink(LINK_Y, TERMS_A, TERMS_B + ".", x, y) && termsUrl() != null) {
					AcademyWiki.browse(termsUrl());
				} else if (suggestionAt(x, y) >= 0) {
					user.setLength(0);
					user.append(suggestions[suggestionAt(x, y)]);
					suggestions = new String[0];
					status = "";
					field = 1;
				} else if (f >= 0) {
					field = f;
				}
				break;
			}
			case PLAY:
				if (Math.abs(y - BOX_Y - PLAY_Y) <= PLAY_H / 2 && Math.abs(x - CX) <= PLAY_W / 2) {
					playLast();
				} else if (hit(CX, BOX_Y + OTHER_Y, x, y)) {
					openHome();
				}
				break;
			case HOME:
				clickHome(x, y);
				break;
			case ACCOUNTS:
				clickAccounts(x, y);
				break;
			case NEWCHAR:
				clickNewChar(x, y);
				break;
			case DELETE:
				clickDelete(x, y);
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
					back(ACCOUNTS);
				} else if (hit(RIGHT_X, BOX_Y + BTN_Y, x, y)) {
					removing = null;
					back(ACCOUNTS);
				}
				break;
		}
	}

	static void handleKeys() {
		// the client has already drained the keyboard into InterfaceList's per-loop queue; read it and clear it
		int n = InterfaceList.keyQueueSize;
		InterfaceList.keyQueueSize = 0;
		if (AcademyRejoin.on()) { // no key but Escape ends a rejoin, and none types into a box it is about to leave
			for (int i = 0; i < n; i++) {
				if (InterfaceList.keyCodes[i] == AcademyRejoin.KEY_ESCAPE) {
					AcademyRejoin.stop();
					status = "";
				}
			}
			return;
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
		if (screen == PLAY) {
			if (code == Keyboard.KEY_ENTER) {
				playLast();
			}
			return;
		}
		if (screen == HOME) { // Enter plays the first row: the last chosen character
			List<AcademyCharacters.Group> rows = homeRows();
			AcademyAccounts.Account a = homeAccount();
			if (code == Keyboard.KEY_ENTER && a != null && !rows.isEmpty()) {
				status = "";
				playAs(a, rows.get(0).name, worldOf(a, rows.get(0)).worldId);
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
		boolean codeField = screen == CODE || screen == DELETE && field == 1;
		if (codeField) {
			if (code == Keyboard.KEY_ENTER) {
				if (screen == CODE) {
					giveCode();
				} else {
					deleteChar();
				}
			} else if (code == Keyboard.KEY_BACK_SPACE) {
				if (AcademyLogin.code.length() > 0) {
					AcademyLogin.code.setLength(AcademyLogin.code.length() - 1);
				}
			} else if (c == 9 && screen == DELETE) {
				field = 0;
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
		if (screen != FORM && screen != CREATE && screen != DELETE) {
			return;
		}
		int fields = screen == CREATE ? 3 : screen == DELETE ? (deleteCode ? 2 : 1) : 2;
		StringBuilder target = screen == DELETE ? pass : field == 0 ? user : field == 1 ? pass : confirm;
		boolean name = screen != DELETE && field == 0;
		if (code == Keyboard.KEY_ENTER) {
			if (screen == DELETE) {
				if (deleteCode && code().isEmpty()) {
					field = 1;
				} else {
					deleteChar();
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
				paste(target, AcademyChat.clipboard.get(), name);
			}
		} else if (typeable(c, target.length(), name)) {
			target.append((char) c);
		}
	}

	private static String code() {
		return code.toString().trim();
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
			openForm(name, HOME);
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
		if (remember) {
			synchronized (AcademyLogin.class) {
				accounts.played(world(), name, System.currentTimeMillis());
				String old = accounts.find(world(), name).token;
				accounts.setToken(world(), name, token);
				save();
				if (old != null) {
					AcademyLoginToken.revokeLater(GlobalJsonConfig.agentUrl(), AcademyAccounts.key(name), old);
				}
			}
			forgetMemory();
		} else {
			// Remember me off: the token lives in memory for this pick only, never on disk; given back once a character is in
			forgetMemory();
			memory = new AcademyAccounts.Account(name, token, System.currentTimeMillis());
		}
		askedFor = null; // its characters, asked for afresh
		openHome();
	}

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
			return NAME_RULE;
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
			case 0: return "The world could not read that login. Please try again.";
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
			case 22: return NAME_RULE;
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
			status = "That name is taken. Choose another, or one of these:";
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
	 *  asked by a login's reply (24, 25: server TwoFactor.game); Z, Zulrah placed beyond an NPC's five-bit offset; F, any
	 *  boss placed so (Protocol, server NPCRenderer.distantBoss). */
	static final String CAPABILITIES = "PLCZF";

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
			AcademyRejoin.say(watching.replace("\n", "<br>")); // the world is back: it is the character that is waited for
			return;
		}
		AcademyHandover.answered(reply);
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
				loginGivenBack = memory != null && AcademyAccounts.key(charLogin).equals(AcademyAccounts.key(memory.name));
				forgetMemory(); // signed in without Remember me: its token is given back once in
				charLogin = null;
				return;
			}
			if (reply == 3) {
				status = "That character does not take this account's login.";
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
	static int hdMode;

	/** In HD (a logout, a start in HD): to software, as ::wm0 and the test client's "hd off" switch, remembering the mode. */
	static void leaveHd() {
		hdMode = DisplayMode.getWindowMode();
		DisplayMode.resizableSD = true;
		DisplayMode.setWindowMode(false, 0, -1, -1);
	}

	/** In the game again: back to the HD mode the login screen left, as the test client's "hd on" switches. */
	static void loggedIn() {
		resume = null; // the login a client update interrupted is back in: the next logout stays one
		AcademyRejoin.stop();
		if (AcademyHd.loggedIn() || hdMode == 0 || GlRenderer.enabled) {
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
		askedFor = null; // HOME's characters, asked for afresh: their levels moved
		deleting = null;
		if (loaded) {
			home();
		}
		rejoinAfterUpdate();
	}

	/** The line under the box's title: the server's answer, or the world hopper's (AcademyHop). */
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
