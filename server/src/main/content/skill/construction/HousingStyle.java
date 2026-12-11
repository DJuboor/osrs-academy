package content.skill.construction;

import core.game.node.entity.player.Player;
import core.game.node.entity.skill.Skills;

import java.util.Arrays;

/**
 * The styles of houses.
 * @author Emperor
 *
 */
public enum HousingStyle {
	// open door ids are doorId + 1
	BASIC_WOOD          (1, 5000, 7503, 0, 13100, 13101, 13098, Decoration.BASIC_WOOD_WINDOW),
	BASIC_STONE         (10, 5000, 7503, 1, 13094, 13096, 1902, 13090, Decoration.BASIC_STONE_WINDOW),
	WHITEWASHED_STONE   (20, 7500, 7503, 2, 13006, 13007, 1415, Decoration.WHITEWASHED_STONE_WINDOW),
	FREMENNIK_STYLE_WOOD(30, 10000, 7503, 3, 13109, 13107, 13111, Decoration.FREMENNIK_WINDOW),
	TROPICAL_WOOD       (40, 15000, 7759, 0, 13016, 13015, 13011, Decoration.TROPICAL_WOOD_WINDOW),
	FANCY_STONE         (50, 25000, 7759, 1, 13119, 13118, 13116, Decoration.FANCY_STONE_WINDOW),
	// academy: OSRS's later styles, each a recoloured copy of a 530 style's template plane (server/tools/cache STYLE_TEMPLATES and
	// STYLE_LOCS) on that style's doors; [base] answers for the hotspot ids the copy keeps. Unlock rules: content.skill.construction.HouseStyles
	DEATHLY_MANSION     (25, 35000, 9040, 0, 13119, 13118, 44050, 44050, Decoration.DEATHLY_MANSION_WINDOW, FANCY_STONE),
	TWISTED_THEME       (1, 5000, 9040, 1, 13006, 13007, 44056, 44056, Decoration.TWISTED_THEME_WINDOW, WHITEWASHED_STONE),
	HOSIDIUS_HOUSE      (1, 5000, 9040, 2, 13100, 13101, 44062, 44062, Decoration.HOSIDIUS_HOUSE_WINDOW, BASIC_WOOD),
	COSY_CABIN          (1, 35000, 9040, 3, 13109, 13107, 44068, 44068, Decoration.COSY_CABIN_WINDOW, FREMENNIK_STYLE_WOOD),
	CANIFIS             (60, 10000, 9041, 0, 13100, 13101, 44074, 44074, Decoration.CANIFIS_WINDOW, BASIC_WOOD),
	CIVITAS             (70, 35000, 9041, 1, 13119, 13118, 44080, 44080, Decoration.CIVITAS_WINDOW, FANCY_STONE),
	WILDERNESS_THEME    (1, 0, 9041, 2, 13094, 13096, 44086, 44087, Decoration.WILDERNESS_THEME_WINDOW, BASIC_STONE);

	/**
	 * Array of all Dungeon Wall IDs.
	 * From Region 7503, Location.create(1898, 5084, 0)
	 */
	private static final int[] DUNGEON_WALL_IDS = {
			13019, 13020, 13021, 13022, 13023, 13024, 13025, 13026, 13027, 13028,
			13029, 13030, 13031, 13032, 13033, 13034, 13035, 13036, 13037, 13046,
			13048, 13049, 13050, 13051, 13055, 13056, 13058, 13059, 13060, 13061,
			13062, 13063, 13065, 13066, 13067, 13068, 13069, 13070, 13072, 13073,
			13074, 13075, 13076, 13077, 13079, 13080, 13081, 13082, 13083, 13084,
			13086, 13087, 13088, 13089
	};
	
	/**
	 * The level required.
	 */
	private final int levelRequirement;
	
	/**
	 * The cost.
	 */
	private final int cost;
	
	/**
	 * The region id.
	 */
	private final int regionId;
	
	/**
	 * The plane.
	 */
	private final int plane;
	
	/**
	 * The door id.
	 */
	private final int doorId;
	
	/**
	 * The second door id.
	 */
	private final int secondDoorId;
	
	/**
	 * The wall id.
	 */
	private final int wallId;

	/**
	 * A second wall id, used for walls behind fireplaces in some house styles.
	 * Only used for the basic stone house style, who knows why. Same as wallId for other house styles.
	 */
	private final int secondWallId;
	
