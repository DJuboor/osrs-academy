package core.game.node.item;

import core.game.node.entity.player.Player;
import core.game.world.GameWorld;
import core.game.world.map.Location;

/**
 * Represents a ground item.
 * @author Emperor
 */
public class GroundItem extends Item {

	/**
	 * The player who dropped this item.
	 */
	private Player dropper;

	private int dropperUid;

	/**
	 * The amount of ticks.
	 */
	private int ticks;

	/**
	 * The amount of ticks when to remove this item.
	 */
	private int decayTime;

	/**
	 * If the item should remain private.
	 */
	private boolean remainPrivate;

	/**
	 * If the ground item has been removed.
	 */
	private boolean removed;

	public boolean forceVisible;

	/** academy: a player's own things lie here (dropped, lost on a death, a party's), not the game's: picked up, they are no find (platform.live.EconomyWatch). */
	public boolean belongings;

	/**
	 * Constructs a new {@code GroundItem} {@code Object}.
	 * @param item The item
	 */
	public GroundItem(Item item) {
		this(item, null, null);
	}

	/**
	 * Constructs a new {@code GroundItem} {@code Object}.
	 * @param item The item.
	 * @param location The location.
	 */
	public GroundItem(Item item, Location location) {
		this(item, location, 200, null);
	}

	/**
	 * Constructs a new {@code GroundItem} {@code Object}.
	 * @param item The item.
	 * @param location The location.
	 * @param player The player who dropped this item.
	 */
	public GroundItem(Item item, Location location, Player player) {
		this(item, location, 200, player);
	}

	public GroundItem(Item item, Location location, int playerUid, int ticks) {
		this(item, location);
		this.dropper = core.game.world.repository.Repository.getPlayerByUid(playerUid); // academy: its owner, if in the world (an Ironman may not take another's)
		this.dropperUid = playerUid;
		this.decayTime = ticks;
	}

	/**
	 * Constructs a new {@code GroundItem} {@code Object}.
	 * @param item The item.
	 * @param location The location.
	 * @param player The player who dropped this item.
	 */
	public GroundItem(Item item, Location location, int decay, Player player) {
		super(item.getId(), item.getAmount(), item.getCharge());
		super.location = location;
		super.index = -1;
		super.interactPlugin.setDefault();
		this.dropper = player;
		this.dropperUid = player != null ? player.getDetails().getUid() : -1;
		this.ticks = GameWorld.getTicks();
		this.decayTime = ticks + platform.scaling.Scaling.waits(decay); // academy: a wait for a person, stretched on a fast tick (wait_scale)
	}

	/**
	 * Used to respawn the ground item.
	 */
	public void respawn() {

	}

	/**
	 * Checks if the ground item is private. academy: one that is nobody's is everyone's: private, no player could see it.
	 * @return {@code True} if so.
	 */
	public boolean isPrivate() {
		return isPrivateAt(GameWorld.getTicks());
	}

	private boolean isPrivateAt(int tick) {
		return !forceVisible && dropperUid != -1 && (remainPrivate || (decayTime - tick > platform.scaling.Scaling.waits(100))); // academy: wait_scale
	}

	/** academy: who is told of it: nobody yet (null), its owner alone (false) or all in view (true). */
	private Boolean published;

	/**
	 * academy: a tick has been drawn with it on the ground.
	 * @return {@code True} if it has been its owner's alone and is everyone's from the next tick on: the others are still to be told.
	 */
	boolean opens() {
		if (published == null) {
			published = !isPrivate();
		}
		if (published || isPrivateAt(GameWorld.getTicks() + 1)) {
			return false;
		}
		published = true;
		return true;
	}

	/** academy: whether everyone in view has been told of it, or is as it lands. */
	public boolean isPublished() {
		return published == null ? !isPrivate() : published;
	}

	/** academy: whether [p]'s client is to show it. */
	public boolean isShownTo(Player p) {
		return isPublished() || droppedBy(p);
	}

	@Override
	public boolean isActive() {
		return removed || GameWorld.getTicks() < decayTime;
	}

	/**
	 * Checks if this item was dropped by the player.
	 * @param p The player.
	 * @return {@code True} if so.
	 */
	public boolean droppedBy(Player p) {
		if (p.getDetails().getUid() == dropperUid) {
			dropper = p;
			return true;
		}
		return false;
	}

	/**
	 * Gets the dropper.
	 * @return The dropper.
	 */
	public Player getDropper() {
		return dropper;
	}

	/**
	 * Sets the dropper.
	 * @param player The player who dropped this item.
	 */
	public void setDropper(Player player) {
		this.dropper = player;
	}

	/**
	 * Gets the ticks.
	 * @return The ticks.
	 */
	public int getTicks() {
		return ticks;
	}

	/**
	 * Gets the decayTime.
	 * @return The decayTime.
	 */
	public int getDecayTime() {
		return decayTime;
	}

	/**
	 * Sets the decayTime.
	 * @param decayTime The decayTime to set.
	 */
	public void setDecayTime(int decayTime) {
		this.decayTime = GameWorld.getTicks() + decayTime;
	}

	/**
	 * Gets the autoSpawn.
	 * @return The autoSpawn.
	 */
	public boolean isAutoSpawn() {
		return false;
	}

	/**
	 * Gets the remainPrivate.
	 * @return The remainPrivate.
	 */
	public boolean isRemainPrivate() {
		return remainPrivate;
	}

	/**
	 * Sets the remainPrivate.
	 * @param remainPrivate The remainPrivate to set.
	 */
	public void setRemainPrivate(boolean remainPrivate) {
		this.remainPrivate = remainPrivate;
	}

	/**
	 * Gets the removed.
	 * @return The removed.
	 */
	public boolean isRemoved() {
		return removed;
	}

	/**
	 * Sets the removed.
	 * @param removed The removed to set.
	 */
	public void setRemoved(boolean removed) {
		this.removed = removed;
	}

	/**
	 * Gets the dropper uid.
	 */
	public int getDropperUid() {
		return dropperUid;
	}

	@Override
	public String toString() {
		return "GroundItem [dropper=" + (dropper != null ? dropper.getUsername() : dropper) + ", ticks=" + ticks + ", decayTime=" + decayTime + ", remainPrivate=" + remainPrivate + ", removed=" + removed + "]";
	}
}