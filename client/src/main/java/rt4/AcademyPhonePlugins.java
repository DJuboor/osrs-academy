package rt4;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;
import net.runelite.client.RuneLite;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigDescriptor;
import net.runelite.client.config.ConfigItemDescriptor;
import net.runelite.client.config.ConfigSectionDescriptor;
import net.runelite.client.config.Keybind;
import net.runelite.client.config.ModifierlessKeybind;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginInstantiationException;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.ui.FontManager;

/**
 * The phone's plugin list: what the desktop's sidebar (the wrench: every plugin with its switch, and its settings) is
 * as a sheet over the game (AcademyPhoneSheet), worked by touch. The list is every plugin by name, what it does under it,
 * with an on/off switch; a tap on a plugin that has settings opens them: a switch for a yes/no, less and more for a
 * number (within its range), for the values of a choice and for a colour's palette; text and key settings show their
 * value and are set on the desktop. Settings are RuneLite's own (ConfigManager), saved as they change.
 */
public final class AcademyPhonePlugins {
	private static final int ROW = 46, SETTING = 44, SECTION = 28, STEP = 30, VALUE = 96; // a stepper: a button, the value, a button
	private static final Color ON = new Color(0xdc8a00), OFF = new Color(0x5a5146), KNOB = new Color(0xf2e3b5), KNOB_OFF = new Color(0xa89f8c), HEAD = new Color(0x2b2419);
	private static final Color[] PALETTE = {Color.WHITE, Color.YELLOW, Color.ORANGE, Color.RED, Color.MAGENTA, new Color(0x9b30ff), Color.BLUE, Color.CYAN, Color.GREEN, new Color(0x00a000), Color.GRAY, Color.BLACK};

	/** A row of the sheet: a plugin, a section's heading, one setting, the way into a plugin's panel, or a panel's row. */
	private static final class Row {
		Plugin plugin;
		String heading;
		ConfigItemDescriptor item;
		AcademyPhonePanel open;
		AcademyPhonePanel.Row line;
		List<String> lines; // a wrapped row's text, a line each
		int height;
	}

	private static List<Row> rows = new ArrayList<>();
	private static Plugin shown; // the plugin whose settings are up; null for the list
	private static ConfigDescriptor shownConfig;
	private static int listScroll, settingsScroll;
	// the plugins' side panels in the phone's form (AcademyPhonePanel), and the one that is up
	private static final java.util.Map<Plugin, AcademyPhonePanel> panels = new java.util.concurrent.ConcurrentHashMap<>();
	private static AcademyPhonePanel panelShown;
	private static long panelBuilt;
	private static FontMetrics plainMetrics; // the text font's, for wrapping, once a frame has been drawn
	private static int sheetWidth = AcademyPhoneSheet.WIDTH;

	/** A plugin's side panel for the phone: a row at the top of the plugin's settings opens it. */
	public static void panel(Plugin plugin, AcademyPhonePanel panel) {
		panels.put(plugin, panel);
	}

	/** On the phone: the sheet opens on a plugin's panel (a menu entry of the plugin's asked for what it shows). */
	public static void show(Plugin plugin) {
		AcademyPhonePanel panel = panels.get(plugin);
		if (!AcademyPhone.on || panel == null) {
			return;
		}
		shown = plugin;
		shownConfig = configOf(plugin);
		panelShown = panel;
		panelBuilt = 0;
		settingsScroll = 0;
		if (AcademyPhoneSheet.open != AcademyPhoneSheet.PLUGINS) {
			AcademyPhoneSheet.show(AcademyPhoneSheet.PLUGINS);
		}
		AcademyPhoneSheet.scrollTo(0);
	}

	private static AcademyPhonePanel panelOf(Plugin p) {
		return plugins().isPluginActive(p) ? panels.get(p) : null;
	}

	public static void toggle() {
		AcademyPhoneSheet.show(AcademyPhoneSheet.PLUGINS);
	}

