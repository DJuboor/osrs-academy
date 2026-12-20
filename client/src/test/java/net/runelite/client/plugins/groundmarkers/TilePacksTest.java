package net.runelite.client.plugins.groundmarkers;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class TilePacksTest
{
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
