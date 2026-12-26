package net.runelite.client.plugins.emoteclueitems;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.runelite.client.plugins.cluescrolls.clues.item.ItemRequirement;
import net.runelite.client.plugins.emoteclueitems.data.EmoteClue;
import net.runelite.client.plugins.emoteclueitems.data.EmoteClueAssociations;
import net.runelite.client.plugins.emoteclueitems.data.EmoteClueDifficulty;
import net.runelite.client.plugins.emoteclueitems.data.EmoteClueItem;
import org.junit.Assume;
import org.junit.Test;

/** academy: every item the world's emote clues check for is marked with the clue's difficulty, and nothing else is. */
public class EmoteClueItemsTableTest
{
	@Test
	public void everyWornItemIsMarkedWithItsCluesDifficulties() throws IOException
	{
		Map<Integer, Set<String>> world = new TreeMap<>();
		int clues = 0;
		for (String line : source().split("\n"))
		{
			Matcher m = Pattern.compile("register\\(EmoteCluePlugin\\(\"[^\"]+\", Items\\.\\w+_\\d+, ClueLevel\\.(\\w+), (.*)$").matcher(line);
			if (!m.find())
			{
				continue;
			}
			clues++;
			String level = m.group(1).charAt(0) + m.group(1).substring(1).toLowerCase();
			String worn = m.group(2).substring(0, m.group(2).indexOf(", \""));
			Matcher item = Pattern.compile("Items\\.\\w+_(\\d+)\\b").matcher(worn);
			while (item.find())
			{
				world.computeIfAbsent(Integer.parseInt(item.group(1)), k -> new TreeSet<>()).add(level);
			}
			if (worn.contains("WILDY_CAPES"))
			{
				for (int cape = 4315; cape <= 4413; cape += 2)
				{
					world.computeIfAbsent(cape, k -> new TreeSet<>()).add(level);
				}
			}
		}
		assertEquals(clues, EmoteClue.CLUES.size());
		assertEquals(160, world.size());

		Map<Integer, Set<String>> plugin = new TreeMap<>();
		EmoteClueAssociations.ItemIdToEmoteClueItem.forEach((id, item) -> plugin.put(id, Arrays.stream(EmoteClueAssociations.EmoteClueItemToEmoteClues.get(item))
			.map(clue -> clue.getEmoteClueDifficulty().name()).collect(Collectors.toCollection(TreeSet::new))));
		assertEquals(world, plugin);
	}

	@Test
	public void everyClueAsksForWhatTheClueScrollPluginDoes()
	{
		Set<String> texts = new HashSet<>();
		for (EmoteClue clue : EmoteClue.CLUES)
		{
			assertTrue(clue.getText(), texts.add(clue.getText()));
			net.runelite.client.plugins.cluescrolls.clues.EmoteClue scroll = net.runelite.client.plugins.cluescrolls.clues.EmoteClue.CLUES.stream()
				.filter(c -> c.getText().equals(clue.getText())).findFirst().get();
			assertEquals(clue.getText(), scroll.getItemRequirements().length, clue.getItemRequirements().length);
			for (int i = 0; i < clue.getItemRequirements().length; i++)
			{
				ItemRequirement mine = clue.getItemRequirements()[i], theirs = scroll.getItemRequirements()[i];
				for (int id : EmoteClueAssociations.ItemIdToEmoteClueItem.keySet())
				{
					assertEquals(clue.getText() + " " + id, theirs.fulfilledBy(id), mine.fulfilledBy(id));
				}
			}
			assertEquals(clue.getText(), clue.getEmoteClueDifficulty() == EmoteClueDifficulty.Hard, clue.getEnemy() != null);
		}
	}

	@Test
	public void everyItemHasAPlaceInThePanel()
	{
		for (EmoteClueItem item : EmoteClueItem.values())
		{
			assertNotNull(item.name(), EmoteClueAssociations.EmoteClueItemToEmoteClues.get(item));
			assertTrue(item.name(), EmoteClueAssociations.EmoteClueItemParentToEmoteClues.containsKey(item)
				|| item.getParents().stream().anyMatch(EmoteClueAssociations.EmoteClueItemParentToEmoteClues::containsKey));
		}
	}

	private static String source() throws IOException
	{
		for (Path dir = Paths.get("").toAbsolutePath(); dir != null; dir = dir.getParent())
		{
			Path p = dir.resolve("server/src/main/content/clue/EmoteCluePlugin.kt");
			if (Files.exists(p))
			{
				return new String(Files.readAllBytes(p));
			}
		}
		Assume.assumeTrue("no server tree above this one", false);
		return null;
	}
}
