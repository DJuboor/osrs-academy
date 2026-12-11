package net.runelite.api;

import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.geom.Rectangle2D;
import net.runelite.api.coords.LocalPoint;

/**
 * academy: the part of RuneLite's Perspective the ported plugins use, projecting with the client's own camera as
 * the scene was drawn (ClientAdapter keeps the frame's camera; 530's projection is OSRS's).
 */
public class Perspective
{
	public static final int LOCAL_COORD_BITS = 7;
	public static final int LOCAL_TILE_SIZE = 1 << LOCAL_COORD_BITS; // 128
	public static final int LOCAL_HALF_TILE_SIZE = LOCAL_TILE_SIZE / 2;
	public static final int SCENE_SIZE = Constants.SCENE_SIZE;
	/** Radians per unit of the client's angles (2048 a turn). */
	public static final double UNIT = Math.PI / 1024d;

	/** The client's projection of a scene point (local x, y; height z, down positive), or null behind the camera. */
	public interface Projector
	{
		Point project(int x, int y, int z);

		/** The minimap pixel of a local point, or null off the minimap. */
		Point toMinimap(int x, int y);

		/** Where a local point would be on the minimap however far it is (for arrows pointing off it). */
		Point toMinimapUnclamped(int x, int y);
	}

	public static Projector projector;

	public static int getTileHeight(Client client, LocalPoint point, int plane)
	{
		return client.getTileHeight(plane, point.getX(), point.getY());
	}

	public static Point localToCanvas(Client client, LocalPoint point, int plane)
	{
		return localToCanvas(client, point, plane, 0);
	}

	public static Point localToCanvas(Client client, LocalPoint point, int plane, int zOffset)
	{
		final int tileHeight = getTileHeight(client, point, plane);
		return localToCanvas(client, point.getX(), point.getY(), tileHeight - zOffset);
	}

	public static Point localToCanvas(Client client, int x, int y, int z)
	{
		if (projector == null || x < 128 || y < 128 || x > 13056 || y > 13056)
		{
			return null;
		}
		return projector.project(x, y, z);
	}

	public static Point localToMinimap(Client client, LocalPoint point)
	{
		return projector == null ? null : projector.toMinimap(point.getX(), point.getY());
	}

	public static Point localToMinimapUnclamped(Client client, int localX, int localY)
	{
		return projector == null ? null : projector.toMinimapUnclamped(localX, localY);
	}

	public static Point localToMinimap(Client client, LocalPoint point, int distance)
	{
		LocalPoint player = client.getLocalPlayer() == null ? null : client.getLocalPlayer().getLocalLocation();
		if (player == null || point.distanceTo(player) >= distance)
		{
			return null;
		}
		return localToMinimap(client, point);
	}

	public static Polygon getCanvasTilePoly(Client client, LocalPoint localLocation)
	{
		return getCanvasTileAreaPoly(client, localLocation, 1, 1, client.getPlane(), 0);
	}

	public static Polygon getCanvasTilePoly(Client client, LocalPoint localLocation, int zOffset)
	{
		return getCanvasTileAreaPoly(client, localLocation, 1, 1, client.getPlane(), zOffset);
	}

	public static Polygon getCanvasTileAreaPoly(Client client, LocalPoint localLocation, int size)
	{
		return getCanvasTileAreaPoly(client, localLocation, size, size, client.getPlane(), 0);
	}

	/** The outline of a sizeX x sizeY area around a point, each corner at the ground's height there. */
	public static Polygon getCanvasTileAreaPoly(Client client, LocalPoint localLocation, int sizeX, int sizeY, int plane, int zOffset)
	{
		final int swX = localLocation.getX() - (sizeX * LOCAL_TILE_SIZE / 2);
		final int swY = localLocation.getY() - (sizeY * LOCAL_TILE_SIZE / 2);
		final int neX = localLocation.getX() + (sizeX * LOCAL_TILE_SIZE / 2);
		final int neY = localLocation.getY() + (sizeY * LOCAL_TILE_SIZE / 2);

		Point p1 = corner(client, swX, swY, plane, zOffset);
		Point p2 = corner(client, neX, swY, plane, zOffset);
		Point p3 = corner(client, neX, neY, plane, zOffset);
		Point p4 = corner(client, swX, neY, plane, zOffset);
		if (p1 == null || p2 == null || p3 == null || p4 == null)
		{
			return null;
		}

		Polygon poly = new Polygon();
		poly.addPoint(p1.getX(), p1.getY());
		poly.addPoint(p2.getX(), p2.getY());
		poly.addPoint(p3.getX(), p3.getY());
		poly.addPoint(p4.getX(), p4.getY());
		return poly;
	}

	private static Point corner(Client client, int x, int y, int plane, int zOffset)
	{
		// the corner itself, as the scene draws it (a tile's far corners are the next tile's near ones)
		int sx = Math.min(Math.max(x, 0), (SCENE_SIZE << LOCAL_COORD_BITS) - 1);
		int sy = Math.min(Math.max(y, 0), (SCENE_SIZE << LOCAL_COORD_BITS) - 1);
		return localToCanvas(client, x, y, client.getTileHeight(plane, sx, sy) - zOffset);
	}

	public static Point getCanvasImageLocation(Client client, LocalPoint localLocation, java.awt.image.BufferedImage image, int zOffset)
	{
		Point p = localToCanvas(client, localLocation, client.getPlane(), zOffset);
		return p == null ? null : new Point(p.getX() - image.getWidth() / 2, p.getY() - image.getHeight() / 2);
	}

	public static Point getCanvasTextLocation(Client client, Graphics2D graphics, LocalPoint localLocation, String text, int zOffset)
	{
		if (text == null)
		{
			return null;
		}
		Point p = localToCanvas(client, localLocation, client.getPlane(), zOffset);
		if (p == null)
		{
			return null;
		}
		Rectangle2D bounds = graphics.getFontMetrics().getStringBounds(text, graphics);
		int xOffset = p.getX() - (int) (bounds.getWidth() / 2);
		return new Point(xOffset, p.getY());
	}
}
