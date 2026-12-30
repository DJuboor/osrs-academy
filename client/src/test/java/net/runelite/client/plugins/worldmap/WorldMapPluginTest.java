package net.runelite.client.plugins.worldmap;

import com.google.gson.Gson;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.worldmap.ArrowMapPoint;
import org.junit.Test;
import static org.junit.Assert.*;

public class WorldMapPluginTest
{
	private static final Set<String> KINDS = Set.of("altar", "course", "dungeon", "fairy", "farming", "fishing", "hunter",
		"minigame", "mining", "quest", "shortcut", "tele", "transport", "tree");

	/** Every place has a kind the plugin shows, a tooltip, and the pictures it names. */
	@Test public void everyPlaceCanBeShown() throws Exception
	{
		List<WorldMapPlugin.Place> places = WorldMapPlugin.places(new Gson());
		Set<String> codes = new HashSet<>(), kinds = new HashSet<>();
		for (WorldMapPlugin.Place p : places)
		{
			assertTrue(p.t, KINDS.contains(p.t));
			kinds.add(p.t);
			assertFalse(p.t + " " + p.x + "," + p.y, p.tip == null || p.tip.isEmpty());
			assertTrue(p.tip, p.z >= 0 && p.z < 4);
			if (p.t.equals("tele") || p.t.equals("altar"))
			{
				assertNotNull(p.icon, WorldMapPlugin.class.getResource(p.icon + ".png"));
			}
			if (p.t.equals("tele"))
			{
				assertTrue(p.book, Set.of("normal", "ancient", "lunar", "jewellery").contains(p.book));
			}
			if (p.t.equals("fairy"))
			{
				assertTrue(p.tip, p.tip.matches("[ABCD][IJKL][PQRS]|Zanaris") && codes.add(p.tip));
			}
			if (p.to != null)
			{
				assertEquals(p.tip, 3, p.to.length);
			}
		}
		assertEquals(KINDS, kinds);
	}

	/** Every quest knows its script in the quest list and its number there, one name each. */
	@Test public void everyQuestKnowsItsRow() throws Exception
	{
		Map<String, String> names = new HashMap<>();
		for (WorldMapPlugin.Place p : WorldMapPlugin.places(new Gson()))
		{
			if (p.t.equals("quest"))
			{
				assertTrue(p.tip, p.q != null && p.q.length == 2);
				assertTrue(p.tip, p.q[0] == 0 && p.q[1] == 0 || p.q[0] == 4 && p.q[1] >= 0 && p.q[1] < 18 || p.q[0] == 5 && p.q[1] >= 0 && p.q[1] < 135);
				String was = names.put(p.q[0] + "," + p.q[1], p.tip);
				assertTrue(p.tip + " and " + was, was == null || was.equals(p.tip));
			}
		}
		assertEquals(154, names.size());
	}

	/** Quest icons of the map's own that only said "Quest", or whose mark stood beside them: each has its quest on its tile. */
	@Test public void theMapsQuestIconsHaveTheirQuests() throws Exception
	{
		int[][] icons = {{2268, 3222, 0}, {2353, 3172, 0}, {2703, 3382, 0}, {3087, 3123, 0}, {3211, 3223, 0}, {3208, 3392, 0}, {3281, 2765, 0},
			{3667, 2981, 0}, {2337, 10346, 2}, {2408, 9815, 0}, {2510, 5181, 0}, {2736, 5364, 1}, {2827, 10065, 1}, {2843, 10058, 1}, {2824, 10168, 0},
			{2827, 10215, 0}, {3252, 9517, 2}, {3317, 9613, 0}, {3440, 9894, 0}, {3494, 9628, 0}, {3505, 9838, 0}};
		Set<WorldPoint> starts = new HashSet<>();
		for (WorldMapPlugin.Place p : WorldMapPlugin.places(new Gson()))
		{
			if (p.t.equals("quest"))
			{
				starts.add(p.at());
			}
		}
		for (int[] i : icons)
		{
			assertTrue(i[0] + "," + i[1], starts.contains(new WorldPoint(i[0], i[1], i[2])));
		}
	}

	/** Done only when every quest that starts there is; no mark while a state is not known. */
	@Test public void aSharedPlacesMark()
	{
		BufferedImage done = WorldMapPlugin.questIcon(2), open = WorldMapPlugin.questIcon(0), started = WorldMapPlugin.questIcon(1);
		assertNotSame(done, open);
		assertNotSame(done, started);
		assertSame(done, WorldMapPlugin.questIcon(2, 2));
		assertSame(open, WorldMapPlugin.questIcon(2, 0));
		assertSame(started, WorldMapPlugin.questIcon(2, 1));
		assertSame(WorldMapPlugin.BLANK_ICON, WorldMapPlugin.questIcon(2, -1));
		assertEquals("Holy Grail - Not Started", WorldMapPlugin.questTip("Holy Grail", 0));
		assertEquals("Holy Grail - Started", WorldMapPlugin.questTip("Holy Grail", 1));
		assertEquals("Holy Grail - Finished", WorldMapPlugin.questTip("Holy Grail", 2));
		assertEquals("Holy Grail", WorldMapPlugin.questTip("Holy Grail", -1));
	}

	/** The arrows at the view's edge turn clockwise from the east one, by 45 degrees. */
	@Test public void arrowsTurnClockwise()
	{
		BufferedImage east = dot(4, 2), northEast = dot(4, 0);
		BufferedImage[] arrows = ArrowMapPoint.arrows(east, northEast);
		int[][] at = {{4, 2}, {4, 4}, {2, 4}, {0, 4}, {0, 2}, {0, 0}, {2, 0}, {4, 0}};
		for (int i = 0; i < 8; i++)
		{
			assertEquals("arrow " + i, 0xffffffff, arrows[i].getRGB(at[i][0], at[i][1]));
		}
	}

	private static BufferedImage dot(int x, int y)
	{
		BufferedImage out = new BufferedImage(5, 5, BufferedImage.TYPE_INT_ARGB);
		out.setRGB(x, y, 0xffffffff);
		return out;
	}

	@Test public void aMarkerComesBackFromTheEdge()
	{
		BufferedImage pin = dot(1, 1), arrow = dot(2, 2);
		ArrowMapPoint p = new ArrowMapPoint(new WorldPoint(3200, 3200, 0), "Here", pin, null, new BufferedImage[] {arrow, arrow, arrow, arrow, arrow, arrow, arrow, arrow});
		p.onEdge(3);
		assertSame(arrow, p.getImage());
		p.onEdgeUnsnap();
		assertSame(pin, p.getImage());
	}
}
