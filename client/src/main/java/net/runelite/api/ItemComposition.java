package net.runelite.api;

/** academy: an item's definition (530's ObjType), as much of RuneLite's as the ported plugins read. */
public interface ItemComposition
{
	String getName();

	int getId();

	/** The note template id, -1 unless this is a noted item. */
	int getNote();

	/** The linked item: a note's real item, an item's note. */
	int getLinkedNoteId();

	/** The store price (530's cost). */
	int getPrice();

	/** High alchemy value: 60% of the store price, as RuneLite's. */
	int getHaPrice();

	boolean isGeTradeable();

	boolean isStackable();
}
