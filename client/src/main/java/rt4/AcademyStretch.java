package rt4;

import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseEvent;

/**
 * academy: RuneLite's Stretched Mode for this client (the Stretched Mode plugin's switch and options). The game is
 * laid out for a smaller window than the real one and shown enlarged to fill it, so text, tabs and the minimap are
 * comfortable on a large or high-resolution screen. The game keeps its own shape (the resizable layout is made for
 * the smaller size), so nothing is ever squashed or widened.
 *
 * How: the game's canvas size (GameShell.canvasWidth/Height, what everything is laid out and drawn in) becomes the
 * window's size divided by the scale ([apply], called where the game sizes its canvas), while the canvas on screen
 * keeps the window's size (GameCanvas.setSize). In HD the scale joins GameShell.canvasScale, the factor the renderer
 * already has for high-DPI screens, so the 3D scene is drawn at the screen's full sharpness and only the interface is
 * enlarged; in software the finished frame is drawn enlarged (GameCanvas.getGraphics), smoothly or fast. The mouse
 * comes back in the game's own coordinates ([mouse]). Off, or full screen: scale 1, and nothing here does anything.
 */
public final class AcademyStretch {
	/** The game is never laid out smaller than this (ClientUI's least game size). */
	static final int MIN_W = 765, MIN_H = 534;

	/** The plugin's switch and options (the plugin sets them: [set]). */
	private static volatile boolean on, integer, fast, sharp3d;
	private static volatile int percent = 50;

	/** The scale now applied: screen pixels (before any high-DPI factor) to one game pixel; 1 when off. */
	public static volatile double scale = 1.0;
	/** The canvas on screen while stretched, and the game's size it stands for. */
	private static volatile int shownW, shownH, gameW, gameH;

	private AcademyStretch() {
	}

	/**
	 * The browser's page enlarges the game's picture itself, on the graphics card (academy.web.Main): the software frame is
	 * handed over at the game's own size, where a desktop's is enlarged here, pixel by pixel and on every core. The layout and
	 * the mouse are as ever; the sharp 3D world, which is drawn at the window's size, is not for it.
	 */
	public static volatile boolean pageEnlarges;

	/** The page takes the enlarging on or gives it back; the canvas is laid out and drawn whole again. */
	public static void page(boolean enlarges) {
		pageEnlarges = enlarges;
		GameShell.fullRedraw = true;
	}

	/** A layout: the game's size, the canvas's size on screen and the scale between them. */
	static final class Plan {
		final int gameW, gameH, shownW, shownH;
		final double scale;

		Plan(int gameW, int gameH, int shownW, int shownH, double scale) {
			this.gameW = gameW;
			this.gameH = gameH;
			this.shownW = shownW;
			this.shownH = shownH;
			this.scale = scale;
		}
	}

	/**
	 * The layout for a window whose game area is [w] x [h]. Off: the game at the window's size. On: the game [percent]
	 * per cent smaller than the window in each direction would be 1 + percent/100 times enlarged (50: one and a half
	 * times), but never laid out under [MIN_W] x [MIN_H]. Integer scaling rounds the scale to a whole number (each game
	 * pixel a whole block of screen pixels, the sharpest picture), and the canvas is then the largest whole multiple
	 * that fits, a few pixels of black at the right and bottom at most. Otherwise the canvas fills the window.
	 */
	static Plan plan(boolean on, int percent, boolean integer, int w, int h) {
		double fit = Math.min(w / (double) MIN_W, h / (double) MIN_H);
		if (!on || fit <= 1.0 || percent <= 0) {
			return new Plan(w, h, w, h, 1.0);
		}
		double want = 1.0 + percent / 100.0;
		if (integer) {
			int s = (int) Math.max(1, Math.min(Math.round(want), Math.floor(fit)));
			if (s == 1) {
				return new Plan(w, h, w, h, 1.0);
			}
			return new Plan(w / s, h / s, w / s * s, h / s * s, s);
		}
		// the width decides the scale exactly; the height is rounded up, so the picture covers the window and under one
		// game pixel of it is cut off the bottom edge
		int gw = Math.max(MIN_W, (int) Math.round(w / Math.min(want, fit)));
		double s = w / (double) gw;
		int gh = Math.max(MIN_H, (int) Math.ceil(h / s - 1e-9));
		return new Plan(gw, gh, w, h, s);
	}

