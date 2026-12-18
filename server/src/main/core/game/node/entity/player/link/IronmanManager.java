package core.game.node.entity.player.link;

import core.game.node.entity.player.Player;


import java.nio.ByteBuffer;

/**
 * Manages the iron man mode of an account.
 * @author Vexia
 * 
 */
public class IronmanManager {

	/**
	 * The player instance.
	 */
	private final Player player;

	/**
	 * The iron man mode.
	 */
	private IronmanMode mode = IronmanMode.NONE;

	/**
	 * The saved attribute that marks an account which gave up its Iron Man status.
	 */
	public static final String REMOVED = "/save:ironman:removed";

	/**
	 * Constructs a new {@code IronmanManager} {@code Object}
	 * @param player the player.
	 */
	public IronmanManager(Player player) {
		this.player = player;
	}

	/**
	 * Checks the restriction.
	 * @return {@code True} if so.
	 */
	public boolean checkRestriction() {
		return checkRestriction(IronmanMode.STANDARD);
	}

	/**
	 * Checks the restriction.
	 * @return {@code True} if so.
	 */
	public boolean checkRestriction(IronmanMode mode) {
		if (isIronman() && effectiveMode().getRank() >= mode.getRank()) {
			player.sendMessage("You can't do that as an Ironman.");
			return true;
		}
		return false;
	}

	/**
	 * academy: Standard's restriction on something between this account and {@code other} (a trade, a drop, assist):
	 * none between two Group Iron Men of one group.
	 * @return {@code True} if restricted.
	 */
	public boolean checkRestriction(Player other) {
		return !inGroupWith(other) && checkRestriction();
	}

	/** academy: whether this account and {@code other} are Group Iron Men of one group. */
	public boolean inGroupWith(Player other) {
		return content.system.groupironman.GroupIronman.same(player, other);
	}

	/**
	 * Checks if the player is an ironman.
	 * @return {@code True} if one.
	 */
	public boolean isIronman() {
		return effectiveMode() != IronmanMode.NONE;
	}

	/** academy: the mode the rules apply: on the Questing world every account is at least a standard ironman (no trade, no GE). */
	private IronmanMode effectiveMode() {
		return mode == IronmanMode.NONE && content.minigame.questing.QuestingRules.ironman() ? IronmanMode.STANDARD : mode;
	}

	/**
	 * Gets the player.
	 * @return the player
	 */
	public Player getPlayer() {
		return player;
	}

	/**
	 * Gets the mode.
	 * @return the mode
	 */
	public IronmanMode getMode() {
		return mode;
	}

	/**
	 * Sets the mode; an account that gave its status up never takes one again.
	 * @param mode the mode to set.
	 */
	public void setMode(IronmanMode mode) {
		if (mode != IronmanMode.NONE && isRemoved()) {
			return;
		}
		this.mode = mode;
		player.updateAppearance(); // academy: the name icon shows the mode (platform.bots.NameIcon)
	}

	/**
	 * Whether this account gave up its Iron Man status, which is for good (as in OSRS).
	 */
	public boolean isRemoved() {
		return player.getAttribute(REMOVED, false);
	}

	/**
	 * Whether this account may step down to {@code to}: Ultimate or Hardcore to Standard, any mode to none; never up.
	 */
	public boolean canStepDownTo(IronmanMode to) {
		if (mode == IronmanMode.GROUP) {
			return false; // a group's member stays one
		}
		if (to == IronmanMode.NONE) {
			return isIronman();
		}
		return to == IronmanMode.STANDARD && (mode == IronmanMode.HARDCORE || mode == IronmanMode.ULTIMATE);
	}

	/**
	 * Steps down to {@code to} if {@link #canStepDownTo} allows it; to none, for good. A Hardcore's permadeath goes with it.
	 */
	public boolean stepDown(IronmanMode to) {
		if (!canStepDownTo(to)) {
			return false;
		}
		player.removeAttribute("permadeath");
		if (to == IronmanMode.NONE) {
			player.setAttribute(REMOVED, true);
		}
		mode = to;
		return true;
	}

}
