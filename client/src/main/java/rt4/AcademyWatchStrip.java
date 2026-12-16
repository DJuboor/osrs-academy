package rt4;

import java.awt.image.BufferedImage;

/**
 * academy: while this client watches one of the account's characters (AcademyWatch), one line on a stone strip standing
 * on the chatbox: the Watch eye and "Watching Kestrel", then the game's yellow text links Take over, Pause (Resume
 * while paused), Back (to the Fleet view's tiles, for a watch begun at one) and Back to me, white under the mouse. Take over logs in as the watched character (its AI goes on as
 * the co-pilot); Pause and Resume tell its AI (pause); Back to me logs
 * in again as the character played before the watch, else the one the title screen logs in.
 */
public final class AcademyWatchStrip {
	static final String[] LINKS = {"Take over", "Pause", "Back to me"};
	/** A watch begun at a Fleet view tile: Back returns to the tiles. */
	static final String[] FROM_FLEET = {"Take over", "Pause", "Back", "Back to me"};
	static final int H = 22, PAD = 6, EYE_W = 16, GAP = 8;
	/** The game's text colours: the links' yellow, the name's orange. */
	static final int YELLOW = 0xffff00, ORANGE = 0xff981f, WHITE = 0xffffff, GROOVE = 0x3c342a;
	/** How far the chatbox's top stands above its input line. */
	static final int CHAT_ABOVE_LINE = 114;

	private static Sprite strip, eye;
	private static String stripFor;
	private static int sx = -1, sy, sw;
	/** Each link's x and width as last drawn. */
	private static final int[] lx = new int[FROM_FLEET.length], lw = new int[FROM_FLEET.length];
	private static String[] links = LINKS;
	private static long handledClick = -1;
	/** Whether the watched character's AI is paused, as last told or done here; and whom that is of. */
	private static volatile boolean paused;
	private static String pausedOf;
	private static volatile boolean asking;
	/** The world's answer to a Pause or Resume, for the chat on the game thread. */
	private static volatile String said;

	private AcademyWatchStrip() {
	}

	static boolean shown() {
		// not over the Fleet view's tiles, which a watch's Back opens in the game frame's place
		return AcademyWatch.target() != null && client.gameState == 30 && !AcademyFleet.on() && Fonts.p12Full != null && AcademyChat.lineX() >= 0;
	}

	private static boolean at(int x, int y) {
		return sx >= 0 && x >= sx && y >= sy && x < sx + sw && y < sy + H;
	}

	/** The link under x, y, or -1. */
	static int link(int x, int y) {
		if (!at(x, y)) {
			return -1;
		}
		for (int i = 0; i < links.length; i++) {
			if (x >= lx[i] - GAP / 2 && x < lx[i] + lw[i] + GAP / 2) {
				return i;
			}
		}
		return -1;
	}

	/** Nothing of the game under the strip: a click on it walks nowhere. */
	public static void menu() {
		if (!at(Mouse.lastMouseX, Mouse.lastMouseY) || Cs1ScriptRunner.isMenuOpen) {
			return;
		}
		while (MiniMenu.size > 1) {
			AcademyMenu.remove(MiniMenu.size - 1);
		}
	}

	public static void click() {
		if (Mouse.clickButton != 1 || Mouse.clickTime == handledClick || !at(Mouse.clickX, Mouse.clickY)) {
			return;
		}
		handledClick = Mouse.clickTime;
		int i = link(Mouse.clickX, Mouse.clickY);
		switch (i < 0 ? "" : links[i]) {
			case "Take over":
				say(AcademyWatch.takeOver());
				break;
			case "Back":
				AcademyFleet.back();
				break;
			case "Back to me":
				say(AcademyWatch.backToMe());
				break;
			case "":
				break;
			default:
				pause(!paused);
		}
	}

	private static void say(String why) {
		if (why != null) {
			AcademyRuneLite.gameMessage(why);
		}
	}

	/**
	 * Pause ([on]) or resume the watched character's AI: the account's own co-pilot by the character's own command through
	 * the watch's connection (::copilot pause|resume, as the AI Spectator's buttons); an agent's through the world (POST
	 * /api/agents/mine/pause|resume), on a thread of its own.
	 */
	private static void pause(boolean on) {
		String who = AcademyWatch.target();
		if (who == null || asking) {
			return;
		}
		String cmd = on ? "pause" : "resume";
		AcademyAgents.Char c = known(who);
		if (c == null || c.agent == null) {
			Cheat.sendCheatPacket(JagString.of("::copilot " + cmd)); // the panel's next answer says whether it took
			return;
		}
		AcademyAccounts.Account a = AcademyLogin.remembered();
		if (a == null || a.token == null) {
			return;
		}
		asking = true;
		String base = GlobalJsonConfig.agentUrl(), player = AcademyAccounts.key(a.name);
		Thread t = new Thread(() -> {
			try {
				String why = AcademyAgents.command(base, player, a.token, cmd, c.character);
				if (why == null) {
					paused = on;
					pausedOf = who;
				}
				said = why != null ? why : AcademyCharacters.shownName(who) + (on ? " is paused." : " goes on.");
			} finally {
				asking = false;
			}
		}, "academy-watch-pause");
		t.setDaemon(true);
		t.start();
	}

