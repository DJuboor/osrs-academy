package net.runelite.client.plugins.escclose;

import static org.junit.Assert.assertEquals;

import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import net.runelite.client.callback.ClientThread;
import org.junit.Test;

public class EscClosePluginTest
{
	static
	{
		System.setProperty("java.awt.headless", "true"); // a KeyEvent needs no window; never start AppKit in a test
	}

	private static final java.awt.Component SOURCE = new java.awt.Component()
	{
	};

	@Test
	public void escAloneSendsTheCloseAndLeavesTheKeyToTheGame() throws ReflectiveOperationException
	{
		List<Runnable> queued = new ArrayList<>();
		EscClosePlugin plugin = new EscClosePlugin();
		java.lang.reflect.Field f = EscClosePlugin.class.getDeclaredField("clientThread");
		f.setAccessible(true);
		f.set(plugin, new ClientThread()
		{
			@Override
			public void invokeLater(Runnable r)
			{
				queued.add(r);
			}
		});

		KeyEvent esc = new KeyEvent(SOURCE, KeyEvent.KEY_PRESSED, 0, 0, KeyEvent.VK_ESCAPE, KeyEvent.CHAR_UNDEFINED);
		plugin.keyPressed(esc);
		plugin.keyPressed(new KeyEvent(SOURCE, KeyEvent.KEY_PRESSED, 0, 0, KeyEvent.VK_A, 'a'));
		plugin.keyPressed(new KeyEvent(SOURCE, KeyEvent.KEY_PRESSED, 0, 0, KeyEvent.VK_TAB, '\t'));

		assertEquals(1, queued.size()); // ::xface, on the game thread
		assertEquals(false, esc.isConsumed());
	}
}
