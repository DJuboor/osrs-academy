package net.runelite.api;

import java.awt.Polygon;
import java.awt.Shape;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

/** academy: a loc in the scene (RuneLite's GameObject, WallObject, DecorativeObject and GroundObject in one). */
public interface TileObject
{
	/** Its base id (a multiloc's own, not what it shows as now). */
	int getId();

	int getPlane();

	/** Its centre, in local units. */
	LocalPoint getLocalLocation();

	WorldPoint getWorldLocation();

	Polygon getCanvasTilePoly();

	/** The outline of its model(s) as drawn this frame (software mode), or null. */
	Shape getConvexHull();

	/** Where it takes clicks: 530 picks by the model's bounds, so its hull. */
	default Shape getClickbox()
	{
		return getConvexHull();
	}
}
