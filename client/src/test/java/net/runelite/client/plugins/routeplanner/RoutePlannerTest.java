package net.runelite.client.plugins.routeplanner;

import java.util.List;
import net.runelite.api.coords.WorldPoint;
import org.junit.Test;
import static org.junit.Assert.*;

public class RoutePlannerTest
{
	private static RoutePlannerPlugin.Stop stop(String label)
	{
		RoutePlannerPlugin.Stop s = new RoutePlannerPlugin.Stop();
		s.label = label;
		return s;
	}

	/** A teleport, ten tiles east to a door, then ten north past it. */
	private static RoutePlannerPlugin.Route route()
	{
		RoutePlannerPlugin.Route r = new RoutePlannerPlugin.Route();
		r.dest = new int[] {3111, 3210, 0};
		r.path = List.of(new int[] {3100, 3200, 0, 1}, new int[] {3110, 3200, 0, 0}, new int[] {3111, 3200, 0, 1}, new int[] {3111, 3210, 0, 0});
		r.stops = List.of(stop("Varrock Teleport"), stop(null), stop("Open Door"), stop(null));
		return r;
	}

	@Test public void theLineIsEatenAsItIsWalked()
	{
		RoutePlannerPlugin.Route r = route();
		assertSame("before the teleport nothing is behind", r, RoutePlannerPlugin.ahead(r, new WorldPoint(3300, 3300, 0)));
		r = RoutePlannerPlugin.ahead(r, new WorldPoint(3104, 3200, 0));
		assertArrayEquals(new int[] {3104, 3200, 0, 1}, r.path.get(0));
		assertEquals(4, r.path.size());
		assertNull(r.stops.get(0).label);
		assertEquals("the teleport is taken, the door is next", "Open Door", r.stops.get(1).label);
		r = RoutePlannerPlugin.ahead(r, new WorldPoint(3111, 3203, 0));
		assertEquals(2, r.path.size());
		assertEquals("past the door only the end is left", 1, r.stops.size());
		assertNull(RoutePlannerPlugin.ahead(r, new WorldPoint(3111, 3208, 0)));
	}

	/** Forty east, forty north: one who cuts the corner is drawn a line on, not one back to the corner. */
	@Test public void aCutCornerIsBehind()
	{
		RoutePlannerPlugin.Route r = new RoutePlannerPlugin.Route();
		r.dest = new int[] {3140, 3240, 0};
		r.path = List.of(new int[] {3100, 3200, 0, 1}, new int[] {3140, 3200, 0, 0}, new int[] {3140, 3240, 0, 0});
		r.stops = List.of(stop(null));
		for (int[] at : new int[][] {{3110, 3200}, {3130, 3201}, {3136, 3203}})
		{
			r = RoutePlannerPlugin.ahead(r, new WorldPoint(at[0], at[1], 0));
			assertEquals("the corner is ahead at " + at[0], 3, r.path.size());
		}
		r = RoutePlannerPlugin.ahead(r, new WorldPoint(3138, 3206, 0));
		assertEquals(2, r.path.size());
		assertArrayEquals(new int[] {3140, 3240, 0, 0}, r.path.get(1));
	}

	@Test public void anotherFloorIsNotOnTheLine()
	{
		RoutePlannerPlugin.Route r = route();
		assertSame(r, RoutePlannerPlugin.ahead(r, new WorldPoint(3104, 3200, 1)));
	}
}
