package net.runelite.client.plugins.skillingtask;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.Test;

/** The client's skilling tasks against the server's: the varp holds a target's ordinal, and a need's place in its list. */
public class SkillingTargetTest
{
	private static final String SKILL = "../server/src/main/content/skill/";

	@Test
	public void targetsAreTheWorldsInItsOrder() throws IOException
	{
		List<String> world = find(read("SkillingTargets.kt"), "(?m)^    ([A-Z_]+)\\(Kind\\.");
		assertEquals(world, Arrays.stream(SkillingTarget.values()).map(Enum::name).collect(Collectors.toList()));
		assertEquals(SkillingTarget.COPPER_ORE, SkillingTarget.of(1));
		assertNull(SkillingTarget.of(0));
		assertNull(SkillingTarget.of(world.size() + 1));
	}

	@Test
	public void placesAndNeedsAreTheWorldsTips() throws IOException
	{
		String guide = read("SkillingGuide.kt");
		Matcher m = Pattern.compile("Target\\.([A-Z_]+) to Entry\\(\"([^\"]*)\"([^)]*)\\)").matcher(guide);
		int entries = 0;
		while (m.find())
		{
			SkillingTarget ours = SkillingTarget.valueOf(m.group(1));
			assertEquals(m.group(1), m.group(2), ours.getWhere());
			assertEquals(m.group(1), find(m.group(3), "Need\\.([A-Z_]+)"), ours.getNeeds().stream().map(Enum::name).collect(Collectors.toList()));
			assertTrue("the varp has room for four on the belt", ours.getNeeds().size() <= 4);
			entries++;
		}
		assertEquals(SkillingTarget.values().length, entries);

		List<String> world = new ArrayList<>();
		m = Pattern.compile("(?m)^    ([A-Z_]+)\\(\"([^\"]*)\", \"[^\"]*\"((?:, \"[^\"]*\")*)\\)").matcher(guide);
		while (m.find())
		{
			world.add(m.group(1) + " " + m.group(2) + " " + find(m.group(3), "\"([^\"]*)\""));
		}
		assertEquals(world, Arrays.stream(Need.values()).map(n -> n.name() + " " + n.getLabel() + " " + Arrays.asList(n.getNames())).collect(Collectors.toList()));
	}

	@Test
	public void rocksAndTreesAreTheWorlds() throws IOException
	{
		for (String id : find(read("mining/MiningNode.java"), "(?m)^\\s+IRON_ORE_\\d+\\(\\s*(\\d+)"))
		{
			assertTrue(id, SkillingSpots.objects(SkillingTarget.IRON_ORE).contains(Integer.parseInt(id)));
		}
		for (String id : find(read("woodcutting/WoodcuttingNode.java"), "(?m)^\\s+YEW\\w*\\(\\s*(\\d+)"))
		{
			assertTrue(id, SkillingSpots.objects(SkillingTarget.YEW_LOGS).contains(Integer.parseInt(id)));
		}
		assertTrue(SkillingSpots.npcs(SkillingTarget.HEROES).contains(21));
		assertTrue(SkillingSpots.npcs(SkillingTarget.POTATOES).isEmpty());
		assertTrue(SkillingSpots.objects(null).isEmpty());
	}

	@Test
	public void aNeedIsMetByWhatIsCarriedOrOnTheBelt()
	{
		assertTrue(Need.PICKAXE.takes("Rune pickaxe"));
		assertTrue(Need.AXE.takes("Bronze axe"));
		assertFalse("not a battleaxe or pickaxe", Need.AXE.takes("Rune battleaxe") || Need.AXE.takes("Rune pickaxe"));
		assertFalse(Need.ROD.takes("Fly fishing rod"));
		assertTrue(SkillingSlayerPlugin.has(Need.PICKAXE, 0, 1, Set.of()));
		assertTrue(SkillingSlayerPlugin.has(Need.BAIT, 1, 1, Set.of("Fishing bait")));
		assertFalse(SkillingSlayerPlugin.has(Need.BAIT, 1, 1, Set.of("Bones")));
	}

	private static List<String> find(String text, String pattern)
	{
		List<String> found = new ArrayList<>();
		Matcher m = Pattern.compile(pattern).matcher(text);
		while (m.find())
		{
			found.add(m.group(1));
		}
		return found;
	}

	private static String read(String path) throws IOException
	{
		return new String(Files.readAllBytes(Paths.get(SKILL + path)));
	}
}
