package rt4;

/**
 * academy: the frame rate. The game moves in steps of 20 ms (50 a second: GameShell's logic cycle), while the inherited
 * loop draws at the screen's refresh rate, so on a 144 Hz screen about two frames in three would be copies of the one
 * before, each a full software draw.
 *
 * Off (the default): a frame is drawn only after the game has moved, 50 a second, the game's own rate; the picture is
 * the same and the CPU does a third of the work on a 144 Hz screen.
 *
 * Unlock FPS on (the plugin): frames at the screen's refresh rate (or the plugin's limit), and every frame shows
 * players, NPCs and the camera's follow between where the last game step started and ended ([place], undone by
 * [restore] before the game moves again), so movement is smooth at 144 Hz; the picture is one step (20 ms) behind.
 * A mouse drag turns the camera every frame ([frame]); the arrow keys always do. Animations, projectiles and
 * everything else still change 50 times a second. Waits between frames are to the microsecond ([pause]).
 */
public final class AcademyFps {
	/** A game step, GameShell.FIXED_UPDATE_RATE. */
	static final long STEP_NS = 20_000_000L;
	/** A move longer than this in one step (fine units, 128 a tile) is a jump (teleport, force move): not smoothed. */
	static final int JUMP = 128;

	private static volatile boolean unlocked;
	private static volatile int limit;
	/** The screen's refresh rate last applied by [screen]. */
	private static int screenHz;

	/** When the last game step ended (System.nanoTime), and whether a step ran since the last frame. */
	private static long steppedAt;
	private static boolean stepped;

	/** Where each player and NPC was before the last step, and which entity that was. */
	private static final int[] playerX = new int[PlayerList.CAPACITY], playerY = new int[PlayerList.CAPACITY];
	private static final PathingEntity[] playerWas = new PathingEntity[PlayerList.CAPACITY];
	private static final int[] npcX = new int[NpcList.npcs.length], npcY = new int[NpcList.npcs.length];
	private static final PathingEntity[] npcWas = new PathingEntity[NpcList.npcs.length];
	private static int cameraX, cameraY;
	private static boolean cameraKnown;

	/** What [place] moved, so [restore] puts it back exactly. */
	private static PathingEntity[] moved = new PathingEntity[256];
	private static int[] movedX = new int[256], movedY = new int[256];
	private static int movedCount;
	private static int cameraDX, cameraDY;
	private static boolean placed;

	private AcademyFps() {
	}

	/** The plugin's switch and its limit (0: the screen's refresh rate). */
	public static void set(boolean on, int fpsLimit) {
		unlocked = on && !AcademyPhone.on; // the phone keeps the game's own rate (its battery; the setting syncs from the desktop)
		limit = Math.max(0, fpsLimit);
	}

	public static boolean unlocked() {
		return unlocked;
	}

	/** The time between frames while unlocked, in nanoseconds: the limit's, else the screen's (GameShell.setFpsTarget). */
	static long frameNs() {
		int l = limit;
		return l > 0 ? 1_000_000_000L / l : GameShell.VARIABLE_RENDER_RATE_NS;
	}

	/** GameShell's main loop: how long to wait before the next step or frame, from the time to each. */
	static long waitNs(long toStep, long toFrame) {
		return unlocked ? Math.min(toStep, toFrame) : toStep;
	}

	/** GameShell's main loop: whether to draw a frame now. Off, only after the game moved; unlocked, on the frame clock. */
	static boolean drawNow(long sinceFrame) {
		if (!unlocked) {
			boolean s = stepped;
			stepped = false;
			return s;
		}
		stepped = false;
		return sinceFrame >= frameNs();
	}

	/**
	 * Waits [ns] nanoseconds. Off, as the inherited loop (whole milliseconds, ThreadUtils.sleep). Unlocked, to the microsecond:
	 * sleeps to about a millisecond before, then yields until the time, so frames come evenly at 144 Hz (6.94 ms).
	 */
	static void pause(long ns) {
		if (ns <= 0) {
			return;
		}
		if (!unlocked) {
			ThreadUtils.sleep(ns / 1_000_000L);
			return;
		}
		long until = System.nanoTime() + ns;
		long ms = ns / 1_000_000L - 1;
		if (ms > 0) {
			ThreadUtils.sleep(ms);
		}
		while (System.nanoTime() < until) {
			Thread.yield();
		}
	}

	/**
	 * The screen's refresh rate as the window's screen reports it now (GameShell.mainRedrawWrapper, every 50 frames):
	 * a window moved to another screen takes that screen's rate. Not when -DclientFps or ::fps set one.
	 */
	static void screen(int hz) {
		if (hz <= 0 || hz == screenHz || System.getProperty("clientFps") != null) {
			return;
		}
		if (screenHz != 0) { // the first call is the screen the game started on: GameShell.configureTargetFPS set its rate
			GameShell.setFpsTarget(hz);
		}
		screenHz = hz;
	}

