package net.runelite.client.plugins.dungeoneering;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Test;

public class DungeonResourceTest
{
	private static final int THEMES = 5, OBJ_SHIFT = 1400;

	/** Every tier in every theme is the server's Resource: its loc through locs.txt and themes.txt, its product's item. */
	@Test
	public void resourcesAreTheWorlds() throws IOException
	{
		Map<Integer, Integer> ours = new HashMap<>();
		for (int[] row : rows("locs.txt"))
		{
			ours.put(row[0], row[1]);
		}
		Map<List<Integer>, Integer> twins = new HashMap<>();
		for (int[] row : rows("themes.txt"))
		{
			twins.put(List.of(row[0], row[1]), row[2]);
		}

		String source = new String(Files.readAllBytes(Paths.get("../server/src/main/content/minigame/dungeoneering/Resources.kt")));
		Matcher m = Pattern.compile("(?m)^    (ORE|TREE|TEXTILE|FISH)\\(Skills\\.\\w+, (\\d+), (\\d+), (\\d+),").matcher(source);
		List<String> seen = new ArrayList<>();
		while (m.find())
		{
			DungeonResource kind = DungeonResource.valueOf(m.group(1));
			seen.add(kind.name());
			int first = Integer.parseInt(m.group(2)), step = Integer.parseInt(m.group(3)), product = Integer.parseInt(m.group(4));
			for (int theme = 0; theme < THEMES; theme++)
			{
				for (int tier = 0; tier < DungeonResource.TIERS; tier++)
				{
					int frozen = first + step * tier;
					int loc = ours.get(twins.getOrDefault(List.of(frozen, theme), frozen));
					String which = kind + " tier " + tier + " theme " + theme;
					assertEquals(which, kind, DungeonResource.of(loc));
					assertEquals(which, product + 2 * tier + OBJ_SHIFT, DungeonResource.itemOf(loc));
					if (step == 2)
					{
						// mined out, felled or picked bare: no mark
						int spent = ours.get(twins.getOrDefault(List.of(frozen + 1, theme), frozen + 1));
						assertNull(which + " spent", DungeonResource.of(spent));
					}
				}
			}
		}
		assertEquals(DungeonResource.values().length, seen.size());
		assertNull(DungeonResource.of(ours.get(49922))); // a fished-out spot's water
		assertEquals(-1, DungeonResource.itemOf(ours.get(49922)));
	}

	private static List<int[]> rows(String file) throws IOException
	{
		List<int[]> rows = new ArrayList<>();
		for (String line : Files.readAllLines(Paths.get("../server/data/dungeoneering/" + file)))
		{
			if (!line.isBlank() && !line.startsWith("#"))
			{
				String[] parts = line.trim().split(" ");
				int[] row = new int[parts.length];
				for (int i = 0; i < row.length; i++)
				{
					row[i] = Integer.parseInt(parts[i]);
				}
				rows.add(row);
			}
		}
		assertTrue(file, !rows.isEmpty());
		return rows;
	}
}
