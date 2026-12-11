package rt4;

/**
 * academy: OSRS's special attack orb beside 530's minimap orbs (530 has none). It is built like the hitpoints orb (748):
 * frame 1206, the fill 31x31 at 1,1, the drained part covered by 1245 tiled to script817's height, the number in
 * p11_full with a shadow, coloured as script805 colours a stat. The fill is 530's grey orb fill (1210) in the blue of
 * OSRS's special attack orb; the icon is 530's special attack sword (226). It shows only while the
 * weapon has a special (none unarmed or with a weapon that has none, Tutorial Island's start among them). Special energy is varp 300 (0..1000), "on" is varp 301 (the world's
 * Settings.setSpecialToggled); on, only the fill changes, to a bright pale blue, as 530's run orb lights. The icon
 * is 20x20 in the circle's middle, as the prayer orb's star.
 *
 * Resizable (746): mirrored (1207), number box on the left as that layout's orbs, next in their column down the ring
 * (RESIZABLE_X). It lies over the game view, outside the minimap layer, so it is a top-level component drawn every
 * frame.
 *
 * The left click is the equipped weapon's own spec bar button (its combat tab's IF1 "Use Special Attack", button type
 * 1): the row is sent as a click on that button, which the world's CombatTabInterface toggles as it does the bar.
 */
public final class AcademySpecOrb {
	private static final int RESIZABLE = 746;
	/** The hitpoints orb's slot: the orbs are shown when it holds 748 and isn't hidden. */
	private static final int RESIZABLE_HP_SLOT = RESIZABLE << 16 | 13, RESIZABLE_SUMMONING_SLOT = RESIZABLE << 16 | 16, SUMMONING_ORB = 747;
	/**
	 * Resizable: the orb continues the column down the minimap ring (HP 11,38; prayer 8,74; run 20,107; summoning 43,136
	 * in the minimap layer, 220 wide from the right edge): in the summoning orb's place when it is not shown, else the
	 * next step along the ring. x is from the right edge.
	 */
	private static final int RESIZABLE_X = 220 - 43 - 57, RESIZABLE_Y = 136, RESIZABLE_NEXT_X = 220 - 75 - 57, RESIZABLE_NEXT_Y = 162;
	private static final int VARP_ENERGY = 300, VARP_ON = 301;
	/** The world's combat tab interfaces (the server's WeaponInterface.WeaponInterfaces), one open in the combat tab. */
	private static final int[] WEAPON_INTERFACES = {75, 76, 77, 78, 79, 80, 81, 82, 83, 84, 85, 86, 87, 88, 89, 90, 91, 92, 93, 473, 474};
	private static final JagString SPECIAL_ATTACK = JagString.of("Special Attack");

	private static final int FRAME = 1206, FRAME_MIRRORED = 1207, EMPTY = 1245, GREY_FILL = 1210, ICON = 226;
	/** Sprites made here from the cache's, kept in Component.sprites under ids no cache sprite has. */
	private static final int FILL = 29000, FILL_ON = 29001;
	private static final float HUE = 0.53F; // OSRS's special attack fill, 0x1E95B0

	private static final int ORB_W = 57, ORB_H = 34, CIRCLE = 31;
	// the orb's parts: container, frame, fill, empty, icon, number
	private static final int CONTAINER = 0, FRAME_C = 1, FILL_C = 2, EMPTY_C = 3, ICON_C = 4, TEXT_C = 5;

	private static Component[] resizable;
	private static boolean shownLast;

	/** Called when an interface's components are decoded: the orb joins the resizable window. */
	public static void loaded(int id) {
		if (id == RESIZABLE) {
			resizable = add(id, RESIZABLE_X, RESIZABLE_Y, 2, true); // number box on the left, as resizable's orbs
		}
	}

