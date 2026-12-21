package rt4;

/**
 * academy: "Last-destination (Edgeville)" on a house's portal nexus and jewellery box. Their locs use every option the
 * cache has room for, so outside building mode it stands in Remove's slot, named from the world's
 * varp (the server's content.skill.construction.HouseLastTeleport); the click is Remove's, which the world reads the same way.
 */
final class AcademyHouseTeleport {
	static final int VARP = 3570;
	private static final int NEXUS = 42005, NEXUS_LAST = 42007, BOX = 42040, BOX_LAST = 42042, REMOVE = 4;

	/** The nexus' destinations by the world's id (PortalNexus.DESTINATIONS). */
	static final java.util.Map<Integer, String> NEXUS_PLACES = new java.util.HashMap<>();
	static {
		String[] places = {"1 Varrock", "2 Lumbridge", "3 Falador", "4 Camelot", "5 Ardougne", "6 Watchtower", "7 Senntisten", "8 Marim", "9 Kharyrll",
			"10 Lunar Isle", "11 Trollheim", "12 Waterbirth Island", "13 Fishing Guild", "14 Annakarl", "16 Catherby", "17 Ghorrock", "18 Carrallanger",
			"21 Draynor Manor", "23 Mind Altar", "24 Salve Graveyard", "25 Fenken' Castle", "26 West Ardougne", "27 Harmony Island", "29 Barrows"};
		for (String p : places) {
			int space = p.indexOf(' ');
			NEXUS_PLACES.put(Integer.parseInt(p.substring(0, space)), p.substring(space + 1));
		}
	}
	/** The ornate box's places in order (HouseLastTeleport.PLACES). */
	static final String[] BOX_PLACES = {"Al Kharid Duel Arena", "Castle Wars Arena", "Fist of Guthix", "Burthorpe Games Room", "Barbarian Outpost", "Clan Wars",
		"Wilderness Volcano", "Corporeal Beast", "Stealing Creation", "Champions' Guild", "Monastery", "Ranging Guild",
		"Warriors' Guild", "Fishing Guild", "Mining Guild", "Crafting Guild", "Cooking Guild", "Miscellania",
		"Grand Exchange", "Falador Park", "Edgeville", "Karamja", "Draynor Village", "Al Kharid"};

	/** The place a loc's Last-destination goes to, or null: another loc, building mode, none yet. */
	static String place(int loc) {
		int v = VarpDomain.varp[VARP];
		if (loc >= NEXUS && loc <= NEXUS_LAST) {
			return NEXUS_PLACES.get(v & 0xff);
		}
		int box = (v >> 8 & 0xff) - 1;
		return loc >= BOX && loc <= BOX_LAST && box >= 0 && box < BOX_PLACES.length ? BOX_PLACES[box] : null;
	}

	/** Option [slot] of a loc as the menu shows it. */
	static JagString op(int loc, int slot, JagString op) {
		String place = slot == REMOVE ? place(loc) : null;
		return place == null ? op : JagString.of(AcademyFairyRing.LAST_OP + " (" + place + ")");
	}

	/** A nexus' or jewellery box's row within its target's: Teleport, Teleport Menu, Last-destination, then the rest as they come. */
	static int rank(JagString base, JagString op) {
		String target = AcademyMenu.name(String.valueOf(base));
		if (!target.equals("portal nexus") && !target.endsWith("jewellery box")) {
			return 0;
		}
		String o = String.valueOf(op);
		return o.startsWith("Teleport") ? 0 : o.startsWith(AcademyFairyRing.LAST_OP) ? 1 : 2;
	}

	private AcademyHouseTeleport() {
	}
}
