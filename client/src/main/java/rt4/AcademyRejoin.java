package rt4;

/**
 * academy: back into the game after a ship's restart by itself (deploys
 * are never held for it). A session that closed as the world's update timer ran out (the world's logout, or its dropped
 * connection, with the timer at its end) logs the same character into the same world again: a login every two seconds
 * while the world is restarting (it answers 14, or does not answer at all), for up to five minutes: the world's boot is
 * the wait, not the gap between tries. The world back, what its ship changed in the cache loads before the login
 * (AcademyHop.checked).
 *
 * Meanwhile the game's last picture stays up ([cover]) with "Updating..." in 530's own box, where it says "Connection
 * lost": the client is on its title screen ([client.gameState] 10) and then loads the map (25), but neither is drawn, the
 * music plays on, and the picture goes once the game behind it has its interface and has been drawn for a moment
 * ([drawn]). A click or Escape ends it at the title screen ([input]); no other key does. What the person did as the world
 * went is not an answer to a box they had not seen, so for [GRACE_MS] neither does, and the box says so only after it.
 *
 * The login is the one this client already holds for 530's own reconnect and for a hop (Player.usernameInput and
 * Player.password, kept by LoginManager.startLogin until the next login): Remember me's token, or the typed password
 * on a world that takes it as the game login. Nothing more is kept, nor kept longer. A sign-in without Remember me gave
 * its one-time token back once the character was in (AcademyLogin.onReply), so there is nothing to log in with: the title
 * screen says so and nothing is tried. A hop to another world stops it; it waits while a client update is staged, which
 * relaunches and logs back in itself (AcademyUpdate, AcademyLogin.handleResume).
 */
public final class AcademyRejoin {
	static final long WINDOW_MS = 5 * 60_000L, EVERY_MS = 2_000L, GRACE_MS = 2_000L;
	/** The update timer's last 15 seconds, in client loops (Player.rebootTimer: the world's 600 ms ticks x 30). */
	static final int END_LOOPS = 15 * 50;
	/** How many frames the game is drawn under the picture before it goes: the first ones lack sprites and models still loading. */
	static final int UNDER = 10;
	/** And how many at most for the side tab to open again: the world answers its click a tick on. */
	static final int UNDER_TAB = 60;
	static final int KEY_ESCAPE = 13;
	static final String LINE = "Rejoining after the update...\nClick to cancel.";
	static final String GAVE_UP = "The world is not back yet.\nPlease log in again in a minute.";
	static final String NO_LOGIN = "The world was updated: please log in again.\n(Remember me was off.)";
	static final String UPDATING = "Updating...", CANCEL = "Click to cancel.";

	enum Act { NONE, TRY, GIVE_UP }

	private static boolean on;
	private static long since, until, next;
	private static int world;

	/**
	 * A browser's page takes a new build by loading itself anew: asked with who plays ([AcademyLogin.playing]) once the world
	 * answers, in place of the login. True: the page goes, and the one that loads logs back in (AcademyLogin.handleResume).
	 */
	public static java.util.function.Predicate<String[]> anew = who -> false;

	/** The page such a one replaced left its picture over this client: the title screen's music stays off under it, and its camera stays. */
	static boolean pageCovers;

	private static SoftwareSprite picture; // the game's last picture; null: nothing is covered
	private static GlSprite hdPicture; // the same, in HD
	private static int[] hdFrame; // HD's last frame, the bottom row first
	private static int hdWidth, hdHeight;
	private static String line = UPDATING;
	private static int under;
	private static String tab; // the side tab open in it, opened again under it

	private AcademyRejoin() {
	}

	/** Whether a session that closed with the update timer at [rebootLoops] (0: no timer ran) closed in the update. */
	static boolean updateEnded(int rebootLoops) {
		return rebootLoops > 0 && rebootLoops <= END_LOOPS;
	}

	/** The rejoin starts, for world [w] at [now]; the first login a few seconds on (the world has only just gone). */
	static void start(int w, long now) {
		on = true;
		world = w;
		since = now;
		until = now + WINDOW_MS;
		next = now + EVERY_MS;
	}

