package net.runelite.client.plugins.worldhopper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.swing.JLabel;
import org.junit.Test;
import rt4.AcademyCharacters;

/** The World Hopper's Characters tab: the account's characters listed, and a click plays one. */
public class CharactersPanelTest {
	/** Character first, then the world: a row a character (its most progressed world's combat and total), the chosen
	 *  one marked; a click chooses it (the Worlds tab then plays it). */
	@Test
	public void itListsEachCharacterOnceAndAClickChoosesIt() {
		List<AcademyCharacters.Char> chosen = new ArrayList<>();
		CharactersPanel panel = new CharactersPanel(chosen::add, n -> { }, (n, p) -> { });
		AcademyCharacters.Char main = new AcademyCharacters.Char("greenthumb", "express", 6, 2, 138, 2443, false, "nobody");
		AcademyCharacters.Char stub = new AcademyCharacters.Char("greenthumb", "normal", 5, 1, 3, 0, false, "nobody");
		AcademyCharacters.Char flint = new AcademyCharacters.Char("flint", "express", 6, 2, 3, 34, true, "you");
		panel.show(Arrays.asList(stub, flint, main), "", "flint");

		assertEquals("a row a character, no world in it", 2, panel.rows().size());
		assertEquals(Arrays.asList("Greenthumb", "138", "2443"), texts(panel.rows().get(0)));
		assertEquals(Arrays.asList("Flint", "3", "34"), texts(panel.rows().get(1)));
		assertEquals("the chosen one green", new java.awt.Color(66, 227, 17), labels(panel.rows().get(1)).get(0).getForeground());

		JLabel row = labels(panel.rows().get(0)).get(0);
		panel.rows().get(0).dispatchEvent(new MouseEvent(panel.rows().get(0), MouseEvent.MOUSE_PRESSED, 0, 0, 1, 1, 1, false, MouseEvent.BUTTON1));
		assertEquals("a click chooses the character (its main world's)", Arrays.asList(main), chosen);
		assertTrue(row.getText().length() > 0);
	}

	private static List<JLabel> labels(java.awt.Container c) {
		List<JLabel> out = new ArrayList<>();
		for (java.awt.Component k : c.getComponents()) {
			if (k instanceof JLabel) {
				out.add((JLabel) k);
			} else if (k instanceof java.awt.Container) {
				out.addAll(labels((java.awt.Container) k));
			}
		}
		return out;
	}

	private static List<String> texts(java.awt.Container c) {
		List<String> out = new ArrayList<>();
		for (JLabel l : labels(c)) {
			out.add(l.getText());
		}
		return out;
	}

	/** The tab names the account that owns the list; its add form sends a character's name and own password once. */
	@Test
	public void itNamesTheAccountAndAddsACharacterYouAlreadyHave() {
		List<String> sent = new ArrayList<>();
		CharactersPanel panel = new CharactersPanel(c -> { }, n -> { }, (n, p) -> sent.add(n + ":" + p));
		panel.account("zander");
		assertEquals("Account: Zander", panel.accountText());
		panel.typeAdd("lumbyfisher", "");
		panel.addChosen();
		assertEquals("no password, nothing sent", Arrays.asList(), sent);
		panel.typeAdd(" lumbyfisher ", "hunter22");
		panel.addChosen();
		assertEquals(Arrays.asList("lumbyfisher:hunter22"), sent);
	}
}
