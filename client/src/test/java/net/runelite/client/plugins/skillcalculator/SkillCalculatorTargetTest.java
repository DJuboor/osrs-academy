package net.runelite.client.plugins.skillcalculator;

import static org.junit.Assert.assertEquals;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.lang.reflect.Proxy;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.Experience;
import org.junit.Test;

/** A target level typed into the calculator is the one it counts to. */
public class SkillCalculatorTargetTest
{
	private final Client client = (Client) Proxy.newProxyInstance(Client.class.getClassLoader(), new Class<?>[]{Client.class}, (p, m, a) ->
		m.getReturnType() == int.class ? 0 : null);
	private final UICalculatorInputArea area = new UICalculatorInputArea();
	private final JTextField level = area.getUiFieldTargetLevel(), xp = area.getUiFieldTargetXP();

	public SkillCalculatorTargetTest()
	{
		new SkillCalculator(client, area, null);
		enter(area.getUiFieldCurrentXP(), "101,383"); // level 50 and 50 XP
		assertEquals("50", area.getUiFieldCurrentLevel().getText());
	}

	private static String xp(int level)
	{
		return String.format("%,d", Experience.getXpForLevel(level));
	}

	private static void enter(JTextField field, String text)
	{
		field.setText(text);
		field.postActionEvent();
	}

	private static void focus(JTextField field, boolean gained)
	{
		for (FocusListener l : field.getFocusListeners())
		{
			if (l.getClass().getName().startsWith("net.runelite"))
			{
				FocusEvent e = new FocusEvent(field, gained ? FocusEvent.FOCUS_GAINED : FocusEvent.FOCUS_LOST);
				if (gained)
				{
					l.focusGained(e);
				}
				else
				{
					l.focusLost(e);
				}
			}
		}
	}

	private static void type(JTextField field, String text) throws Exception
	{
		SwingUtilities.invokeAndWait(() -> keys(field, text)); // the caret moves with the text only there
	}

	private static void keys(JTextField field, String text)
	{
		for (char c : text.toCharArray())
		{
			field.replaceSelection(String.valueOf(c));
			for (KeyListener l : field.getKeyListeners())
			{
				l.keyReleased(new KeyEvent(field, KeyEvent.KEY_RELEASED, 0, 0, c, c));
			}
		}
	}

	@Test
	public void whatIsTypedTakesTheNumbersPlaceAndCountsAtOnce() throws Exception
	{
		focus(level, true);
		type(level, "70");
		assertEquals("70", level.getText());
		assertEquals(xp(70), xp.getText()); // no Enter
		focus(level, false);
		assertEquals("70", level.getText());
		assertEquals(xp(70), xp.getText());
	}

	@Test
	public void aLevelAlreadyReachedGoesBackToTheNext() throws Exception
	{
		focus(level, true);
		type(level, "40");
		assertEquals("40", level.getText()); // left alone while it is typed
		level.postActionEvent();
		assertEquals("51", level.getText());
		assertEquals(xp(51), xp.getText());
	}

	@Test
	public void passingThroughABoxChangesNothing()
	{
		enter(xp, "120,000");
		for (JTextField field : new JTextField[]{area.getUiFieldCurrentLevel(), area.getUiFieldCurrentXP(), level, xp})
		{
			focus(field, true);
			focus(field, false);
		}
		assertEquals("101,383", area.getUiFieldCurrentXP().getText());
		assertEquals("120,000", xp.getText());
	}
}