	/**
	 * Each title-screen loop: a login now ([TRY]), the five minutes up ([GIVE_UP]), or nothing. [busy]: a login, hop or
	 * sign-in under way; [updating]: a client update is staged (its relaunch logs back in); [w]: the world chosen now.
	 */
	static Act tick(long now, boolean busy, boolean updating, int w) {
		if (!on) {
			return Act.NONE;
		}
		if (w != world) { // the person hopped: their choice
			on = false;
			return Act.NONE;
		}
		if (now > until) {
			on = false;
			return Act.GIVE_UP;
		}
		if (busy || updating || now < next) {
			return Act.NONE;
		}
		next = now + EVERY_MS;
		return Act.TRY;
	}

	/** The world's answer to a login: in (2) or a refusal (3, 4, 6 ...) ends the rejoin; the world still coming back does not. */
	static void answered(int reply) {
		if (on && !comingBack(reply)) {
			on = false;
		}
	}

	/** Whether [reply] is the world still restarting, or the login still under way: tried again (no answer at all is too). */
	static boolean comingBack(int reply) {
		switch (reply) {
			case 1: // a delayed login, still going
			case 5: // the session before the restart still held
			case 8: case 13: case 14: case 20: case 21: // login server offline, could not log in, being updated, just left, profile not loaded
				return true;
			default:
				return false;
		}
	}

	/** The person's own word, or the game reached: no login goes on by itself. */
	static void stop() {
		on = false;
	}

	static boolean on() {
		return on;
	}

	// ---- the picture over it ----

	/** Whether the game's last picture is up, and with it neither the title screen nor the loading that goes on behind it. */
	public static boolean covering() {
		return picture != null;
	}

	/** The game's picture as it was last drawn stays up, from here until [drawn] or [uncover]; called before anything of the session is let go. */
	static void cover() {
		int w, h;
		int[] px;
		FrameBuffer fb = SoftwareRaster.frameBuffer;
		if (GlRenderer.enabled) {
			if (hdFrame == null || hdFrame.length < hdWidth * hdHeight) {
				return;
			}
			w = hdWidth;
			h = hdHeight;
			px = new int[w * h];
			for (int y = 0; y < h; y++) {
				System.arraycopy(hdFrame, (h - 1 - y) * w, px, y * w, w);
			}
		} else if (fb != null) {
			w = fb.width;
			h = fb.height;
			px = java.util.Arrays.copyOf(fb.pixels, w * h);
		} else {
			return;
		}
		for (int i = 0; i < px.length; i++) {
			px[i] = Math.max(px[i] & 0xffffff, 1); // 0 is a sprite's see-through
		}
		hdFrame = null;
		picture = new SoftwareSprite(w, h, 0, 0, w, h, px);
		line = UPDATING;
		under = 0;
		tab = AcademyHotkeys.shown();
	}

	/** The picture goes: what the client is on is drawn. */
	static void uncover() {
		picture = null;
		hdPicture = null;
	}

	/** HD's finished frame, before it is shown: kept in the timer's last seconds, as a card may not give back one it has shown. */
	static void framePresented() {
		if (!GlRenderer.enabled || covering() || !updateEnded(Player.rebootTimer)) {
			return;
		}
		GlRenderer.readPixels();
		hdWidth = GlRenderer.shotWidth;
		hdHeight = GlRenderer.shotHeight;
		hdFrame = GlRenderer.pixelData.clone();
	}

	/** What the box says in place of "Updating...": the world is back and it is something else that is waited for (a watch's character). */
	static void say(String s) {
		line = s;
	}

	/** The box's text: how to end it only once a click does. */
	static String text(long now) {
		return cancelable(now) ? line + "<br>" + CANCEL : line;
	}

	private static boolean cancelable(long now) {
		return now - since >= GRACE_MS;
	}

