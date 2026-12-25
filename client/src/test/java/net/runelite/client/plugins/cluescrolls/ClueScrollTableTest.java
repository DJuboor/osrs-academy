package net.runelite.client.plugins.cluescrolls;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.api.Item;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.cluescrolls.clues.AnagramClue;
import net.runelite.client.plugins.cluescrolls.clues.ClueScroll;
import net.runelite.client.plugins.cluescrolls.clues.CoordinateClue;
import net.runelite.client.plugins.cluescrolls.clues.CrypticClue;
import net.runelite.client.plugins.cluescrolls.clues.EmoteClue;
import net.runelite.client.plugins.cluescrolls.clues.LocationClueScroll;
import net.runelite.client.plugins.cluescrolls.clues.MapClue;
import net.runelite.client.plugins.cluescrolls.clues.item.ItemRequirement;
import org.junit.Assume;
import org.junit.Test;

/**
 * The clue tables against the world's own clue data: the server's treasure trail plugins, read from the server's tree
 * beside this repo (skipped where there is none).
 */
public class ClueScrollTableTest
{
	private static final String TTRAIL = "server/src/main/content/clue/";

	@Test
	public void everyEmoteClueIsTheWorlds() throws IOException
	{
		String emote = null;
		int count = 0;
		for (String line : source("EmoteCluePlugin.kt").split("\n"))
		{
			Matcher set = Pattern.compile("^\\s*(?:var )?emote = Emotes\\.(\\w+)").matcher(line);
			if (set.find())
			{
				emote = set.group(1);
				continue;
			}
			Matcher m = Pattern.compile("EmoteCluePlugin\\(\"[^\"]+\", Items\\.\\w+_(\\d+), ClueLevel\\.(\\w+), (emote|Emotes\\.\\w+), (Emotes\\.(\\w+), )?(.*)$").matcher(line);
			if (!m.find())
			{
				continue;
			}
			count++;
			EmoteClue clue = EmoteClue.forItemId(Integer.parseInt(m.group(1)));
			assertNotNull(m.group(1), clue);
			String first = m.group(3).equals("emote") ? emote : m.group(3).substring("Emotes.".length());
			assertEquals(m.group(1), first, clue.getFirstEmote().name());
			assertEquals(m.group(1), m.group(5), clue.getSecondEmote() == null ? null : clue.getSecondEmote().name());
			assertEquals(m.group(1), m.group(2).equals("HARD"), clue.getEnemy() != null);

			String rest = m.group(6);
			List<int[]> groups = new ArrayList<>();
			if (!rest.startsWith("emptyArray"))
			{
				String equipment = rest.substring(0, rest.indexOf("), \"") + 1);
				Matcher g = Pattern.compile("intArrayOf\\(([^)]*)\\)|WILDY_CAPES").matcher(equipment);
				while (g.find())
				{
					if (g.group(1) != null && g.group(1).contains("EquipmentSlot"))
					{
						continue; // the empty slots, the last requirement
					}
					groups.add(g.group(1) == null ? new int[]{4315, 4413} : ids(g.group(1)));
				}
			}
			int requirements = groups.size() + (rest.contains("EquipmentSlot.") ? 1 : 0);
			assertEquals(m.group(1), requirements, clue.getItemRequirements().length);
			for (int i = 0; i < groups.size(); i++)
			{
				for (int id : groups.get(i))
				{
					assertTrue(m.group(1) + " needs " + id, clue.getItemRequirements()[i].fulfilledBy(id));
				}
			}

			assertTrue(m.group(1) + " is done where the world looks", inside(clue.getLocation(), rest));
		}
		assertEquals(count, EmoteClue.CLUES.size());
	}

	@Test
	public void everyCoordinateClueDigsWhereTheWorldDoes() throws IOException
	{
		Matcher m = Pattern.compile("^\\s*register\\(new CoordinateCluePlugin\\(\"[^\"]+\", (\\d+), ClueLevel\\.(\\w+), new Location\\((\\d+), (\\d+), (\\d+)\\), \"([^\"]*)\"\\)\\);", Pattern.MULTILINE)
			.matcher(source("CoordinateCluePlugin.java"));
		int count = 0;
		while (m.find())
		{
			count++;
			CoordinateClue clue = CoordinateClue.forItemId(Integer.parseInt(m.group(1)));
			assertNotNull(m.group(1), clue);
			assertEquals(m.group(1), point(m.group(3), m.group(4), m.group(5)), clue.getLocation());
			assertEquals(m.group(1), m.group(6).replace("<br>", " "), clue.getText());
			assertEquals(m.group(1), m.group(2).equals("HARD"), clue.getEnemy() != null);
			assertTrue(clue.isRequiresSpade());
		}
		assertEquals(count, CoordinateClue.CLUES.size());
	}

