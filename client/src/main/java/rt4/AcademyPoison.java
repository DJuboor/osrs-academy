package rt4;

/**
 * academy: OSRS's poisoned hitpoints orb. While the world says the player is poisoned (the server's Poison.VARP, OSRS's
 * poison varp: the poison's severity, or venom past a million, from the poison's start to its end), the hitpoints orb's (748) red fill is turned the green of OSRS's poisoned orb
 * (wiki Poison_hitpoints_minimap.png: the same shading, hue moved to green); the heart stays, as OSRS's does. The
 * player's own health bar over their head fills in OSRS's poison green (its hitsplat's, 0x00C000) instead of 530's
 * bright green. 530 has no poisoned orb state of its own: none of 748's scripts (808, 817, 1313, 1337) reads one.
 */
public final class AcademyPoison {
	public static final int VARP = 3446;
	private static final int ORB = 748, ORB_FILL = 2;
	/** Made here from the orb's own fill, under an id no cache sprite has (AcademySpecOrb's 29000.., AcademyQuickPrayers' 29020..). */
	private static final int FILL_POISON = 29030;
	private static final float HUE = 0.31F; // OSRS's poisoned fill, 0x19DA00
	static final int HITBAR_GREEN = 0x00C000;

	private static int fillSprite = -1;

	public static boolean poisoned() {
		return VarpDomain.varp[VARP] > 0;
	}

	/** Every frame, before the interfaces draw: the orb's fill green while poisoned, 530's red otherwise. */
	public static void update() {
		Component[] orb = InterfaceList.components[ORB];
		if (orb == null || orb.length <= ORB_FILL || orb[ORB_FILL] == null) {
			return;
		}
		Component fill = orb[ORB_FILL];
		if (fill.spriteId != FILL_POISON && fill.spriteId != fillSprite) {
			fillSprite = fill.spriteId; // the fill as the cache has it; only the green one is ours
			Component.sprites.remove(FILL_POISON);
		}
		boolean poisoned = poisoned();
		if (poisoned) {
			make(FILL_POISON, fillSprite);
		}
		int want = poisoned && Component.sprites.get(FILL_POISON) != null ? FILL_POISON : fillSprite;
		if (fill.spriteId != want) {
			fill.spriteId = want;
			InterfaceList.redraw(fill);
		}
	}

	/** The health bar's filled part, just drawn at x, y: the local player's goes poison green while poisoned. */
	public static void hitbar(PathingEntity entity, int x, int y, int width, int height) {
		if (entity != PlayerList.self || !poisoned() || width <= 0) {
			return;
		}
		if (GlRenderer.enabled) {
			GlRaster.fillRect(x, y, width, height, HITBAR_GREEN);
		} else {
			SoftwareRaster.fillRect(x, y, width, height, HITBAR_GREEN);
		}
	}

	/** A fill pixel in poison green: its saturation and brightness kept, its hue moved, as OSRS's poisoned orb shades. */
	static int green(int rgb) {
		float[] hsb = java.awt.Color.RGBtoHSB(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF, null);
		int out = java.awt.Color.HSBtoRGB(HUE, hsb[1], hsb[2]) & 0xFFFFFF;
		return out == 0 ? 1 : out; // 0 is transparent
	}

	private static void make(int id, int from) {
		if (from < 0 || Component.sprites.get(id) != null) {
			return;
		}
		SoftwareSprite s = SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, from);
		if (s == null) {
			return;
		}
		for (int i = 0; i < s.pixels.length; i++) {
			if (s.pixels[i] != 0) {
				s.pixels[i] = green(s.pixels[i]);
			}
		}
		Component.sprites.put(GlRenderer.enabled ? new GlSprite(s) : s, id);
	}

	private AcademyPoison() {
	}
}
