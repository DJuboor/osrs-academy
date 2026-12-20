package net.runelite.client.plugins.groundmarkers;

import java.awt.Color;
import java.util.List;
import net.runelite.api.coords.WorldPoint;

/** Optional reference tiles. Only player markers are ever written to the profile. */
final class TilePacks
{
	// BarrowsCrypt surface locations and MysteriousRuins.base in RunecraftingData.
	static final List<ColorTileMarker> BARROWS = List.of(
		at(3565, 3289, "Ahrim"), at(3575, 3298, "Dharok"), at(3577, 3283, "Guthan"),
		at(3565, 3276, "Karil"), at(3553, 3283, "Torag"), at(3557, 3298, "Verac"));
	static final List<ColorTileMarker> RUINS = List.of(
		at(2983, 3292, "Air"), at(2980, 3514, "Mind"), at(3183, 3163, "Water"),
		at(3304, 3475, "Earth"), at(3312, 3253, "Fire"), at(3051, 3443, "Body"),
		at(2406, 4375, "Cosmic"), at(2857, 3379, "Law"), at(2869, 3021, "Nature"),
		at(3058, 3589, "Chaos"), at(1862, 4639, "Death"), at(3561, 9779, "Blood"));

	private static ColorTileMarker at(int x, int y, String label)
	{
		return new ColorTileMarker(new WorldPoint(x, y, 0), new Color(0x61DCDC), label);
	}

	static void add(List<ColorTileMarker> points, int region, List<ColorTileMarker> pack)
	{
		for (ColorTileMarker marker : pack)
		{
			WorldPoint tile = marker.getWorldPoint();
			if (tile.getRegionID() == region && points.stream().noneMatch(p -> tile.equals(p.getWorldPoint())))
				points.add(marker);
		}
	}
}
