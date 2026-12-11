package net.runelite.api;

import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Shape;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

/** academy: an NPC, live (it reads the client's NPC as it is now, and keeps its last state once gone). */
public interface NPC extends Actor
{
	int getIndex();

	int getId();

	String getName();

	NPCComposition getComposition();

	/** As RuneLite's: the composition after a multi-NPC's transform (530's: the type it is now). */
	NPCComposition getTransformedComposition();

	WorldPoint getWorldLocation();

	/** Where it stands now, in local units (its centre). */
	LocalPoint getLocalLocation();

	/** Whether its health bar was showing when it was last seen: it was in a fight. */
	boolean isInCombat();

	/** Its health bar's fill, 0 to 255 (-1 with no bar showing). */
	int getHealthRatio();

	int getOrientation();

	int getLogicalHeight();

	/** The outline of its model as drawn this frame (software mode), or null. */
	Shape getConvexHull();

	Polygon getCanvasTilePoly();

	Point getCanvasTextLocation(Graphics2D graphics, String text, int zOffset);

	Point getMinimapLocation();
}