	static final AcademyPhoneSheet.Content CONTENT = new AcademyPhoneSheet.Content() {
		@Override
		public String title() {
			return panelShown != null ? panelShown.name() : shown == null ? "Plugins" : shown.getName();
		}

		@Override
		public String back() {
			return panelShown != null && shown != null ? shown.getName() : shown == null ? null : "Plugins";
		}

		@Override
		public void goBack() {
			if (panelShown != null) {
				panelShown = null;
				build();
				AcademyPhoneSheet.scrollTo(settingsScroll);
				return;
			}
			shown = null;
			build();
			AcademyPhoneSheet.scrollTo(listScroll);
		}

		@Override
		public int band() {
			return 0;
		}

		@Override
		public void drawBand(Graphics2D g, int x, int y, int w) {
		}

		@Override
		public int height() {
			if (rows.isEmpty() || panelShown != null && System.currentTimeMillis() - panelBuilt > 500) {
				build(); // a panel's rows are what its plugin has now
			}
			int all = 0;
			for (Row r : rows) {
				all += r.height;
			}
			return all;
		}

		@Override
		public void draw(Graphics2D g, int x, int y, int w, int top, int bottom) {
			sheetWidth = w;
			rows(g, x, y, w, top, bottom);
		}

		@Override
		public void tap(int x, int y, int w) {
			int top = 0;
			for (Row r : rows) {
				if (y >= top && y < top + r.height) {
					AcademyPhonePlugins.tap(r, x, w);
					return;
				}
				top += r.height;
			}
		}
	};

	private static PluginManager plugins() {
		return RuneLite.getInstance(PluginManager.class);
	}

