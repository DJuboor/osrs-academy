package academy.ios;

import java.awt.Component;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import org.robovm.apple.coregraphics.CGPoint;
import org.robovm.apple.coregraphics.CGRect;
import org.robovm.apple.foundation.NSSet;
import org.robovm.apple.uikit.UIEvent;
import org.robovm.apple.uikit.UITouch;
import org.robovm.apple.uikit.UIView;

/**
 * The game's view; fingers are the mouse, as in OSRS's own phone app. One finger: a tap is a left click where it
 * lands; a press held still is a right click (the menu), and the finger may then slide down the menu and let go on a
 * row to pick it; a drag that starts on the scene turns the camera (as the
 * arrow keys do), one that starts on the chat's lines scrolls them, one that starts on an interface is a left-button
 * drag (an item, a scroll bar), and one that starts on a plugin's overlay moves it. Two fingers: moving
 * them turns the camera too, pinching is the wheel (zoom over the scene, a scroll over a list).
 */
final class GameView extends UIView {
	private static final int IDLE = 0, PENDING = 1, DRAG = 2, HELD = 3, CAMERA = 4, TURN = 5, CHAT = 6;
	private static final double SLOP = 8, PINCH_STEP = 22, YAW_PER_POINT = 2.4, PITCH_PER_POINT = 1.0; // in points
	private static final long HOLD_MS = 450;
	private int phase = IDLE, press; // press counts touches down, so a hold's timer knows its touch is still the one
	private int startX, startY, lastX, lastY;
	private boolean moved; // past the slop since it landed
	private double cameraX, cameraY, pinch, pinched;

	private final double scale; // the game's pixels to a point

	GameView(CGRect frame, double scale) {
		super(frame);
		this.scale = scale;
		setMultipleTouchEnabled(true);
		rt4.AcademyPhone.touch = this::touch;
	}

	private static final org.robovm.apple.uikit.UIImpactFeedbackGenerator LIGHT = new org.robovm.apple.uikit.UIImpactFeedbackGenerator(org.robovm.apple.uikit.UIImpactFeedbackStyle.Light);
	private static final org.robovm.apple.uikit.UIImpactFeedbackGenerator MEDIUM = new org.robovm.apple.uikit.UIImpactFeedbackGenerator(org.robovm.apple.uikit.UIImpactFeedbackStyle.Medium);

	/** A light tap in the hand: one of the app's own buttons took a press. */
	static void tick() {
		LIGHT.impactOccurred();
	}

	private static Component canvas() {
		return rt4.GameShell.canvas;
	}

	private static void mouse(int id, int x, int y, int modifiers, int button) {
		Component c = canvas();
		if (c != null) {
			c.dispatchEvent(new MouseEvent(c, id, System.currentTimeMillis(), modifiers, x, y, id == MouseEvent.MOUSE_MOVED || id == MouseEvent.MOUSE_DRAGGED ? 0 : 1, button == MouseEvent.BUTTON3, button));
		}
	}

	private static void click(int x, int y, int button) {
		int held = button == MouseEvent.BUTTON3 ? InputEvent.BUTTON3_DOWN_MASK : InputEvent.BUTTON1_DOWN_MASK;
		mouse(MouseEvent.MOUSE_PRESSED, x, y, held, button);
		mouse(MouseEvent.MOUSE_RELEASED, x, y, 0, button);
		mouse(MouseEvent.MOUSE_CLICKED, x, y, 0, button);
	}

	private int[] point(UITouch touch) {
		CGPoint p = touch.getLocationInView(this);
		return new int[] {(int) (p.getX() * scale), (int) (p.getY() * scale)};
	}

	/** The two fingers' middle and how far apart they are. */
	private double[] pair(NSSet<UITouch> all) {
		double x = 0, y = 0, x0 = 0, y0 = 0;
		int n = 0;
		for (UITouch t : all) {
			CGPoint p = t.getLocationInView(this);
			double px = p.getX() * scale, py = p.getY() * scale;
			if (n == 0) {
				x0 = px;
				y0 = py;
			} else if (n == 1) {
				x = (x0 + px) / 2;
				y = (y0 + py) / 2;
				return new double[] {x, y, Math.hypot(px - x0, py - y0)};
			}
			n++;
		}
		return new double[] {x0, y0, 0};
	}

	@Override
	public void touchesBegan(NSSet<UITouch> touches, UIEvent event) {
		NSSet<UITouch> all = event.getAllTouches();
		if (all.size() >= 2) {
			press++;
			if (rt4.AcademyPhone.modal()) {
				return; // a sheet over the game takes one finger
			}
			if (phase == DRAG) {
				mouse(MouseEvent.MOUSE_RELEASED, startX, startY, 0, MouseEvent.BUTTON1);
			}
			phase = CAMERA;
			double[] p = pair(all);
			cameraX = p[0];
			cameraY = p[1];
			pinch = p[2];
			pinched = 0;
			return;
		}
		int[] p = point(touches.any());
		down(p[0], p[1]);
	}

