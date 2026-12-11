package net.runelite.client.plugins.droptable;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;

public class DropTableTest {
	// the wiki's /api/page/Goblin?world=7, cut down: the 2009 article's own Drops section, then this world's
	private static final String PAGE = "{\"title\":\"Goblin\",\"sections\":["
		+ "{\"heading\":\"Drops\",\"level\":2,\"text\":\"Coins: 5, 9, 15\\n- Bronze spear(m)\"},"
		+ "{\"heading\":\"In this world\",\"level\":2,\"text\":\"\"},"
		+ "{\"heading\":\"Variants\",\"level\":3,\"text\":\"Variant | Level | Hitpoints | Attacks on sight | Spawns\\nGoblin | 2 | 5 | no | 20\"},"
		+ "{\"heading\":\"Drops\",\"level\":3,\"text\":\"Item | Quantity | Rate | Value each\\nBones | 1 | always | 75\\n"
		+ "Gold charm (drop) | 1 | 25/100 | 100\\n1 more\\nItem | Quantity | Rate | Value each\\nCoins | 1, 5, 9 | 1/128, 35/128 | 1\"}],"
		+ "\"world\":[{\"slug\":\"npc/goblin\",\"kind\":\"npc\",\"facts\":{\"level\":2},\"ids\":[\"100\",\"101\"],\"links\":[]},"
		+ "{\"slug\":\"npc/goblin-level-16\",\"kind\":\"npc\",\"facts\":{\"level\":16},\"ids\":[\"4410\"],\"links\":["
		+ "{\"rel\":\"drops\",\"to\":\"item/chefs-hat\",\"count\":\"1\",\"rate\":\"3/128\"},{\"rel\":\"sold_at\",\"to\":\"shop/x\"}]}]}";

	private static JsonObject page() {
		return JsonParser.parseString(PAGE).getAsJsonObject();
	}

	@Test
	public void thePagesOwnNpcHasThisWorldsTableBothHalves() {
		DropTable t = DropTable.parse(page(), 100);
		assertEquals("Goblin", t.getTitle());
		assertEquals(2, t.getLevel());
		assertTrue(t.isWorldRates());
		assertEquals(3, t.getDrops().size());
		assertEquals(new DropTable.Drop("Bones", "1", "always", "75"), t.getDrops().get(0));
		assertEquals(new DropTable.Drop("Coins", "1, 5, 9", "1/128, 35/128", "1"), t.getDrops().get(2));
		assertEquals(3, DropTable.parse(page(), -1).getDrops().size()); // searched by name
	}

	@Test
	public void aVariantWithItsOwnIdsHasItsDropLinksAtBaseRates() {
		DropTable t = DropTable.parse(page(), 4410);
		assertEquals(16, t.getLevel());
		assertFalse(t.isWorldRates());
		assertEquals(1, t.getDrops().size());
		assertEquals(new DropTable.Drop("Chefs hat", "1", "3/128", ""), t.getDrops().get(0));
	}

	@Test
	public void aPageWithNoNpcHasNoTable() {
		assertNull(DropTable.parse(JsonParser.parseString("{\"title\":\"Bones\",\"world\":[{\"kind\":\"item\"}]}").getAsJsonObject(), -1));
	}

	@Test
	public void namesMatchTheWikisSlugs() {
		assertEquals("chefs-hat", DropTable.slug("Chef's hat"));
		assertEquals("bronze-sq-shield", DropTable.slug("Bronze sq shield"));
		assertEquals("gold-charm-drop", DropTable.slug("Gold charm (drop)"));
	}
}
