package net.runelite.client.plugins.updates;

import static org.junit.Assert.assertEquals;

import java.awt.Color;
import java.io.StringReader;
import java.util.List;
import javax.swing.JPanel;
import javax.swing.border.CompoundBorder;
import javax.swing.border.MatteBorder;
import net.runelite.client.ui.ColorScheme;
import org.junit.Test;

public class UpdatesPanelTest
{
	private static Color edge(JPanel card)
	{
		return ((MatteBorder) ((CompoundBorder) card.getBorder()).getOutsideBorder()).getMatteColor();
	}

	/** The world's list in its order: the ones since the last login marked, one without notes or version listed too; a failed read keeps it. */
	@Test
	public void listsTheUpdatesAndMarksTheNewOnes()
	{
		List<UpdateList.Update> got = UpdateList.parse(new StringReader("{\"updates\":[{\"time\":1798227600000,\"version\":\"222\",\"title\":\"Floors\",\"notes\":[\"One <b>\",\"Two\"],\"new\":true},"
			+ "{\"time\":1798220000000,\"version\":null,\"title\":\"Old\",\"notes\":[],\"new\":false}]}"));
		UpdatesPanel panel = new UpdatesPanel(() -> got);
		panel.show(got);
		assertEquals(2, panel.cards.size());
		assertEquals(ColorScheme.BRAND_ORANGE, edge(panel.cards.get(0)));
		assertEquals(ColorScheme.DARKER_GRAY_COLOR, edge(panel.cards.get(1)));
		assertEquals("a line for the time, the title and each note", 4, panel.cards.get(0).getComponentCount());
		panel.show(null);
		assertEquals(2, panel.cards.size());
	}

	/** Each text's caret asked to be seen as it was laid out, and the list opened near its end. */
	@Test
	public void aTextLeavesTheListAtItsTop()
	{
		UpdatesPanel panel = new UpdatesPanel(() -> null);
		panel.show(UpdateList.parse(new StringReader("{\"updates\":[{\"time\":1798220000000,\"version\":null,\"title\":\"Old\",\"notes\":[],\"new\":false}]}")));
		JPanel card = panel.cards.get(0);
		javax.swing.JViewport view = new javax.swing.JViewport();
		view.setSize(200, 50);
		view.setView(card);
		card.setSize(200, 900);
		((javax.swing.JComponent) card.getComponent(1)).scrollRectToVisible(new java.awt.Rectangle(0, 600, 1, 10));
		assertEquals(0, view.getViewPosition().y);
	}
}