	/** A finger lands (game pixels). */
	void down(int x, int y) {
		press++;
		startX = lastX = x;
		startY = lastY = y;
		if (rt4.AcademyPhone.modal() || rt4.AcademyPhone.windowAt(x, y)) {
			// a sheet over the game, or a window the client draws over it (All Settings, Beta's Tests): the finger is the
			// mouse, held down from where it lands, so a drag scrolls the list under it and a tap is one click
			moved = true;
			phase = DRAG;
			mouse(MouseEvent.MOUSE_MOVED, x, y, 0, MouseEvent.NOBUTTON);
			mouse(MouseEvent.MOUSE_PRESSED, x, y, InputEvent.BUTTON1_DOWN_MASK, MouseEvent.BUTTON1);
			return;
		}
		if (rt4.AcademyPhone.keyboardUp && rt4.client.gameState == 30 && !rt4.AcademyPhone.chatInputAt(x, y) && !rt4.AcademyChat.listAt(x, y)) { // the "/" list's rows take taps
			// a finger on the game while the keyboard is up puts the keyboard away, as on any phone screen, and is
			// nothing more: the next one plays (the keyboard hides half the game, and a menu would open under it)
			rt4.AcademyPhone.keyboard(false);
			phase = IDLE;
			return;
		}
		moved = false;
		phase = PENDING;
		mouse(MouseEvent.MOUSE_MOVED, x, y, 0, MouseEvent.NOBUTTON); // the pointer arrives where the finger lands
		int mine = press;
		GameController.after(HOLD_MS, () -> {
			if (phase == PENDING && press == mine && !moved) {
				phase = HELD;
				rt4.AcademyPhone.holding = true; // the plugins' Shift, for the menu this hold opens
				MEDIUM.impactOccurred(); // the menu opens under the finger: felt, as a long press is on a phone
				menu(startX, startY, mine, rt4.AcademyPhone.menuBuilds, 0);
			}
		});
	}

	/** A hold's right click, once the client has built its menu with the plugins' Shift in it (two frames on). */
	private void menu(int x, int y, int mine, int from, int tries) {
		if (press != mine) {
			return;
		}
		if (tries >= 25 || rt4.AcademyPhone.menuBuilds - from >= 2) {
			click(x, y, MouseEvent.BUTTON3);
		} else {
			GameController.after(10, () -> menu(x, y, mine, from, tries + 1));
		}
	}

	@Override
	public void touchesMoved(NSSet<UITouch> touches, UIEvent event) {
		if (phase == CAMERA) {
			NSSet<UITouch> all = event.getAllTouches();
			if (all.size() < 2) {
				return;
			}
			double[] p = pair(all);
			turn(p[0], p[1]);
			pinched += (p[2] - pinch) / scale;
			pinch = p[2];
			Component c = canvas();
			while (Math.abs(pinched) >= PINCH_STEP && c != null) { // fingers apart: the wheel away (zoom in)
				int turn = pinched > 0 ? -1 : 1;
				pinched += turn * PINCH_STEP;
				c.dispatchEvent(new MouseWheelEvent(c, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0, (int) p[0], (int) p[1], 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, turn));
			}
			return;
		}
		int[] p = point(touches.any());
		moved(p[0], p[1]);
	}

	/** The finger moves. */
	void moved(int x, int y) {
		if ((phase == PENDING || phase == HELD) && Math.hypot(x - startX, y - startY) > SLOP * scale) {
			moved = true; // a drag, never a tap
		}
		if (phase == HELD) { // the menu is open under the finger: it slides down the menu, the row under it lit
			mouse(MouseEvent.MOUSE_MOVED, x, y, 0, MouseEvent.NOBUTTON);
		}
		if (phase == PENDING && moved) {
			rt4.AcademyPhone.holding = false;
			// which kind of drag, once the client has looked where the finger landed: its menu is a frame's work, and
			// until that frame is drawn the menu is of the pointer's last place (a drag read early came out a click)
			int over = rt4.AcademyPhone.over(startX, startY);
			if (rt4.AcademyPhone.overlayAt.test(startX, startY)) {
				// on a plugin's overlay (the party keys, the XP tracker): the finger moves it, as Alt-drag does
				rt4.AcademyPhone.movingOverlay = true;
				phase = DRAG;
				mouse(MouseEvent.MOUSE_PRESSED, startX, startY, InputEvent.BUTTON1_DOWN_MASK, MouseEvent.BUTTON1);
			} else if (over == 1 && rt4.AcademyPhone.chatAt(startX, startY)) {
				phase = CHAT;
			} else if (over == 1) {
				phase = TURN;
				cameraX = startX;
				cameraY = startY;
			} else if (over == 0) {
				phase = DRAG;
				mouse(MouseEvent.MOUSE_PRESSED, startX, startY, InputEvent.BUTTON1_DOWN_MASK, MouseEvent.BUTTON1);
			}
		}
		if (phase == TURN) {
			turn(x, y);
		}
		if (phase == CHAT) { // the chat's lines follow the finger
			rt4.AcademyPhone.chatScroll(lastY - y);
		}
		if (phase == DRAG) {
			mouse(MouseEvent.MOUSE_DRAGGED, x, y, InputEvent.BUTTON1_DOWN_MASK, MouseEvent.NOBUTTON);
		}
		lastX = x;
		lastY = y;
	}

