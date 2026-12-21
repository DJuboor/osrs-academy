package net.runelite.client.plugins.groundmarkers;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class TilePacksTest
{
	@Test public void privateMarkerOverridesOnlyItsOwnCopy()
	{
		var start = TilePacks.GRAARDOR.get(TilePacks.GRAARDOR.size() - 1);
		var tile = start.getWorldPoint();
		var own = tile.dx(64);
		var second = tile.dx(128);
		List<ColorTileMarker> points = new ArrayList<>();
		points.add(new ColorTileMarker(own, null, "Walk here"));
		TilePacks.add(points, tile.getRegionID(), List.of(start), ignored -> List.of(own, second));
		assertEquals(2, points.size());
		assertEquals("Walk here", points.get(0).getLabel());
		assertEquals("start", points.get(1).getLabel());
		assertEquals(second, points.get(1).getWorldPoint());
	}

	@Test public void publicGodWarsRoomBoundsAndFloors()
	{
		checkRoom(TilePacks.GRAARDOR, 2864, 5351, 2876, 5369, 2);
		checkRoom(TilePacks.ZILYANA, 2889, 5258, 2907, 5276, 0);
		checkRoom(TilePacks.KRIL, 2918, 5318, 2936, 5331, 2);
	}

	private void checkRoom(List<ColorTileMarker> pack, int x0, int y0, int x1, int y1, int plane)
	{
		assertFalse(pack.isEmpty());
		for (ColorTileMarker tile : pack)
		{
			var p = tile.getWorldPoint();
			assertTrue(p.getX() >= x0 && p.getX() <= x1 && p.getY() >= y0 && p.getY() <= y1);
			assertEquals(plane, p.getPlane());
		}
	}

	@Test public void onlyLocalPointsAreAddedAndPersonalLabelsWin()
	{
		List<ColorTileMarker> points = new ArrayList<>();
		ColorTileMarker first = TilePacks.BARROWS.get(0);
		int region = first.getWorldPoint().getRegionID();
		points.add(new ColorTileMarker(first.getWorldPoint(), null, "My route"));
		TilePacks.add(points, region, TilePacks.BARROWS);
		TilePacks.add(points, region, TilePacks.BARROWS);
		assertEquals("My route", points.get(0).getLabel());
		assertEquals(TilePacks.BARROWS.stream().filter(m -> m.getWorldPoint().getRegionID() == region).count(), points.size());
	}
}
