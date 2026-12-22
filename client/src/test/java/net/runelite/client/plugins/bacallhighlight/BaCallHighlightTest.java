package net.runelite.client.plugins.bacallhighlight;

import org.junit.Test;
import static org.junit.Assert.*;

public class BaCallHighlightTest
{
	/** Every call the server's Channel names, with the horn's option for it. */
	@Test
	public void everyCallHasItsHornOption()
	{
		String[][] calls = {
			{"Red eggs", "Tell-red"}, {"Green eggs", "Tell-green"}, {"Blue eggs", "Tell-blue"},
			{"Controlled/Bronze/Wind", "Tell-style1"}, {"Accurate/Iron/Water", "Tell-style2"},
			{"Aggressive/Steel/Earth", "Tell-style3"}, {"Defensive/Mithril/Fire", "Tell-style4"},
			{"Tofu", "Tell-tofu"}, {"Worms", "Tell-worms"}, {"Crackers", "Tell-crackers"},
			{"Poison tofu", "Tell-tofu"}, {"Poison worms", "Tell-worms"}, {"Poison meat", "Tell-meat"},
		};
		for (String[] call : calls)
		{
			assertTrue(call[0], BaCallHighlightPlugin.isCall(call[1], call[0]));
			assertFalse(call[0], BaCallHighlightPlugin.isCall("Medic", call[0]));
		}
		assertFalse(BaCallHighlightPlugin.isCall("Tell-blue", "Red eggs"));
		assertFalse("nothing to call yet", BaCallHighlightPlugin.isCall("Tell-red", ""));
	}
}
