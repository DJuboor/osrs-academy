package rt4;

import net.runelite.client.RuneLite;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginInstantiationException;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.xpdrop.XpDropPlugin;

/**
 * academy: OSRS's XP button left of the compass (resizable mode). Left click shows or hides the XP drops, which are
 * RuneLite's XP Drop plugin: the button turns it on and off as its Configuration panel does, so the choice is kept in
 * runelite-settings.properties. The button is lit while drops show. Its menu is OSRS's: Hide (or Show) XP drops, Setup
 * XP drops (AcademyXpSetup, the plugin's settings), Cancel. The clicks stay in the client.
 */
public final class AcademyXpOrb {
	private static final int RESIZABLE = 746, MINIMAP = 7;
	/** OSRS's orb faces: off, lit, off hovered, lit hovered. */
	private static final int ORB = 1196, LIT = 1197, ORB_OVER = 1198, LIT_OVER = 1199;
	// OSRS's place: left of the compass, its left edge on the hitpoints orb's and 20 above it (160:6 at 0, 17; the orb at
	// 0, 37); 746's hitpoints orb sits at 11, 35 of the minimap layer
	static final int X = 11, Y = 15, SIZE = 27;
	private static final JagString HIDE = JagString.of("Hide"), SHOW = JagString.of("Show"), SETUP = JagString.of("Setup");
	private static Component orb;
	private static int drawnX = -1, drawnY, drawnAt = -1000;

	/** Called when an interface's components are decoded: the button joins resizable's minimap layer. */
	public static void loaded(int id) {
		if (id != RESIZABLE) {
			return;
		}
		Component[] old = InterfaceList.components[id];
		if (old == null || old.length <= MINIMAP || old[MINIMAP] == null) {
			return;
		}
		Component c = new Component();
		c.if3 = true;
		c.type = 5;
		c.overlayer = id << 16 | MINIMAP;
		c.baseX = c.x = X;
		c.baseY = c.y = Y;
		c.baseWidth = c.width = SIZE;
		c.baseHeight = c.height = SIZE;
		c.spriteId = SpriteLoader.OSRS_BASE + ORB;
		c.ops = new JagString[] {HIDE, SETUP};
		c.optionBase = JagString.of("<col=ff9040>XP drops");
		c.properties = new ServerActiveProperties(1 << 1 | 1 << 2, -1);
		Component[] all = java.util.Arrays.copyOf(old, old.length + 1);
		c.id = id << 16 | old.length;
		all[old.length] = c;
		InterfaceList.components[id] = all;
		orb = c;
	}

	public static void drawn(Component c, int x, int y) {
		if (c == orb && orb != null) {
			drawnX = x;
			drawnY = y;
			drawnAt = client.loop;
		}
	}

	/** Where the button was drawn on screen (its top left), while it is; null when it isn't (fixed mode, or not yet). */
	public static int[] screen() {
		return orb != null && drawnAt >= client.loop - 50 ? new int[] {drawnX, drawnY} : null;
	}

	/** The XP counter's box on the canvas (x, y, w, h) while it shows beside the button (XpDropOverlay draws it), else null. */
	public static volatile int[] counter;

	/** Every frame: lit while drops show, its hovered face under the mouse, Hide or Show. */
	public static void update() {
		if (orb == null) {
			return;
		}
		boolean shown = shown();
		boolean over = !Cs1ScriptRunner.isMenuOpen && drawnAt >= client.loop - 1 && Mouse.lastMouseX >= drawnX && Mouse.lastMouseY >= drawnY && Mouse.lastMouseX < drawnX + SIZE && Mouse.lastMouseY < drawnY + SIZE;
		orb.spriteId = SpriteLoader.OSRS_BASE + (shown ? over ? LIT_OVER : LIT : over ? ORB_OVER : ORB);
		orb.ops[0] = shown ? HIDE : SHOW;
	}

	/** A menu entry was chosen; true when it was the button's, handled here. */
	public static boolean doAction(int i) {
		if (orb == null || MiniMenu.intArgs2[i] != orb.id) {
			return false;
		}
		short action = MiniMenu.actions[i];
		if (action != MiniMenu.UNKNOWN_9 && action != MiniMenu.UNKNOWN_1003) {
			return false;
		}
		if (MiniMenu.keys[i] == 1) {
			setShown(!shown());
		} else {
			AcademyXpSetup.open = true;
		}
		return true;
	}

	/** Whether RuneLite's XP Drop is on. */
	static boolean shown() {
		Plugin p = plugin();
		return p != null && pluginManager().isPluginActive(p);
	}

	/** Turns RuneLite's XP Drop on or off, as its Configuration panel's switch does (kept in its settings). */
	static void setShown(boolean on) {
		Plugin p = plugin();
		if (p == null) {
			return;
		}
		PluginManager pm = pluginManager();
		pm.setPluginEnabled(p, on);
		try {
			if (on) {
				pm.startPlugin(p);
			} else {
				pm.stopPlugin(p);
			}
		} catch (PluginInstantiationException e) {
			System.err.println("xp drops: " + e);
		}
	}

	private static PluginManager pluginManager() {
		return RuneLite.getInstance(PluginManager.class);
	}

	private static Plugin plugin() {
		if (!RuneLite.isRunning()) {
			return null;
		}
		for (Plugin p : pluginManager().getPlugins()) {
			if (p instanceof XpDropPlugin) {
				return p;
			}
		}
		return null;
	}

	private AcademyXpOrb() {
	}
}
