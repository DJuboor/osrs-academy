package net.runelite.client.plugins.bettershiftdrop;

import static org.junit.Assert.assertEquals;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.MenuEntry;
import net.runelite.api.events.MenuEntryAdded;
import org.junit.After;
import org.junit.Test;
import rt4.Cheat;
import rt4.Keyboard;

public class BetterShiftDropPluginTest
{
	private final BetterShiftDropPlugin plugin = new BetterShiftDropPlugin();
	private final List<String> deprioritized = new ArrayList<>();

	/** A menu row with this option that notes a setDeprioritized(true). */
	private MenuEntryAdded row(String option)
	{
		MenuEntry entry = (MenuEntry) Proxy.newProxyInstance(MenuEntry.class.getClassLoader(), new Class<?>[]{MenuEntry.class}, (proxy, method, args) ->
		{
			switch (method.getName())
			{
				case "getOption":
					return option;
				case "setDeprioritized":
					if ((boolean) args[0])
					{
						deprioritized.add(option);
					}
					return proxy;
				default:
					return null;
			}
		});
		return new MenuEntryAdded(entry);
	}

	private List<String> menu(boolean shift, String... options)
	{
		Keyboard.pressedKeys[Keyboard.KEY_SHIFT] = shift;
		deprioritized.clear();
		for (String option : options)
		{
			plugin.onMenuEntryAdded(row(option));
		}
		return deprioritized;
	}

	@After
	public void releaseShift()
	{
		Keyboard.pressedKeys[Keyboard.KEY_SHIFT] = false;
	}

	@Test
	public void shiftLeavesOnlyDropAndDestroyOnTop()
	{
		assertEquals(List.of("Cancel", "Walk here", "Examine", "Use", "Wield"),
			menu(true, "Cancel", "Walk here", "Examine", "Drop", "Use", "Wield", "destroy"));
	}

	@Test
	public void withoutShiftTheMenuIsLeftAlone()
	{
		assertEquals(List.of(), menu(false, "Cancel", "Examine", "Drop", "Use", "Wield"));
	}

	@Test
	public void theClientsOwnShiftClickIsOffWhileOn()
	{
		plugin.startUp();
		assertEquals(false, Cheat.shiftClick);
		plugin.shutDown();
		assertEquals(true, Cheat.shiftClick);
	}
}
