package net.runelite.client.callback;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * academy: RuneLite's Hooks, its renderable draw listeners only. The scene asks before it adds a player, an NPC or
 * a projectile (rt4.AcademyRuneLite.shouldDraw), and before it draws a player's or an NPC's overheads (drawingUI); one
 * listener saying no hides it. RuneLite's Renderable has no counterpart here, so a listener is given the API's
 * Player, NPC or Projectile.
 */
public class Hooks
{
	@FunctionalInterface
	public interface RenderableDrawListener
	{
		boolean draw(Object renderable, boolean drawingUI);
	}

	private static final List<RenderableDrawListener> listeners = new CopyOnWriteArrayList<>();

	public void registerRenderableDrawListener(RenderableDrawListener listener)
	{
		listeners.add(listener);
	}

	public void unregisterRenderableDrawListener(RenderableDrawListener listener)
	{
		listeners.remove(listener);
	}

	/** Whether any listener is registered: the scene asks about nothing until one is. */
	public static boolean active()
	{
		return !listeners.isEmpty();
	}

	public static boolean draw(Object renderable, boolean drawingUI)
	{
		for (RenderableDrawListener listener : listeners)
		{
			if (!listener.draw(renderable, drawingUI))
			{
				return false;
			}
		}
		return true;
	}
}
