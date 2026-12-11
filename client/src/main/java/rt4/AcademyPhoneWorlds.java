package rt4;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;
import net.runelite.client.ui.FontManager;

/**
 * The phone's world switcher: the desktop World Hopper's table (World, Players, Activity, Ping, in its colours: this
 * world green, a world with a separate character blue and saying so) as a sheet over the game (AcademyPhoneSheet). A tap on
 * a world hops to it (AcademyHop: in game a logout and a login there, on the login screen only the world changes). The list
 * is read when the sheet opens and every few seconds while it is up.
 */
public final class AcademyPhoneWorlds {
	private static final int ROW = 42, BAND = 24, AGAIN_MS = 8000;
	private static final Color CURRENT = new Color(66, 227, 17), SEPARATE = new Color(79, 145, 255), MEMBERS = new Color(210, 193, 53), OFFLINE = new Color(0x8a8272);
	private static final Color HERE = new Color(0x2c, 0x4a, 0x1e), BAND_FILL = new Color(0x2b2419);

	private static volatile boolean reading;
	private static volatile long readAt;
	private static volatile int picked; // a tapped world, hopped to on the game's thread (the next frame)

	public static void toggle() {
		AcademyPhoneSheet.show(AcademyPhoneSheet.WORLDS);
		if (AcademyPhoneSheet.open == AcademyPhoneSheet.WORLDS) {
			read();
		}
	}

	private static void read() {
		if (reading) {
			return;
		}
		reading = true;
		Thread t = new Thread(() -> { // a few short connections: off the game's thread
			try {
				AcademyHop.refresh();
			} finally {
				readAt = System.currentTimeMillis();
				reading = false;
			}
		}, "academy-worlds");
		t.setDaemon(true);
		t.start();
	}

	/** The worlds a player may pick, this one among them, by number. */
	private static List<AcademyHop.HopWorld> listed() {
		List<AcademyHop.HopWorld> out = new ArrayList<>();
		for (AcademyHop.HopWorld w : AcademyHop.worlds()) {
			if (!w.unlisted() || w.id == AcademyHop.currentWorld()) {
				out.add(w);
			}
		}
		out.sort((a, b) -> Integer.compare(a.number, b.number));
		return out;
	}

	/** Every frame, on the game's thread: a picked world's hop. */
	static void hopPicked() {
		int id = picked;
		if (id == 0) {
			return;
		}
		picked = 0;
		String why = AcademyHop.hop(id);
		if (why != null) {
			if (client.gameState == 30) {
				AcademyRuneLite.gameMessage(why);
			} else {
				AcademyLogin.setStatus(why);
			}
		}
	}

	// the columns: where each starts, as a share of the sheet's width
	private static int column(int i, int w) {
		switch (i) {
			case 0: return 16;
			case 1: return 16 + (w - 32) * 17 / 100;
			case 2: return 16 + (w - 32) * 35 / 100;
			default: return w - 16; // the ping, to its right edge
		}
	}

