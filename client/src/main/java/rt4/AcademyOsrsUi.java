package rt4;

/**
 * academy: what the OSRS-look windows over 530's interfaces share (AcademyEquipStats, AcademyBankWorn, AcademyFamiliar): components
 * added after an interface's own, as rt4/AcademyExchange adds the Grand Exchange's, and faces composed from OSRS's sprite
 * pieces (sprites/osrs) into sprites of their own ids. A builder is made when its interface's components are decoded;
 * the components it adds keep the ids it gives them, which the world knows for the clickable ones.
 *
 * 530 draws an interface's components in array order, a layer's children when the layer is drawn: a window's
 * background therefore sits in a layer of its own ahead of the content layer that 530's own components move into.
 */
final class AcademyOsrsUi {
	static final int ORANGE = 0xff981f, TEXT = 0xffb83f, WHITE = 0xffffff, LINE = 0x2e2b23;
	// OSRS sprites: the square button face and its selected face, the close button, the steel border's pieces
	static final int BUTTON = 170, BUTTON_SELECTED = 179, CLOSE = 535;

	final int iface;
	Component[] all;
	int next;
	private final int old; // how many components the interface had
	private int[][] orig, academy; // the interface's own components as decoded and as the academy window places them
	private Object[][] origHooks, academyHooks;
	private boolean[] topHidden; // 530's top-level components the academy window hides
	private boolean academyState = true;
	private Component anchor; // drawn at a known place in the window: tells where the window is on screen
	private int originX = -1, originY, drawnAt = -1000;
	/** Drawn frames, counted by tick() (client.loop counts logic loops, several a frame when the frame rate drops). */
	private static int frame;

	/** Once a frame, before the windows update and draw. */
	static void tick() {
		frame++;
	}

	/** The drawn-frame count, for windows not built here (AcademyAnvil) that test a hover against when they were drawn. */
	static int frame() {
		return frame;
	}

	/** A builder for iface over its decoded components old, adding from start (padding any gap with empty layers). */
	AcademyOsrsUi(int iface, Component[] old, int start, int capacity) {
		this.iface = iface;
		this.old = old.length;
		orig = new int[old.length][];
		origHooks = new Object[old.length][];
		for (int i = 0; i < old.length; i++) {
			orig[i] = fields(old[i]);
			origHooks[i] = hooks(old[i]);
		}
		all = java.util.Arrays.copyOf(old, Math.max(old.length, start) + capacity);
		for (int i = old.length; i < start; i++) {
			Component pad = make(i, null, 0, 0, 0, 0, 0);
			pad.hidden = true;
		}
		next = start;
	}

	/** The interface with what was added, in place of its decoded components. */
	Component[] finish() {
		all = java.util.Arrays.copyOf(all, next);
		InterfaceList.components[iface] = all;
		academy = new int[old][];
		academyHooks = new Object[old][];
		topHidden = new boolean[old];
		for (int i = 0; i < old; i++) {
			academy[i] = fields(all[i]);
			academyHooks[i] = hooks(all[i]);
		}
		return all;
	}

	private static int[] fields(Component c) {
		return new int[] {c.overlayer, c.baseX, c.baseY, c.xMode, c.yMode, c.baseWidth, c.baseHeight, c.spriteId, c.halign, c.valign};
	}

	private static Object[] hooks(Component c) {
		return new Object[] {c.onMouseOver, c.onMouseLeave, c.ops};
	}

	/**
	 * Every frame the interface is up: the academy window (root shown, 530's own components where the window puts them and
	 * its top-level frame hidden) or, for a world without it, 530's interface exactly as decoded.
	 */
	void show(Component root, boolean on) {
		root.hidden = !on;
		if (on != academyState) {
			academyState = on;
			for (int i = 0; i < old; i++) {
				Component c = all[i];
				int[] f = on ? academy[i] : orig[i];
				c.overlayer = f[0];
				c.baseX = c.x = f[1];
				c.baseY = c.y = f[2];
				c.xMode = (byte) f[3];
				c.yMode = (byte) f[4];
				c.baseWidth = c.width = f[5];
				c.baseHeight = c.height = f[6];
				c.spriteId = f[7];
				c.halign = f[8];
				c.valign = f[9];
				Object[] h = on ? academyHooks[i] : origHooks[i];
				c.onMouseOver = (Object[]) h[0];
				c.onMouseLeave = (Object[]) h[1];
				c.ops = (JagString[]) h[2];
				if (!on && topHidden[i]) {
					c.hidden = false;
					topHidden[i] = false;
				}
			}
			relayout();
		}
		if (!on) {
			return;
		}
		for (int i = 0; i < old; i++) {
			Component c = all[i];
			if (c.overlayer == -1 && (topHidden[i] || !c.hidden)) {
				c.hidden = true;
				topHidden[i] = true;
			}
		}
	}

