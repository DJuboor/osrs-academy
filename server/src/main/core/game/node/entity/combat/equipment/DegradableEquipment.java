package core.game.node.entity.combat.equipment;

import core.game.node.entity.Entity;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;

/**
 * Handles equipment degrading.
 * @author Emperor
 */
public abstract class DegradableEquipment implements Plugin<Object> {

	/**
	 * The equipment lists.
	 */
	private static final List<DegradableEquipment>[] EQUIPMENT = new ArrayList[14];

	/**
	 * The equipment slot.
	 */
	private final int slot;

	/**
	 * The item ids.
	 */
	private final int[] itemIds;

	/**
	 * Constructs a new {@code DegradableEquipment} {@code Object}.
	 * @param slot The equipment slot.
	 * @param itemIds The item ids.
	 */
	public DegradableEquipment(int slot, int... itemIds) {
		this.slot = slot;
		this.itemIds = itemIds;
	}



	/**
	 * Gets the item to drop.
	 * @param itemId The item id.
	 * @return The dropped item.
	 */
	public static int getDropReplacement(int itemId) {
		for (int i = 0; i < EQUIPMENT.length; i++) {
			if (EQUIPMENT[i] == null) {
				continue;
			}
			for (DegradableEquipment e : EQUIPMENT[i]) {
				for (int id : e.itemIds) {
					if (id == itemId) {
						return e.getDropItem(id);
					}
				}
			}
		}
		return itemId;
	}

	/**
	 * Called when the player receives a hit.
	 * @param player The player.
	 * @param entity The combat entity.
	 * @param item The degrading equipment item.
	 */
	public abstract void degrade(Player player, Entity entity, Item item);

	/**
	 * Gets the item to drop when this equipment is getting dropped.
	 * @param itemId The drop item.
	 * @return The item to drop.
	 */
	public abstract int getDropItem(int itemId);

	@Override
	public DegradableEquipment newInstance(Object arg) {
		List<DegradableEquipment> equipment = EQUIPMENT[slot];
		if (equipment == null) {
			equipment = EQUIPMENT[slot] = new ArrayList<>(20);
		}
		equipment.add(this);
		return this;
	}

	@Override
	public Object fireEvent(String key, Object... args) {
		return null;
	}

	/**
	 * Gets the slot.
	 * @return The slot.
	 */
	public int getSlot() {
		return slot;
	}

	/**
	 * Gets the itemIds.
	 * @return The itemIds.
	 */
	public int[] getItemIds() {
		return itemIds;
	}

}