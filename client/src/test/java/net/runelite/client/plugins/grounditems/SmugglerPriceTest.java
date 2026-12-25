package net.runelite.client.plugins.grounditems;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import java.util.Map;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.grounditems.config.PriceDisplayMode;
import org.junit.Test;

/** On a Daemonheim floor an item shows its tier and what the Smuggler pays, as the world sends them; elsewhere the guide's and high alchemy's. */
public class SmugglerPriceTest
{
	private static final GroundItem STAFF = GroundItem.builder().id(18395).itemId(18395).name("Water staff").quantity(1).haPrice(330).build();

	@Test
	public void theWorldsListIsReadByItem()
	{
		Map<Integer, Integer> pays = ItemManager.parseSmuggler(new Gson(), new JsonParser().parse("{\"items\":[],\"smuggler\":{\"18395\":165}}"));
		assertEquals(Map.of(18395, 165), pays);
		assertEquals(Map.of(18395, 3), ItemManager.parseDungeonTiers(new Gson(), new JsonParser().parse("{\"items\":[],\"dungeonTiers\":{\"18395\":3}}")));
		assertTrue("a world that sends none", ItemManager.parseSmuggler(new Gson(), new JsonParser().parse("{\"items\":[]}")).isEmpty());
	}

	@Test
	public void aFloorsItemShowsItsTierAndWhatTheSmugglerPays()
	{
		assertEquals(" (T3: 165 coins)", GroundItemsOverlay.priceText(PriceDisplayMode.BOTH, STAFF, true, 165, 3));
		assertEquals("one with no tier", " (165 coins)", GroundItemsOverlay.priceText(PriceDisplayMode.HA, STAFF, true, 165, 0));
		assertEquals("what he does not buy", " (T3)", GroundItemsOverlay.priceText(PriceDisplayMode.BOTH, STAFF, true, 0, 3));
		assertEquals("", GroundItemsOverlay.priceText(PriceDisplayMode.BOTH, STAFF, true, 0, 0));
		assertEquals("", GroundItemsOverlay.priceText(PriceDisplayMode.OFF, STAFF, true, 165, 3));
		assertEquals(" (HA: 330 gp)", GroundItemsOverlay.priceText(PriceDisplayMode.BOTH, STAFF, false, 165, 0));
	}
}