	/** Before each game step (GameShell's main loop): where everything is now, to smooth from. */
	static void beforeStep() {
		restore();
		for (int i = 0; i < PlayerList.size; i++) {
			int id = PlayerList.ids[i];
			Player p = PlayerList.players[id];
			if (p != null) {
				playerX[id] = p.xFine;
				playerY[id] = p.yFine;
			}
			playerWas[id] = p;
		}
		Player self = PlayerList.self;
		if (self != null) {
			playerX[PlayerList.SELF] = self.xFine;
			playerY[PlayerList.SELF] = self.yFine;
		}
		playerWas[PlayerList.SELF] = self;
		for (int i = 0; i < NpcList.size; i++) {
			int id = NpcList.ids[i];
			Npc n = NpcList.npcs[id];
			if (n != null) {
				npcX[id] = n.xFine;
				npcY[id] = n.yFine;
			}
			npcWas[id] = n;
		}
		cameraX = Camera.cameraX;
		cameraY = Camera.cameraY;
		cameraKnown = Camera.cameraType == 1;
	}

	/**
	 * After the game's [cycles] steps (GameShell's main loop). The steps' clock moves on by a step each, as the game's
	 * timer means them, so a step run a little late (the frame before took long) does not make the smoothing jerk; it
	 * starts again from now when the game falls behind or runs ahead.
	 */
	static void stepped(int cycles) {
		long now = System.nanoTime();
		long due = steppedAt + Math.max(1, cycles) * STEP_NS;
		steppedAt = steppedAt == 0 || due > now || now - due > STEP_NS ? now : due;
		stepped = true;
	}

	/** How far the frame is from the last step's start (0) to its end (1). */
	static double alpha(long now, long steppedAt) {
		if (steppedAt == 0) {
			return 1.0;
		}
		double a = (double) (now - steppedAt) / STEP_NS;
		return a < 0 ? 0 : a > 1 ? 1 : a;
	}

	/** The offset to take off a position that moved from [was] to [now] in the last step, at [alpha]; 0 for a jump. */
	static int behind(int was, int now, double alpha) {
		int d = now - was;
		if (d == 0 || d > JUMP || d < -JUMP) {
			return 0;
		}
		return (int) Math.round(d * (1.0 - alpha));
	}

	/**
	 * Each frame (GameShell's main loop, before the game's input and draw): a mouse drag turns the camera now, not at
	 * the next step. Only unlocked.
	 */
	static void frame() {
		if (unlocked && client.gameState == 30) {
			AcademyCamera.turn();
		}
	}

	/**
	 * The scene's draw starts (ScriptRunner.renderGameScene): players, NPCs and the camera's follow are put where they
	 * were this far into the last step. Only unlocked, in game; undone by [restore].
	 */
	public static void place() {
		if (!unlocked || placed || client.gameState != 30) {
			return;
		}
		placed = true;
		movedCount = 0;
		double a = alpha(System.nanoTime(), steppedAt);
		if (a >= 1.0) {
			cameraDX = cameraDY = 0;
			return;
		}
		Player self = PlayerList.self;
		if (self != null && playerWas[PlayerList.SELF] == self) {
			move(self, playerX[PlayerList.SELF], playerY[PlayerList.SELF], a);
		}
		for (int i = 0; i < PlayerList.size; i++) {
			int id = PlayerList.ids[i];
			Player p = PlayerList.players[id];
			if (p != null && p != self && playerWas[id] == p) {
				move(p, playerX[id], playerY[id], a);
			}
		}
		for (int i = 0; i < NpcList.size; i++) {
			int id = NpcList.ids[i];
			Npc n = NpcList.npcs[id];
			if (n != null && npcWas[id] == n) {
				move(n, npcX[id], npcY[id], a);
			}
		}
		if (cameraKnown && Camera.cameraType == 1) {
			cameraDX = behind(cameraX, Camera.cameraX, a);
			cameraDY = behind(cameraY, Camera.cameraY, a);
			Camera.cameraX -= cameraDX;
			Camera.cameraY -= cameraDY;
		} else {
			cameraDX = cameraDY = 0;
		}
	}

	private static void move(PathingEntity e, int wasX, int wasY, double a) {
		int dx = behind(wasX, e.xFine, a), dy = behind(wasY, e.yFine, a);
		if (dx == 0 && dy == 0) {
			return;
		}
		if (movedCount == moved.length) {
			moved = java.util.Arrays.copyOf(moved, movedCount * 2);
			movedX = java.util.Arrays.copyOf(movedX, movedCount * 2);
			movedY = java.util.Arrays.copyOf(movedY, movedCount * 2);
		}
		e.xFine -= dx;
		e.yFine -= dy;
		moved[movedCount] = e;
		movedX[movedCount] = dx;
		movedY[movedCount] = dy;
		movedCount++;
	}

	/** After the frame (GameShell's main loop), and before any game step: everything back where the game has it. */
	static void restore() {
		if (!placed) {
			return;
		}
		placed = false;
		for (int i = 0; i < movedCount; i++) {
			moved[i].xFine += movedX[i];
			moved[i].yFine += movedY[i];
			moved[i] = null;
		}
		movedCount = 0;
		Camera.cameraX += cameraDX;
		Camera.cameraY += cameraDY;
		cameraDX = cameraDY = 0;
	}

	/** Whether positions are moved for a frame now (for the tests). */
	static boolean placed() {
		return placed;
	}
}
