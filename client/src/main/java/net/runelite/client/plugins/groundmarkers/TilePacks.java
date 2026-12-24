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
	// in the reference's own colours, which tell its steps apart
	static final List<ColorTileMarker> ZILYANA = List.of(
		at(2906, 5260, 0, "", 0xFFFF00),
		at(2899, 5258, 0, "", 0xFFFF00),
		at(2898, 5258, 0, "", 0xFFFF00),
		at(2894, 5258, 0, "", 0xFFFF00),
		at(2889, 5267, 0, "", 0xFFFF00),
		at(2889, 5268, 0, "", 0xFFFF00),
		at(2898, 5273, 0, "", 0xFFFF00),
		at(2899, 5273, 0, "", 0xFFFF00),
		at(2903, 5273, 0, "", 0xFFFF00),
		at(2904, 5273, 0, "", 0xFFFF00),
		at(2906, 5265, 0, "", 0xFFFF00),
		at(2906, 5264, 0, "", 0xFFFF00),
		at(2906, 5266, 0, "", 0xFF0000),
		at(2907, 5273, 0, "", 0xFF0000),
		at(2902, 5273, 0, "", 0xFF0000),
		at(2897, 5273, 0, "", 0xFF0000),
		at(2891, 5273, 0, "", 0xFFFF00),
		at(2889, 5271, 0, "", 0xFF0000),
		at(2889, 5266, 0, "", 0xFF0000),
		at(2889, 5258, 0, "", 0xFF0000),
		at(2900, 5258, 0, "", 0xFF0000),
		at(2906, 5261, 0, "", 0xFF0000),
		at(2897, 5259, 0, "", 0x0000FF),
		at(2906, 5258, 0, "", 0x00FFFF),
		at(2907, 5260, 0, "", 0x00FFFF),
		at(2907, 5259, 0, "", 0xFF00FF),
		at(2895, 5258, 0, "", 0xFF0000));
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

	// The Dagannoth Kings' way down with the prayer to use past each ladder, and Rex's safespots: the OSRS Wiki's
	// Module:Tile markers/Waterbirth Dungeon, without the shortcuts and safespots only OSRS has.
	static final List<ColorTileMarker> KINGS = List.of(
		at(2448, 10149, 0, "Go north-east"), at(2490, 10162, 0, "Drop rock"), at(2490, 10164, 0, "Stand"),
		at(2546, 10143, 0, "Down (Magic)"),
		at(1807, 4405, 3, "(Ranged)"), at(1834, 4390, 3, "(Ranged)"), at(1838, 4377, 3, "To Bardur (Ranged)"),
		at(1811, 4394, 2, "(Magic)"), at(1797, 4382, 2, "(Magic)"), at(1823, 4404, 2, "(Melee)"),
		at(1825, 4362, 2, "(Ranged)"), at(1864, 4387, 2, "(Ranged)"),
		at(1799, 4388, 1, "(Magic)"), at(1801, 4369, 1, "(Melee)"), at(1863, 4371, 1, "(Ranged)"),
		at(1864, 4407, 1, "Go east"), at(1890, 4407, 1, "(Melee)"),
		at(1911, 4367, 0, "Kings (Magic)"),
		at(2928, 4450, 0, "Rex"), at(2928, 4444, 0, "Rex"),
		at(2926, 4452, 0, "Rex safespot", 0x00FF00), at(2926, 4442, 0, "Rex safespot", 0x00FF00));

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
		return at(x, y, level, label, 0x61DCDC);
	}

	private static ColorTileMarker at(int x, int y, int level, String label, int rgb)
	{
		return new ColorTileMarker(new WorldPoint(x, y, level), new Color(rgb), label);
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