	private static ConfigDescriptor configOf(Plugin plugin) {
		Config config = plugins().getPluginConfigProxy(plugin);
		try {
			return config == null ? null : RuneLite.configManager().getConfigDescriptor(config);
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static boolean hasSettings(ConfigDescriptor config) {
		if (config != null) {
			for (ConfigItemDescriptor item : config.getItems()) {
				if (!item.getItem().hidden()) {
					return true;
				}
			}
		}
		return false;
	}

	/** The rows for what is shown: every plugin by name, or the shown plugin's settings by section. */
	private static void build() {
		List<Row> built = new ArrayList<>();
		if (panelShown != null) {
			panelBuilt = System.currentTimeMillis();
			List<AcademyPhonePanel.Row> lines;
			try {
				lines = panelShown.rows();
			} catch (RuntimeException e) {
				lines = java.util.Collections.singletonList(new AcademyPhonePanel.Row(String.valueOf(e)));
			}
			for (AcademyPhonePanel.Row line : lines) {
				Row r = new Row();
				r.line = line;
				if (line.heading) {
					r.heading = line.text;
					r.height = SECTION;
				} else if (line.wrap) {
					r.lines = wrapped(line.text, sheetWidth - 28);
					r.height = r.lines.size() * LINE + 14;
				} else {
					r.height = line.note.isEmpty() && line.icon == null ? 36 : SETTING;
				}
				built.add(r);
			}
			rows = built;
			return;
		}
		if (shown == null) {
			List<Plugin> all = new ArrayList<>(plugins().getPlugins());
			// not the two that are the desktop's own side of this sheet and of the strip's report button, nor the desktop's
			// Stretched Mode (the phone fits the game to its screen itself) and Unlock FPS (the phone keeps the game's rate)
			all.removeIf(p -> p.getClass().getAnnotation(PluginDescriptor.class) == null || p instanceof net.runelite.client.plugins.config.ConfigPlugin || p instanceof net.runelite.client.plugins.bugreport.BugReportPlugin
				|| p instanceof net.runelite.client.plugins.stretchedmode.StretchedModePlugin || p instanceof net.runelite.client.plugins.unlockfps.UnlockFpsPlugin);
			all.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
			for (Plugin p : all) {
				Row r = new Row();
				r.plugin = p;
				r.height = ROW;
				built.add(r);
			}
		} else {
			AcademyPhonePanel panel = panelOf(shown);
			if (panel != null) {
				Row r = new Row();
				r.open = panel;
				r.height = ROW;
				built.add(r);
			}
		}
		if (shown != null && shownConfig != null) {
			List<String> sections = new ArrayList<>();
			sections.add("");
			List<ConfigSectionDescriptor> named = new ArrayList<>(shownConfig.getSections());
			named.sort((a, b) -> Integer.compare(a.position(), b.position()));
			for (ConfigSectionDescriptor s : named) {
				sections.add(s.key());
			}
			for (String section : sections) {
				List<ConfigItemDescriptor> items = new ArrayList<>();
				for (ConfigItemDescriptor item : shownConfig.getItems()) {
					boolean known = sections.contains(item.getItem().section());
					if (!item.getItem().hidden() && (item.getItem().section().equals(section) || section.isEmpty() && !known)) {
						items.add(item);
					}
				}
				items.sort((a, b) -> Integer.compare(a.position(), b.position()));
				if (items.isEmpty()) {
					continue;
				}
				if (!section.isEmpty()) {
					Row h = new Row();
					for (ConfigSectionDescriptor s : named) {
						if (s.key().equals(section)) {
							h.heading = s.name();
						}
					}
					h.height = SECTION;
					built.add(h);
				}
				for (ConfigItemDescriptor item : items) {
					Row r = new Row();
					r.item = item;
					r.height = SETTING;
					built.add(r);
				}
			}
		}
		rows = built;
	}

	private static Object value(ConfigItemDescriptor item) {
		try {
			return RuneLite.configManager().getConfiguration(shownConfig.getGroup().value(), item.getItem().keyName(), item.getType());
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static void set(ConfigItemDescriptor item, Object value) {
		String group = shownConfig.getGroup().value(), key = item.getItem().keyName();
		AcademyRuneLite.clientThreadLater(() -> RuneLite.configManager().setConfiguration(group, key, value));
	}

	private static void tap(Row r, int x, int sw) {
		if (r.plugin != null) {
			Plugin p = r.plugin;
			if (x >= sw - 76) {
				boolean on = plugins().isPluginActive(p);
				AcademyRuneLite.clientThreadLater(() -> {
					try {
						plugins().setPluginEnabled(p, !on);
						if (on) {
							plugins().stopPlugin(p);
						} else {
							plugins().startPlugin(p);
						}
					} catch (PluginInstantiationException | RuntimeException | LinkageError e) {
						e.printStackTrace();
					}
				});
			} else {
				ConfigDescriptor config = configOf(p);
				if (hasSettings(config) || panelOf(p) != null) {
					listScroll = AcademyPhoneSheet.scrolled();
					shown = p;
					shownConfig = config;
					build();
					AcademyPhoneSheet.scrollTo(0);
				}
			}
			return;
		}
		if (r.open != null) {
			settingsScroll = AcademyPhoneSheet.scrolled();
			panelShown = r.open;
			build();
			AcademyPhoneSheet.scrollTo(0);
			return;
		}
		if (r.line != null) {
			AcademyPhonePanel.Row line = r.line;
			if (line.ask != null) {
				AcademyPhoneSheet.type(line.ask, "", text -> {
					line.typed.accept(text);
					panelBuilt = 0;
				});
			} else if (line.tap != null) {
				line.tap.run();
				panelBuilt = 0; // its rows again, at once
			}
			return;
		}
		ConfigItemDescriptor item = r.item;
		if (item == null) {
			return;
		}
		Object v = value(item);
		java.lang.reflect.Type type = item.getType();
		if (type == String.class) { // typed, with the phone's keyboard
			AcademyPhoneSheet.type(item.name(), v == null ? "" : v.toString(), text -> set(item, text));
			return;
		}
		if (type == Keybind.class || type == ModifierlessKeybind.class) { // a key by its name, typed: "F5", "Space", "Ctrl+W"; nothing clears it
			AcademyPhoneSheet.type(item.name(), Keybind.NOT_SET.equals(v) || v == null ? "" : v.toString(), text -> {
				Keybind k = keybind(text, type == ModifierlessKeybind.class);
				if (k != null) {
					set(item, k);
				}
			});
			return;
		}
		if (x < sw - 200) { // the control's column, with room for a thumb left of its first button
			return;
		}
		if (type == int.class && x >= sw - 14 - STEP - VALUE && x < sw - 14 - STEP) { // the number itself: typed
			int min = item.getRange() != null ? item.getRange().min() : Integer.MIN_VALUE, max = item.getRange() != null ? item.getRange().max() : Integer.MAX_VALUE;
			AcademyPhoneSheet.type(item.name(), String.valueOf(v), text -> {
				try {
					set(item, Math.max(min, Math.min(max, Integer.parseInt(text.trim()))));
				} catch (NumberFormatException e) {
					// not a number: the setting stays
				}
			});
			return;
		}
		boolean up = x >= sw - 14 - VALUE / 2 - STEP; // the control's right half
		if (type == boolean.class) {
			set(item, !Boolean.TRUE.equals(v));
		} else if (type == int.class) {
			int n = v instanceof Integer ? (Integer) v : 0, min = item.getRange() != null ? item.getRange().min() : Integer.MIN_VALUE, max = item.getRange() != null ? item.getRange().max() : Integer.MAX_VALUE;
			set(item, Math.max(min, Math.min(max, n + (up ? 1 : -1))));
		} else if (type == double.class) {
			double n = v instanceof Double ? (Double) v : 0;
			set(item, Math.round((n + (up ? 0.1 : -0.1)) * 10) / 10.0);
		} else if (type instanceof Class && ((Class<?>) type).isEnum()) {
			Object[] all = ((Class<?>) type).getEnumConstants();
			int at = 0;
			for (int i = 0; i < all.length; i++) {
				if (all[i] == v) {
					at = i;
				}
			}
			set(item, all[(at + (up ? 1 : all.length - 1)) % all.length]);
		} else if (type == Color.class) {
			Color now = v instanceof Color ? (Color) v : Color.WHITE;
			int at = -1;
			for (int i = 0; i < PALETTE.length; i++) {
				if ((PALETTE[i].getRGB() & 0xffffff) == (now.getRGB() & 0xffffff)) {
					at = i;
				}
			}
			Color next = PALETTE[(at + (up ? 1 : PALETTE.length - 1) + PALETTE.length) % PALETTE.length];
			set(item, new Color(next.getRed(), next.getGreen(), next.getBlue(), now.getAlpha())); // the colour's own alpha kept
		}
	}

	/** Each modifier's mask and the names it is typed by, besides the machine's own (a Mac's signs). */
	private static final String[][] MODIFIERS = {
		{"" + java.awt.event.InputEvent.CTRL_DOWN_MASK, "ctrl", "control"}, {"" + java.awt.event.InputEvent.ALT_DOWN_MASK, "alt", "option"},
		{"" + java.awt.event.InputEvent.SHIFT_DOWN_MASK, "shift"}, {"" + java.awt.event.InputEvent.META_DOWN_MASK, "meta", "cmd", "command"}};

	/**
	 * The key [text] names, as the desktop's key field shows one ("F5", "Space", "Ctrl+Shift+W", "Esc"), with its
	 * modifiers dropped for a modifierless setting; nothing typed is no key; null when no key has that name.
	 */
	static Keybind keybind(String text, boolean modifierless) {
		String[] parts = text.trim().split("\\s*\\+\\s*");
		if (parts.length == 1 && parts[0].isEmpty()) {
			return modifierless ? new ModifierlessKeybind(java.awt.event.KeyEvent.VK_UNDEFINED, 0) : Keybind.NOT_SET;
		}
		int mods = 0, code = java.awt.event.KeyEvent.VK_UNDEFINED;
		for (int i = 0; i < parts.length; i++) {
			String part = parts[i].toLowerCase();
			int mod = 0;
			for (String[] names : MODIFIERS) {
				int mask = Integer.parseInt(names[0]);
				if (java.util.Arrays.asList(names).contains(part) || part.equalsIgnoreCase(java.awt.event.InputEvent.getModifiersExText(mask))) {
					mod = mask;
				}
			}
			if (mod != 0) {
				mods |= mod;
			} else if (i == parts.length - 1) {
				code = keyCode(part);
				if (code == java.awt.event.KeyEvent.VK_UNDEFINED) {
					return null;
				}
			} else {
				return null;
			}
		}
		return modifierless ? new ModifierlessKeybind(code, mods) : new Keybind(code, mods);
	}

	/**
	 * The key code called [name] (lower case): by KeyEvent.getKeyText, or by its constant's own name ("page up"), since a
	 * Mac's getKeyText gives some keys a sign for a name; "esc" is Escape; VK_UNDEFINED when none.
	 */
	private static int keyCode(String name) {
		String constant = "VK_" + (name.equals("esc") ? "escape" : name).replace(' ', '_').toUpperCase();
		try {
			return java.awt.event.KeyEvent.class.getField(constant).getInt(null);
		} catch (ReflectiveOperationException e) {
			// no constant: a name only getKeyText knows
		}
		for (int c = 1; c < 0x10000; c++) {
			if (java.awt.event.KeyEvent.getKeyText(c).equalsIgnoreCase(name)) {
				return c;
			}
		}
		return java.awt.event.KeyEvent.VK_UNDEFINED;
	}

	private static final int LINE = 16;

	/** Text broken into lines no wider than [room] (at spaces; a line break in it is kept). */
	private static List<String> wrapped(String text, int room) {
		List<String> out = new ArrayList<>();
		FontMetrics fm = plainMetrics;
		for (String part : text.split("\n", -1)) {
			StringBuilder line = new StringBuilder();
			for (String word : part.split(" ")) {
				String with = line.length() == 0 ? word : line + " " + word;
				if (line.length() > 0 && (fm != null ? fm.stringWidth(with) : with.length() * 7) > room) {
					out.add(line.toString());
					line = new StringBuilder(word);
				} else {
					line = new StringBuilder(with);
				}
			}
			out.add(line.toString());
		}
		return out;
	}

	private static void chevron(Graphics2D g, int cx, int mid, Color c) {
		g.setColor(c);
		g.setStroke(new BasicStroke(2));
		g.drawLine(cx - 4, mid - 6, cx + 2, mid);
		g.drawLine(cx + 2, mid, cx - 4, mid + 6);
		g.setStroke(new BasicStroke(1));
	}

	private static void toggleSwitch(Graphics2D g, int x, int y, boolean on) {
		g.setColor(AcademyPhoneSheet.DEEP);
		g.fillRoundRect(x - 1, y - 1, 46, 24, 24, 24);
		g.setColor(on ? ON : OFF);
		g.fillRoundRect(x, y, 44, 22, 22, 22);
		g.setColor(on ? KNOB : KNOB_OFF);
		g.fillOval(on ? x + 24 : x + 2, y + 2, 18, 18);
	}

	private static String description(Plugin p) {
		PluginDescriptor d = p.getClass().getAnnotation(PluginDescriptor.class);
		return d == null ? "" : d.description();
	}

	private static void rows(Graphics2D g, int sx, int y, int sw, int clipTop, int clipBottom) {
		Font plain = FontManager.getRunescapeFont(), small = FontManager.getRunescapeSmallFont(), bold = FontManager.getRunescapeBoldFont();
		PluginManager plugins = plugins();
		g.setFont(plain);
		plainMetrics = g.getFontMetrics();
		int top = y, n = 0;
		for (Row r : rows) {
			if (r.heading != null) {
				n = 0;
			}
			if (top + r.height > clipTop && top < clipBottom) {
				if (r.heading == null && n % 2 == 1) {
					g.setColor(AcademyPhoneSheet.ROW_ALT);
					g.fillRect(sx, top, sw, r.height);
				}
				boolean taps = r.line == null || r.line.tap != null || r.line.ask != null;
				if (r.heading == null && taps && AcademyPhoneSheet.pressedIn(top, r.height)) {
					g.setColor(AcademyPhoneSheet.PRESSED);
					g.fillRect(sx, top, sw, r.height);
				}
				int mid = top + r.height / 2;
				if (r.heading != null) {
					g.setColor(HEAD);
					g.fillRect(sx, top, sw, r.height);
					g.setFont(bold);
					AcademyPhoneSheet.shadowed(g, r.heading, sx + 14, mid + 5, AcademyPhoneSheet.TITLE);
				} else if (r.open != null) { // the way into the plugin's panel
					g.setFont(bold);
					AcademyPhoneSheet.shadowed(g, r.open.name(), sx + 14, mid + 5, AcademyPhoneSheet.TITLE);
					chevron(g, sx + sw - 24, mid, AcademyPhoneSheet.TITLE);
				} else if (r.line != null) {
					AcademyPhonePanel.Row line = r.line;
					Color c = line.colour != null ? line.colour : AcademyPhoneSheet.TEXT;
					int edge = sx + sw - 14;
					if (line.tap != null || line.ask != null) {
						chevron(g, edge - 4, mid, AcademyPhoneSheet.DIM);
						edge -= 20;
					}
					int taken = 0, textX = sx + 14;
					if (line.icon != null) {
						g.drawImage(line.icon, sx + 10, mid - 16, null);
						textX = sx + 54;
					}
					if (!line.right.isEmpty()) {
						g.setFont(plain);
						taken = g.getFontMetrics().stringWidth(line.right) + 12;
						AcademyPhoneSheet.shadowed(g, line.right, edge - taken + 12, mid + 5, line.rightColour != null ? line.rightColour : AcademyPhoneSheet.TITLE);
					}
					g.setFont(plain);
					if (r.lines != null) {
						for (int i = 0; i < r.lines.size(); i++) {
							AcademyPhoneSheet.shadowed(g, r.lines.get(i), sx + 14, top + 7 + 13 + i * LINE, c);
						}
					} else {
						int room = edge - taken - textX;
						AcademyPhoneSheet.shadowed(g, AcademyPhoneSheet.fitted(g.getFontMetrics(), line.text, room), textX, line.note.isEmpty() ? mid + 5 : mid - 2, c);
						if (!line.note.isEmpty()) {
							g.setFont(small);
							AcademyPhoneSheet.shadowed(g, AcademyPhoneSheet.fitted(g.getFontMetrics(), line.note, room), textX, mid + 14, new Color(0x9c9484));
						}
					}
				} else if (r.plugin != null) {
					boolean on = plugins.isPluginActive(r.plugin), settings = hasSettings(configOf(r.plugin)) || panelOf(r.plugin) != null;
					String what = description(r.plugin);
					int room = sw - 14 - (settings ? 104 : 76);
					g.setFont(plain);
					AcademyPhoneSheet.shadowed(g, AcademyPhoneSheet.fitted(g.getFontMetrics(), r.plugin.getName(), room), sx + 14, what.isEmpty() ? mid + 5 : mid - 2, on ? AcademyPhoneSheet.TEXT : AcademyPhoneSheet.DIM);
					if (!what.isEmpty()) {
						g.setFont(small);
						AcademyPhoneSheet.shadowed(g, AcademyPhoneSheet.fitted(g.getFontMetrics(), what, room), sx + 14, mid + 14, new Color(0x9c9484));
					}
					toggleSwitch(g, sx + sw - 60, mid - 11, on);
					if (settings) { // a chevron: there are settings behind a tap
						g.setColor(AcademyPhoneSheet.DIM);
						g.setStroke(new BasicStroke(2));
						int cx = sx + sw - 84;
						g.drawLine(cx - 4, mid - 6, cx + 2, mid);
						g.drawLine(cx + 2, mid, cx - 4, mid + 6);
						g.setStroke(new BasicStroke(1));
					}
				} else {
					control(g, r.item, sx, top, sw, mid, plain, small);
				}
				g.setColor(AcademyPhoneSheet.LINE);
				g.fillRect(sx, top + r.height - 1, sw, 1);
			}
			if (r.heading == null) {
				n++;
			}
			top += r.height;
		}
	}

	private static void control(Graphics2D g, ConfigItemDescriptor item, int sx, int top, int sw, int mid, Font plain, Font small) {
		g.setFont(plain);
		FontMetrics fm = g.getFontMetrics();
		Object v = value(item);
		java.lang.reflect.Type type = item.getType();
		int right = sx + sw - 14, base = mid + 5;
		boolean stepped = type == int.class || type == double.class || type instanceof Class && ((Class<?>) type).isEnum() || type == Color.class;
		AcademyPhoneSheet.shadowed(g, AcademyPhoneSheet.fitted(fm, item.name(), sw - 28 - (type == boolean.class ? 60 : 2 * STEP + VALUE + 12)), sx + 14, base, AcademyPhoneSheet.TEXT);
		if (type == boolean.class) {
			toggleSwitch(g, right - 46, mid - 11, Boolean.TRUE.equals(v));
			return;
		}
		String text = v == null ? "" : String.valueOf(v);
		if (type == double.class && v instanceof Double) {
			text = String.valueOf(Math.round((Double) v * 10) / 10.0);
		}
		if (item.getUnits() != null && !text.isEmpty()) {
			text += item.getUnits().value();
		}
		if (!stepped) {
			g.setFont(small);
			boolean typed = type == String.class || type == Keybind.class || type == ModifierlessKeybind.class;
			text = AcademyPhoneSheet.fitted(g.getFontMetrics(), text.isEmpty() ? typed ? "Tap to type" : "(not set)" : text, 2 * STEP + VALUE);
			AcademyPhoneSheet.shadowed(g, text, right - g.getFontMetrics().stringWidth(text), base, typed ? AcademyPhoneSheet.TITLE : AcademyPhoneSheet.DIM);
			return;
		}
		// less and more: a stone button at each end, the value between
		int less = right - 2 * STEP - VALUE, more = right - STEP, by = mid - STEP / 2 + 1;
		AcademyPhoneSheet.stone(g, less, by, STEP, STEP - 2, false);
		AcademyPhoneSheet.stone(g, more, by, STEP, STEP - 2, false);
		g.setStroke(new BasicStroke(2));
		g.setColor(KNOB);
		g.drawLine(less + 17, mid - 5, less + 12, mid);
		g.drawLine(less + 12, mid, less + 17, mid + 5);
		g.drawLine(more + 12, mid - 5, more + 17, mid);
		g.drawLine(more + 17, mid, more + 12, mid + 5);
		g.setStroke(new BasicStroke(1));
		int centre = less + STEP + VALUE / 2;
		if (type == Color.class) {
			Color c = v instanceof Color ? (Color) v : Color.WHITE;
			g.setColor(AcademyPhoneSheet.DEEP);
			g.fillRect(centre - 33, mid - 10, 66, 20);
			g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue()));
			g.fillRect(centre - 32, mid - 9, 64, 18);
			return;
		}
		g.setFont(type == int.class || type == double.class ? plain : small);
		text = AcademyPhoneSheet.fitted(g.getFontMetrics(), text, VALUE - 6);
		AcademyPhoneSheet.shadowed(g, text, centre - g.getFontMetrics().stringWidth(text) / 2, base, AcademyPhoneSheet.TITLE);
	}

	private AcademyPhonePlugins() {
	}
}
