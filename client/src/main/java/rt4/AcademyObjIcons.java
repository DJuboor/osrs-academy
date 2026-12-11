package rt4;

/**
 * academy: OSRS's inventory icons for the academy's Slayer reward items, drawn in place of their 530 models wherever an item
 * icon is drawn (inventory, bank, interfaces: Inv.renderObjectSprite). OSRS's models for them are in its newer model
 * formats, which 530 can't decode, so the icons are OSRS's flat ones: sprites/osrs/items, mapped to sprite ids in
 * sprites/sprites.json. The objs are the server's (server/tools/cache Edits.kt NEW_OBJS).
 *
 * Each tier of a tiered reward looks its own (the server's content.slayer.Gear): OSRS's icon where OSRS has the tier (the
 * divine rune pouch, the open herb sack, the coal and gem bags, the ash sanctifier, the bonecrusher necklace, the open
 * looting bag), otherwise a recolour of the first. The world sends every gear's tier in VARP, 3 bits each in its Gear
 * order; the Slayer Rewards window draws a tier's icon by gear and tier ([gearSprite]).
 */
public final class AcademyObjIcons {
	static final int VARP = 3427, BITS = 3;
	/** By the server's Gear order: the gear's obj (-1 for the belts) and its tiers' sprites. */
	private static final int[] OBJS = {14660, 14662, 14661, 14665, 14666, 14667, 14668, -1, -1};
	private static final int[][] TIERS = {
		{29810, 29811, 30730},        // rune pouch: OSRS's, its divine pouch, the rune collector
		{29815, 30731, 30732, 30733}, // herb sack
		{29812, 30734, 30735, 30736}, // seed box
		{30737, 29813, 30738},        // mining bag: OSRS's coal bag, gem bag, open gem bag
		{30739, 30740, 30741},        // bonecrusher: OSRS's, the ash sanctifier, the bonecrusher necklace
		{30742, 30743, 30744, 30745}, // charm collector: the four charms' colours
		{29814, 30746, 30747},        // looting bag
		{30748, 30749, 30750},        // toolbelt
		{30751, 30752},               // Slayer belt
	};
	private static final int RUNE_POUCH = 14659;
	private static final java.util.Map<Integer, SoftwareSprite> loaded = new java.util.HashMap<>();
	private static int seen;

	/** Every frame: when a tier changes, the item icons drawn and cached at the old one are dropped. */
	static void watch() {
		int v = VarpDomain.varp[VARP];
		if (v != seen) {
			seen = v;
			ObjTypeList.clearSprites();
		}
	}

	/** The sprite of gear [gear]'s tier [tier] (1 up), or -1. */
	static int gearSprite(int gear, int tier) {
		if (gear < 0 || gear >= TIERS.length) {
			return -1;
		}
		int[] t = TIERS[gear];
		return t[Math.max(0, Math.min(tier, t.length) - 1)];
	}

	/** The flat icon for obj [id] at the player's tier, or null to draw its model. */
	public static SoftwareSprite icon(int id) {
		int sprite = -1;
		if (id == RUNE_POUCH) {
			sprite = TIERS[0][0];
		} else {
			for (int g = 0; g < OBJS.length; g++) {
				if (OBJS[g] == id) {
					int tier = VarpDomain.varp[VARP] >>> (g * BITS) & 7;
					sprite = gearSprite(g, g == 0 ? Math.max(tier, 2) : Math.max(tier, 1));
				}
			}
		}
		if (sprite < 0) {
			return null;
		}
		int s = sprite;
		return loaded.computeIfAbsent(s, k -> SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, k));
	}

	private AcademyObjIcons() {
	}
}
