package net.runelite.client.game;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Proxy;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.NpcDespawned;
import net.runelite.client.eventbus.EventBus;
import rt4.JagString;
import rt4.AcademyLoot;
import org.junit.Test;

public class AcademyLootTest {
	@SuppressWarnings("unchecked")
	private static <T> T stub(Class<T> type, java.util.Map<String, Object> answers) {
		return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (p, m, a) -> answers.get(m.getName()));
	}

	@Test
	public void dropsTakenByContainersAreTheKillsLootAndStayOutOfTheChat() throws Exception {
		EventBus bus = new EventBus();
		Constructor<LootManager> c = LootManager.class.getDeclaredConstructor(EventBus.class);
		c.setAccessible(true);
		long[] now = {0};
		c.newInstance(bus).clock = () -> now[0];
		LootManagerTest.Loot loot = new LootManagerTest.Loot();
		bus.register(loot);

		WorldPoint at = new WorldPoint(3222, 3218, 0);
		NPCComposition demon = stub(NPCComposition.class, java.util.Map.of("getId", 82, "getName", "Lesser demon", "getSize", 2, "getCombatLevel", 82, "getActions", new String[0]));
		NPC npc = stub(NPC.class, java.util.Map.of("isInCombat", true, "getComposition", demon, "getWorldLocation", at));

		LootManager.ContainerLoot taken = AcademyLoot.parse("academy-loot:3222,3218,0|532:1,12158:3");
		bus.post(taken); // the world's message comes with the drop, before the NPC's removal
		bus.post(new NpcDespawned(npc));
		for (int i = 0; i < 4; i++) {
			now[0] += 400;
			bus.post(new GameTick());
		}

		assertEquals(1, loot.seen.size());
		assertEquals(2, loot.seen.get(0).getItems().size());
		assertEquals("Lesser demon", loot.seen.get(0).getComposition().getName());
		assertTrue(AcademyLoot.received(0, JagString.of("academy-loot:3222,3218,0|532:1")));
		assertFalse("a player saying it is chat", AcademyLoot.received(2, JagString.of("academy-loot:3222,3218,0|532:1")));
		assertFalse(AcademyLoot.received(0, JagString.of("You crush the bones.")));
		assertNull(AcademyLoot.parse("academy-loot:garbage"));
		net.runelite.client.events.PickpocketLoot picked = AcademyLoot.parsePickpocket("academy-pickpocket:Master Farmer|2|5318:4,5096:1");
		assertEquals("Master Farmer", picked.getName());
		assertEquals(2, picked.getItems().size());
		assertTrue("a pickpocket's message stays out of the chat too", AcademyLoot.received(0, JagString.of("academy-pickpocket:Man|2|995:3")));
		assertNull(AcademyLoot.parsePickpocket("academy-pickpocket:Man"));
		assertTrue("a line of the world's for the client alone never shows, even one it can't read", AcademyLoot.received(0, JagString.of("academy-loot:garbage")));
		assertTrue(AcademyLoot.received(0, JagString.of("academy-something-new:1|2")));
		assertFalse(AcademyLoot.received(0, JagString.of("academy rules: be nice")));
	}
}