	/**
	 * The window style
	 */
	private final Decoration window;

	/**
	 * The 530 style this one is a copy of (itself for those): its template's hotspots, which the copy keeps.
	 */
	private final HousingStyle base; // academy: OSRS's later styles

	/**
	 * Checks if the player has the level.
	 * @param player the player.
	 * @return {@code True} if so.
	 */
	public boolean hasLevel(Player player) {
		return player.getSkills().getStaticLevel(Skills.CONSTRUCTION) >= levelRequirement;
	}

	/**
	 * Constructs a new {@code HousingStyle} {@code Object}
	 * @param level The level required.
	 * @param cost The cost of the style.
	 * @param regionId The region id for this style.
	 * @param plane The plane for this style.
	 * @param doorId The door object id used in this style.
	 * @param secondDoorId The second-door object id used in this style.
	 * @param wallId The wall object id used in this style.
	 * @param secondWallId The second-wall object id used in this style.
	 * @param window The window decoration used in this style.
	 */
	HousingStyle(int level, int cost, int regionId, int plane, int doorId, int secondDoorId, int wallId, int secondWallId, Decoration window) {
		this.levelRequirement = level;
		this.cost = cost;
		this.regionId = regionId;
		this.plane = plane;
		this.doorId = doorId;
		this.secondDoorId = secondDoorId;
		this.wallId = wallId;
		this.secondWallId = secondWallId;
		this.window = window;
		this.base = this; // academy
	}

	// academy: a later style, copied from [base]'s template
	HousingStyle(int level, int cost, int regionId, int plane, int doorId, int secondDoorId, int wallId, int secondWallId, Decoration window, HousingStyle base) {
		this.levelRequirement = level;
		this.cost = cost;
		this.regionId = regionId;
		this.plane = plane;
		this.doorId = doorId;
		this.secondDoorId = secondDoorId;
		this.wallId = wallId;
		this.secondWallId = secondWallId;
		this.window = window;
		this.base = base;
	}

	/**
	 * Constructs a new {@code HousingStyle} {@code Object} for housing styles that do not have a second wall id
	 * @param level The level required.
	 * @param cost The cost of the style.
	 * @param regionId The region id for this style.
	 * @param plane The plane for this style.
	 * @param doorId The door object id used in this style.
	 * @param secondDoorId The second-door object id used in this style.
	 * @param wallId The wall object id used in this style.
	 * @param window The window decoration used in this style.
	 */
	HousingStyle(int level, int cost, int regionId, int plane, int doorId, int secondDoorId, int wallId, Decoration window) {
		this.levelRequirement = level;
		this.cost = cost;
		this.regionId = regionId;
		this.plane = plane;
		this.doorId = doorId;
		this.secondDoorId = secondDoorId;
		this.wallId = wallId;
		this.secondWallId = wallId;
		this.window = window;
		this.base = this; // academy
	}

	/**
	 * Gets the level.
	 * @return the level
	 */
	public int getLevel() {
		return levelRequirement;
	}

	/**
	 * Gets the cost.
	 * @return the cost
	 */
	public int getCost() {
		return cost;
	}

	/**
	 * Gets the regionId.
	 * @return the regionId
	 */
	public int getRegionId() {
		return regionId;
	}

	/**
	 * Gets the plane.
	 * @return the plane
	 */
	public int getPlane() {
		return plane;
	}

	/**
	 * Gets the door used in this style.
	 * @return The door object id.
	 */
	public int getDoorId() {
		return doorId;
	}

	/**
	 * Gets the wall used in this style.
	 * @return The wall object id.
	 */
	public int getWallId() {
		return wallId;
	}

	/**
	 * Gets the second wall used in this style.
	 * @return The wall object id.
	 */
	public int getSecondWallId() {
		return secondWallId;
	}

	/**
	 * Gets the window id for this style of house
	 * @return The windows object id
	 */
	public Decoration getWindowStyle() {
		return window;
	}

	/**
	 * The index of this style's id in a per-style id list: the 530 base style's where the list stops at the 530 styles.
	 */
	public int indexIn(int[] ids) { // academy: OSRS's later styles
		return ordinal() < ids.length ? ordinal() : base.ordinal();
	}

	/**
	 * Gets the secondDoorId value.
	 * @return The secondDoorId.
	 */
	public int getSecondDoorId() {
		return secondDoorId;
	}
}
