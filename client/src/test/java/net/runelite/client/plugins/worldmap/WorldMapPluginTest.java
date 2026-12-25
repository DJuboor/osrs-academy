package net.runelite.client.plugins.worldmap;

import com.google.gson.Gson;
import java.awt.image.BufferedImage;
import java.util.HashSet;
import java.util.List;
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