	/** Lays the interface out again where it is open, so what moved back takes its decoded place. */
	private void relayout() {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			Component parent = p.interfaceId == iface ? InterfaceList.getComponent((int) p.key) : null;
			if (parent != null) {
				InterfaceList.layoutComponent(parent, true);
				return;
			}
		}
	}

	/** A hidden layer to park the interface's own components the academy window leaves out. */
	Component parking(Component root) {
		Component c = layer(root, 0, 0, 0, 0);
		c.hidden = true;
		return c;
	}

	/** Hidden empty layers up to id, so components can then take ids the world knows from there. */
	void padTo(int id) {
		while (next < id) {
			make(next, null, 0, 0, 0, 0, 0).hidden = true;
		}
	}

	Component make(int at, Component parent, int type, int x, int y, int w, int h) {
		Component c = new Component();
		c.if3 = true;
		c.type = type;
		c.id = iface << 16 | at;
		c.overlayer = parent == null ? -1 : parent.id;
		c.baseX = c.x = x;
		c.baseY = c.y = y;
		c.baseWidth = c.width = w;
		c.baseHeight = c.height = h;
		all[at] = c;
		next = Math.max(next, at + 1);
		return c;
	}

	Component layer(Component parent, int x, int y, int w, int h) {
		return make(next, parent, 0, x, y, w, h);
	}

	Component sprite(Component parent, int sprite, int x, int y, int w, int h) {
		Component c = make(next, parent, 5, x, y, w, h);
		c.spriteId = sprite;
		return c;
	}

	/** An item: its objId and objCount are set each frame. */
	Component item(Component parent, int x, int y) {
		Component c = make(next, parent, 5, x, y, 36, 32);
		c.outlineThickness = 1;
		c.shadowColor = 0x302020;
		return c;
	}

	Component text(Component parent, int x, int y, int w, int h, int font, int color, int halign) {
		Component c = make(next, parent, 4, x, y, w, h);
		c.font = font;
		c.color = color;
		c.halign = halign;
		c.valign = 1;
		c.shadowed = true;
		c.text = JagString.of("");
		return c;
	}

	Component rect(Component parent, int x, int y, int w, int h, int color) {
		Component c = make(next, parent, 3, x, y, w, h);
		c.color = color;
		c.filled = true;
		return c;
	}

	/** A clickable area the world handles under its own id, its ops in order. */
	Component hit(int id, Component parent, int x, int y, int w, int h, String... ops) {
		Component c = make(id, parent, 0, x, y, w, h);
		setOps(c, ops);
		return c;
	}

	static void setOps(Component c, String... ops) {
		c.ops = new JagString[ops.length];
		int events = 0;
		for (int i = 0; i < ops.length; i++) {
			if (ops[i] != null) {
				c.ops[i] = JagString.of(ops[i]);
				events |= 1 << (i + 1);
			}
		}
		if (c.properties == null || c.properties.events != events) {
			c.properties = new ServerActiveProperties(events, -1);
		}
	}

	/** Moves one of the interface's own components into parent at x, y. */
	static void adopt(Component c, Component parent, int x, int y) {
		c.overlayer = parent.id;
		c.xMode = c.yMode = 0;
		c.baseX = c.x = x;
		c.baseY = c.y = y;
	}

	/** Where anchor (a sprite or text, drawn every frame the window is) is drawn tells where its layer is on screen. */
	void anchor(Component c) {
		anchor = c;
	}

	void drawn(Component c, int x, int y) {
		if (c == anchor && anchor != null) {
			originX = x - c.x;
			originY = y - c.y;
			drawnAt = frame;
		}
	}

	/** Whether the mouse is over c, inside the anchor's layer and drawn this frame (and no menu is open). */
	boolean over(Component c) {
		return !Cs1ScriptRunner.isMenuOpen && at(c, Mouse.lastMouseX, Mouse.lastMouseY);
	}

	/** Whether screen point x, y is on c, inside the anchor's layer and drawn this frame. */
	boolean at(Component c, int x, int y) {
		int[] p = place(c);
		if (p == null) {
			return false;
		}
		int mx = x - originX, my = y - originY;
		return mx >= p[0] && my >= p[1] && mx < p[0] + c.width && my < p[1] + c.height;
	}

	/** Where c is drawn on screen (its top), or -1 if it isn't. */
	int screenY(Component c) {
		int[] p = place(c);
		return p == null ? -1 : originY + p[1];
	}

	/** Where c is drawn on screen (its left), or -1 if it isn't. */
	int screenX(Component c) {
		int[] p = place(c);
		return p == null ? -1 : originX + p[0];
	}

	/** c's place in the anchor's layer (its parents' offsets and scrolls), or null when it or the window isn't drawn. */
	private int[] place(Component c) {
		if (originX < 0 || drawnAt < frame - 1 || anchor.overlayer == -1) {
			return null;
		}
		Component base = all[anchor.overlayer & 0xFFFF];
		int x = 0, y = 0;
		for (Component p = c; p != base; p = all[p.overlayer & 0xFFFF]) {
			if (p.hidden || p.overlayer == -1) {
				return null;
			}
			x += p.x;
			y += p.y;
			if (p != c) {
				x -= p.scrollX;
				y -= p.scrollY;
			}
		}
		return new int[] {x, y};
	}

	static int osrs(int id) {
		return SpriteLoader.OSRS_BASE + id;
	}

	static JagString name(int obj) {
		JagString n = ObjTypeList.get(obj).name;
		return n == null ? JagString.of("") : n;
	}

	// ---- faces made from OSRS's pieces, kept in the sprite cache under ids of their own ----

	static void face(int id, int w, int h, java.util.function.Consumer<SoftwareSprite> paint) {
		if (Component.sprites.get(id) != null) {
			return;
		}
		SoftwareSprite s = new SoftwareSprite(w, h);
		try {
			paint.accept(s);
		} catch (NullPointerException missing) {
			return; // a piece isn't in sprites/osrs: nothing is drawn until it is
		}
		Component.sprites.put(GlRenderer.enabled ? new GlSprite(s) : s, id);
	}

	/** An OSRS window: the dark backing, the steel frame and the rule under the title (OSRS's steelborder, script 227). */
	static void window(SoftwareSprite s) {
		window(s, 0, 31 - 15, 6);
	}

	/**
	 * As window(s), the backing's tiles from origin (x and y) and the rule under the title at ruleY, ruleX in from either
	 * side: OSRS's rune pouch draws its backing from 1, 1 and its rule at 14, 5 in.
	 */
	static void window(SoftwareSprite s, int origin, int ruleY, int ruleX) {
		backing(s, origin);
		tileX(s, piece(2546), ruleX, s.width - ruleX, ruleY);
		frame(s);
	}

	/** OSRS's dark backing (297) over all of s, its tiles from origin, origin. */
	static void backing(SoftwareSprite s, int origin) {
		SoftwareSprite tile = piece(297);
		int x0 = origin > 0 ? origin - tile.width : 0, y0 = origin > 0 ? origin - tile.height : 0;
		for (int y = y0; y < s.height; y += tile.height) {
			for (int x = x0; x < s.width; x += tile.width) {
				blit(s, tile, x, y);
			}
		}
	}

	/** OSRS's steel frame around all of s. */
	static void frame(SoftwareSprite s) {
		int w = s.width, h = s.height;
		tileX(s, piece(314), 25, w - 25, -15);
		tileX(s, piece(173), 25, w - 25, h - 21);
		tileY(s, piece(172), -15, 30, h - 30);
		tileY(s, piece(315), w - 21, 30, h - 30);
		blit(s, piece(310), 0, 0);
		blit(s, piece(311), w - 25, 0);
		blit(s, piece(312), 0, h - 30);
		blit(s, piece(313), w - 25, h - 30);
	}

	/** OSRS's box: the 1040 backing and its 3 px border (pieces 987-994), as its XP drops and collection box panels. */
	static void box(SoftwareSprite s) {
		int w = s.width, h = s.height;
		SoftwareSprite tile = piece(1040);
		for (int y = 0; y < h; y += tile.height) {
			tileX(s, tile, 0, w, y);
		}
		tileX(s, piece(987), 32, w - 32, -13);
		tileX(s, piece(989), 32, w - 32, h - 20);
		tileY(s, piece(988), -14, 32, h - 32);
		tileY(s, piece(990), w - 20, 32, h - 32);
		blit(s, piece(991), 0, 0);
		blit(s, piece(992), w - 32, 0);
		blit(s, piece(993), 0, h - 32);
		blit(s, piece(994), w - 32, h - 32);
	}

	/** OSRS's small text button (the Grand Exchange's History face). */
	static void smallButton(SoftwareSprite s) {
		nine(s, new int[] {1141, 1142, 1143, 1144, 1145, 1146, 1147, 1148, 1149}, 0);
	}

	/** A 9-slice: corners and edges from ids (TL T TR L M R BL B BR; -1 for a middle filled with fill). */
	static void nine(SoftwareSprite s, int[] ids, int fill) {
		SoftwareSprite tl = piece(ids[0]), br = piece(ids[8]);
		int l = tl.width, t = tl.height, r = br.width, b = br.height;
		if (ids[4] < 0) {
			java.util.Arrays.fill(s.pixels, fill);
		} else {
			for (int y = t; y < s.height - b; y += piece(ids[4]).height) {
				tileX(s, piece(ids[4]), l, s.width - r, y, s.height - b);
			}
		}
		tileX(s, piece(ids[1]), l, s.width - r, 0);
		tileX(s, piece(ids[7]), l, s.width - r, s.height - b);
		tileY(s, piece(ids[3]), 0, t, s.height - b);
		tileY(s, piece(ids[5]), s.width - r, t, s.height - b);
		blit(s, tl, 0, 0);
		blit(s, piece(ids[2]), s.width - r, 0);
		blit(s, piece(ids[6]), 0, s.height - b);
		blit(s, br, s.width - r, s.height - b);
	}

	/**
	 * OSRS's v2 stone button (pieces first..first+7: the corners TL TR BL BR, then the left, top, right and bottom
	 * edges, each 9 x 9) over fill's tiles (an OSRS sprite id; -1 leaves the middle clear): 913 the plain one, 929 its
	 * raised face and 921 its pressed one.
	 */
	static void stoneButton(SoftwareSprite s, int first, int fill) {
		int w = s.width, h = s.height;
		if (fill >= 0) {
			for (int y = 3; y < h - 3; y += piece(fill).height) {
				tileX(s, piece(fill), 3, w - 3, y, h - 3);
			}
		}
		tileY(s, piece(first + 4), 0, 9, h - 9);
		tileY(s, piece(first + 6), w - 9, 9, h - 9);
		tileX(s, piece(first + 5), 9, w - 9, 0, h);
		tileX(s, piece(first + 7), 9, w - 9, h - 9, h);
		blit(s, piece(first), 0, 0);
		blit(s, piece(first + 1), w - 9, 0);
		blit(s, piece(first + 2), 0, h - 9);
		blit(s, piece(first + 3), w - 9, h - 9);
	}

	static SoftwareSprite piece(int id) {
		return SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, osrs(id));
	}

	static void tileX(SoftwareSprite s, SoftwareSprite p, int x0, int x1, int y) {
		tileX(s, p, x0, x1, y, s.height);
	}

	static void tileX(SoftwareSprite s, SoftwareSprite p, int x0, int x1, int y, int y1) {
		for (int x = x0; x < x1; x += p.width) {
			blit(s, p, x, y, x1, y1);
		}
	}

	static void tileY(SoftwareSprite s, SoftwareSprite p, int x, int y0, int y1) {
		for (int y = y0; y < y1; y += p.height) {
			blit(s, p, x, y, s.width, y1);
		}
	}

	static void blit(SoftwareSprite s, SoftwareSprite p, int x, int y) {
		blit(s, p, x, y, s.width, s.height);
	}

	/** Copies p's opaque pixels onto s at x, y, inside s and left of x1, above y1. */
	static void blit(SoftwareSprite s, SoftwareSprite p, int x, int y, int x1, int y1) {
		for (int py = 0; py < p.height; py++) {
			int dy = y + py;
			if (dy < 0 || dy >= y1 || dy >= s.height) {
				continue;
			}
			for (int px = 0; px < p.width; px++) {
				int dx = x + px, v = p.pixels[py * p.width + px];
				if (v != 0 && dx >= 0 && dx < x1 && dx < s.width) {
					s.pixels[dy * s.width + dx] = v;
				}
			}
		}
	}

	// ---- the worn-equipment grid and bonus list OSRS's Equipment Stats screen and the bank's worn panel share ----

	/** OSRS's slot places (interface 84, from the grid's top left) by 530's equipment slot (inv 94) and silhouette. */
	static final int[][] SLOTS = {
		{0, 56, 0, 156}, // head
		{1, 15, 39, 157}, // cape
		{2, 56, 39, 158}, // neck
		{3, 0, 78, 159}, // weapon
		{4, 56, 78, 161}, // body
		{5, 112, 78, 162}, // shield
		{7, 56, 118, 163}, // legs
		{9, 0, 158, 164}, // hands
		{10, 56, 158, 165}, // feet
		{12, 112, 158, 160}, // ring
		{13, 97, 39, 166}, // ammo
	};
	static final int GRID_W = 148, GRID_H = 194, WORN = 94;
	static final String[] BONUS_HEADS = {"Attack bonus", "Defence bonus", "Other bonuses", "Target-specific", "Weapon speed"};
	/** The world's bonus lines (the server's content.interfaces.EquipStats.lines) by heading, two columns where OSRS has two. */
	static final int[] BONUS_GROUPS = {5, 6, 4, 2, 2};

	/** The grid's connecting bars, as OSRS's (172 upright, 173 across), under the slots. */
	void gridLines(Component grid) {
		sprite(grid, osrs(172), 56, 18, 36, 124).spriteTiling = true;
		sprite(grid, osrs(172), 0, 114, 36, 45).spriteTiling = true;
		sprite(grid, osrs(172), 112, 114, 36, 45).spriteTiling = true;
		sprite(grid, osrs(173), 35, 77, 78, 36).spriteTiling = true;
		sprite(grid, osrs(173), 50, 38, 48, 36).spriteTiling = true;
	}

	/** One slot's face and silhouette; returns the item drawn over them (set each frame by worn()). */
	Component slot(Component grid, int[] slot) {
		sprite(grid, osrs(BUTTON), slot[1], slot[2], 36, 36);
		sprite(grid, osrs(slot[3]), slot[1] + 2, slot[2] + 2, 32, 32);
		return item(grid, slot[1], slot[2] + 2);
	}

	/** Shows what is worn in a slot's item, hiding its silhouette (the component before it) while something is. */
	void worn(Component item, int slot) {
		int obj = Inv.getItemType(WORN, slot);
		item.objId = obj;
		item.objCount = Inv.getItemCount(WORN, slot);
		item.objDrawText = obj >= 0 && (ObjTypeList.get(obj).stackable == 1);
		item.hidden = obj < 0;
		all[(item.id & 0xFFFF) - 1].hidden = obj >= 0;
	}

	/**
	 * The bonus list in parent: headings and, under each, the world's lines, which take the ids first..first+18 in
	 * order. Groups from split on go in a second column at x2, y (the bank's panel, which is short). A two-column
	 * group's second column starts pitch along: the widest line there, "Summoning: +134" (about 82 wide, where
	 * "Slash: +228" is 61), has to end inside the 147 the list has.
	 */
	void bonuses(Component parent, int x, int y, int first, int split, int x2, int pitch) {
		int n = 0, top = y;
		for (int g = 0; g < BONUS_HEADS.length; g++) {
			if (g == split) {
				x = x2;
				y = top;
			}
			text(parent, x, y, 155, 15, Sprites.b12FullId, ORANGE, 0).text = JagString.of(BONUS_HEADS[g]);
			y += 15;
			int count = BONUS_GROUPS[g], rows = g < 2 ? 3 : g == 4 && split == BONUS_HEADS.length ? 1 : count;
			boolean two = rows < count; // Weapon speed's base and actual side by side only where there is room
			for (int i = 0; i < count; i++) {
				int col = i / rows, row = i % rows;
				Component line = make(first + n++, parent, 4, x + 2 + col * pitch, y + row * 14, two ? (col == 0 ? pitch : 147 - pitch) : 147, 14);
				line.font = Sprites.p11FullId;
				line.color = ORANGE;
				line.valign = 1;
				line.shadowed = true;
				line.text = JagString.of("");
			}
			y += rows * 14 + 4;
		}
	}
}
