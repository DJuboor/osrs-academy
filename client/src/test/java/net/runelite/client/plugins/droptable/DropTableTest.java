package net.runelite.client.plugins.droptable;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.function.BooleanSupplier;
import net.runelite.client.callback.ClientThread;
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
		assertEquals(new DropTable.Drop("Bones", "1", "always", "75", -1), t.getDrops().get(0));
		assertEquals(new DropTable.Drop("Coins", "1, 5, 9", "1/128, 35/128", "1", -1), t.getDrops().get(2));
		assertEquals(3, DropTable.parse(page(), -1).getDrops().size()); // searched by name
	}

	@Test
	public void aVariantWithItsOwnIdsHasItsDropLinksAtBaseRates() {
		DropTable t = DropTable.parse(page(), 4410);
		assertEquals(16, t.getLevel());
		assertFalse(t.isWorldRates());
		assertEquals(1, t.getDrops().size());
		assertEquals(new DropTable.Drop("Chefs hat", "1", "3/128", "", -1), t.getDrops().get(0));
	}

	private static final String SHARED = "\"sharedDrops\":["
		+ "{\"table\":\"Easy clue scroll\",\"quantity\":\"1\",\"rate\":\"5/640\",\"item\":2677,\"any\":\"1/128\",\"drops\":[]},"
		+ "{\"table\":\"Rare drop table\",\"quantity\":\"1\",\"rate\":\"5/640\",\"any\":\"1/255\",\"ring\":\"1/128\",\"drops\":["
		+ "{\"item\":\"Coins\",\"id\":995,\"quantity\":\"3000\",\"value\":\"\u2014\",\"rate\":\"1/3,659\",\"ring\":\"1/1,835\"}]}],";

	@Test
	public void aMonstersSharedTablesComeWithTheirItemsAndTheRingOfWealth() {
		// the page's own monster and a variant each have their own
		for (int id : new int[]{100, 4410}) {
			String key = id == 100 ? "\"slug\":\"npc/goblin\"," : "\"slug\":\"npc/goblin-level-16\",";
			DropTable t = DropTable.parse(JsonParser.parseString(PAGE.replace(key, SHARED + key)).getAsJsonObject(), id).named(n -> n);
			assertEquals(2, t.getShared().size());
			DropTable.Shared clue = t.getShared().get(0), rare = t.getShared().get(1);
			assertEquals(new DropTable.Drop("Easy clue scroll", "1", "1/128", "", 2677), clue.getDrop());
			assertEquals("", clue.getRing());
			assertEquals("1/255", rare.getDrop().getRate());
			assertEquals("1/128", rare.getRing());
			assertEquals(new DropTable.SharedDrop(new DropTable.Drop("Coins", "3000", "1/3,659", "", 995), "1/1,835"), rare.getDrops().get(0));
		}
		assertTrue(DropTable.parse(page(), 100).getShared().isEmpty()); // a wiki that does not give them
	}

	@Test
	public void ratesReadAsPercentagesAndOneIn() {
		assertEquals("7.8%", DropTable.percent("50/640"));
		assertEquals("0.78%", DropTable.percent("5/640"));
		assertEquals("0.027%", DropTable.percent("1/3,659"));
		assertEquals("50%", DropTable.percent("1/2"));
		assertEquals("100%", DropTable.percent("128/128"));
		assertEquals("0.78%, 27.3%", DropTable.percent("1/128, 35/128"));
		assertEquals("3.6%", DropTable.percent("4.6/128"));
		assertEquals("always", DropTable.percent("always"));
		assertEquals("", DropTable.percent(""));
		assertEquals("\u2014", DropTable.percent("\u2014"));
		assertEquals("1 in 12.8", DropTable.oneIn("50/640"));
		assertEquals("1 in 3,659", DropTable.oneIn("1/3,659"));
		assertEquals("always", DropTable.oneIn("always"));
	}

	private static String dungeon(String name, String levels, String ids, String drops) {
		return "{\"name\":\"" + name + "\",\"levels\":\"" + levels + "\",\"ids\":[" + ids + "],\"drops\":[" + drops + "]}";
	}

	private static final String ASHES = "{\"item\":\"Ashes\",\"id\":592,\"quantity\":\"1\",\"rate\":\"always\"}";
	private static final String DUNGEON = "\"dungeonDrops\":[" + dungeon("Goblin", "12-18", "10501,10502", ASHES) + ","
		+ dungeon("Goblin", "128", "10506", ASHES + ",{\"item\":\"Coins\",\"id\":19601,\"quantity\":\"10-1000\",\"rate\":\"1/12\"}") + ","
		+ dungeon("Famished eye", "88", "10600", "") + "]";

	@Test
	public void aMonsterOfDaemonheimHasTheTableOfTheOneClicked() {
		JsonObject page = JsonParser.parseString(PAGE.replace("\"world\":[", DUNGEON + ",\"world\":["
			+ "{\"slug\":\"npc/goblin-level-128\",\"kind\":\"npc\",\"facts\":{\"level\":128},\"ids\":[\"10506\"],\"links\":[]},")).getAsJsonObject();
		DropTable low = DropTable.parse(page, 10501), high = DropTable.parse(page, 10506);
		assertEquals(1, low.getDrops().size());
		assertEquals("In Daemonheim, level 12-18", low.note(6));
		assertEquals(128, high.getLevel());
		assertEquals(new DropTable.Drop("Coins", "10-1000", "1/12", "", 19601), high.getDrops().get(1));
		assertEquals("Drops nothing in this world", DropTable.parse(page, 10600).note(6));
		// outside, and by name, the world's own
		assertEquals("Chefs hat", DropTable.parse(page, 4410).getDrops().get(0).getName());
		assertEquals("Rates on world 6", DropTable.parse(page, -1).note(6));
	}

	@Test
	public void aMonsterOnlyDaemonheimHasIsFoundByName() {
		DropTable t = DropTable.parse(JsonParser.parseString("{\"title\":\"Goblin\",\"world\":[{\"kind\":\"npc\",\"facts\":{\"level\":12},\"ids\":[\"10501\"]}],"
			+ DUNGEON + "}").getAsJsonObject(), -1);
		assertEquals("In Daemonheim, level 12-18", t.note(6));
		assertEquals(1, t.getDrops().size());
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

	// a wiki title that shares its name with other items carries an id or options; the cache's item is found
	@Test
	public void aDropsItemIsFoundPastTheWikisIdOrOptions() {
		java.util.Map<String, Integer> bySlug = new java.util.HashMap<>();
		bySlug.put("bow-string", 1777);
		bySlug.put("anti-dragon-shield", 1540);
		bySlug.put("gold-charm", 12158);
		assertEquals(1777, DropTable.itemOf("Bow string 19152", bySlug));
		assertEquals(1777, DropTable.itemOf("Bow string (19152)", bySlug));
		assertEquals(1540, DropTable.itemOf("Anti dragon shield wear bind", bySlug));
		assertEquals(12158, DropTable.itemOf("Gold charm (drop)", bySlug));
		assertEquals(-1, DropTable.itemOf("Nothing like it", bySlug));
	}

	/** An item whose model still loads (here nothing is loaded) is asked for again the next frame, not left blank. */
	@Test
	public void aDropsPictureWaitsForItsModel() throws Exception {
		ArrayDeque<Runnable> frame = new ArrayDeque<>();
		DropTablePlugin plugin = new DropTablePlugin();
		Field thread = DropTablePlugin.class.getDeclaredField("clientThread");
		thread.setAccessible(true);
		thread.set(plugin, new ClientThread() {
			@Override public void invokeLater(Runnable r) {
				frame.add(r);
			}
			@Override public void invoke(BooleanSupplier r) {
				frame.add(() -> {
					if (!r.getAsBoolean()) {
						invoke(r);
					}
				});
			}
		});
		boolean[] loaded = {false};
		plugin.image(new DropTable.Drop("Zamorakian spear", "1", "1/90", "1", 11716)).onLoaded(() -> loaded[0] = true);
		frame.poll().run();
		assertFalse(loaded[0]);
		assertEquals(1, frame.size());
	}
}
