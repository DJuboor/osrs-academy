package net.runelite.api;

import net.runelite.api.coords.WorldPoint;

/** academy: the part of RuneLite's Tile the ground item events carry. */
public interface Tile
{
	WorldPoint getWorldLocation();

	ItemLayer getItemLayer();
}
