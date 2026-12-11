package net.runelite.api;

import net.runelite.api.coords.WorldPoint;

/** academy: a tile's ground items, as RuneLite's: where they are and how high they stand (on a table, say). */
public interface ItemLayer
{
	WorldPoint getWorldLocation();

	int getHeight();
}
