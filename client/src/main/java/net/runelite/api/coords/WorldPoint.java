package net.runelite.api.coords;

import lombok.Value;
import net.runelite.api.Client;
import net.runelite.api.Constants;

/**
 * academy: RuneLite's WorldPoint as it was before world views (one scene, no instance templates): a tile in the
 * world, with its region (64x64 tiles) helpers.
 */
@Value
public class WorldPoint
{
	int x;
	int y;
	int plane;

	public WorldPoint dx(int dx)
	{
		return new WorldPoint(x + dx, y, plane);
	}

	public WorldPoint dy(int dy)
	{
		return new WorldPoint(x, y + dy, plane);
	}

	public WorldPoint dz(int dz)
	{
		return new WorldPoint(x, y, plane + dz);
	}

	public static boolean isInScene(Client client, int x, int y)
	{
		int baseX = client.getBaseX(), baseY = client.getBaseY();
		return x >= baseX && x < baseX + Constants.SCENE_SIZE && y >= baseY && y < baseY + Constants.SCENE_SIZE;
	}

	public boolean isInScene(Client client)
	{
		return client.getPlane() == plane && isInScene(client, x, y);
	}

	public static WorldPoint fromLocal(Client client, LocalPoint local)
	{
		return fromLocal(client, local.getX(), local.getY(), client.getPlane());
	}

	public static WorldPoint fromLocal(Client client, int x, int y, int plane)
	{
		return new WorldPoint((x >>> 7) + client.getBaseX(), (y >>> 7) + client.getBaseY(), plane);
	}

	/** In an instance, the map tile this one is a copy of: a mark kept there is found again in the next copy. */
	public static WorldPoint fromLocalInstance(Client client, LocalPoint localPoint)
	{
		return client.sceneSource(fromLocal(client, localPoint));
	}

	public static WorldPoint fromScene(Client client, int x, int y, int plane)
	{
		return new WorldPoint(x + client.getBaseX(), y + client.getBaseY(), plane);
	}

	public int distanceTo(WorldPoint other)
	{
		if (other.plane != plane)
		{
			return Integer.MAX_VALUE;
		}
		return distanceTo2D(other);
	}

	public int distanceTo2D(WorldPoint other)
	{
		return Math.max(Math.abs(getX() - other.getX()), Math.abs(getY() - other.getY()));
	}

	public static WorldPoint fromRegion(int regionId, int regionX, int regionY, int plane)
	{
		return new WorldPoint(((regionId >>> 8) << 6) + regionX, ((regionId & 0xff) << 6) + regionY, plane);
	}

	public int getRegionID()
	{
		return ((x >> 6) << 8) | (y >> 6);
	}

	public int getRegionX()
	{
		return getRegionOffset(x);
	}

	public int getRegionY()
	{
		return getRegionOffset(y);
	}

	private static int getRegionOffset(final int position)
	{
		return position & (Constants.REGION_SIZE - 1);
	}
}