	@Test
	public void everyMapClueIsDugOrSearchedWhereTheWorldDoes() throws IOException
	{
		Matcher m = Pattern.compile("MapCluePlugin\\(\"[^\"]+\", Items\\.\\w+_(\\d+), ClueLevel\\.\\w+, Components\\.\\w+_(\\d+), Location\\.create\\((\\d+), (\\d+), (\\d+)\\)(?:, (\\d+))?")
			.matcher(source("MapCluePlugin.kt"));
		int count = 0;
		while (m.find())
		{
			count++;
			MapClue clue = MapClue.forItemId(Integer.parseInt(m.group(1)));
			assertNotNull(m.group(1), clue);
			assertEquals(Integer.parseInt(m.group(2)), clue.getInterfaceId());
			assertEquals(m.group(1), point(m.group(3), m.group(4), m.group(5)), clue.getLocation());
			assertEquals(m.group(1), m.group(6) == null ? -1 : Integer.parseInt(m.group(6)), clue.getObjectId());
			assertEquals(m.group(6) == null, clue.isRequiresSpade());
		}
		assertEquals(count, MapClue.CLUES.size());
	}

	@Test
	public void everySearchClueIsAtTheWorldsSpot() throws IOException
	{
		Matcher m = Pattern.compile("^\\s*Clue\\((\\d+), ClueLevel\\.\\w+, \"((?:[^\"\\\\]|\\\\.)*)\", Location\\.create\\((\\d+), (\\d+), (\\d+)\\)(.*)\\),", Pattern.MULTILINE)
			.matcher(source("SearchClues.kt"));
		int count = 0;
		while (m.find())
		{
			count++;
			CrypticClue clue = CrypticClue.forItemId(Integer.parseInt(m.group(1)));
			assertNotNull(m.group(1), clue);
			assertEquals(m.group(1), m.group(2).replace("\\\"", "\""), clue.getText());
			assertEquals(m.group(1), point(m.group(3), m.group(4), m.group(5)), clue.getLocation());
			assertEquals(m.group(1), m.group(6).contains("dig = true"), clue.isRequiresSpade());
			assertEquals(m.group(1), clue.isRequiresSpade(), clue.getObjectId() == -1);
			Matcher key = Pattern.compile("keyFrom = \"([^\"]+)\"").matcher(m.group(6));
			assertEquals(m.group(1), key.find() ? key.group(1).toLowerCase() : null, clue.getNpc() == null ? null : clue.getNpc().toLowerCase());
		}
		assertEquals(count, CrypticClue.CLUES.stream().filter(c -> c.getNpc() == null || c.getObjectId() != -1).count());
	}

	@Test
	public void everyTalkClueNamesTheWorldsPersonAndAnswer() throws IOException
	{
		String text = source("TextClues.kt");
		Matcher scrolls = Pattern.compile("CHALLENGE_SCROLLS = intArrayOf\\(([^)]*)\\)").matcher(text);
		assertTrue(scrolls.find());
		int[] challenges = ids(scrolls.group(1));
		Matcher m = Pattern.compile("^\\s*Clue\\((\\d+), ClueLevel\\.\\w+, Kind\\.(\\w+), \"((?:[^\"\\\\]|\\\\.)*)\", \"([^\"]*)\", intArrayOf\\(\\d+\\), ZoneBorders\\(([^)]*)\\)(.*)", Pattern.MULTILINE)
			.matcher(text);
		int anagrams = 0;
		int others = 0;
		int questions = 0;
		while (m.find())
		{
			int id = Integer.parseInt(m.group(1));
			ClueScroll found;
			if (m.group(2).equals("ANAGRAM"))
			{
				anagrams++;
				AnagramClue clue = AnagramClue.forItemId(id);
				assertNotNull(m.group(1), clue);
				found = clue;
				assertEquals(m.group(1), m.group(3), clue.getText());
				assertEquals(m.group(1), m.group(4).toLowerCase(), clue.getNpc().toLowerCase());
				Matcher question = Pattern.compile("\", intArrayOf\\(([^)]*)\\)").matcher(m.group(6));
				boolean asks = question.find();
				assertEquals(m.group(1), asks ? question.group(1) : null, clue.getAnswer());
				assertEquals(m.group(1), asks ? challenges[questions++] : -1, clue.getChallengeId());
			}
			else
			{
				others++;
				CrypticClue clue = CrypticClue.forItemId(id);
				assertNotNull(m.group(1), clue);
				found = clue;
				assertEquals(m.group(1), m.group(3).replace("\\\"", "\""), clue.getText());
				assertEquals(m.group(1), m.group(4).toLowerCase(), clue.getNpc().toLowerCase());
				assertEquals(-1, clue.getObjectId());
			}
			WorldPoint at = ((LocationClueScroll) found).getLocation(null);
			int[] zone = ids(m.group(5));
			assertTrue(m.group(1), at.getX() >= zone[0] && at.getY() >= zone[1] && at.getX() <= zone[2] && at.getY() <= zone[3]);
		}
		assertEquals(anagrams, AnagramClue.CLUES.size());
		assertEquals(others, CrypticClue.CLUES.stream().filter(c -> c.getNpc() != null && c.getObjectId() == -1).count());
	}

