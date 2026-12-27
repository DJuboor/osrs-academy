package rt4;

/**
 * academy: the name icons (set C, badges and shields), one before each player's name in public chat and in the right-click
 * menu's player rows, as OSRS puts the ironman helm there; the helm also stands after a staff crown, and in clan, private
 * and global lines. The world picks it by priority (the server's platform/bots
 * NameIcon: a staff crown, a scripted bot, an RL agent, a resident, the ironman modes, the co-pilot, mobile, a person)
 * and sends its kind at the appearance block's end (the kind, then the attributes) and as public chat's icon byte.
 * The nine sprites (sprites/academy/name_icons, ids 50601-50609) and Group Iron Man's helm (50612, Old School RuneScape's own:
 * its cache's mod icons, sprite group 423 frame 41) go after the cache's name icons; while AI play is off
 * (AcademyAiPlay) the trained and resident bots' chips carry the scripted bot's B in their own colours (50610-50611). Hovering one shows the
 * player's every attribute in 530's own component tooltip (Cs1ScriptRunner's type 8: a pale yellow box with a black
 * edge, p12 black text, under and right of what it labels, after TOOLTIP_DISPLAY_DELAY loops).
 */
public final class AcademyNameIcons {
	// the kinds, as the world sends them; 1 and 2 are 530's crowns, the cache's name icons 0 and 1
	public static final int MOD = 1, ADMIN = 2, HUMAN = 3, MOBILE = 4, COPILOT = 5, IRONMAN = 6, HARDCORE = 7, ULTIMATE = 8,
		BOT = 9, RL_AGENT = 10, RESIDENT = 11, GROUP_IRONMAN = 12, LAST = GROUP_IRONMAN;
	/** The attributes byte: bits 0-1 the ironman mode (0 none, 1 standard, 2 hardcore, 3 ultimate), then these. */
	public static final int ATTR_COPILOT = 0x4, ATTR_MOBILE = 0x8, ATTR_GROUP = 0x10;
	private static final int SPRITE = 50601; // sprites/sprites.json: HUMAN's, the rest in kind order
	private static final int SPRITE_NO_AI = 50610; // RL_AGENT's and RESIDENT's B chips while AI play is off
	private static final int SPRITE_GROUP = 50612;
	private static final String[] KIND = {null, "Moderator", "Administrator", "Player", "Player", "Player", "Ironman",
		"Hardcore ironman", "Ultimate ironman", "Scripted bot", "RL agent", "Resident agent", "Group ironman"},
		KIND_NO_AI = {null, "Moderator", "Administrator", "Player", "Player", "Player", "Ironman",
		"Hardcore ironman", "Ultimate ironman", "Scripted bot", "Trained bot", "Resident bot", "Group ironman"}; // AcademyAiPlay off: bots, never agents
	private static final String[] MODE = {null, "ironman", "hardcore ironman", "ultimate ironman"};
	private static final String SEP = " · ";
	private static final int BG = 0xFFFFA0; // Cs1ScriptRunner's tooltip
	private static final JagString IMG = JagString.parse("<img=");

	/** The name icon index of HUMAN's sprite (the cache's count), -1 until loaded. */
	public static int base = -1;
	/** The attributes of each player seen, by name: a chat line's label outlives the player's leaving. */
	private static final java.util.Map<String, Integer> seen = new java.util.HashMap<>();

	/** This frame's hovered icon: its label and where it is drawn (null: none). */
	static String hover;
	private static int hoverX, hoverY, hoverW, hoverH, since, shownX, shownY, shownW, shownH;
	private static String shown;

	/** The cache's name icons with ours after them. */
	public static IndexedSprite[] append(IndexedSprite[] icons, Js5 archive) {
		if (icons == null) {
			return null;
		}
		IndexedSprite[] all = java.util.Arrays.copyOf(icons, icons.length + LAST - HUMAN + 1);
		for (int kind = HUMAN; kind <= LAST; kind++) {
			IndexedSprite icon = SpriteLoader.loadIndexedSpriteAutoDetect(sprite(kind), archive);
			if (icon == null) {
				return icons; // sprites/ is missing: no icons, as 530
			}
			all[icons.length + kind - HUMAN] = icon;
		}
		base = icons.length;
		return all;
	}

	static int sprite(int kind) {
		if (kind == GROUP_IRONMAN) {
			return SPRITE_GROUP;
		}
		return kind >= RL_AGENT && !AcademyAiPlay.on() ? SPRITE_NO_AI + kind - RL_AGENT : SPRITE + kind - HUMAN;
	}

	/** The <img=n> tag for a kind; empty for none, or ours before they load. */
	public static JagString tag(int kind) {
		if (kind == MOD || kind == ADMIN) {
			return JagString.of("<img=" + (kind - 1) + ">");
		}
		return kind < HUMAN || kind > LAST || base < 0 ? JagString.of("") : JagString.of("<img=" + (base + kind - HUMAN) + ">");
	}

	/** The kind a name icon index draws, 0 for one that is not ours. */
	static int kindOf(int icon) {
		return base >= 0 && icon >= base && icon <= base + LAST - HUMAN ? icon - base + HUMAN : 0;
	}

	/** [name] with [player]'s icon before it. */
	public static JagString name(Player player, JagString name) {
		return name(player.nameKind, name);
	}

	/** [name] behind the icon of [kind], and behind a crown the ironman's helm of who was seen under that name. */
	static JagString name(int kind, JagString name) {
		Integer attributes = kind == MOD || kind == ADMIN ? seen.get(name.toString()) : null;
		return line(kind, attributes == null ? 0 : helm(attributes), name);
	}

