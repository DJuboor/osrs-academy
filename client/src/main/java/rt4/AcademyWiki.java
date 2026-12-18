package rt4;

/**
 * academy: OSRS's wiki banner under the world map orb, for the academy's wiki (config.json wiki_url). Left
 * click turns lookup on: the next click on anything with a name (an NPC, object, item or player) opens its page,
 * <wiki_url>/w/<Name>, in the browser; "Open wiki" opens the front page. The banner's clicks stay in the client.
 */
public final class AcademyWiki {
	private static final int RESIZABLE = 746;
	private static final int BANNER = 2420, BANNER_LOOKUP = 2421; // OSRS's WIKI_DESELECTED / WIKI_SELECTED
	public static final short ACTION = 1501; // a Lookup entry
	private static final String LOOKUP = "Lookup";
	/** Lookup is on: the menu offers Lookup for each named target. */
	public static boolean lookup;
	private static Component resizable;
	/** The last page opened (read by tests). */
	public static volatile String lastOpened = "";

	/** Called when an interface's components are decoded: the banner joins the minimap's layer. */
	public static void loaded(int id) {
		if (id == RESIZABLE) {
			resizable = add(id, 7, 177, 172); // under the world map orb (746:109 at 176,129)
		}
	}

	private static Component add(int id, int layer, int x, int y) {
		Component[] old = InterfaceList.components[id];
		if (old == null || old.length <= layer || old[layer] == null) {
			return null;
		}
		Component c = new Component();
		c.if3 = true;
		c.type = 5;
		c.overlayer = (id << 16) | layer;
		c.baseX = c.x = x;
		c.baseY = c.y = y;
		c.baseWidth = c.width = 40;
		c.baseHeight = c.height = 14;
		c.spriteId = SpriteLoader.OSRS_BASE + BANNER;
		c.ops = new JagString[] {JagString.of(LOOKUP), JagString.of("Open wiki")};
		c.optionBase = JagString.of("<col=ff9040>Wiki");
		c.properties = new ServerActiveProperties(1 << 1 | 1 << 2, -1);
		Component[] all = java.util.Arrays.copyOf(old, old.length + 1);
		c.id = (id << 16) | old.length;
		all[old.length] = c;
		InterfaceList.components[id] = all;
		return c;
	}

	/** Every frame: the banner shows whether lookup is on. */
	/** All Settings: the banner is there at all. */
	public static boolean shown = true;

	public static void update() {
		if (resizable != null) {
			resizable.hidden = !shown;
		}
		int sprite = SpriteLoader.OSRS_BASE + (lookup ? BANNER_LOOKUP : BANNER);
		if (resizable != null) {
			resizable.spriteId = sprite;
		}
	}

	/** A menu entry was chosen; true when it was the wiki's (the banner's ops or a Lookup), handled here. */
	public static boolean doAction(int i) {
		short action = MiniMenu.actions[i];
		if (action == ACTION) {
			lookup = false;
			open("/w/" + MiniMenu.opBases[i].toString().replaceAll("<[^>]*>", "").replaceAll("\\s*\\(level[^)]*\\)", "").trim().replace(' ', '_'));
			return true;
		}
		int target = MiniMenu.intArgs2[i];
		boolean banner = resizable != null && target == resizable.id;
		if (!banner || (action != MiniMenu.UNKNOWN_9 && action != MiniMenu.UNKNOWN_1003)) {
			return false;
		}
		if (MiniMenu.keys[i] == 1) { // op 1, Lookup
			lookup = !lookup;
		} else {
			lookup = false;
			open("/");
		}
		return true;
	}

	/** With lookup on, the menu is Lookup per named target, the banner's own ops, and Cancel. */
	public static void lookupMenu() {
		if (!lookup) {
			return;
		}
		java.util.LinkedHashMap<String, JagString> targets = new java.util.LinkedHashMap<>();
		for (int i = MiniMenu.size - 1; i >= 0; i--) {
			JagString base = MiniMenu.opBases[i];
			boolean isBanner = resizable != null && MiniMenu.intArgs2[i] == resizable.id;
			if (base != null && base.length() > 0 && !isBanner && MiniMenu.actions[i] != ACTION) {
				targets.putIfAbsent(base.toString(), base);
			}
		}
		for (int i = MiniMenu.size - 1; i >= 0; i--) { // keep the banner's ops and Cancel
			boolean isBanner = resizable != null && MiniMenu.intArgs2[i] == resizable.id;
			if (!isBanner && i != 0) {
				AcademyMenu.remove(i);
			}
		}
		java.util.List<JagString> list = new java.util.ArrayList<>(targets.values());
		for (int i = list.size() - 1; i >= 0; i--) {
			AcademyMenu.addTop(LOOKUP, list.get(i), ACTION);
		}
	}

	/** /wiki <page>: that page, or the front page with none. */
	public static void openPage(String page) {
		open(page == null || page.trim().isEmpty() ? "/" : "/w/" + page.trim().replace(' ', '_'));
	}

	private static void open(String path) {
		browse(GlobalJsonConfig.wikiUrl() + path);
	}

	/** Opens [url] in the player's browser (the wiki's pages, GitHub's sign-in page). */
	public static void browse(String url) {
		lastOpened = url;
		if (AcademyDriver.ENABLED) { // a test client records the page instead of raising a browser
			System.out.println("wiki: open " + url);
			return;
		}
		new Thread(() -> {
			try {
				java.awt.Desktop.getDesktop().browse(new java.net.URI(url));
			} catch (Throwable e) { // Desktop's browse needs GNOME's libraries on Linux: KDE and others throw, so the system's own opener
				String[] cmd = opener(System.getProperty("os.name", ""), url);
				try {
					if (cmd == null) throw new java.io.IOException("not a web address");
					new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
				} catch (Exception again) {
					System.err.println("wiki: " + url + " not opened: " + e + "; " + again);
				}
			}
		}, "academy-wiki").start();
	}

	/** The system's own command that opens [url] in a browser on [os]: xdg-open, open, Windows' URL handler; null: not a web address. */
	static String[] opener(String os, String url) {
		if (!url.startsWith("https://") && !url.startsWith("http://")) return null;
		String o = os.toLowerCase();
		return o.contains("win") ? new String[] {"rundll32", "url.dll,FileProtocolHandler", url}
			: o.contains("mac") ? new String[] {"open", url} : new String[] {"xdg-open", url};
	}

	private AcademyWiki() {
	}
}
