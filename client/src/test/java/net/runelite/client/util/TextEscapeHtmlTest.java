package net.runelite.client.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** A world's text in a Swing tooltip shows as text: no tags, so no remote image. */
public class TextEscapeHtmlTest
{
	@Test
	public void aWorldsTagsShowAsText()
	{
		assertEquals("&lt;img src=&quot;http://x/a.png&quot;&gt; &amp; Co", Text.escapeHtml("<img src=\"http://x/a.png\"> & Co"));
		assertEquals("", Text.escapeHtml(null));
	}
}