	/** The orb's parts appended to the interface; xAnchor is calculatePosition's yMode (2: baseX from the right). */
	private static Component[] add(int id, int x, int y, int xAnchor, boolean mirrored) {
		Component[] old = InterfaceList.components[id];
		if (old == null) {
			return null;
		}
		Component[] all = java.util.Arrays.copyOf(old, old.length + 6);
		Component[] orb = new Component[6];
		int circleX = mirrored ? ORB_W - 1 - CIRCLE : 1;
		orb[CONTAINER] = part(id, all, old.length, -1, 0, x, y, ORB_W, ORB_H);
		orb[CONTAINER].yMode = (byte) xAnchor;
		orb[CONTAINER].noClickThrough = true; // as the run orb's: over the game view, only the orb's row and Cancel
		int container = orb[CONTAINER].id;
		orb[FRAME_C] = part(id, all, old.length + 1, container, 5, 0, 0, ORB_W, ORB_H);
		orb[FRAME_C].spriteId = mirrored ? FRAME_MIRRORED : FRAME;
		orb[FILL_C] = part(id, all, old.length + 2, container, 5, circleX, 1, CIRCLE, CIRCLE);
		orb[EMPTY_C] = part(id, all, old.length + 3, container, 5, circleX, 1, CIRCLE, CIRCLE);
		orb[EMPTY_C].spriteId = EMPTY;
		orb[EMPTY_C].spriteTiling = true;
		orb[ICON_C] = part(id, all, old.length + 4, container, 5, circleX + 6, 7, 20, 20); // inside the circle, as 749's star (20x20, 6 in)
		orb[TEXT_C] = part(id, all, old.length + 5, container, 4, mirrored ? 2 : 31, 15, 24, 14);
		orb[TEXT_C].font = Sprites.p11FullId;
		orb[TEXT_C].halign = 1;
		orb[TEXT_C].valign = 1;
		orb[TEXT_C].shadowed = true;
		orb[CONTAINER].hidden = true;
		InterfaceList.components[id] = all;
		return orb;
	}

	private static Component part(int iface, Component[] all, int index, int overlayer, int type, int x, int y, int w, int h) {
		Component c = new Component();
		c.if3 = true;
		c.type = type;
		c.id = iface << 16 | index;
		c.overlayer = overlayer;
		c.baseX = c.x = x;
		c.baseY = c.y = y;
		c.baseWidth = c.width = w;
		c.baseHeight = c.height = h;
		all[index] = c;
		return c;
	}

	/** Every frame, before the interfaces draw: the orb's state, and its place drawn again over the game view. */
	public static void update() {
		Component[] orb = InterfaceList.topLevelInterface == RESIZABLE ? resizable : null;
		if (orb == null) {
			return;
		}
		Component button = specButton(weaponInterface());
		boolean shown = orbsShown(RESIZABLE_HP_SLOT) && button != null; // only while the weapon has a special
		orb[CONTAINER].hidden = !shown;
		if (shown != shownLast) {
			shownLast = shown;
			for (int i = 0; i < InterfaceList.rectangleDirty.length; i++) {
				InterfaceList.rectangleDirty[i] = true; // what was under it, or the orb itself, next frame
			}
		}
		if (!shown) {
			return;
		}
		Component[] summoningOrb = InterfaceList.components[SUMMONING_ORB];
		boolean summoning = orbsShown(RESIZABLE_SUMMONING_SLOT) && summoningOrb != null && summoningOrb.length > 1 && !summoningOrb[1].hidden; // its frame: hidden without the skill
		int x = summoning ? RESIZABLE_NEXT_X : RESIZABLE_X, y = summoning ? RESIZABLE_NEXT_Y : RESIZABLE_Y;
		Component c = orb[CONTAINER];
		if (c.baseX != x || c.baseY != y) {
			c.baseX = x;
			c.baseY = y;
			InterfaceList.update(c);
			for (int i = 0; i < InterfaceList.rectangleDirty.length; i++) {
				InterfaceList.rectangleDirty[i] = true;
			}
		}
		makeSprites();
		int energy = VarpDomain.varp[VARP_ENERGY];
		boolean on = VarpDomain.varp[VARP_ON] == 1;
		orb[FRAME_C].buttonType = 1;
		orb[FRAME_C].option = button.option;
		orb[FILL_C].spriteId = on ? FILL_ON : FILL;
		orb[ICON_C].spriteId = ICON;
		orb[EMPTY_C].baseHeight = orb[EMPTY_C].height = emptyHeight(energy);
		orb[TEXT_C].text = JagString.parseInt(energy / 10);
		orb[TEXT_C].color = colour(energy / 10);
		int r = orb[CONTAINER].rectangle;
		if (r >= 0 && r < InterfaceList.rectangles) { // over the game view, which is drawn every frame
			InterfaceList.rectangleDirtySnapshot[r] = true;
			InterfaceList.rectangleRedraw[r] = true;
		}
	}

