package net.runelite.client.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class TextSearchTest {
	@Test
	public void searchMatchesCloseKeywordsOnly() {
		assertTrue(Text.matchesSearchTerms(List.of("timer"), List.of("timers", "buffs")));
		assertTrue(Text.matchesSearchTerms(List.of("timrs"), List.of("timers")));
		assertFalse(Text.matchesSearchTerms(List.of("timer"), List.of("fishing", "spots")));
	}
}
