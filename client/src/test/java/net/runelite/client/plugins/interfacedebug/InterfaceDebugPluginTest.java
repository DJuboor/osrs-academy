package net.runelite.client.plugins.interfacedebug;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.awt.Color;
import java.util.LinkedHashSet;
import java.util.List;
import org.junit.Test;
import rt4.Component;

public class InterfaceDebugPluginTest
{
	private static Component component(int type)
	{
		Component c = new Component();
		c.type = type;
		return c;
	}

	@Test
	public void quietLabelsContainersLinesAndInertSpritesUnlessVerbose()
	{
		assertTrue(InterfaceDebugPlugin.labelled(component(0), false));
		assertTrue(InterfaceDebugPlugin.labelled(component(9), false));
		assertTrue(InterfaceDebugPlugin.labelled(component(5), false));
		assertFalse(InterfaceDebugPlugin.labelled(component(4), false)); // text
		Component scripted = component(5);
		scripted.onMouseOver = new Object[0];
		assertFalse(InterfaceDebugPlugin.labelled(scripted, false));
		Component hidden = component(0);
		hidden.hidden = true;
		assertFalse(InterfaceDebugPlugin.labelled(hidden, false));
		assertTrue(InterfaceDebugPlugin.labelled(component(4), true));
		assertTrue(InterfaceDebugPlugin.labelled(hidden, true));
	}

	@Test
	public void labelsAndTheVarpLine()
	{
		assertEquals("3", InterfaceDebugPlugin.label(3, 0));
		assertEquals("3 (2412)", InterfaceDebugPlugin.label(3, 2412));
		assertEquals(new Color(0x00FF00), InterfaceDebugPlugin.color(0));
		assertEquals(new Color(0x64FF64), InterfaceDebugPlugin.color(2));
		assertEquals("Varps: [281 1048 ]", InterfaceDebugPlugin.varpLine(new LinkedHashSet<>(List.of(281, 1048))));
	}
}
