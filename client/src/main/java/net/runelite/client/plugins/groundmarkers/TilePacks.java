package net.runelite.client.plugins.groundmarkers;

import java.awt.Color;
import java.util.List;
import net.runelite.api.coords.WorldPoint;

/** Optional reference tiles. Only player markers are ever written to the profile. */
final class TilePacks
{
	// God Wars room markers from github.com/TrevorMDev/tile-packs (META-INF/Tile-Packs-LICENSE.txt).
	static final List<ColorTileMarker> GRAARDOR = List.of(
		at(2876, 5351, 2, ""),
		at(2864, 5351, 2, ""),
		at(2864, 5369, 2, ""),
		at(2876, 5366, 2, ""),
		at(2864, 5361, 2, ""),
		at(2876, 5358, 2, ""),
		at(2873, 5352, 2, "start"));
	static final List<ColorTileMarker> ZILYANA = List.of(
		at(2906, 5260, 0, ""),
		at(2899, 5258, 0, ""),
		at(2898, 5258, 0, ""),
		at(2894, 5258, 0, ""),
		at(2889, 5267, 0, ""),
		at(2889, 5268, 0, ""),
		at(2898, 5273, 0, ""),
		at(2899, 5273, 0, ""),
		at(2903, 5273, 0, ""),
		at(2904, 5273, 0, ""),
		at(2906, 5265, 0, ""),
		at(2906, 5264, 0, ""),
		at(2906, 5266, 0, ""),
		at(2907, 5273, 0, ""),
		at(2902, 5273, 0, ""),
		at(2897, 5273, 0, ""),
		at(2891, 5273, 0, ""),
		at(2889, 5271, 0, ""),
		at(2889, 5266, 0, ""),
		at(2889, 5258, 0, ""),
		at(2900, 5258, 0, ""),
		at(2906, 5261, 0, ""),
		at(2897, 5259, 0, ""),
		at(2906, 5258, 0, ""),
		at(2907, 5260, 0, ""),
		at(2907, 5259, 0, ""),
		at(2895, 5258, 0, ""));
	static final List<ColorTileMarker> KRIL = List.of(
		at(2920, 5329, 2, "1t / shoot / altar"),
		at(2933, 5329, 2, "A"),
		at(2936, 5329, 2, "Shoot / door"),
		at(2923, 5329, 2, "D"),
		at(2926, 5329, 2, "A"),
		at(2930, 5329, 2, "D"),
		at(2919, 5327, 2, "1st attack"),
		at(2920, 5319, 2, "2nd attack"),
		at(2926, 5321, 2, "3rd"),
		at(2933, 5326, 2, "4th"));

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
		return at(x, y, 0, label);
	}

	private static ColorTileMarker at(int x, int y, int level, String label)
	{
		return new ColorTileMarker(new WorldPoint(x, y, level), new Color(0x61DCDC), label);
	}

	static void add(List<ColorTileMarker> points, int region, List<ColorTileMarker> pack)
	{
		add(points, region, pack, List::of);
	}

	static void add(List<ColorTileMarker> points, int region, List<ColorTileMarker> pack,
		java.util.function.Function<WorldPoint, List<WorldPoint>> copies)
	{
		for (ColorTileMarker marker : pack)
		{
			if (marker.getWorldPoint().getRegionID() != region) continue;
			for (WorldPoint tile : copies.apply(marker.getWorldPoint()))
				if (points.stream().noneMatch(p -> tile.equals(p.getWorldPoint())))
					points.add(new ColorTileMarker(tile, marker.getColor(), marker.getLabel()));
		}
	}
}
