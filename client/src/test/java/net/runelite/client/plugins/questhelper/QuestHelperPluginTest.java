package net.runelite.client.plugins.questhelper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.Test;

public class QuestHelperPluginTest {
	@SuppressWarnings("unchecked")
	private static Set<String> highlighted(String stepJson) {
		return new TreeSet<>(QuestHelperPlugin.highlightItems(new com.google.gson.Gson().fromJson(stepJson, Map.class)));
	}

	@Test
	public void backpackHighlightsAreTheItemsTheActionUses() {
		assertEquals("[skull]", highlighted("{\"action\": {\"use\": \"Skull\"}, \"items\": [{\"item\": \"Ghostspeak amulet\"}]}").toString());
		assertEquals("[ball of wool, bronze bar]", highlighted("{\"action\": {\"use\": \"Bronze bar\", \"on\": \"Ball of wool\"}}").toString());
		assertEquals("[]", highlighted("{\"action\": {\"option\": \"Talk-to\"}}").toString());
		// a leg under way: its own action, the step's once the leg has none
		assertEquals("[rope]", highlighted("{\"action\": {\"use\": \"Skull\"}, \"next\": {\"action\": {\"use\": \"Rope\"}}}").toString());
		assertEquals("[skull]", highlighted("{\"action\": {\"use\": \"Skull\"}, \"next\": {\"text\": \"Walk\"}}").toString());
	}

	/** A world that refuses (no session key: the player logged out, or the world restarted) is asked again at a
	 *  growing interval: an hour of refusals is a few dozen requests, not one a second (thousands in a client's log). */
	@Test
	public void refusalsInARowAreAskedAgainLessAndLessOften() {
		int requests = 0;
		for (long t = 0, refusals = 0; t < 3_600_000L; requests++) {
			t += rt4.AcademySession.retryAfterMs((int) ++refusals);
		}
		assertTrue("requests in an hour of refusals: " + requests, requests < 100);
		assertEquals(2_000L, rt4.AcademySession.retryAfterMs(1)); // the key a login sends arrives within a second or two
		assertEquals(60_000L, rt4.AcademySession.retryAfterMs(40));
	}
}
