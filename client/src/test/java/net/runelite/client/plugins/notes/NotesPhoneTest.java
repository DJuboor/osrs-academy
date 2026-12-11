package net.runelite.client.plugins.notes;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Notes on the phone: a note a line of the text the desktop's panel keeps. */
public class NotesPhoneTest {
	@Test
	public void aNoteIsAddedChangedAndRemovedByItsLine() {
		assertEquals("the first note", "buy runes", NotesPhone.with("", 0, " buy runes "));
		assertEquals("added past the last", "buy runes\nfarm run at 6", NotesPhone.with("buy runes\n", 1, "farm run at 6"));
		assertEquals("a tapped note becomes what is typed", "buy runes\nfarm run at 7", NotesPhone.with("buy runes\nfarm run at 6", 1, "farm run at 7"));
		assertEquals("nothing typed removes it; the desktop's blank lines go", "farm run at 6", NotesPhone.with("buy runes\n\nfarm run at 6", 0, ""));
	}
}