	/** The camera follows the finger from where it last was (game pixels). */
	private void turn(double x, double y) {
		rt4.Camera.yawTarget -= (x - cameraX) / scale * YAW_PER_POINT;
		rt4.Camera.pitchTarget += (y - cameraY) / scale * PITCH_PER_POINT;
		rt4.Camera.clampCameraAngle();
		cameraX = x;
		cameraY = y;
	}

	@Override
	public void touchesEnded(NSSet<UITouch> touches, UIEvent event) {
		boolean last = event.getAllTouches().size() <= touches.size();
		if (phase == CAMERA) {
			if (last) {
				phase = IDLE;
			}
			return;
		}
		int[] p = point(touches.any());
		up(p[0], p[1]);
	}

	/** The finger lifts. */
	void up(int x, int y) {
		boolean sheet = rt4.AcademyPhone.modal(), menu = phase == HELD && !moved; // a menu left open under a still finger
		if (phase == PENDING && !moved && rt4.AcademyPhone.chatInputAt(startX, startY)) {
			// a tap on the chat's own line starts typing, as a tap on a text box does on a phone: the keyboard comes
			// up, and where the line waits for Enter ("Press Enter to Chat...") it gets it
			rt4.AcademyPhone.keyboard(true);
			if (rt4.AcademyPhone.chatWaitsForEnter()) {
				Keys.key(java.awt.event.KeyEvent.VK_ENTER, '\n');
			}
		} else if (phase == PENDING && !moved) {
			phase = IDLE;
			rt4.AcademyPhone.holding = false;
			tap(startX, startY, press, 0);
			return;
		} else if (phase == PENDING) { // a flick too quick to tell where it began: the camera's if that was the scene
			if (rt4.AcademyPhone.over(startX, startY) == 1 && !rt4.AcademyPhone.chatAt(startX, startY)) {
				cameraX = startX;
				cameraY = startY;
				turn(x, y);
			}
		} else if (phase == DRAG) {
			mouse(MouseEvent.MOUSE_RELEASED, x, y, 0, MouseEvent.BUTTON1);
			rt4.AcademyPhone.movingOverlay = false;
		} else if (phase == HELD && moved && rt4.Cs1ScriptRunner.isMenuOpen) {
			click(x, y, MouseEvent.BUTTON1); // the finger slid down the menu and let go: the row under it is picked
		}
		phase = IDLE;
		rt4.AcademyPhone.holding = false;
		if (!sheet && !menu) {
			park();
		}
	}

	/**
	 * A tap's click, once the client's menu is whole for where the finger landed (AcademyPhone.builtAt: two frames; a
	 * quarter of a second at most, or until another finger lands).
	 */
	private void tap(int x, int y, int mine, int tries) {
		if (press != mine || tries >= 25 || rt4.AcademyPhone.builtAt(x, y) >= 2) {
			click(x, y, MouseEvent.BUTTON1);
			if (press == mine) {
				park();
			}
		} else {
			GameController.after(10, () -> tap(x, y, mine, tries + 1));
		}
	}

	/**
	 * No pointer rests on a phone's screen: with the finger gone nothing is hovered (a plugin's tooltip or highlight
	 * for what was last tapped would stay up); a click keeps its own place.
	 */
	private static void park() {
		Component c = canvas();
		if (c != null) {
			c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_EXITED, System.currentTimeMillis(), 0, -1, -1, 0, false, MouseEvent.NOBUTTON));
		}
	}

	@Override
	public void touchesCancelled(NSSet<UITouch> touches, UIEvent event) {
		if (phase == DRAG) {
			mouse(MouseEvent.MOUSE_RELEASED, startX, startY, 0, MouseEvent.BUTTON1);
		}
		rt4.AcademyPhone.movingOverlay = false;
		phase = IDLE;
		rt4.AcademyPhone.holding = false;
	}

	/** The test driver's fingers (AcademyDriver's "touch": the simulator takes none): down, move or up at a game pixel. */
	void touch(String what, int x, int y) {
		org.robovm.apple.dispatch.DispatchQueue.getMainQueue().async(() -> {
			if (what.equals("down")) {
				down(x, y);
			} else if (what.equals("move")) {
				moved(x, y);
			} else {
				up(x, y);
			}
		});
	}
}
