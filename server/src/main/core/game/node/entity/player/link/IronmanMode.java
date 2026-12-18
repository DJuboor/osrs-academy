package core.game.node.entity.player.link;

/**
 * A type of iron man mode.
 * @author Vexia
 */
public enum IronmanMode {
	// saves hold the ordinal: a new mode goes last. The restrictions follow the rank, not the order.
	NONE(-1, 0), STANDARD(5, 1), HARDCORE(6, 2), ULTIMATE(7, 3),
	/** academy: Group Iron Man: Standard's rules, except between members of one group (content.system.groupironman). */
	GROUP(-1, 1);

	/**
	 * The icon id.
	 */
	private final int icon;

	/** How far the restrictions reach: a check for a mode refuses every mode of its rank or above. */
	private final int rank;

	/**
	 * Constructs a new {@code IronmanMode} {@code Object}
	 * @param icon the icon.
	 */
	private IronmanMode(int icon, int rank) {
		this.icon = icon;
		this.rank = rank;
	}

	public int getRank() {
		return rank;
	}

	/**
	 * Gets the icon.
	 * @return the icon
	 */
	public int getIcon() {
		return icon;
	}

}