	/**
	 * Where the game has just sized its canvas to the window (GameShell.updateCanvasSize, DisplayMode.setWindowMode):
	 * the canvas becomes the stretched layout's. Only the resizable layout (the canvas the window's size) in a window.
	 */
	static void apply() {
		double was = scale;
		Plan p = GameShell.fullScreenFrame != null || GameShell.canvasWidth != GameShell.frameWidth || GameShell.canvasHeight != GameShell.frameHeight
			? new Plan(GameShell.canvasWidth, GameShell.canvasHeight, GameShell.canvasWidth, GameShell.canvasHeight, 1.0)
			: plan(on, percent, integer, GameShell.frameWidth, GameShell.frameHeight);
		gameW = p.gameW;
		gameH = p.gameH;
		shownW = p.shownW;
		shownH = p.shownH;
		scale = p.scale;
		GameShell.canvasWidth = p.gameW;
		GameShell.canvasHeight = p.gameH;
		GameShell.canvasScale = GameShell.canvasScale / was * p.scale; // the high-DPI factor times ours (mainRedrawWrapper keeps it so)
	}

	/** The canvas's width on screen for the game's width [w] (GameCanvas.setSize). */
	static int shownW(int w) {
		return scale != 1.0 && w == gameW ? shownW : w;
	}

	/** The canvas's height on screen for the game's height [h]. */
	static int shownH(int h) {
		return scale != 1.0 && h == gameH ? shownH : h;
	}

	/** The canvas's graphics (software: the finished frame is drawn through it), enlarged while stretched. */
	static Graphics graphics(Graphics g) {
		double s = scale;
		if (s != 1.0 && !pageEnlarges && g instanceof Graphics2D) {
			Graphics2D g2 = (Graphics2D) g;
			g2.scale(s, s);
			g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, fast || s == Math.rint(s)
				? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		}
		return g;
	}

	/**
	 * Whether the frame is drawn by AcademySharpStretch: stretched, not the fast option, by a scale that is not a whole
	 * number or with the sharp 3D world (which it lays over the enlarged frame).
	 */
	static boolean sharp() {
		double s = scale;
		return s != 1.0 && !fast && !pageEnlarges && (s != Math.rint(s) || sharp3d);
	}

	/** Whether the 3D world is drawn at the screen's resolution (AcademyHiRes): stretched in a window, the option on, not the fast option. */
	static boolean hiRes() {
		return scale != 1.0 && sharp3d && !fast && !pageEnlarges && GameShell.fullScreenFrame == null;
	}

	/** A position on the canvas on screen as the game's own (one direction). */
	static int game(int shown, double scale) {
		return scale == 1.0 ? shown : (int) Math.floor(shown / scale);
	}

	/** A mouse event on the canvas, moved to the game's own coordinates (Mouse's handlers, before anything reads it). */
	static void mouse(MouseEvent e) {
		double s = scale;
		if (s != 1.0) {
			e.translatePoint(game(e.getX(), s) - e.getX(), game(e.getY(), s) - e.getY());
		}
	}

	/**
	 * The plugin's switch and options. The game lays its canvas out again at its next frame, as when the window's
	 * size is not the one it last saw (client.mainRedraw, [changed]).
	 */
	public static void set(boolean on, int percent, boolean integer, boolean fast) {
		set(on, percent, integer, fast, false);
	}

	/** As above, and [sharp3d]: the 3D world drawn at the screen's resolution (AcademyHiRes). */
	public static void set(boolean on, int percent, boolean integer, boolean fast, boolean sharp3d) {
		on &= !AcademyPhone.on; // the phone fits the game to its screen itself
		AcademyStretch.sharp3d = sharp3d;
		boolean changed = on != AcademyStretch.on || percent != AcademyStretch.percent || integer != AcademyStretch.integer;
		AcademyStretch.on = on;
		AcademyStretch.percent = percent;
		AcademyStretch.integer = integer;
		AcademyStretch.fast = fast;
		if (changed && GameShell.fullScreenFrame == null) {
			layout = true;
		}
		GameShell.fullRedraw = true;
	}

	/** The canvas is to be laid out anew. The game's thread does it: the plugin's may come as that one makes a frame buffer of the window's size (the game ended as it started, with a width of -1). */
	private static volatile boolean layout;

	/** Each frame, on the game's thread: whether the canvas is to be laid out anew though the window's size is the same; once. */
	static boolean changed() {
		boolean was = layout;
		if (was) {
			layout = false;
		}
		return was;
	}
}
