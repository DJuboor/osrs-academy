package net.runelite.client.ui.overlay.worldmap;

import java.awt.Rectangle;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class WorldMapOverlayTest
{
	/** Every pixel of the view that nothing covers is in exactly one area, and no covered one is in any. */
	@Test public void areasLeaveOutWhatCoversTheMap()
	{
		Rectangle map = new Rectangle(10, 10, 60, 40);
		List<Rectangle> covers = List.of(new Rectangle(50, 30, 30, 30), new Rectangle(20, 5, 15, 30), new Rectangle(100, 100, 5, 5));
		List<Rectangle> areas = WorldMapOverlay.without(map, covers);
		for (int x = 0; x < 90; x++)
		{
			for (int y = 0; y < 70; y++)
			{
				int px = x, py = y;
				boolean open = map.contains(x, y) && covers.stream().noneMatch(c -> c.contains(px, py));
				assertEquals(x + "," + y, open ? 1 : 0, areas.stream().filter(a -> a.contains(px, py)).count());
			}
		}
		assertEquals(List.of(map), WorldMapOverlay.without(map, List.of()));
	}
}
