package net.runelite.client.plugins.implings;

import org.junit.Test;
import static org.junit.Assert.*;

public class ImplingsPluginTest
{
	@Test public void recognizesBothFormsAndIgnoresOtherNpcs()
	{
		int[] wandering = {1028, 1029, 1030, 1031, 1032, 1033, 1034, 1035, 6053, 6054};
		for (int i = 0; i < wandering.length; ++i)
			assertEquals(ImplingsPlugin.level(wandering[i]), ImplingsPlugin.level(6055 + i));
		assertEquals(83, ImplingsPlugin.level(6054));
		assertEquals(76, ImplingsPlugin.level(7846));
		assertEquals(0, ImplingsPlugin.level(6065));
	}
}
