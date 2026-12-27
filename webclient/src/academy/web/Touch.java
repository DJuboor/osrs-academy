package academy.web;

import java.awt.Component;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import org.teavm.jso.JSBody;
import rt4.AcademyPhone;

/**
 * Fingers on the page, on the client's touch layout (rt4.AcademyPhone): a tap is a left
 * click, a press held still the menu, which the finger may slide down and pick from; a drag that starts on the scene
 * turns the camera, one on the chat's lines scrolls them, one on an interface is a left-button drag, one on a plugin's
 * overlay moves it. Two fingers turn the camera too, and a pinch is the wheel.
 */
final class Touch {
	private static final int IDLE = 0, PENDING = 1, DRAG = 2, HELD = 3, CAMERA = 4, TURN = 5, CHAT = 6;
	private static final double SLOP = 8, PINCH_STEP = 22, YAW_PER_POINT = 2.4, PITCH_PER_POINT = 1.0; // in the page's pixels
	private static final long HOLD_MS = 450;
	/** The game's pixels to one of the page's. */
	static double scale = 1;
	private static int phase = IDLE, press; // press counts fingers down, so a hold's timer knows its finger is still the one
	private static int startX, startY, lastX, lastY;
	private static boolean moved; // past the slop since it landed
	private static double cameraX, cameraY, pinch, pinched;

	@JSBody(params = "up", script = "academyPhone.keyboard(up);")
	private static native void keyboard(boolean up);

	@JSBody(params = "shown", script = "academyPhone.chat(shown);")
	private static native void chat(boolean shown);

	@JSBody(script = "academyPhone.report();")
	private static native void report();

	@JSBody(script = "if (navigator.vibrate) navigator.vibrate(12);")
	private static native void buzz();

	/** Before the client starts: its phone layout, [left] and [corner] the game's pixels the glass takes there. */
	static void start(double scale, int left, int corner) {
		Touch.scale = scale;
		AcademyPhone.on = true;
		AcademyPhone.insetLeft = left;
		AcademyPhone.corner = corner;
		AcademyPhone.keys = Touch::keyboard;
		AcademyPhone.report = Touch::report;
		AcademyPhone.chatChanged = () -> chat(AcademyPhone.chatShown);
	}

	/** What the page asks at once, inside the finger's own event (a browser opens its keyboard only there). */
	static int ask(int what, int x, int y) {
		switch (what) {
			case 0: // a tap here types: on the chat's line, or on a field of the login
				return !AcademyPhone.modal() && (rt4.client.gameState == 30 ? AcademyPhone.chatInputAt(x, y) : rt4.AcademyLogin.typesAt(x, y)) ? 1 : 0;
			case 1: // how far down the login's box reaches, which the keyboard must not cover; -1 where nothing need move
				return rt4.client.gameState == 30 || rt4.AcademyPhoneSheet.typing() ? -1 : rt4.AcademyLogin.boxBottom();
			case 2: // the middle of the line being typed on, which must be in sight whatever else is not; -1 with none
				return rt4.client.gameState == 30 || rt4.AcademyPhoneSheet.typing() ? AcademyPhone.typedLine() : rt4.AcademyLogin.typedLine();
			default:
				return rt4.client.gameState == 30 ? 1 : 0;
		}
	}

	/** The strip's buttons. */
	static void button(int which) {
		if (which == 0) {
			AcademyPhone.chatShown = !AcademyPhone.chatShown;
			chat(AcademyPhone.chatShown);
		} else if (which == 1) {
			rt4.AcademyPhonePlugins.toggle();
		} else if (which == 2) {
			rt4.AcademyPhoneWorlds.toggle();
		}
	}

	static void keyboardUp(boolean up) {
		AcademyPhone.keyboardUp = up;
		if (up && rt4.client.gameState == 30 && !rt4.AcademyPhoneSheet.typing() && !AcademyPhone.chatShown) {
			button(0); // what is typed is seen
		}
	}

	private static void after(long ms, Runnable r) {
		new Thread(() -> {
			try {
				Thread.sleep(ms);
			} catch (InterruptedException e) {
				return;
			}
			r.run();
		}).start();
	}

	private static void mouse(int id, int x, int y, int modifiers, int button) {
		Component c = rt4.GameShell.canvas;
		if (c != null) {
			c.dispatchEvent(new MouseEvent(c, id, System.currentTimeMillis(), modifiers, x, y, id == MouseEvent.MOUSE_MOVED || id == MouseEvent.MOUSE_DRAGGED ? 0 : 1, button == MouseEvent.BUTTON3, button));
		}
	}

