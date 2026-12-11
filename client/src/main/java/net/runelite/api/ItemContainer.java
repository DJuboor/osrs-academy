package net.runelite.api;

/** academy: one of the client's item containers (530's Inv: 93 the inventory, 94 worn), as much of RuneLite's as the ported plugins read. */
public interface ItemContainer
{
	int getId();

	/** The items held, by slot (an empty slot's id is -1). */
	Item[] getItems();
}
