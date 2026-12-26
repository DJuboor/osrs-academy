package rt4;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * academy: a test driver, on only with -Dacademy.driver=<port>. It takes one command per line on localhost and drives the
 * client through its own canvas listeners, so a test needs no window focus and the window can stay off screen:
 *
 *   key <keyCode> [char]   press, type and release one key (char as a number, default none)
 *   down|up <keyCode>      hold or release a key (Alt, Shift and Ctrl carry their own modifier, as a real press does)
 *   type <text>            type each character of the rest of the line
 *   move x y | click x y [right] | drag x1 y1 x2 y2 [alt|middle] | wheel x y <rotation>   (drag alt: every event with
 *                          Alt held, as a hand's Alt-drag sends them; middle: the middle button's drag)
 *   press x y | hold x y | release x y   a drag in steps: the left button pressed, moved held, let go
 *   shot <path.png>        the game canvas's next finished frame
 *   screen <path.png>      the next finished frame as the canvas on screen shows it (Stretched Mode enlarged; software)
 *   picture scene|bank <path.png>   the character in plain sight with nothing written over the world, or its open bank's
 *                          window (AcademyPicture); "err <why>" when there is no such view. picture game: the whole frame
 *   wclick x y             a click at window x y on the Swing component there (plugin panels)
 *   wmove x y              the mouse onto the Swing component at window x y: its hover, and its tooltip for the next wshot
 *   wtype x y <text>       type the rest of the line into the Swing component at window x y (a panel's text box)
 *   wenter x y             Enter on the Swing component at window x y (a panel's search box sends its text)
 *   wshot <path.png>       the whole window, plugin panels and the tooltip of the last wmove included
 *   menu [text]            list the open right-click menu, or click its first entry (or sub-menu child) containing the text
 *   pick x y <text>        right-click x y and click the menu entry containing the text
 *   inv <id>               an inventory's items, slot:id x count (93 backpack, 94 worn, 95 bank)
 *   setinv <id> [slot:item[xcount] ...]   an inventory as though the world had sent it whole: a screen on a full bank
 *   iftext <interface>:<component> <text>  a component's text as though the world had sent it (the rest of the line; none
 *                          empties it): with varp, a client half shown before its world half
 *   sent                   the buttons and drags sent to the world since the last ask, one a |: component, slot, option
 *   iface <id>             the components of a loaded interface: index, type, parent, position, size, flags, text, ops
 *   resize w h             the window's content size
 *   field <Class.field>    a static field of rt4.<Class>, as text
 *   hd on|off              HD (OpenGL, resizable) or back to resizable SD, on the game thread; shots read GL's frame
 *   worlds <spec>|off      the world list as given (id|number|name|activity|players|flags;...), held until off
 *   agents <json>|off      the Agents panel's answer as given (the world's JSON), held until off
 *   update                 ask now for a newer client (AcademyUpdate), not at the next ten minutes
 *   plugin <name> [on|off] a plugin switched by its name, as its switch in the side panel; bare: whether it is on
 *   config <group> <key> <value>   a plugin's setting (the rest of the line)
 *
 * Each command answers one line: "ok", a value, or "err <message>".
 */
public final class AcademyDriver {
	public static final boolean ENABLED = System.getProperty("academy.driver") != null;

	private static volatile int[] wanted; // a shot waiting for the next finished frame
	private static volatile int wantedW; // its width (HD: the canvas's)
	private static volatile BufferedImage screenWanted; // a screen shot waiting for the next finished frame

	// a logout the driver asked for, pressed on the client's own thread: 1 the top-right X (746:12, which has the world
	// open the logout panel: it takes a button only on a panel it opened), 2 a second later the panel's Logout (182:6)
	private static volatile int logoutStep;
	private static long logoutAt;

	/** Called by the render loop once a frame is complete, before it is shown. */
	public static void framePresented() {
		if (logoutStep != 0 && client.gameState == 30) {
			long now = System.currentTimeMillis();
			if (logoutStep == 1) {
				press(746 << 16 | 12);
				logoutStep = 2;
				logoutAt = now;
			} else if (now - logoutAt > 1200) {
				Protocol.logoutOnDisconnectTimer = 250; // as the button's client code (205) sets it: the dropped connection is a logout, not a reconnect
				press(182 << 16 | 6);
				logoutStep = 0;
			}
		}
		int[] w = wanted;
		if (w != null) {
			if (GlRenderer.enabled) { // the back buffer before the swap, bottom row first
				GlRenderer.readPixels();
				int ww = wantedW, wh = w.length / ww;
				for (int y = 0; y < wh && (wh - 1 - y) * ww + ww <= GlRenderer.pixelData.length; y++) {
					System.arraycopy(GlRenderer.pixelData, (wh - 1 - y) * ww, w, y * ww, ww);
				}
			} else {
				FrameBuffer fb = SoftwareRaster.frameBuffer;
				System.arraycopy(fb.pixels, 0, w, 0, Math.min(w.length, fb.pixels.length));
			}
			wanted = null;
		}
		BufferedImage s = screenWanted;
		if (s != null && !GlRenderer.enabled) { // drawn as the canvas gets it (GameCanvas.getGraphics)
			java.awt.Graphics g = AcademyStretch.graphics(s.createGraphics());
			SoftwareRaster.frameBuffer.draw(g);
			g.dispose();
			screenWanted = null;
		}
	}

