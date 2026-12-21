package net.runelite.client.plugins.itemprices;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import java.io.StringReader;
import java.util.Map;
import net.runelite.client.game.ItemManager;
import org.junit.Test;

public class ItemPricesTest {
	@Test
	public void parsesTheWorldsFullPriceList() {
		String json = "{\"world\":7,\"items\":[{\"id\":379,\"guide\":200,\"botBuy\":160,\"botSell\":250,\"highAlch\":72},"
			+ "{\"id\":1042,\"guide\":333300000,\"botBuy\":null,\"botSell\":null,\"highAlch\":500000}]}";
		Map<Integer, ItemManager.Price> prices = ItemManager.parsePrices(new Gson(), new StringReader(json));
		assertEquals(new ItemManager.Price(379, 200, 160, 250, 72), prices.get(379));
		assertNull("the bots don't trade a rare", prices.get(1042).getBotBuy());
		assertEquals(2, prices.size());
	}

	@Test
	public void tooltipShowsGuideBotsAndAlchemy() {
		assertEquals("GE: 200 gp</br>Bots: pay 160 / sell 250 gp</br>HA: 72 gp",
			ItemPricesPlugin.stackValueText(1, 200, 160, 250, 72, 0, true));
		assertEquals("GE: 2,000 gp (200 ea)</br>Bots: pay 1,600 gp (160 ea)</br>HA: 720 gp (72 ea)",
			ItemPricesPlugin.stackValueText(10, 200, 160, null, 72, 0, true));
		assertEquals("HA: 72 gp", ItemPricesPlugin.stackValueText(1, 0, null, null, 72, 0, true));
	}

	@Test
	public void examineAddsGuideAndHighAlchemy() {
		assertEquals("Price of <col=0000ff>Lobster</col>: GE guide <col=0000ff>200</col> gp, HA value <col=0000ff>72</col> gp",
			ItemPricesPlugin.examineText("Lobster", 1, 200, 72));
		assertEquals("Price of <col=0000ff>3 x Lobster</col>: GE guide <col=0000ff>600</col> gp (<col=0000ff>200</col> ea),"
			+ " HA value <col=0000ff>216</col> gp (<col=0000ff>72</col> ea)", ItemPricesPlugin.examineText("Lobster", 3, 200, 72));
		assertNull(ItemPricesPlugin.examineText("Bones", 1, 0, 0));
	}

	@Test
	public void onADungeonFloorHoverAndExamineSayWhatTheSmugglerPays() {
		assertEquals("Smuggler: 165 coins", ItemPricesPlugin.smugglerValueText(1, 165, true));
		assertEquals("Smuggler: 30 coins (3 ea)", ItemPricesPlugin.smugglerValueText(10, 3, true));
		assertNull("what he does not buy", ItemPricesPlugin.smugglerValueText(1, 0, true));
		assertEquals("Price of <col=0000ff>2 x Salve nettles</col>: the Smuggler pays <col=0000ff>6</col> coins (<col=0000ff>3</col> ea)",
			ItemPricesPlugin.smugglerText("Salve nettles", 2, 3));
		assertNull(ItemPricesPlugin.smugglerText("Banana", 1, 0));
	}

	@Test
	public void theExamineTextIsTheFirstLineThatIsNoDevDebugLine() {
		assertTrue(ItemPricesPlugin.debugLine("[ITEM] ID: 2353 Value: 125 Model: 2408"));
		assertTrue(ItemPricesPlugin.debugLine("------------------------"));
		assertFalse(ItemPricesPlugin.debugLine("It's a bar of steel."));
	}

	@Test
	public void bankTitleCarriesTheTotals() {
		assertEquals("The Bank of 2009Scape (GE: 1.23M bank, 30K inventory)", ItemPricesPlugin.bankTitle("The Bank of 2009Scape", 1_234_567, 30_000));
	}

	@Test
	public void anOlderWorldsBareGuideMapStillGivesGuidePrices()
	{
		java.util.Map<Integer, net.runelite.client.game.ItemManager.Price> prices =
			net.runelite.client.game.ItemManager.parsePrices(new com.google.gson.Gson(), new java.io.StringReader("{\"379\": 200, \"385\": 1100}"));
		org.junit.Assert.assertEquals(200, prices.get(379).getGuide());
		org.junit.Assert.assertEquals(1100, prices.get(385).getGuide());
	}
}
