package net.runelite.client.plugins.antidrag;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;
import rt4.Keyboard;

public class AntiDragPluginTest
{
	@After
	public void release()
	{
		Keyboard.pressedKeys[Keyboard.KEY_SHIFT] = false;
	}

	/** A quick Shift + click whose mouse is already on its way to the next item drops this one: a drag takes 0.6 s then. */
	@Test
	public void aShiftClickIsNotADrag()
	{
		assertEquals("an item drags after 0.1 s", 5, AntiDragPlugin.delay());
		Keyboard.pressedKeys[Keyboard.KEY_SHIFT] = true;
		assertTrue("with Shift held, not before 0.6 s", AntiDragPlugin.delay() >= 30);
	}
}
