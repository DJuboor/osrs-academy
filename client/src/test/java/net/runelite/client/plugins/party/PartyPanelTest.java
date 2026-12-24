package net.runelite.client.plugins.party;

import com.google.gson.Gson;
import java.awt.Dimension;
import java.awt.image.BufferedImage;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import net.runelite.client.ui.overlay.components.LayoutableRenderableEntity;
import org.junit.Test;
import static org.junit.Assert.*;

public class PartyPanelTest
{
	private static List<PartyPanelPlugin.Member> group(int size)
	{
		List<String> all = new ArrayList<>();
		for (int i = 0; i < size; i++)
		{
			all.add("{\"name\":\"p" + i + "\",\"hp\":" + (99 - i) + ",\"maxHp\":99,\"prayer\":40,\"maxPrayer\":70,\"where\":\"floor\"}");
		}
		return PartyPanelPlugin.parse(new Gson(), new StringReader("{\"members\":[" + String.join(",", all) + "]}"));
	}

	private static PartyPanelPlugin.Member shown(LayoutableRenderableEntity line)
	{
		return ((PartyPanelOverlay.Box) line).member;
	}

	@Test public void theWorldsAnswerIsRead()
	{
		PartyPanelPlugin.Member m = group(2).get(1);
		assertEquals("p1 98/99 40/70", m.name + " " + m.hp + "/" + m.maxHp + " " + m.prayer + "/" + m.maxPrayer);
		assertEquals("other floor", PartyPanelOverlay.place(m));
		assertTrue(PartyPanelPlugin.parse(new Gson(), new StringReader("{\"members\":[]}")).isEmpty());
	}

	/** A few members keep their places and have a box each; a crowd is rows a third as tall, the most hurt first, the rest counted. */
	@Test public void aBigGroupIsRowsWithTheMostHurtFirst()
	{
		List<LayoutableRenderableEntity> few = PartyPanelOverlay.lines(group(3)), many = PartyPanelOverlay.lines(group(30));
		assertEquals("p0", shown(few.get(0)).name);
		assertEquals(PartyPanelOverlay.ROWS + 1, many.size());
		assertEquals("p29", shown(many.get(0)).name);
		java.awt.Graphics2D g = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB).createGraphics();
		Dimension box = few.get(0).render(g), row = many.get(0).render(g);
		assertTrue(row.height * 2 < box.height);
	}
}
