package net.runelite.client.plugins.keyremapping;

import static org.junit.Assert.assertEquals;

import java.awt.event.KeyEvent;
import org.junit.Test;

public class KeyRemappingListenerTest
{
	static
	{
		System.setProperty("java.awt.headless", "true"); // a KeyEvent needs no window; never start AppKit in a test
	}

	private static final java.awt.Component SOURCE = new java.awt.Component()
	{
	};

	private boolean focused = true;

	private final KeyRemappingPlugin plugin = new KeyRemappingPlugin()
	{
		@Override
		boolean chatboxFocused()
		{
			return focused;
		}

		@Override
		boolean isDialogOpen()
		{
			return false;
		}

		@Override
		boolean isOptionsDialogOpen()
		{
			return false;
		}
	};

	private KeyRemappingListener listener(KeyRemappingConfig config) throws ReflectiveOperationException
	{
		KeyRemappingListener l = new KeyRemappingListener();
		java.lang.reflect.Field p = KeyRemappingListener.class.getDeclaredField("plugin");
		p.setAccessible(true);
		p.set(l, plugin);
		java.lang.reflect.Field c = KeyRemappingListener.class.getDeclaredField("config");
		c.setAccessible(true);
		c.set(l, config);
		return l;
	}

	private static KeyEvent key(int id, int code, char c)
	{
		return new KeyEvent(SOURCE, id, 0, 0, code, c);
	}

	@Test
	public void wasdTurnTheCameraOnlyWhileTheChatLineIsClosed() throws ReflectiveOperationException
	{
		KeyRemappingListener l = listener(new KeyRemappingConfig()
		{
		});
		KeyEvent w = key(KeyEvent.KEY_PRESSED, KeyEvent.VK_W, 'w');
		l.keyPressed(w);
		assertEquals(KeyEvent.VK_UP, w.getKeyCode());
		KeyEvent up = key(KeyEvent.KEY_RELEASED, KeyEvent.VK_W, 'w');
		l.keyReleased(up);
		assertEquals(KeyEvent.VK_UP, up.getKeyCode()); // the release lets go of what the press became

		KeyEvent one = key(KeyEvent.KEY_PRESSED, KeyEvent.VK_1, '1');
		l.keyPressed(one);
		assertEquals(KeyEvent.VK_1, one.getKeyCode()); // F-keys are off by default, as RuneLite's

		focused = false; // typing on the chat line
		KeyEvent typed = key(KeyEvent.KEY_PRESSED, KeyEvent.VK_A, 'a');
		l.keyPressed(typed);
		assertEquals(KeyEvent.VK_A, typed.getKeyCode());
	}

	@Test
	public void numberRowIsTheFunctionKeysWhenSet() throws ReflectiveOperationException
	{
		KeyRemappingListener l = listener(new KeyRemappingConfig()
		{
			@Override
			public boolean fkeyRemap()
			{
				return true;
			}
		});
		KeyEvent zero = key(KeyEvent.KEY_PRESSED, KeyEvent.VK_0, '0');
		l.keyPressed(zero);
		assertEquals(KeyEvent.VK_F10, zero.getKeyCode());
	}
}
