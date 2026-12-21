package net.runelite.client.plugins.thieving;

import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import net.runelite.api.*;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.NpcDespawned;
import org.junit.Test;
import rt4.AcademyLoot;
import static org.junit.Assert.*;

public class ThievingPluginTest
{
	private static <T> T stub(Class<T> type, Map<String, Object> answers)
	{
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
			(p, method, args) -> answers.get(method.getName())));
	}

	@Test public void allNpcsOptionKeepsCombatAndEndsOnWalk() throws Exception
	{
		ThievingPlugin plugin = new ThievingPlugin();
		var config = ThievingPlugin.class.getDeclaredField("config");
		config.setAccessible(true);
		config.set(plugin, new ThievingConfig() { public boolean hideOtherNpcs() { return true; } });
		NPC mark = stub(NPC.class, Map.of("getId", 10));
		NPC other = stub(NPC.class, Map.of("getId", 11, "isInCombat", false));
		NPC fighting = stub(NPC.class, Map.of("getId", 12, "isInCombat", true));
		assertTrue(plugin.draw(other, false));
		plugin.onMenuOptionClicked(new MenuOptionClicked(stub(MenuEntry.class, Map.of("getNpc", mark, "getOption", "Pick-pocket"))));
		assertTrue(plugin.draw(mark, false));
		assertTrue(plugin.draw(fighting, false));
		assertFalse(plugin.draw(other, false));
		plugin.onMenuOptionClicked(new MenuOptionClicked(stub(MenuEntry.class, Map.of("getOption", "Walk here"))));
		assertTrue(plugin.draw(other, false));
	}

	@Test public void onlyHideCopiesWhileMarked() throws Exception
	{
		AtomicLong time = new AtomicLong();
		ThievingPlugin plugin = new ThievingPlugin(time::get);
		var config = ThievingPlugin.class.getDeclaredField("config");
		config.setAccessible(true);
		config.set(plugin, new ThievingConfig() { public boolean hideNpcs() { return true; } });
		Map<String, Object> npc = Map.of("getWorldLocation", new WorldPoint(3200, 3200, 0), "getId", 10, "isInCombat", false);
		NPC mark = stub(NPC.class, npc), other = stub(NPC.class, npc);
		MenuOptionClicked click = new MenuOptionClicked(stub(MenuEntry.class, Map.of("getNpc", mark, "getOption", "Pickpocket")));
		plugin.onMenuOptionClicked(click);
		assertTrue(plugin.draw(mark, false));
		assertFalse(plugin.draw(other, false));
		plugin.onNpcDespawned(new NpcDespawned(mark));
		assertTrue(plugin.draw(other, false));
		plugin.onMenuOptionClicked(click);
		time.set(TimeUnit.SECONDS.toNanos(13));
		plugin.snapshot();
		assertTrue(plugin.draw(other, false));
	}

	@Test public void picksAndStunsExpire()
	{
		AtomicLong time = new AtomicLong();
		ThievingPlugin plugin = new ThievingPlugin(time::get);
		assertNull(AcademyLoot.parseThieving("academy-thieving:stall|4|Bakery"));
		plugin.onThievingResult(AcademyLoot.parseThieving("academy-thieving:pick|4|Guard"));
		plugin.onPickpocketLoot(AcademyLoot.parsePickpocket("academy-pickpocket:Guard|21|995:30"));
		assertEquals(4, plugin.snapshot().size());
		time.set(TimeUnit.MINUTES.toNanos(5));
		assertTrue(plugin.snapshot().isEmpty());
	}
}