	@Test
	public void aClueIsFoundByItsItemAndOnlyOnce()
	{
		assertTrue(ClueScrollPlugin.findClueScroll(2677) instanceof EmoteClue);
		assertTrue(ClueScrollPlugin.findClueScroll(2807) instanceof CoordinateClue);
		assertTrue(ClueScrollPlugin.findClueScroll(2743) instanceof MapClue);
		assertTrue(ClueScrollPlugin.findClueScroll(7236) instanceof CrypticClue);
		assertTrue(ClueScrollPlugin.findClueScroll(3542) instanceof AnagramClue);
		assertSame(ClueScrollPlugin.findClueScroll(3550), ClueScrollPlugin.findClueScroll(2842)); // Caroline's challenge scroll
		assertNull(ClueScrollPlugin.findClueScroll(995));
		List<Integer> ids = new ArrayList<>();
		EmoteClue.CLUES.forEach(c -> ids.add(c.getItemId()));
		CoordinateClue.CLUES.forEach(c -> ids.add(c.getItemId()));
		MapClue.CLUES.forEach(c -> ids.add(c.getItemId()));
		AnagramClue.CLUES.forEach(c -> ids.add(c.getItemId()));
		AnagramClue.CLUES.stream().filter(c -> c.getChallengeId() != -1).forEach(c -> ids.add(c.getChallengeId()));
		CrypticClue.CLUES.forEach(c -> ids.add(c.getItemId()));
		assertEquals(ids.size(), ids.stream().distinct().count());
	}

	@Test
	public void emptySlotsAreTheWornItemsSlots()
	{
		EmoteClue games = EmoteClue.forItemId(2685); // "Have nothing equipped at all"
		ItemRequirement nothing = games.getItemRequirements()[0];
		Item[] bare = new Item[14];
		for (int i = 0; i < bare.length; i++)
		{
			bare[i] = new Item(-1, 0);
		}
		assertTrue(nothing.fulfilledBy(bare));
		bare[7] = new Item(1075, 1); // legs
		assertTrue(!nothing.fulfilledBy(bare));
	}

	private static boolean inside(WorldPoint p, String rest)
	{
		Matcher b = Pattern.compile("ZoneBorders\\(([^)]*)\\)").matcher(rest);
		while (b.find())
		{
			int[] v = ids(b.group(1));
			int plane = v.length > 4 ? v[4] : 0;
			if (p.getX() >= Math.min(v[0], v[2]) && p.getX() <= Math.max(v[0], v[2])
				&& p.getY() >= Math.min(v[1], v[3]) && p.getY() <= Math.max(v[1], v[3]) && p.getPlane() == plane)
			{
				return true;
			}
		}
		return false;
	}

	private static int[] ids(String list)
	{
		String[] parts = list.split(",");
		int[] ids = new int[parts.length];
		for (int i = 0; i < parts.length; i++)
		{
			String t = parts[i].trim();
			ids[i] = Integer.parseInt(t.substring(t.lastIndexOf('_') + 1));
		}
		return ids;
	}

	private static WorldPoint point(String x, String y, String z)
	{
		return new WorldPoint(Integer.parseInt(x), Integer.parseInt(y), Integer.parseInt(z));
	}

	/** A treasure trail source of the server's tree found up from here. */
	private static String source(String file) throws IOException
	{
		for (Path dir = Paths.get("").toAbsolutePath(); dir != null; dir = dir.getParent())
		{
			Path p = dir.resolve(TTRAIL + file);
			if (Files.exists(p))
			{
				return new String(Files.readAllBytes(p));
			}
		}
		Assume.assumeTrue("no server tree above this one", false);
		return null;
	}
}
