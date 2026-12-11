package net.runelite.client.game;

import static org.junit.Assert.assertEquals;

import java.lang.reflect.Constructor;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Tile;
import net.runelite.api.TileItem;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemSpawned;
import net.runelite.api.events.NpcDespawned;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ServerNpcLoot;
import org.junit.Test;

public class LootManagerTest
{
	public static class Loot
	{
		final List<ServerNpcLoot> seen = new ArrayList<>();

		@Subscribe
		public void onServerNpcLoot(ServerNpcLoot e)
		{
			seen.add(e);
		}
	}

	@SuppressWarnings("unchecked")
	private static <T> T stub(Class<T> type, java.util.Map<String, Object> answers)
	{
		return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (p, m, a) -> answers.get(m.getName()));
	}

	@Test
	public void aDropSentInTheSameTickAsTheNpcVanishesIsItsLoot() throws Exception
	{
		EventBus bus = new EventBus();
		Constructor<LootManager> c = LootManager.class.getDeclaredConstructor(EventBus.class);
		c.setAccessible(true);
		long[] now = {0};
		c.newInstance(bus).clock = () -> now[0];
		Loot loot = new Loot();
		bus.register(loot);

		WorldPoint at = new WorldPoint(3236, 3300, 0);
		NPCComposition chicken = stub(NPCComposition.class, java.util.Map.of("getId", 41, "getName", "Chicken", "getSize", 1, "getCombatLevel", 1, "getActions", new String[0]));
		NPC npc = stub(NPC.class, java.util.Map.of("isInCombat", true, "getComposition", chicken, "getWorldLocation", at));
		Tile tile = stub(Tile.class, java.util.Map.of("getWorldLocation", at));
		TileItem feathers = stub(TileItem.class, java.util.Map.of("getId", 314, "getQuantity", 5));

		bus.post(new ItemSpawned(tile, feathers)); // the ground item comes first in the tick
		bus.post(new NpcDespawned(npc)); // then the NPC update removes the chicken
		for (int i = 0; i < 4; i++)
		{
			now[0] += 400; // prod's tick
			bus.post(new GameTick());
		}

		assertEquals(1, loot.seen.size());
		assertEquals(314, loot.seen.get(0).getItems().iterator().next().getId());
	}

	@Test
	public void theLootKeepsTheNpcsNameAfterItsTypeIsGone() throws Exception
	{
		EventBus bus = new EventBus();
		Constructor<LootManager> c = LootManager.class.getDeclaredConstructor(EventBus.class);
		c.setAccessible(true);
		long[] now = {0};
		c.newInstance(bus).clock = () -> now[0];
		Loot loot = new Loot();
		bus.register(loot);

		WorldPoint at = new WorldPoint(3229, 3298, 0);
		String[] name = {"Chicken"}; // the client's type for the vanished NPC, let go a tick or two later
		NPCComposition live = (NPCComposition) Proxy.newProxyInstance(NPCComposition.class.getClassLoader(), new Class<?>[]{NPCComposition.class},
			(p, m, a) -> m.getName().equals("getName") ? name[0] : m.getName().equals("getSize") ? (Object) 1 : m.getName().equals("getActions") ? null : (Object) 0);
		NPC npc = stub(NPC.class, java.util.Map.of("isInCombat", true, "getComposition", live, "getWorldLocation", at));
		Tile tile = stub(Tile.class, java.util.Map.of("getWorldLocation", at));
		TileItem bones = stub(TileItem.class, java.util.Map.of("getId", 526, "getQuantity", 1));

		bus.post(new NpcDespawned(npc));
		bus.post(new ItemSpawned(tile, bones));
		name[0] = null;
		for (int i = 0; i < 4; i++)
		{
			now[0] += 400; // prod's tick
			bus.post(new GameTick());
		}

		assertEquals(1, loot.seen.size());
		assertEquals("Chicken", loot.seen.get(0).getComposition().getName());
	}

	private static final WorldPoint PEN = new WorldPoint(3231, 3295, 0);

	/** A one-hit chicken kill: the drop lands `after` ms after the chicken vanishes, on a world ticking every tickMs. */
	private static List<ServerNpcLoot> kill(int tickMs, int after) throws Exception
	{
		EventBus bus = new EventBus();
		Constructor<LootManager> c = LootManager.class.getDeclaredConstructor(EventBus.class);
		c.setAccessible(true);
		LootManager manager = c.newInstance(bus);
		long[] now = {1_000_000};
		manager.clock = () -> now[0];
		Loot loot = new Loot();
		bus.register(loot);

		NPCComposition chicken = stub(NPCComposition.class, java.util.Map.of("getId", 41, "getName", "Chicken", "getSize", 1, "getCombatLevel", 1, "getActions", new String[0]));
		NPC npc = stub(NPC.class, java.util.Map.of("isInCombat", true, "getComposition", chicken, "getWorldLocation", PEN));
		Tile tile = stub(Tile.class, java.util.Map.of("getWorldLocation", PEN));
		TileItem bones = stub(TileItem.class, java.util.Map.of("getId", 526, "getQuantity", 1));

		bus.post(new NpcDespawned(npc));
		for (int t = 0; t <= 3000; t += tickMs)
		{
			now[0] = 1_000_000 + t;
			if (t == after)
			{
				bus.post(new ItemSpawned(tile, bones));
			}
			bus.post(new GameTick());
		}
		return loot.seen;
	}

	@Test
	public void aDropLandingSoonAfterTheKillCountsOnAFastTick() throws Exception
	{
		assertEquals("dev, 100 ms: 5 ticks after", 1, kill(100, 500).size());
		assertEquals("prod, 400 ms: a tick after", 1, kill(400, 400).size());
		assertEquals("prod, 400 ms: in the same tick", 1, kill(400, 0).size());
	}

	@Test
	public void anItemLandingLongAfterTheKillIsNotItsLoot() throws Exception
	{
		assertEquals(0, kill(100, 2000).size());
		assertEquals(0, kill(400, 2000).size());
	}
}
