package net.runelite.api;

import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

/** academy: a player, as much of RuneLite's Player as the ported plugins read. */
public interface Player extends Actor
{
	String getName();

	/** Its index in the world, the local player's too. */
	int getId();

	WorldPoint getWorldLocation();

	LocalPoint getLocalLocation();

	/** The animation it plays now, -1 for none. */
	int getAnimation();

	/** The spotanim on it now, -1 for none. */
	int getGraphic();

	/** academy: its model's height, for text above it. */
	int getLogicalHeight();

	java.awt.Polygon getCanvasTilePoly();

	Point getCanvasTextLocation(java.awt.Graphics2D graphics, String text, int zOffset);

	Point getMinimapLocation();

	/** On the local player's friends list (never the local player). */
	boolean isFriend();

	/** academy: on the local player's ignore list (RuneLite asks the ignore container). */
	boolean isIgnored();

	/** In the clan chat the local player is in (530's clan chat is OSRS's friends chat). */
	boolean isClanMember();

	/** Its team (Castle Wars, Stealing Creation, a team cape), 0 for none. */
	int getTeam();

	/** The skull over its head, -1 for none. */
	int getSkullIcon();

	/** academy: the prayer icon over its head (530's id), -1 for none. */
	int getOverheadIcon();
}
