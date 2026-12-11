package net.runelite.api;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** academy: RuneLite's EquipmentInventorySlot: the worn items container's (94) slots, the same in 530. */
@AllArgsConstructor
@Getter
public enum EquipmentInventorySlot
{
	HEAD(0),
	CAPE(1),
	AMULET(2),
	WEAPON(3),
	BODY(4),
	SHIELD(5),
	LEGS(7),
	GLOVES(9),
	BOOTS(10),
	RING(12),
	AMMO(13);

	private final int slotIdx;
}
