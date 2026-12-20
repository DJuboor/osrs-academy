package net.runelite.client.plugins;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.runelite.api.Constants;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.util.RSTimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

public class PluginRegistryTest
{
	@Test
	@SuppressWarnings("unchecked")
	public void allBuiltinsHaveUniqueSwitchesAndValidSubscriptions() throws Exception
	{
		Field builtins = PluginManager.class.getDeclaredField("BUILTIN");
		builtins.setAccessible(true);
		Set<String> switches = new HashSet<>(), names = new HashSet<>();
		for (Class<? extends Plugin> plugin : (List<Class<? extends Plugin>>) builtins.get(null))
		{
			String name = plugin.getAnnotation(PluginDescriptor.class).name();
			assertFalse(name.isBlank());
			assertTrue(name, names.add(name.toLowerCase(Locale.ROOT)));
			assertTrue(name, switches.add(plugin.getSimpleName().toLowerCase(Locale.ROOT)));
			for (Class<?> type = plugin; type != Plugin.class; type = type.getSuperclass())
			{
				for (Method m : type.getDeclaredMethods())
				{
					if (m.isAnnotationPresent(Subscribe.class))
					{
						assertEquals(m.toString(), 1, m.getParameterCount());
					}
				}
				for (Field f : type.getDeclaredFields())
				{
					if (!Config.class.isAssignableFrom(f.getType()) || !f.getType().isInterface()) continue;
					assertNotNull(name, f.getType().getAnnotation(ConfigGroup.class));
					Set<String> keys = new HashSet<>();
					for (Method m : f.getType().getMethods())
					{
						ConfigItem item = m.getAnnotation(ConfigItem.class);
						if (item != null && m.getParameterCount() == 0)
						{
							assertTrue(name + " " + item.keyName(), keys.add(item.keyName()));
						}
					}
				}
			}
		}
		assertTrue(switches.contains("inventoryviewerplugin"));
	}

	@Test
	public void tickArithmeticUsesTheWorldClockInBothDirections()
	{
		Instant then = Instant.EPOCH;
		Instant now = then.plusMillis(3L * Constants.GAME_TICK_LENGTH + 1);
		assertTrue(then.isSupported(RSTimeUnit.GAME_TICKS));
		assertEquals(3L, then.until(now, RSTimeUnit.GAME_TICKS));
		assertEquals(-3L, now.until(then, RSTimeUnit.GAME_TICKS));
		assertEquals(then.plusMillis(1), now.minus(3, RSTimeUnit.GAME_TICKS));
	}
}