	/** [name] behind the icon of [kind] and that of [helm] (an ironman's kind, or the bot's or AI's at the controls; 0 for none), as clan and private lines come with. */
	static JagString line(int kind, int helm, JagString name) {
		return JagString.concatenate(new JagString[]{tag(kind), tag(helm), name});
	}

	/** The helm's kind of a player's attributes, 0 for none. */
	private static int helm(int attributes) {
		int mode = attributes & 0x3;
		return mode != 0 ? IRONMAN + mode - 1 : (attributes & ATTR_GROUP) != 0 ? GROUP_IRONMAN : 0;
	}

	/** A chat line's name without the icons before it. */
	static JagString bare(JagString name) {
		JagString s = name;
		for (int end; s.startsWith(IMG) && (end = s.indexOf('>', 0)) > 0; ) {
			s = s.substring(end + 1);
		}
		return s;
	}

	/** Player.decodeAppearance: what the label says for [name]. */
	static void seen(JagString name, int attributes) {
		seen.put(name.toString(), attributes);
	}

	/** The hover label: the kind, then every attribute it does not already say. */
	static String label(int kind, int attributes) {
		StringBuilder s = new StringBuilder(AcademyAiPlay.says(KIND, KIND_NO_AI)[kind]);
		int mode = attributes & 0x3;
		if (mode != 0 && (kind < IRONMAN || kind > ULTIMATE)) {
			s.append(SEP).append(MODE[mode]);
		}
		if ((attributes & ATTR_GROUP) != 0 && kind != GROUP_IRONMAN) {
			s.append(SEP).append("group ironman");
		}
		if ((attributes & ATTR_MOBILE) != 0) {
			s.append(SEP).append("on mobile");
		}
		if ((attributes & ATTR_COPILOT) != 0 || kind == COPILOT) { // a clan line's speaker may be far off, their attributes unseen
			s.append(SEP).append("co-pilot on");
		}
		return s.toString();
	}

	/**
	 * Font.render, for each name icon it draws at x, y (w by h) in [text], whose tag ends at [end]: under the mouse, one of
	 * ours is this frame's hover, labelled for the name after it.
	 */
	static void drawn(int icon, int x, int y, int w, int h, JagString text, int end) {
		int kind = kindOf(icon);
		int mx = Mouse.lastMouseX, my = Mouse.lastMouseY;
		if (kind == 0 || mx < x || mx >= x + w || my < y || my >= y + h) {
			return;
		}
		String rest = text.toString().substring(end + 1);
		int stop = rest.length();
		for (char c : new char[]{'<', ':'}) {
			int i = rest.indexOf(c);
			if (i >= 0 && i < stop) {
				stop = i;
			}
		}
		Integer attributes = seen.get(rest.substring(0, stop).replace(' ', ' ').trim());
		hover = label(kind, attributes == null ? 0 : attributes);
		hoverX = x;
		hoverY = y;
		hoverW = w;
		hoverH = h;
	}

	/** Every frame after the menu is drawn: the hovered icon's label, as 530 draws a component's tooltip. */
	public static void drawTooltip() {
		String label = hover;
		hover = null;
		boolean menu = Cs1ScriptRunner.isMenuOpen;
		if (label != null && menu && !(hoverX >= InterfaceList.menuX && hoverX < InterfaceList.menuX + InterfaceList.menuWidth
			&& hoverY >= InterfaceList.menuY && hoverY < InterfaceList.menuY + InterfaceList.menuHeight)) {
			label = null; // an icon under the open menu
		}
		if (label == null && shown != null && !menu && Mouse.lastMouseX >= hoverX && Mouse.lastMouseX < hoverX + hoverW
			&& Mouse.lastMouseY >= hoverY && Mouse.lastMouseY < hoverY + hoverH) {
			label = shown; // still over it: a frame that did not redraw its text (the software renderer's clean areas)
		}
		if (label == null || !label.equals(shown)) {
			clear();
			shown = label;
			since = client.loop;
		}
		if (label == null || client.loop - since < Cs1ScriptRunner.TOOLTIP_DISPLAY_DELAY) {
			return;
		}
		Font font = Fonts.p12Full;
		JagString text = JagString.of(label);
		int w = font.getStringWidth(text) + 6;
		int h = font.lineHeight + 1 + 7;
		int x = Math.max(0, Math.min(hoverX + 5, GameShell.canvasWidth - w));
		int y = hoverY + hoverH + 5;
		if (y + h > GameShell.canvasHeight) {
			y = GameShell.canvasHeight - h;
		}
		if (GlRenderer.enabled) {
			GlRaster.fillRect(x, y, w, h, BG);
			GlRaster.drawRect(x, y, w, h, 0);
		} else {
			SoftwareRaster.fillRect(x, y, w, h, BG);
			SoftwareRaster.drawRect(x, y, w, h, 0);
		}
		font.renderLeft(text, x + 3, y + font.lineHeight + 2, 0, -1);
		InterfaceList.redrawScreen(x, w, y, h);
		shownX = x;
		shownY = y;
		shownW = w;
		shownH = h;
	}

	/** What the last tooltip covered is drawn again. */
	private static void clear() {
		if (shownW > 0) {
			InterfaceList.redrawScreen(shownX, shownW, shownY, shownH);
			shownW = 0;
		}
	}

	private AcademyNameIcons() {
	}
}