	private static void click(int x, int y, int button) {
		mouse(MouseEvent.MOUSE_PRESSED, x, y, button == MouseEvent.BUTTON3 ? InputEvent.BUTTON3_DOWN_MASK : InputEvent.BUTTON1_DOWN_MASK, button);
		mouse(MouseEvent.MOUSE_RELEASED, x, y, 0, button);
		mouse(MouseEvent.MOUSE_CLICKED, x, y, 0, button);
	}

	/** what: 0 a finger lands, 1 moves, 2 lifts, 3 is taken away; 4 a second one lands, 5 the two move (their middle, [apart]), 6 the last lifts. */
	static void on(int what, int x, int y, int apart) {
		switch (what) {
			case 0: down(x, y); break;
			case 1: if (phase != CAMERA) moved(x, y); break;
			case 2: if (phase != CAMERA) up(x, y); break;
			case 3: cancel(); break;
			case 4: two(x, y, apart); break;
			case 5: if (phase == CAMERA) pinch(x, y, apart); break;
			default: if (phase == CAMERA) phase = IDLE;
		}
	}

	private static void two(int x, int y, int apart) {
		press++;
		if (AcademyPhone.modal()) {
			return; // a sheet over the game takes one finger
		}
		if (phase == DRAG) {
			mouse(MouseEvent.MOUSE_RELEASED, startX, startY, 0, MouseEvent.BUTTON1);
			AcademyPhone.movingOverlay = false;
		}
		AcademyPhone.holding = false;
		phase = CAMERA;
		cameraX = x;
		cameraY = y;
		pinch = apart;
		pinched = 0;
	}

	private static void pinch(int x, int y, int apart) {
		turn(x, y);
		pinched += (apart - pinch) / scale;
		pinch = apart;
		Component c = rt4.GameShell.canvas;
		while (Math.abs(pinched) >= PINCH_STEP && c != null) { // fingers apart: the wheel away (zoom in)
			int turn = pinched > 0 ? -1 : 1;
			pinched += turn * PINCH_STEP;
			c.dispatchEvent(new MouseWheelEvent(c, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0, x, y, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, turn));
		}
	}

	private static void down(int x, int y) {
		press++;
		startX = lastX = x;
		startY = lastY = y;
		if (AcademyPhone.modal() || AcademyPhone.windowAt(x, y)) {
			// a sheet or a window the client draws over the game: the finger is the mouse, held down from where it lands
			moved = true;
			phase = DRAG;
			mouse(MouseEvent.MOUSE_MOVED, x, y, 0, MouseEvent.NOBUTTON);
			mouse(MouseEvent.MOUSE_PRESSED, x, y, InputEvent.BUTTON1_DOWN_MASK, MouseEvent.BUTTON1);
			return;
		}
		if (AcademyPhone.keyboardUp && rt4.client.gameState == 30 && !AcademyPhone.chatInputAt(x, y) && !rt4.AcademyChat.listAt(x, y)) {
			keyboard(false); // a finger on the game puts the keyboard away and is nothing more
			phase = IDLE;
			return;
		}
		moved = false;
		phase = PENDING;
		mouse(MouseEvent.MOUSE_MOVED, x, y, 0, MouseEvent.NOBUTTON); // the pointer arrives where the finger lands
		int mine = press;
		after(HOLD_MS, () -> {
			if (phase == PENDING && press == mine && !moved) {
				phase = HELD;
				AcademyPhone.holding = true; // the plugins' Shift, for the menu this hold opens
				buzz();
				menu(startX, startY, mine, AcademyPhone.menuBuilds, 0);
			}
		});
	}

	/** A hold's right click, once the client has built its menu with the plugins' Shift in it (two frames on). */
	private static void menu(int x, int y, int mine, int from, int tries) {
		if (press != mine) {
			return;
		}
		if (tries >= 25 || AcademyPhone.menuBuilds - from >= 2) {
			click(x, y, MouseEvent.BUTTON3);
		} else {
			after(10, () -> menu(x, y, mine, from, tries + 1));
		}
	}

	private static void moved(int x, int y) {
		if ((phase == PENDING || phase == HELD) && Math.hypot(x - startX, y - startY) > SLOP * scale) {
			moved = true; // a drag, never a tap
		}
		if (phase == HELD) { // the menu is open under the finger: it slides down the menu, the row under it lit
			mouse(MouseEvent.MOUSE_MOVED, x, y, 0, MouseEvent.NOBUTTON);
		}
		if (phase == PENDING && moved) {
			// which kind of drag, once the client has looked where the finger landed (its menu is a frame's work)
			int over = AcademyPhone.over(startX, startY);
			boolean overlay = AcademyPhone.overlayAt.test(startX, startY);
			if (overlay || over == 0) {
				AcademyPhone.movingOverlay = overlay;
				phase = DRAG;
				mouse(MouseEvent.MOUSE_PRESSED, startX, startY, InputEvent.BUTTON1_DOWN_MASK, MouseEvent.BUTTON1);
			} else if (over == 1 && AcademyPhone.chatAt(startX, startY)) {
				phase = CHAT;
			} else if (over == 1) {
				phase = TURN;
				cameraX = startX;
				cameraY = startY;
			}
		}
		if (phase == TURN) {
			turn(x, y);
		} else if (phase == CHAT) { // the chat's lines follow the finger
			AcademyPhone.chatScroll(lastY - y);
		} else if (phase == DRAG) {
			mouse(MouseEvent.MOUSE_DRAGGED, x, y, InputEvent.BUTTON1_DOWN_MASK, MouseEvent.NOBUTTON);
		}
		lastX = x;
		lastY = y;
	}