	/** What was sent to the world since the last "sent": "component slot option", or "from slot > to slot" for a drag. */
	private static final java.util.List<String> sent = new java.util.ArrayList<>();

	/** A button's option as ClientProt sends it. */
	static void sent(int component, int slot, int option) {
		sent((component >> 16) + ":" + (component & 0xFFFF) + " " + slot + " op" + option);
	}

	/** A drag as it is sent (Cs1ScriptRunner's opcode 79). */
	static void sent(int from, int slot, int to, int toSlot) {
		sent((from >> 16) + ":" + (from & 0xFFFF) + " " + slot + " > " + (to >> 16) + ":" + (to & 0xFFFF) + " " + toSlot);
	}

	private static void sent(String what) {
		if (ENABLED) {
			synchronized (sent) {
				if (sent.size() == 200) {
					sent.remove(0);
				}
				sent.add(what);
			}
		}
	}

	/** The menu as the last frame finished it (the render thread rebuilds the arrays every frame). */
	private static volatile String menuSnapshot = "";
	/** The tooltip of the component the last wmove went onto, and where wshot draws it; on the EDT. */
	private static javax.swing.JToolTip tip;
	private static java.awt.Point tipAt;

	public static void menuBuilt() {
		if (!ENABLED) {
			return;
		}
		StringBuilder all = new StringBuilder();
		for (int i = MiniMenu.size - 1; i >= 0; i--) {
			all.append(MiniMenu.getOp(i).toString().replaceAll("<[^>]*>", "")).append(AcademySubmenu.describe(i)).append(" | ");
		}
		menuSnapshot = all.toString();
	}