	/** Drawn in place of the title screen and the loading box, and over the game's first frames. */
	static void draw() {
		int w = GameShell.canvasWidth, h = GameShell.canvasHeight;
		if (GlRenderer.enabled) {
			if (hdPicture == null) {
				hdPicture = new GlSprite(picture);
			}
			GlRaster.setClip(0, 0, w, h);
			hdPicture.renderResized(0, 0, w, h);
		} else {
			SoftwareRaster.setClip(0, 0, SoftwareRaster.width, SoftwareRaster.height);
			if (picture.width == w && picture.height == h) {
				picture.render(0, 0);
			} else {
				picture.renderResized(0, 0, w, h);
			}
			GameShell.fullRedraw = true;
		}
		Fonts.drawTextOnScreen(false, JagString.of(text(System.currentTimeMillis())));
	}

	/** The game drew a frame under the picture, [ready] once its interface is there; true once the picture may go. */
	public static boolean drawn(boolean ready) {
		under = ready ? under + 1 : 0;
		boolean opens = under > 0 && tab != null && !tab.equals(AcademyHotkeys.shown());
		if (opens && under == UNDER) {
			AcademyHotkeys.open(tab);
		}
		if (under < UNDER || opens && under < UNDER_TAB) {
			return false;
		}
		uncover();
		return true;
	}

	/** Every loop with the picture up, in place of the game's and the title screen's own keys and clicks: a click or Escape ends it, all else goes nowhere. */
	static void input() {
		boolean escape = false;
		while (Keyboard.nextKey()) {
			escape |= Keyboard.keyCode == KEY_ESCAPE;
		}
		boolean click = Mouse.clickButton != 0;
		Mouse.clickButton = 0;
		if (ends(escape, click, System.currentTimeMillis())) {
			cancel();
		}
	}

	/** Whether Escape or a click at [now] ends it. */
	static boolean ends(boolean escape, boolean click, long now) {
		return (escape || click) && cancelable(now);
	}

	/** The person ended it: the title screen, whatever was under way behind the picture (this one's, or a new page's: AcademyLogin.forgetResume). */
	static void cancel() {
		boolean covered = covering() || pageCovers;
		pageCovers = false;
		stop();
		AcademyUpdate.touched();
		uncover();
		if (client.gameState == 25 || client.gameState == 30) { // the login went through already
			LoginManager.processLogout();
		} else if (client.gameState == 10) {
			LoginManager.stop();
			AcademyLogin.setStatus("");
			if (covered) {
				titleMusic();
			}
		}
	}

	/** What a page loaded anew takes from this one for the game to look as its picture does: the camera, the minimap's zoom and the side tab. */
	public static String view() {
		return (int) Camera.yawTarget + "," + (int) Camera.pitchTarget + "," + MiniMap.zoomOffset + "," + (tab == null ? "" : tab);
	}

	/** [view], of the game as it is played now (AcademyHandover). */
	static String viewNow() {
		tab = AcademyHotkeys.shown();
		return view();
	}

	/** The page before this one left its picture over this client, and [view]. */
	public static void coveredByPage(String view) {
		String[] v = view.split(",", 4);
		Camera.yawTarget = Integer.parseInt(v[0]);
		Camera.pitchTarget = Integer.parseInt(v[1]);
		MiniMap.zoomOffset = Integer.parseInt(v[2]);
		tab = v[3].isEmpty() ? null : v[3];
		pageCovers = true;
	}

	/** The page's own picture has gone (webclient's Main). */
	public static void uncoveredByPage() {
		pageCovers = false;
		if (client.gameState == 10) {
			titleMusic();
		}
	}

	/** The title screen shows after all: its music, which [client.setGameState] left out while it was covered. */
	static void titleMusic() {
		MusicPlayer.groupId = MusicPlayer.titleSong;
		if (Preferences.musicVolume == 0) {
			MidiPlayer.playFadeOut();
		} else {
			MidiPlayer.playFadeOut(MusicPlayer.titleSong, client.js5Archive6, Preferences.musicVolume);
		}
	}
}
