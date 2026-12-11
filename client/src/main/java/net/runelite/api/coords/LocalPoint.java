package net.runelite.api.coords;

import lombok.Value;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.Perspective;

/**
 * academy: RuneLite's LocalPoint as it was before world views: a point in the loaded scene, in local units (128 a
 * tile, the tile's centre at +64).
 */
@Value
public class LocalPoint
{
	int x;
	int y;

	public static LocalPoint fromWorld(Client client, WorldPoint world)
	{
		if (client.getPlane() != world.getPlane())
		{
			return null;
		}
		return fromWorld(client, world.getX(), world.getY());
	}

	public static LocalPoint fromWorld(Client client, int x, int y)
	{
		return fromScene(x - client.getBaseX(), y - client.getBaseY());
	}

	public static LocalPoint fromScene(int x, int y)
	{
		if (x < 0 || y < 0 || x >= Constants.SCENE_SIZE || y >= Constants.SCENE_SIZE)
		{
			return null;
		}
		return new LocalPoint((x << Perspective.LOCAL_COORD_BITS) + (1 << Perspective.LOCAL_COORD_BITS - 1),
			(y << Perspective.LOCAL_COORD_BITS) + (1 << Perspective.LOCAL_COORD_BITS - 1));
	}

	public LocalPoint plus(int dx, int dy)
	{
		return new LocalPoint(x + dx, y + dy);
	}

	public int distanceTo(LocalPoint other)
	{
		return (int) Math.hypot(getX() - other.getX(), getY() - other.getY());
	}

	public boolean isInScene()
	{
		return x >= 0 && x < Perspective.SCENE_SIZE << Perspective.LOCAL_COORD_BITS
			&& y >= 0 && y < Perspective.SCENE_SIZE << Perspective.LOCAL_COORD_BITS;
	}

	public int getSceneX()
	{
		return x >>> Perspective.LOCAL_COORD_BITS;
	}

	public int getSceneY()
	{
		return y >>> Perspective.LOCAL_COORD_BITS;
	}
}