	static final AcademyPhoneSheet.Content CONTENT = new AcademyPhoneSheet.Content() {
		@Override
		public String title() {
			return "Current world - " + AcademyHop.number(AcademyHop.currentWorld());
		}

		@Override
		public String back() {
			return null;
		}

		@Override
		public void goBack() {
		}

		@Override
		public int band() {
			return BAND;
		}

		@Override
		public void drawBand(Graphics2D g, int x, int y, int w) {
			g.setColor(BAND_FILL);
			g.fillRect(x, y, w, BAND);
			g.setColor(AcademyPhoneSheet.LINE);
			g.fillRect(x, y + BAND - 1, w, 1);
			g.setFont(FontManager.getRunescapeSmallFont());
			FontMetrics fm = g.getFontMetrics();
			AcademyPhoneSheet.shadowed(g, "World", x + column(0, w), y + 16, AcademyPhoneSheet.TITLE);
			AcademyPhoneSheet.shadowed(g, "Players", x + column(1, w), y + 16, AcademyPhoneSheet.TITLE);
			AcademyPhoneSheet.shadowed(g, "Activity", x + column(2, w), y + 16, AcademyPhoneSheet.TITLE);
			AcademyPhoneSheet.shadowed(g, "Ping", x + column(3, w) - fm.stringWidth("Ping"), y + 16, AcademyPhoneSheet.TITLE);
		}

		@Override
		public int height() {
			return Math.max(1, listed().size()) * ROW;
		}

		@Override
		public void draw(Graphics2D g, int x, int y, int w, int top, int bottom) {
			if (!reading && System.currentTimeMillis() - readAt > AGAIN_MS) {
				read();
			}
			Font plain = FontManager.getRunescapeFont(), small = FontManager.getRunescapeSmallFont(), bold = FontManager.getRunescapeBoldFont();
			List<AcademyHop.HopWorld> list = listed();
			if (list.isEmpty()) {
				g.setFont(plain);
				String s = reading ? "Reading the world list..." : "The world list didn't answer.";
				AcademyPhoneSheet.shadowed(g, s, x + (w - g.getFontMetrics().stringWidth(s)) / 2, y + 26, AcademyPhoneSheet.DIM);
				return;
			}
			for (int i = 0; i < list.size(); i++, y += ROW) {
				if (y + ROW <= top || y >= bottom) {
					continue;
				}
				AcademyHop.HopWorld world = list.get(i);
				boolean here = world.id == AcademyHop.currentWorld(), up = world.players >= 0, separate = !here && !world.sameAccounts();
				if (here || i % 2 == 1) {
					g.setColor(here ? HERE : AcademyPhoneSheet.ROW_ALT);
					g.fillRect(x, y, w, ROW);
				}
				if (!here && up && AcademyPhoneSheet.pressedIn(y, ROW)) {
					g.setColor(AcademyPhoneSheet.PRESSED);
					g.fillRect(x, y, w, ROW);
				}
				Color c = here ? CURRENT : !up ? OFFLINE : AcademyPhoneSheet.TEXT, number = here ? CURRENT : !up ? OFFLINE : MEMBERS;
				int mid = y + ROW / 2, base = mid + 5;
				g.setFont(bold);
				AcademyPhoneSheet.shadowed(g, String.valueOf(world.number), x + column(0, w), base, number);
				g.setFont(plain);
				AcademyPhoneSheet.shadowed(g, up ? String.valueOf(world.players) : "OFF", x + column(1, w), base, c);
				String what = world.activity != null && !world.activity.isEmpty() ? world.activity : world.name == null ? "" : world.name;
				String note = here ? "You are here" : !up ? "Not answering" : separate ? "A separate character" : "";
				int room = column(3, w) - column(2, w) - 50;
				AcademyPhoneSheet.shadowed(g, AcademyPhoneSheet.fitted(g.getFontMetrics(), what, room), x + column(2, w), note.isEmpty() ? base : mid - 2, c);
				g.setFont(small);
				if (!note.isEmpty()) {
					AcademyPhoneSheet.shadowed(g, note, x + column(2, w), mid + 14, here ? CURRENT : separate && up ? SEPARATE : OFFLINE);
				}
				if (world.ping >= 0) {
					String ping = world.ping + " ms";
					Color pc = world.ping < 80 ? CURRENT : world.ping < 200 ? MEMBERS : new Color(0xe0, 0x50, 0x40);
					AcademyPhoneSheet.shadowed(g, ping, x + column(3, w) - g.getFontMetrics().stringWidth(ping), base, pc);
				}
				g.setColor(AcademyPhoneSheet.LINE);
				g.fillRect(x, y + ROW - 1, w, 1);
			}
		}

		@Override
		public void tap(int x, int y, int w) {
			List<AcademyHop.HopWorld> list = listed();
			int row = y / ROW;
			if (row < 0 || row >= list.size()) {
				return;
			}
			AcademyHop.HopWorld world = list.get(row);
			if (world.id != AcademyHop.currentWorld() && world.players >= 0) {
				picked = world.id;
				AcademyPhoneSheet.open = AcademyPhoneSheet.NONE;
			}
		}
	};

	private AcademyPhoneWorlds() {
	}
}
