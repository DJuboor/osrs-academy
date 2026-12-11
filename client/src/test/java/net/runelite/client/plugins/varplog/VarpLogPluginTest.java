package net.runelite.client.plugins.varplog;

import static org.junit.Assert.assertEquals;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import org.junit.Test;

public class VarpLogPluginTest
{
	@Test
	public void keepsTheNewestUpToItsMax()
	{
		Deque<String> updates = new ArrayDeque<>();
		for (int i = 1; i <= 7; i++)
		{
			VarpLogPlugin.add(updates, "v" + i, 5);
		}
		assertEquals(List.of("v3", "v4", "v5", "v6", "v7"), List.copyOf(updates));
	}
}
