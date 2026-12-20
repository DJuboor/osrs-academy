package net.runelite.client.plugins;

import java.util.ArrayList;
import java.util.List;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PluginChanged;
import org.junit.Test;
import static org.junit.Assert.*;

public class PluginLifecycleTest
{
	private final EventBus bus = new EventBus();
	private final PluginManager manager = new PluginManager(null, bus);

	@Test
	public void invalidListenerRollsBackStart()
	{
		List<String> log = new ArrayList<>();
		Plugin invalid = new Plugin()
		{
			@Override protected void startUp() { log.add("start"); }
			@Override protected void shutDown() { log.add("stop"); }
			@Subscribe public void broken() {}
		};
		try
		{
			manager.startPlugin(invalid);
			fail();
		}
		catch (PluginInstantiationException e)
		{
			assertTrue(e.getCause() instanceof IllegalArgumentException);
		}
		assertEquals(List.of("start", "stop"), log);
		assertFalse(manager.isPluginActive(invalid));
	}

	@Test
	public void repeatedTogglesKeepOneSubscriptionAndPublishTheStoppedState() throws Exception
	{
		List<String> log = new ArrayList<>();
		bus.register(PluginChanged.class, e -> log.add(e.isLoaded() ? "on" : "off"), 0);
		Plugin plugin = new Plugin()
		{
			@Subscribe public void onString(String s) { log.add(s); }
			@Override protected void shutDown() { throw new NoClassDefFoundError(); }
		};
		assertTrue(manager.startPlugin(plugin));
		assertFalse(manager.startPlugin(plugin));
		bus.register(String.class, s -> log.add("first"), 1);
		bus.post("tick");
		try
		{
			manager.stopPlugin(plugin);
			fail();
		}
		catch (PluginInstantiationException e)
		{
			assertTrue(e.getCause() instanceof NoClassDefFoundError);
		}
		assertFalse(manager.stopPlugin(plugin));
		bus.post("ignored");
		assertEquals(List.of("on", "first", "tick", "off", "first"), log);
	}
}