	/** The camera follows the finger from where it last was. */
	private static void turn(double x, double y) {
		rt4.Camera.yawTarget -= (x - cameraX) / scale * YAW_PER_POINT;
		rt4.Camera.pitchTarget += (y - cameraY) / scale * PITCH_PER_POINT;
		rt4.Camera.clampCameraAngle();
		cameraX = x;
		cameraY = y;
	}

	private static void up(int x, int y) {
		boolean sheet = AcademyPhone.modal(), menu = phase == HELD && !moved; // a menu left open under a still finger
		if (phase == PENDING && !moved && AcademyPhone.chatInputAt(startX, startY)) {
			// a tap on the chat's line types (the page has opened the keyboard): Enter where the line waits for it
			if (AcademyPhone.chatWaitsForEnter()) {
				key(KeyEvent.VK_ENTER, '\n');
			}
		} else if (phase == PENDING && !moved) {
			phase = IDLE;
			int y1 = AcademyPhone.tapY(startX, startY);
			if (y1 != startY) {
				mouse(MouseEvent.MOUSE_MOVED, startX, y1, 0, MouseEvent.NOBUTTON);
			}
			tap(startX, y1, press, 0);
			return;
		} else if (phase == PENDING) { // a flick too quick to tell where it began: the camera's if that was the scene
			if (AcademyPhone.over(startX, startY) == 1 && !AcademyPhone.chatAt(startX, startY)) {
				cameraX = startX;
				cameraY = startY;
				turn(x, y);
			}
		} else if (phase == DRAG) {
			mouse(MouseEvent.MOUSE_RELEASED, x, y, 0, MouseEvent.BUTTON1);
			AcademyPhone.movingOverlay = false;
		} else if (phase == HELD && moved && rt4.Cs1ScriptRunner.isMenuOpen) {
			click(x, y, MouseEvent.BUTTON1); // the finger slid down the menu and let go: the row under it is picked
		}
		phase = IDLE;
		AcademyPhone.holding = false;
		if (!sheet && !menu) {
			park(press, rt4.client.loop);
		}
	}

	/** A tap's click, once the client's menu is whole for where the finger landed (AcademyPhone.builtAt). */
	private static void tap(int x, int y, int mine, int tries) {
		if (press != mine || tries >= 25 || rt4.client.gameState != 30 || AcademyPhone.builtAt(x, y) >= 2) { // the login builds no menu
			click(x, y, MouseEvent.BUTTON1);
			park(mine, rt4.client.loop);
		} else {
			after(10, () -> tap(x, y, mine, tries + 1));
		}
	}

	/**
	 * No pointer rests on a touch screen: with the finger gone nothing is hovered. It goes two of the client's loops after
	 * the release: what can be dragged (a bank's item or tab) is clicked or dropped a loop late, where the pointer is then.
	 */
	private static void park(int mine, int from) {
		after(10, () -> {
			if (press == mine && rt4.client.loop - from >= 2) {
				mouse(MouseEvent.MOUSE_EXITED, -1, -1, 0, MouseEvent.NOBUTTON);
			} else if (press == mine) {
				park(mine, from);
			}
		});
	}

	private static void cancel() {
		if (phase == DRAG) {
			mouse(MouseEvent.MOUSE_RELEASED, startX, startY, 0, MouseEvent.BUTTON1);
		}
		AcademyPhone.movingOverlay = false;
		AcademyPhone.holding = false;
		phase = IDLE;
	}

	/** A key of the screen's keyboard, pressed and let go. */
	static void key(int code, char ch) {
		Component c = rt4.GameShell.canvas;
		if (c != null) {
			long now = System.currentTimeMillis();
			c.dispatchEvent(new KeyEvent(c, KeyEvent.KEY_PRESSED, now, 0, code, ch));
			c.dispatchEvent(new KeyEvent(c, KeyEvent.KEY_TYPED, now, 0, KeyEvent.VK_UNDEFINED, ch));
			c.dispatchEvent(new KeyEvent(c, KeyEvent.KEY_RELEASED, now, 0, code, ch));
		}
	}

	private Touch() {
	}
}