	public static void start() {
		if (!ENABLED) {
			return;
		}
		int port = Integer.parseInt(System.getProperty("academy.driver"));
		Thread t = new Thread(() -> {
			while (AcademyTakeover.waits()) { // the client before this one has the port
				ThreadUtils.sleep(100L);
			}
			try (ServerSocket server = new ServerSocket(port, 1, InetAddress.getLoopbackAddress())) {
				while (true) {
					try (Socket s = server.accept();
					     BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream()));
					     PrintWriter out = new PrintWriter(s.getOutputStream(), true)) {
						String line;
						while ((line = read(in)) != null) {
							String reply;
							try {
								reply = run(line);
							} catch (Exception e) {
								reply = "err " + e;
								e.printStackTrace();
							}
							out.println(reply);
						}
					} catch (Exception e) {
						System.err.println("academy driver: " + e); // the next connection is served all the same
					}
				}
			} catch (Exception e) {
				System.err.println("academy driver: " + e);
			}
		}, "academy-driver");
		t.setDaemon(true);
		t.start();
	}

	/**
	 * A line from the connection. The phone's runtime now and then fails a read that only had nothing to give yet
	 * (errno 35, "try again"), which closed the connection under the test's next command: such a read is made again.
	 */
	private static String read(BufferedReader in) throws java.io.IOException, InterruptedException {
		for (int tries = 0; ; tries++) {
			try {
				return in.readLine();
			} catch (java.net.SocketException e) {
				if (tries > 6000 || !String.valueOf(e.getMessage()).contains("errno: 35")) {
					throw e;
				}
				Thread.sleep(10);
			}
		}
	}

	/** A button as MiniMenu sends it (530's IF_ACTION_CS). */
	private static void press(int hash) {
		Protocol.outboundBuffer.p1isaac(10);
		Protocol.outboundBuffer.p4(hash);
	}

	static String run(String line) throws Exception {
		String[] a = line.trim().split(" ");
		java.awt.Component c = GameShell.canvas;
		long now = System.currentTimeMillis();
		switch (a[0]) {
			case "key": {
				int code = Integer.parseInt(a[1]);
				char ch = a.length > 2 && !a[2].equals("0") ? (char) Integer.parseInt(a[2]) : KeyEvent.CHAR_UNDEFINED;
				int mods = a.length > 3 ? Integer.parseInt(a[3]) : 0; // InputEvent *_DOWN_MASK bits, e.g. 192 for Ctrl+Shift
				c.dispatchEvent(new KeyEvent(c, KeyEvent.KEY_PRESSED, now, mods, code, ch));
				if (ch != KeyEvent.CHAR_UNDEFINED) {
					c.dispatchEvent(new KeyEvent(c, KeyEvent.KEY_TYPED, now, mods, KeyEvent.VK_UNDEFINED, ch));
				}
				c.dispatchEvent(new KeyEvent(c, KeyEvent.KEY_RELEASED, now, mods, code, ch));
				return "ok";
			}
			case "down":
			case "up": { // hold or release a key (Shift is 16, Alt 18)
				int code = Integer.parseInt(a[1]);
				boolean down = a[0].equals("down");
				int mods = !down ? 0 : code == KeyEvent.VK_ALT ? InputEvent.ALT_DOWN_MASK : code == KeyEvent.VK_SHIFT ? InputEvent.SHIFT_DOWN_MASK
					: code == KeyEvent.VK_CONTROL ? InputEvent.CTRL_DOWN_MASK : 0;
				c.dispatchEvent(new KeyEvent(c, down ? KeyEvent.KEY_PRESSED : KeyEvent.KEY_RELEASED, now, mods, code, KeyEvent.CHAR_UNDEFINED));
				return "ok";
			}
			case "type": {
				String text = line.trim().length() > 5 ? line.trim().substring(5) : "";
				for (char ch : text.toCharArray()) {
					int code = KeyEvent.getExtendedKeyCodeForChar(ch);
					c.dispatchEvent(new KeyEvent(c, KeyEvent.KEY_PRESSED, now, 0, code, ch));
					c.dispatchEvent(new KeyEvent(c, KeyEvent.KEY_TYPED, now, 0, KeyEvent.VK_UNDEFINED, ch));
					c.dispatchEvent(new KeyEvent(c, KeyEvent.KEY_RELEASED, now, 0, code, ch));
					Thread.sleep(30);
				}
				return "ok";
			}
			case "move": {
				int x = Integer.parseInt(a[1]), y = Integer.parseInt(a[2]);
				c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_MOVED, now, 0, x, y, 0, false));
				return "ok";
			}
			case "press": { // a drag in steps, to look at it held: press, hold (each a move with the button down), release
				int x = Integer.parseInt(a[1]), y = Integer.parseInt(a[2]);
				c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_MOVED, now, 0, x, y, 0, false));
				Thread.sleep(60);
				c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_PRESSED, now, InputEvent.BUTTON1_DOWN_MASK, x, y, 1, false, MouseEvent.BUTTON1));
				return "ok";
			}
			case "hold": {
				int x = Integer.parseInt(a[1]), y = Integer.parseInt(a[2]);
				c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_DRAGGED, now, InputEvent.BUTTON1_DOWN_MASK, x, y, 0, false));
				return "ok";
			}
			case "release": {
				int x = Integer.parseInt(a[1]), y = Integer.parseInt(a[2]);
				c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_RELEASED, now, 0, x, y, 1, false, MouseEvent.BUTTON1));
				return "ok";
			}
			case "keyboard": { // the phone's keyboard: keyboard up|down
				AcademyPhone.keyboard(a[1].equals("up"));
				return "ok";
			}
			case "touch": { // a finger on the phone's screen, a gesture a line: touch down x y [wait ms] [move x y]... up x y
				if (AcademyPhone.touch == null) {
					return "no phone";
				}
				for (int i = 1; i < a.length; ) {
					if (a[i].equals("wait")) {
						Thread.sleep(Integer.parseInt(a[i + 1]));
						i += 2;
					} else {
						AcademyPhone.touch.touch(a[i], Integer.parseInt(a[i + 1]), Integer.parseInt(a[i + 2]));
						Thread.sleep(16); // a screen's frame between a finger's samples
						i += 3;
					}
				}
				return "ok";
			}
			case "click": {
				int x = Integer.parseInt(a[1]), y = Integer.parseInt(a[2]);
				boolean right = a.length > 3 && a[3].equals("right");
				int button = right ? MouseEvent.BUTTON3 : MouseEvent.BUTTON1;
				int mods = right ? InputEvent.BUTTON3_DOWN_MASK | InputEvent.META_DOWN_MASK : InputEvent.BUTTON1_DOWN_MASK;
				c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_MOVED, now, 0, x, y, 0, false));
				Thread.sleep(60);
				c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_PRESSED, now, mods, x, y, 1, right, button));
				Thread.sleep(60);
				c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_RELEASED, now, mods, x, y, 1, false, button));
				c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_CLICKED, now, mods, x, y, 1, false, button));
				return "ok";
			}
			case "drag": {
				int x1 = Integer.parseInt(a[1]), y1 = Integer.parseInt(a[2]), x2 = Integer.parseInt(a[3]), y2 = Integer.parseInt(a[4]);
				int held = a.length > 5 && a[5].equals("alt") ? InputEvent.ALT_DOWN_MASK : 0;
				boolean middle = a.length > 5 && a[5].equals("middle"); // the middle button's drag (the Camera plugin's turn)
				boolean right = a.length > 5 && a[5].equals("right"); // the right button's drag (the Command page's map)
				int button = middle ? MouseEvent.BUTTON2 : right ? MouseEvent.BUTTON3 : MouseEvent.BUTTON1;
				int mods = (middle ? InputEvent.BUTTON2_DOWN_MASK : right ? InputEvent.BUTTON3_DOWN_MASK : InputEvent.BUTTON1_DOWN_MASK) | held;
				c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_MOVED, now, held, x1, y1, 0, false));
				Thread.sleep(60);
				c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_PRESSED, now, mods, x1, y1, 1, false, button));
				for (int i = 1; i <= 10; i++) {
					Thread.sleep(40);
					c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_DRAGGED, now, mods, x1 + (x2 - x1) * i / 10, y1 + (y2 - y1) * i / 10, 0, false));
				}
				Thread.sleep(100);
				c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_RELEASED, now, held, x2, y2, 1, false, button));
				return "ok";
			}
			case "wheel": {
				int x = Integer.parseInt(a[1]), y = Integer.parseInt(a[2]), r = Integer.parseInt(a[3]);
				c.dispatchEvent(new MouseWheelEvent(c, MouseEvent.MOUSE_WHEEL, now, 0, x, y, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, r));
				return "ok";
			}
			case "shot": {
				for (int i = 0; i < 300 && !GlRenderer.enabled && SoftwareRaster.frameBuffer == null; i++) { // between SD and HD there is no picture yet
					Thread.sleep(10);
				}
				if (GlRenderer.enabled) {
					int w = AcademyGlUi.screenWidth(), h = AcademyGlUi.screenHeight();
					int[] px = new int[w * h];
					wantedW = w;
					wanted = px;
					for (int i = 0; i < 300 && wanted != null; i++) {
						Thread.sleep(10);
					}
					if (wanted != null) {
						wanted = null;
						return "err no GL frame";
					}
					BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
					img.setRGB(0, 0, w, h, px, 0, w);
					javax.imageio.ImageIO.write(img, "png", new File(a[1]));
					return "ok " + w + "x" + h + " gl";
				}
				FrameBuffer fb = SoftwareRaster.frameBuffer;
				if (fb == null) {
					return "err no frame";
				}
				int[] px = new int[fb.width * fb.height];
				wantedW = fb.width;
				wanted = px;
				for (int i = 0; i < 100 && wanted != null; i++) {
					Thread.sleep(10);
				}
				if (wanted != null) { // the title screen draws elsewhere: read the buffer as it is
					wanted = null;
					System.arraycopy(fb.pixels, 0, px, 0, px.length);
				}
				// the game draws into the canvas's share of the frame; a plugin panel beside it is not in the buffer
				int w = Math.min(GameShell.canvasWidth, fb.width), h = Math.min(GameShell.canvasHeight, fb.height);
				BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
				img.setRGB(0, 0, w, h, px, 0, fb.width);
				javax.imageio.ImageIO.write(img, "png", new File(a[1]));
				return "ok " + w + "x" + h;
			}
			case "picture": { // the camera's (deploy/camera.py): AcademyPicture
				BufferedImage img = AcademyPicture.take(a[1], a[1].equals("bank") ? 8_000 : 20_000);
				if (img == null) {
					return "err " + AcademyPicture.why();
				}
				javax.imageio.ImageIO.write(img, "png", new File(a[2]));
				return "ok " + img.getWidth() + "x" + img.getHeight();
			}
			case "screen": { // the next finished frame as the canvas on screen shows it (software)
				if (GlRenderer.enabled) {
					return "err software only";
				}
				BufferedImage img = new BufferedImage(c.getWidth(), c.getHeight(), BufferedImage.TYPE_INT_RGB);
				screenWanted = img;
				for (int i = 0; i < 100 && screenWanted != null; i++) {
					Thread.sleep(10);
				}
				if (screenWanted != null) {
					screenWanted = null;
					return "err no frame";
				}
				javax.imageio.ImageIO.write(img, "png", new File(a[1]));
				return "ok " + img.getWidth() + "x" + img.getHeight() + " (game " + GameShell.canvasWidth + "x" + GameShell.canvasHeight + ")";
			}
			case "wclick": { // a click at window x y on whatever is there (a plugin's Swing panel)
				int x = Integer.parseInt(a[1]), y = Integer.parseInt(a[2]);
				java.awt.Frame f = GameShell.frame;
				java.awt.EventQueue.invokeAndWait(() -> {
					tip = null;
					java.awt.Component t = f.findComponentAt(x, y);
					// as AWT's own dispatch: the nearest component that listens to the mouse takes the click
					while (t != null && t.getMouseListeners().length == 0 && t.getParent() != null && t.getParent() != f) {
						t = t.getParent();
					}
					if (t == null) {
						return;
					}
					java.awt.Point p = javax.swing.SwingUtilities.convertPoint(f, x, y, t);
					long t0 = System.currentTimeMillis();
					t.dispatchEvent(new MouseEvent(t, MouseEvent.MOUSE_ENTERED, t0, 0, p.x, p.y, 0, false));
					t.dispatchEvent(new MouseEvent(t, MouseEvent.MOUSE_PRESSED, t0, InputEvent.BUTTON1_DOWN_MASK, p.x, p.y, 1, false, MouseEvent.BUTTON1));
					t.dispatchEvent(new MouseEvent(t, MouseEvent.MOUSE_RELEASED, t0, InputEvent.BUTTON1_DOWN_MASK, p.x, p.y, 1, false, MouseEvent.BUTTON1));
					t.dispatchEvent(new MouseEvent(t, MouseEvent.MOUSE_CLICKED, t0, InputEvent.BUTTON1_DOWN_MASK, p.x, p.y, 1, false, MouseEvent.BUTTON1));
				});
				return "ok";
			}
			case "wmove": { // the mouse onto the Swing component at window x y: entered, then moved; its tooltip kept for wshot
				int x = Integer.parseInt(a[1]), y = Integer.parseInt(a[2]);
				java.awt.Frame f = GameShell.frame;
				java.awt.EventQueue.invokeAndWait(() -> {
					tip = null;
					java.awt.Component t = f.findComponentAt(x, y);
					while (t != null && t.getMouseListeners().length == 0 && t.getParent() != null && t.getParent() != f) {
						t = t.getParent();
					}
					if (t == null) {
						return;
					}
					java.awt.Point p = javax.swing.SwingUtilities.convertPoint(f, x, y, t);
					long t0 = System.currentTimeMillis();
					t.dispatchEvent(new MouseEvent(t, MouseEvent.MOUSE_ENTERED, t0, 0, p.x, p.y, 0, false));
					MouseEvent moved = new MouseEvent(t, MouseEvent.MOUSE_MOVED, t0, 0, p.x, p.y, 0, false);
					t.dispatchEvent(moved);
					// Swing's own tooltip never shows on the virtual display: the component's tooltip, placed as Swing
					// places it (under the pointer, kept inside the window), is drawn by the next wshot
					String text = t instanceof javax.swing.JComponent ? ((javax.swing.JComponent) t).getToolTipText(moved) : null;
					if (text != null) {
						tip = ((javax.swing.JComponent) t).createToolTip();
						tip.setTipText(text);
						tip.setSize(tip.getPreferredSize());
						tipAt = new java.awt.Point(Math.max(0, Math.min(x, f.getWidth() - tip.getWidth())), y + 20);
					}
				});
				return "ok";
			}
			case "wtype": { // type the rest of the line into the Swing component at window x y (a panel's text box); on a dropdown, the number of the entry to choose, from 0
				int x = Integer.parseInt(a[1]), y = Integer.parseInt(a[2]);
				String text = line.trim().split(" ", 4).length == 4 ? line.trim().split(" ", 4)[3] : "";
				java.awt.Frame f = GameShell.frame;
				java.awt.EventQueue.invokeAndWait(() -> {
					java.awt.Component t = f.findComponentAt(x, y);
					if (t == null) {
						return;
					}
					java.awt.Component box = t instanceof javax.swing.JComboBox ? t : javax.swing.SwingUtilities.getAncestorOfClass(javax.swing.JComboBox.class, t);
					if (box != null) {
						((javax.swing.JComboBox<?>) box).setSelectedIndex(Integer.parseInt(text));
						return;
					}
					t.requestFocusInWindow();
					for (char ch : text.toCharArray()) {
						t.dispatchEvent(new KeyEvent(t, KeyEvent.KEY_TYPED, System.currentTimeMillis(), 0, KeyEvent.VK_UNDEFINED, ch));
					}
				});
				return "ok";
			}
			case "wenter": { // Enter on the Swing component at window x y (a panel's search box sends what was typed)
				int x = Integer.parseInt(a[1]), y = Integer.parseInt(a[2]);
				java.awt.Frame f = GameShell.frame;
				java.awt.EventQueue.invokeAndWait(() -> {
					java.awt.Component t = f.findComponentAt(x, y);
					if (t instanceof javax.swing.JTextField) {
						((javax.swing.JTextField) t).postActionEvent(); // what Enter in it does: its action listeners
					} else if (t != null) {
						long at = System.currentTimeMillis();
						t.dispatchEvent(new KeyEvent(t, KeyEvent.KEY_PRESSED, at, 0, KeyEvent.VK_ENTER, '\n'));
						t.dispatchEvent(new KeyEvent(t, KeyEvent.KEY_RELEASED, at, 0, KeyEvent.VK_ENTER, '\n'));
					}
				});
				return "ok";
			}
			case "wshot": { // the whole window, plugin panels included
				java.awt.Frame f = GameShell.frame;
				run("shot " + a[1]);
				BufferedImage game = javax.imageio.ImageIO.read(new File(a[1]));
				BufferedImage img = new BufferedImage(f.getWidth(), f.getHeight(), BufferedImage.TYPE_INT_RGB);
				java.awt.EventQueue.invokeAndWait(() -> {
					java.awt.Graphics2D g = img.createGraphics();
					f.printAll(g); // a heavyweight canvas prints black: the game frame goes over it
					java.awt.Point at = javax.swing.SwingUtilities.convertPoint(c, 0, 0, f);
					g.drawImage(game, at.x, at.y, null);
					if (tip != null) {
						java.awt.Graphics tg = g.create(tipAt.x, tipAt.y, tip.getWidth(), tip.getHeight());
						tip.paint(tg);
						tg.dispose();
					}
					g.dispose();
				});
				javax.imageio.ImageIO.write(img, "png", new File(a[1]));
				return "ok " + img.getWidth() + "x" + img.getHeight();
			}
			case "menu": { // the open right-click menu: no text lists it, text clicks the first entry containing it
				String want = line.trim().length() > 5 ? line.trim().substring(5).toLowerCase() : "";
				StringBuilder all = new StringBuilder();
				for (int i = MiniMenu.size - 1; i >= 0; i--) { // the menu lists the last entry first
					String op = MiniMenu.getOp(i).toString().replaceAll("<[^>]*>", "");
					all.append(op).append(" | ");
					if (!want.isEmpty() && Cs1ScriptRunner.isMenuOpen && op.toLowerCase().contains(want)) {
						int y = (MiniMenu.size - i - 1) * MiniMenu.row() + InterfaceList.menuY + (InterfaceList.useStyledMenu ? 35 : 31) + MiniMenu.pad() - 5;
						return run("click " + (InterfaceList.menuX + 10) + " " + y);
					}
				}
				int[] sub = want.isEmpty() || !Cs1ScriptRunner.isMenuOpen ? null : AcademySubmenu.find(want);
				if (sub != null) { // a sub-menu's child: hover its entry, then click the child
					int y = (MiniMenu.size - sub[0] - 1) * MiniMenu.row() + InterfaceList.menuY + (InterfaceList.useStyledMenu ? 35 : 31) + MiniMenu.pad() - 5;
					run("move " + (InterfaceList.menuX + 10) + " " + y);
					Thread.sleep(150);
					int[] at = AcademySubmenu.point(sub[1]);
					return at == null ? "err the sub-menu did not open" : run("click " + at[0] + " " + at[1]);
				}
				return want.isEmpty() ? menuSnapshot : "err no entry \"" + want + "\" in " + all;
			}
			case "pick": { // right-click x y, then the menu entry containing the text
				run("click " + a[1] + " " + a[2] + " right");
				Thread.sleep(150);
				return run("menu " + line.trim().split(" ", 4)[3]);
			}
			case "varbits": { // the varbits stored in varps from a to b: varbit:varp[start..end]
				int from = Integer.parseInt(a[1]), to = Integer.parseInt(a[2]);
				// on the client thread: the varbit cache is the game's own, and a read from here crashed the test client
				java.util.concurrent.CompletableFuture<String> read = new java.util.concurrent.CompletableFuture<>();
				AcademyRuneLite.clientThreadLater(() -> {
					StringBuilder b = new StringBuilder();
					for (int id = 0; id < 10000; id++) {
						VarbitType t;
						try {
							t = VarbitTypeList.get(id);
						} catch (Exception e) {
							continue;
						}
						if (t != null && t.baseVar >= from && t.baseVar <= to) {
							b.append(id).append(':').append(t.baseVar).append('[').append(t.startBit).append("..").append(t.endBit).append("] ");
						}
					}
					read.complete(b.toString().trim());
				});
				try {
					return read.get(10, java.util.concurrent.TimeUnit.SECONDS);
				} catch (java.util.concurrent.TimeoutException e) {
					return "err the client thread did not run";
				}
			}
			case "inv": { // an inventory as slot:id x count (93 backpack, 94 worn, 95 bank)
				int id = Integer.parseInt(a[1]);
				StringBuilder b = new StringBuilder();
				for (int slot = 0; slot < 500; slot++) {
					int obj = Inv.getItemType(id, slot);
					if (obj >= 0) {
						b.append(slot).append(':').append(obj).append('x').append(Inv.getItemCount(id, slot)).append(' ');
					}
				}
				return b.toString().trim();
			}
			case "setinv": { // setinv id slot:item[xcount] ...: every other slot is emptied
				int id = Integer.parseInt(a[1]);
				AcademyRuneLite.clientThreadLater(() -> {
					Inv.clearContainer(id);
					for (int i = 2; i < a.length; i++) {
						String[] at = a[i].split("[:x]");
						Inv.updateContainer(Integer.parseInt(at[1]), Integer.parseInt(at[0]), at.length > 2 ? Integer.parseInt(at[2]) : 1, id);
					}
					Inv.updatedInventories[Inv.updatedInventoriesWriterIndex++ & 0x1F] = id;
				});
				return "ok";
			}
			case "iftext": { // iftext interface:component text
				String[] at = a[1].split(":");
				String[] parts = line.trim().split(" ", 3);
				JagString text = JagString.of(parts.length > 2 ? parts[2] : "");
				AcademyRuneLite.clientThreadLater(() -> DelayedStateChange.setComponentTextServer(text, Integer.parseInt(at[0]) << 16 | Integer.parseInt(at[1])));
				return "ok";
			}
			case "sent": {
				synchronized (sent) {
					String all = String.join(" | ", sent);
					sent.clear();
					return all;
				}
			}
			case "iface": { // one line per component of a loaded interface
				int id = Integer.parseInt(a[1]);
				Component[] all = InterfaceList.components[id];
				if (all == null) {
					return "err interface " + id + " not loaded";
				}
				StringBuilder b = new StringBuilder();
				java.util.List<Component> list = new java.util.ArrayList<>();
				for (Component k : all) {
					if (k != null) {
						list.add(k);
						if (k.createdComponents != null) { // a script's children, after their parent
							for (Component cc : k.createdComponents) {
								if (cc != null) {
									list.add(cc);
								}
							}
						}
					}
				}
				for (Component k : list) {
					b.append(k.createdComponentId >= 0 ? (k.id & 0xffff) + "." + k.createdComponentId : String.valueOf(k.id & 0xffff)).append(" t").append(k.type).append(" p").append(k.overlayer == -1 ? -1 : k.overlayer & 0xffff)
						.append(" @").append(k.x).append(',').append(k.y).append(' ').append(k.width).append('x').append(k.height)
						.append(k.hidden ? " hidden" : "").append(k.spriteId >= 0 ? " spr" + k.spriteId : "").append(k.objId >= 0 ? " obj" + k.objId + "x" + k.objCount : "").append(k.alpha != 0 ? " a" + k.alpha : "")
						.append(k.text != null && k.text.length() > 0 ? " \"" + k.text + "\"" : "")
						.append(k.type == 4 ? " c" + Integer.toHexString(k.color) + (k.shadowed ? "s" : "") : "")
						.append(k.onInvTransmit != null ? " onInv" + java.util.Arrays.toString(k.inventoryTriggers) : "")
						.append(k.onVarpTransmit != null ? " onVarp" + java.util.Arrays.toString(k.varpTriggers) : "")
						.append(k.onLoad != null ? " onLoad" : "").append(k.onTimer != null ? " onTimer" : "");
					if (k.ops != null) {
						b.append(" ops");
						for (JagString op : k.ops) {
							b.append(op == null ? "" : "[" + op + "]");
						}
					}
					if (k.option != null && k.option.length() > 0 && k.option != LocalizedText.OK) {
						b.append(" opt[").append(k.option).append(']');
					}
					b.append(" ; ");
				}
				return b.toString();
			}
			case "resize": { // the window's content size
				java.awt.Insets in = GameShell.frame.getInsets();
				int w = Integer.parseInt(a[1]), h = Integer.parseInt(a[2]);
				java.awt.EventQueue.invokeAndWait(() -> GameShell.frame.setSize(w + in.left + in.right, h + in.top + in.bottom));
				return "ok";
			}
			case "update": {
				AcademyUpdate.checkNow();
				return "ok";
			}
			case "watch": { // watch mode (AcademyWatch): watch <character>, watch takeover, watch off; bare: what is watched
				if (a.length < 2) {
					return "ok " + (AcademyWatch.target() == null ? "-" : AcademyWatch.target()) + " " + PlayerList.selfId;
				}
				java.util.concurrent.CompletableFuture<String> why = new java.util.concurrent.CompletableFuture<>();
				AcademyRuneLite.clientThreadLater(() -> why.complete(a[1].equals("takeover") ? AcademyWatch.takeOver()
					: a[1].equals("off") ? null : AcademyWatch.watch(a[1])));
				if (a[1].equals("off")) {
					AcademyWatch.loggedOutByPlayer();
				}
				String w = why.get(10, java.util.concurrent.TimeUnit.SECONDS);
				return w == null ? "ok" : "err " + w;
			}
			case "handover": { // AcademyHandover: handover, a ticket for this client's character; handover <character> <ticket>, on the title screen
				if (a.length < 3) {
					String ticket = AcademyLoginToken.handover(GlobalJsonConfig.agentUrl(), AcademyAccounts.key(PlayerList.self.username.toString()));
					return ticket == null ? "err no ticket" : "ok " + ticket;
				}
				AcademyRuneLite.clientThreadLater(() -> AcademyHandover.take(a[1], a[2]));
				return "ok";
			}
			case "logout": { // the Logout tab, then its button (framePresented)
				logoutStep = 1;
				return "ok";
			}
			case "worlds": { // the world list as given until `worlds off`: id|number|name|activity|players|flags;... (the world select's shots)
				String spec = line.trim().substring("worlds".length()).trim();
				java.util.List<AcademyHop.HopWorld> list = null;
				if (!spec.equals("off")) {
					list = new java.util.ArrayList<>();
					for (String row : spec.split(";")) {
						String[] f = row.split("\\|");
						AcademyHop.HopWorld w = new AcademyHop.HopWorld(Integer.parseInt(f[0]), Integer.parseInt(f[5]) | Integer.parseInt(f[1]) << AcademyHop.NUMBER_SHIFT, f[2], f[3], "");
						w.players = Integer.parseInt(f[4]);
						list.add(w);
					}
				}
				AcademyHop.pinned = list;
				AcademyHop.refresh();
				return "ok";
			}
			case "agents": { // the Agents panel's answer as given (the world's JSON) until `agents off` (the panel's shots)
				String json = line.trim().substring("agents".length()).trim();
				AcademyAgents.pinned = json.equals("off") ? null : new com.google.gson.Gson().fromJson(json, AcademyAgents.View.class);
				return "ok";
			}
			case "party": { // the Party Panel's answer as given (the world's JSON) until `party off` (the panel's shots)
				String json = line.trim().substring("party".length()).trim();
				net.runelite.client.plugins.party.PartyPanelPlugin.pin(json.equals("off") ? null : json);
				return "ok";
			}
			case "command": { // the Fleet view's Command feed as given (the world's JSON) until `command off` (the page's shots)
				String json = line.trim().substring("command".length()).trim();
				AcademyFleetCommand.pin(json.equals("off") ? null : json);
				return "ok";
			}
			case "map": { // the floating world map: map [open|shut|x y plane]; bare: what it shows
				if (a.length > 1) {
					AcademyRuneLite.clientThreadLater(() -> {
						if (a.length == 4) {
							AcademyWorldMap.focus(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]));
						} else if (a[1].equals("open")) {
							AcademyWorldMap.show();
						} else {
							AcademyWorldMap.shut();
						}
					});
				}
				return "ok " + AcademyWorldMap.describe();
			}
			case "fleet": { // fleet [tiles|command|bank|quests]: the Fleet view opened as the Agents panel's buttons open it, on that page
				String page = a.length < 2 ? "tiles" : a[1];
				AcademyRuneLite.clientThreadLater(() -> {
					AcademyFleet.open();
					AcademyFleet.page(page);
				});
				return "ok";
			}
			case "bank": { // the Fleet view's Bank answer as given (the world's JSON) until `bank off` (the Bank's shots)
				String json = line.trim().substring("bank".length()).trim();
				AcademyFleetBank.pinned = !json.equals("off");
				AcademyFleetBank.bank = AcademyFleetBank.pinned ? new com.google.gson.Gson().fromJson(json, AcademyFleetBank.Bank.class) : null;
				return "ok";
			}
			case "field": {
				int dot = a[1].lastIndexOf('.');
				Field f = Class.forName("rt4." + a[1].substring(0, dot)).getDeclaredField(a[1].substring(dot + 1));
				f.setAccessible(true);
				Object v = f.get(null);
				if (v instanceof Object[]) { // non-empty entries as index=value
					StringBuilder b = new StringBuilder();
					Object[] arr = (Object[]) v;
					for (int i = 0; i < arr.length; i++) {
						if (arr[i] != null && !String.valueOf(arr[i]).isEmpty()) {
							b.append(i).append('=').append(arr[i]).append(" | ");
						}
					}
					return b.toString();
				}
				return v instanceof int[] ? java.util.Arrays.toString((int[]) v) : String.valueOf(v);
			}
			case "setint": { // a static int field (or a boolean, 0 or 1: the phone's chat button): setint Class.field value
				int dot = a[1].lastIndexOf('.');
				Field f = Class.forName("rt4." + a[1].substring(0, dot)).getDeclaredField(a[1].substring(dot + 1));
				f.setAccessible(true);
				if (f.getType() == boolean.class) {
					f.setBoolean(null, Integer.parseInt(a[2]) != 0);
				} else {
					f.setInt(null, Integer.parseInt(a[2]));
				}
				return "ok";
			}
			case "sprite": { // a sprite as the cache (or sprites/) has it, on its full canvas, to a PNG: sprite id file
				SoftwareSprite s = SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, Integer.parseInt(a[1]));
				if (s == null) {
					return "err no sprite " + a[1];
				}
				BufferedImage img = new BufferedImage(s.innerWidth, s.innerHeight, BufferedImage.TYPE_INT_ARGB);
				for (int y = 0; y < s.height; y++) {
					for (int x = 0; x < s.width; x++) {
						int v = s.pixels[y * s.width + x];
						if (v != 0) {
							img.setRGB(x + s.xOffset, y + s.yOffset, 0xff000000 | v);
						}
					}
				}
				javax.imageio.ImageIO.write(img, "png", new File(a[2]));
				return "ok " + s.innerWidth + "x" + s.innerHeight + " drawn " + s.width + "x" + s.height + " at " + s.xOffset + "," + s.yOffset;
			}
			case "hd": { // HD resizable (OpenGL) or resizable SD, switched on the game thread as the ::wm commands switch
				if (a.length > 1 && a[1].equals("fixed")) { // 530's fixed SD layout (interface 548), which a player can't choose: to look at a layout's fallback
					AcademyRuneLite.clientThreadLater(() -> {
						DisplayMode.resizableSD = false;
						DisplayMode.setWindowMode(true, 0, -1, -1);
					});
					for (int i = 0; i < 1000 && InterfaceList.topLevelInterface != 548; i++) {
						Thread.sleep(10);
					}
					return InterfaceList.topLevelInterface == 548 ? "ok fixed" : "err top level " + InterfaceList.topLevelInterface;
				}
				boolean on = a.length < 2 || a[1].equals("on");
				AcademyRuneLite.clientThreadLater(() -> {
					DisplayMode.resizableSD = !on;
					DisplayMode.setWindowMode(true, on ? 2 : 0, -1, -1);
				});
				for (int i = 0; i < 1000 && GlRenderer.enabled != on; i++) {
					Thread.sleep(10);
				}
				return GlRenderer.enabled == on ? "ok " + (on ? "gl " + GlRenderer.canvasWidth + "x" + GlRenderer.canvasHeight : "sd") : "err still " + (GlRenderer.enabled ? "gl" : "sd");
			}
			case "varp": { // set a varp as if the world had sent it (a client half before its world half): varp id value
				int id = Integer.parseInt(a[1]), value = Integer.parseInt(a[2]);
				AcademyRuneLite.clientThreadLater(() -> VarpDomain.set(value, id)); // its scripts and RuneLite's VarbitChanged too
				return "ok";
			}
			case "rsconfig": { // a plugin's setting for an account (Quest Helper's selectedQuest): rsconfig account group key value (the rest of the line)
				String[] parts = line.trim().split(" ", 5);
				String value = parts.length == 5 ? parts[4] : "";
				net.runelite.client.RuneLite.configManager().setConfiguration(a[2], "rsprofile." + a[1].toLowerCase(), a[3], value);
				return "ok";
			}
			case "plugin": { // plugin <name> [on|off]: switched as the side panel's switch does
				String rest = line.trim().substring(7).trim();
				Boolean want = rest.endsWith(" on") ? Boolean.TRUE : rest.endsWith(" off") ? Boolean.FALSE : null;
				String name = want == null ? rest : rest.substring(0, rest.lastIndexOf(' '));
				net.runelite.client.plugins.PluginManager pm = net.runelite.client.RuneLite.getInstance(net.runelite.client.plugins.PluginManager.class);
				net.runelite.client.plugins.Plugin p = null;
				for (net.runelite.client.plugins.Plugin q : pm.getPlugins()) {
					if (q.getName().equalsIgnoreCase(name)) {
						p = q;
					}
				}
				if (p == null) {
					return "err no plugin " + name;
				}
				if (want != null) {
					net.runelite.client.plugins.Plugin plugin = p;
					boolean on = want;
					AcademyRuneLite.clientThreadLater(() -> {
						try {
							pm.setPluginEnabled(plugin, on);
							if (on) {
								pm.startPlugin(plugin);
							} else {
								pm.stopPlugin(plugin);
							}
						} catch (net.runelite.client.plugins.PluginInstantiationException e) {
							e.printStackTrace();
						}
					});
					for (int i = 0; i < 300 && pm.isPluginActive(p) != on; i++) {
						Thread.sleep(10);
					}
				}
				return pm.isPluginActive(p) ? "on" : "off";
			}
			case "config": { // config group key value: a plugin's setting (the rest of the line)
				String[] parts = line.trim().split(" ", 4);
				net.runelite.client.RuneLite.configManager().setConfiguration(parts[1], parts[2], parts.length == 4 ? parts[3] : "");
				return "ok";
			}
			default:
				return "err unknown command";
		}
	}
}