	/** A menu row is about to run: the orb's click goes to the weapon's spec bar button. True if it is used up here. */
	public static boolean retarget(int i) {
		if (MiniMenu.actions[i] != MiniMenu.UNKNOWN_8 || !isFrame(MiniMenu.intArgs2[i])) {
			return false;
		}
		Component button = specButton(weaponInterface());
		if (button == null) {
			return true;
		}
		MiniMenu.intArgs2[i] = button.id;
		return false;
	}

	/** The orb's circle (its fill), for the Regen Meter's ring; null when the orb isn't up. */
	public static Component circle() {
		Component[] orb = InterfaceList.topLevelInterface == RESIZABLE ? resizable : null;
		return orb == null || orb[CONTAINER].hidden ? null : orb[FILL_C];
	}

	private static boolean isFrame(int id) {
		return resizable != null && id == resizable[FRAME_C].id;
	}

	/** The hitpoints orb is open in its slot and neither it nor the layers holding it are hidden. */
	private static boolean orbsShown(int slot) {
		if (InterfaceList.openInterfaces.get(slot) == null) {
			return false;
		}
		for (Component c = InterfaceList.getComponent(slot); c != null; c = c.overlayer == -1 ? null : InterfaceList.getComponent(c.overlayer)) {
			if (c.hidden) {
				return false;
			}
		}
		return true;
	}

	/** The combat tab's interface that is open, or null. */
	private static Component[] weaponInterface() {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			for (int id : WEAPON_INTERFACES) {
				if (p.interfaceId == id) {
					return InterfaceList.components[id];
				}
			}
		}
		return null;
	}

	/**
	 * A combat tab's spec bar button ("Use Special Attack", IF1 button type 1) when its bar is shown, else null: the
	 * world hides the bar's layer (InterfaceConfig) when the weapon has no special.
	 */
	static Component specButton(Component[] components) {
		if (components == null) {
			return null;
		}
		for (Component c : components) {
			if (c != null && !c.if3 && c.buttonType == 1 && c.option != null && c.option.indexOf(SPECIAL_ATTACK) != -1) {
				int bar = c.overlayer & 0xFFFF;
				boolean hidden = c.overlayer != -1 && bar < components.length && components[bar] != null && components[bar].hidden;
				return hidden ? null : c;
			}
		}
		return null;
	}

	/** The drained part's height over the 31 px fill, as script817 sizes the hitpoints orb's (energy 0..1000). */
	static int emptyHeight(int energy) {
		return energy >= 1000 ? 0 : CIRCLE - CIRCLE * energy / 1000;
	}

	/** The number's colour, as script805 colours an orb's percentage. */
	static int colour(int percent) {
		return percent > 75 ? 0x00FF00 : percent > 50 ? 0xFFFF00 : percent > 25 ? 0xFF981F : 0xFF0000;
	}

	/** The tinted fills, made again whenever the sprite cache has let them go. */
	private static void makeSprites() {
		make(FILL, GREY_FILL, 0.8F, 1.05F);
		make(FILL_ON, GREY_FILL, 0.3F, 2.4F);
	}

	/** Sprite id made from the cache's from: in the special attack hue at saturation sat, brightness scaled. */
	private static void make(int id, int from, float sat, float scale) {
		if (Component.sprites.get(id) != null) {
			return;
		}
		SoftwareSprite s = SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, from);
		if (s == null) {
			return;
		}
		float[] hsb = new float[3];
		for (int i = 0; i < s.pixels.length; i++) {
			int p = s.pixels[i];
			if (p == 0) {
				continue; // transparent
			}
			java.awt.Color.RGBtoHSB(p >> 16 & 0xFF, p >> 8 & 0xFF, p & 0xFF, hsb);
			int rgb = java.awt.Color.HSBtoRGB(HUE, sat, Math.min(1F, hsb[2] * scale));
			s.pixels[i] = (rgb & 0xFFFFFF) == 0 ? 1 : rgb & 0xFFFFFF;
		}
		Component.sprites.put(GlRenderer.enabled ? new GlSprite(s) : s, id);
	}

	private AcademySpecOrb() {
	}
}
