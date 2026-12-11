package rt4;

/**
 * academy: the spellbook counts a carried rune pouch's runes, as OSRS's does. 530's magic tab (192) counts runes with the
 * CS2 inventory-total op on the inventory (93), from scripts that run when 93 changes; a world with the academy's rune
 * pouch (the server's content.slayer.RunePouchVarps) sends the pouch's types as varps FIRST..FIRST+4 (five for the rune collector), each rune id | amount
 * << 16. While a pouch is in the inventory those runes add to the inventory's count of them, and a change to the
 * varps re-runs the tab's scripts as an inventory change would.
 */
public final class AcademyRunePouch {
	static final int FIRST = 3440, SLOTS = 5, INVENTORY = 93;

	/** How many types the pouch holds: three, four enhanced, five at its top tier (the rune collector, the server's Gear). */
	static int slots() {
		int tier = VarpDomain.varp[AcademyObjIcons.VARP] & 7; // the rune pouch is Gear's first
		return tier >= 3 ? 5 : tier >= 2 ? 4 : 3;
	}
	private static final int[] POUCHES = {14659, 14660};

	/** What the pouch adds to [inv]'s total of [obj]: only the inventory's, only with a pouch carried. */
	public static int count(int inv, int obj) {
		if (inv != INVENTORY || obj < 0 || !carried()) {
			return 0;
		}
		return held(VarpDomain.varp, obj);
	}

	/** [obj] in the pouch the varps describe. */
	static int held(int[] varps, int obj) {
		int total = 0;
		for (int i = 0; i < SLOTS; i++) {
			int v = varps[FIRST + i];
			if (v != 0 && (v & 0xFFFF) == obj) {
				total += v >>> 16;
			}
		}
		return total;
	}

	private static boolean carried() {
		for (int pouch : POUCHES) {
			if (Inv.getSlotTotal(INVENTORY, pouch) > 0) {
				return true;
			}
		}
		return false;
	}

	/** A varp arrived: a pouch varp marks the inventory changed so the spellbook's scripts count again. */
	public static void varpReceived(int id) {
		if (id >= FIRST && id < FIRST + SLOTS) {
			Inv.updatedInventories[Inv.updatedInventoriesWriterIndex++ & 0x1F] = INVENTORY;
		}
	}
}