	/** [who] in this world as the Agents panel's last answer has it, or null. */
	private static AcademyAgents.Char known(String who) {
		AcademyAgents.View v = AcademyAgents.pinned != null ? AcademyAgents.pinned : AcademyAgents.last;
		if (v == null) {
			return null;
		}
		for (AcademyAgents.Char c : AcademyAgents.playing(v)) {
			if (c.name.equals(who) && c.worldId == AcademyHop.currentWorld()) {
				return c;
			}
		}
		return null;
	}

	/** Whether [who]'s AI is paused: as done here, else as the Agents panel's last answer says. */
	private static boolean paused(String who) {
		if (who.equals(pausedOf)) {
			return paused;
		}
		AcademyAgents.Char c = known(who);
		return c != null && "paused".equals(c.status);
	}

	/** After the interfaces: the strip on the chatbox's top edge, at the chat's left. */
	public static void draw() {
		String line = said;
		if (line != null) {
			said = null;
			say(line);
		}
		if (!shown()) {
			sx = -1;
			return;
		}
		String who = AcademyWatch.target();
		String name = AcademyCharacters.shownName(who);
		links = AcademyFleet.watchedFromTile() ? FROM_FLEET : LINKS;
		links[1] = paused(who) ? "Resume" : "Pause";
		Font f = Fonts.p12Full;
		int head = PAD + EYE_W + 4 + width(f, "Watching " + name) + 2 * GAP;
		int w = head;
		for (String s : links) {
			w += width(f, s) + 2 * GAP;
		}
		w += 2;
		if (strip == null || !(name + "|" + String.join("|", links)).equals(stripFor)) {
			strip = stone(w);
			stripFor = name + "|" + String.join("|", links);
		}
		sx = AcademyChat.lineX() - 3;
		sy = AcademyChat.lineY() - CHAT_ABOVE_LINE - H - 2;
		sw = w;
		strip.render(sx, sy);
		if (eye == null) {
			eye = eye();
		}
		if (eye != null) {
			eye.render(sx + PAD, sy + 5);
		}
		int base = sy + 15, x = sx + PAD + EYE_W + 4;
		f.renderLeft(JagString.of("Watching "), x, base, WHITE, 0);
		f.renderLeft(JagString.of(name), x + width(f, "Watching "), base, ORANGE, 0);
		x = sx + head;
		int over = link(Mouse.lastMouseX, Mouse.lastMouseY);
		for (int i = 0; i < links.length; i++) {
			line(x - GAP, sy + 6, sy + 16);
			lx[i] = x;
			lw[i] = width(f, links[i]);
			f.renderLeft(JagString.of(links[i]), x, base, i == over ? WHITE : YELLOW, 0);
			x += lw[i] + 2 * GAP;
		}
	}

	private static int width(Font f, String s) {
		return f.getStringWidth(JagString.of(s));
	}

	/** A groove between links: the stone's own dark. */
	private static void line(int x, int y0, int y1) {
		if (GlRenderer.enabled) {
			GlRaster.fillRect(x, y0, 1, y1 - y0, GROOVE);
		} else {
			SoftwareRaster.fillRect(x, y0, 1, y1 - y0, GROOVE);
		}
	}

	/** The strip's stone, [w] wide: OSRS's raised stone button over its dark backing (as the House Viewer's buttons). */
	private static Sprite stone(int w) {
		SoftwareSprite s = new SoftwareSprite(w, H);
		try {
			AcademyOsrsUi.stoneButton(s, 929, 1040);
		} catch (NullPointerException missing) {
			return s; // a piece isn't in sprites/osrs: the text stands alone
		}
		return GlRenderer.enabled ? new GlSprite(s) : s;
	}

	/** The Agents panel's Watch eye (the Loot Tracker's), in the name's orange. */
	private static Sprite eye() {
		try (java.io.InputStream in = AcademyWatchStrip.class.getResourceAsStream("/net/runelite/client/plugins/loottracker/visible_icon.png")) {
			if (in == null) {
				return null;
			}
			BufferedImage raw = javax.imageio.ImageIO.read(in);
			// as the panel's Watch button draws it: the eye's rows, 16 x 11
			BufferedImage img = new BufferedImage(EYE_W, 11, BufferedImage.TYPE_INT_ARGB);
			java.awt.Graphics2D g = img.createGraphics();
			g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
			g.drawImage(raw.getSubimage(0, 3, 18, 12), 0, 0, EYE_W, 11, null);
			g.dispose();
			int w = img.getWidth(), h = img.getHeight();
			SoftwareSprite s = new SoftwareSprite(w, h);
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					int argb = img.getRGB(x, y);
					s.pixels[y * w + x] = (argb >>> 24) > 100 ? ORANGE : 0;
				}
			}
			return GlRenderer.enabled ? new GlSprite(s) : s;
		} catch (java.io.IOException e) {
			return null;
		}
	}
}
