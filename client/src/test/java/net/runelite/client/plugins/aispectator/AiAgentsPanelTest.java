package net.runelite.client.plugins.aispectator;

import static net.runelite.client.plugins.aispectator.AiAgentsModelTest.agent;
import static net.runelite.client.plugins.aispectator.AiAgentsModelTest.ch;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.plaf.metal.MetalLookAndFeel;
import net.runelite.client.ui.PluginPanel;
import org.junit.BeforeClass;
import org.junit.Test;
import rt4.AcademyAgents;

/** The Agents panel laid out at RuneLite's panel width: nothing clipped, nothing over the icons, at rest and under the mouse. */
public class AiAgentsPanelTest
{
	/** The same buttons on every machine: a Mac's own are wider. */
	@BeforeClass
	public static void oneLook() throws Exception
	{
		UIManager.setLookAndFeel(new MetalLookAndFeel());
	}

	/** Long names and action lines, a lit row in danger: all of it inside the panel, every label whole, no text under an icon. */
	/** The plugin bar's icon is the residents' "AI" chip, centred at its own size in 16 px. */
	@Test
	public void theIconIsTheAiChip() throws Exception
	{
		java.awt.image.BufferedImage chip = rt4.AcademyBundled.image("sprites/academy/name_icons/resident.png");
		java.awt.image.BufferedImage icon = AiAgentsPanel.icon();
		assertEquals(16, icon.getWidth());
		int dx = (16 - chip.getWidth()) / 2, dy = (16 - chip.getHeight()) / 2;
		for (int y = 0; y < chip.getHeight(); y++)
		{
			for (int x = 0; x < chip.getWidth(); x++)
			{
				assertEquals(chip.getRGB(x, y), icon.getRGB(x + dx, y + dy));
			}
		}
	}

	@Test
	public void nothingIsWiderThanThePanel()
	{
		AiAgentsPanel panel = new AiAgentsPanel(new AiAgentsPanel.Actions()
		{
			public void watch(AcademyAgents.Char c)
			{
			}

			public void takeOver(AcademyAgents.Char c)
			{
			}

			public void logIn(AcademyAgents.Char c)
			{
			}

			public void command(AcademyAgents.Char c, String cmd)
			{
			}

			public void handOver(AcademyAgents.Char c, String agent)
			{
			}

			public void takeBack(AcademyAgents.Char c)
			{
			}

			public void fleet()
			{
			}

			public void bank()
			{
			}
		});
		AcademyAgents.View v = view();
		AcademyAgents.Char lit = v.own.get(3);
		lit.total = 1999;
		lit.rank = 12345;
		lit.rankYesterday = 12400;
		lit.skill = "Ranged";
		lit.hp = 8;
		lit.maxHp = 99;
		lit.wilderness = 31;
		panel.show(v, "", "kestrel", 6, false, lit.name, 6);
		panel.setSize(PluginPanel.PANEL_WIDTH, panel.getPreferredSize().height);
		layout(panel);
		List<Rectangle> skills = check(panel);
		assertEquals("one row a character, whatever its worlds", 9, rows(panel).size());
		assertEquals("a skill's place in every row", 9, skills.size());

		// under the mouse a row's buttons take its status's place
		for (JPanel row : rows(panel))
		{
			MouseEvent in = new MouseEvent(row, MouseEvent.MOUSE_ENTERED, 0, 0, 1, 1, 0, false);
			for (MouseListener m : row.getMouseListeners())
			{
				m.mouseEntered(in);
			}
		}
		layout(panel);
		assertTrue("an icon per button", check(panel).size() - skills.size() > 20);

		// the header: "Agents", then Fleet view and Bank, side by side and clear of each other
		Component title = find(panel, JLabel.class, "Agents");
		Rectangle t = SwingUtilities.convertRectangle(title.getParent(), title.getBounds(), panel);
		for (String b : new String[] {"Fleet view", "Bank"})
		{
			javax.swing.JButton button = find(panel, javax.swing.JButton.class, b);
			Rectangle r = SwingUtilities.convertRectangle(button.getParent(), button.getBounds(), panel);
			assertTrue(b + " " + r + " clear of the title " + t, !r.intersects(t));
			assertTrue(b + " inside the panel", r.x + r.width <= PluginPanel.PANEL_WIDTH - PluginPanel.BORDER_OFFSET);
			assertTrue(b + " whole", button.getPreferredSize().width <= r.width);
		}

		// an action line is whole: under its name, wrapped, never cut; the game's colour tags are not shown
		for (JLabel l : labels(panel))
		{
			String text = l.getText() == null ? "" : l.getText();
			assertTrue(text, !text.contains("col="));
			if (text.contains("Graveyard"))
			{
				assertTrue("the whole line: " + text, text.contains("Shadows") && !text.contains(AiAgentsModel.ELLIPSIS));
			}
		}
	}

	private static <T extends Component> T find(Container c, Class<T> type, String text)
	{
		for (Component k : c.getComponents())
		{
			if (type.isInstance(k) && (k instanceof JLabel ? text.equals(((JLabel) k).getText()) : text.equals(((javax.swing.AbstractButton) k).getText())))
			{
				return type.cast(k);
			}
			if (k instanceof Container)
			{
				T found = find((Container) k, type, text);
				if (found != null)
				{
					return found;
				}
			}
		}
		return null;
	}

	/** Every label inside the panel and whole, the long ones cut to fit, no text over an icon; the icons' places. */
	private static List<Rectangle> check(AiAgentsPanel panel)
	{
		List<Rectangle> icons = new ArrayList<>(), texts = new ArrayList<>();
		boolean cut = false;
		for (JLabel l : labels(panel))
		{
			Rectangle r = SwingUtilities.convertRectangle(l.getParent(), l.getBounds(), panel);
			String what = l.getText() == null ? "an icon" : l.getText();
			assertTrue(what + " inside the panel: " + r, r.x >= PluginPanel.BORDER_OFFSET && r.x + r.width <= PluginPanel.PANEL_WIDTH - PluginPanel.BORDER_OFFSET);
			assertTrue(what + " whole, not clipped: " + l.getPreferredSize().width + " > " + r.width, l.getPreferredSize().width <= r.width);
			(l.getText() == null || l.getText().isEmpty() ? icons : texts).add(r);
			cut |= l.getText() != null && l.getText().endsWith(AiAgentsModel.ELLIPSIS);
		}
		assertTrue("the long ones were cut to fit", cut);
		for (Rectangle t : texts)
		{
			for (Rectangle i : icons)
			{
				assertTrue("text " + t + " clear of icon " + i, !t.intersects(i));
			}
		}
		return icons;
	}

	private static List<JPanel> rows(Container c)
	{
		List<JPanel> out = new ArrayList<>();
		for (Component k : c.getComponents())
		{
			if (k instanceof JPanel && "row".equals(k.getName()))
			{
				out.add((JPanel) k);
			}
			else if (k instanceof Container)
			{
				out.addAll(rows((Container) k));
			}
		}
		return out;
	}

	/** Shaped like a busy account: 10 characters on 4 worlds, 6 agents, long names and action lines. */
	static AcademyAgents.View view()
	{
		AcademyAgents.View v = new AcademyAgents.View();
		v.account = "kestrel";
		v.own = Arrays.asList(ch("kestrel", "Express", 6, "offline", null, null), ch("kestrel", "Normal", 5, "offline", null, null),
			ch("kestrel", "Beta", 9, "running", null, "testing the bank presets on Beta after the last update to the deposit boxes"),
			ch("bartholomew_the_brave", "Express", 6, "running", null, "<col=00ff00>killing green dragons</col> in the Wilderness north of the Graveyard of Shadows"),
			ch("bartholomew_the_brave", "Normal", 5, "offline", null, null),
			ch("mirela", "Normal", 5, "paused", null, "paused: waiting at the Grand Exchange for a buy offer of yew logs to fill"));
		v.agents = Arrays.asList(
			agent("woody", "spark", ch("woody", "Express", 6, "running", "woody", "mining copper and tin east of Lumbridge for the Smithing guide"),
				ch("woody_alt", "Express", 6, "offline", "woody", null), ch("woody_alt", "Normal", 5, "offline", "woody", null)),
			agent("oak", "laptop", ch("oak_tree", "Normal", 5, "running", "oak", "chopping yews at Seers' Village, banking at Camelot each full load")),
			agent("the_night_shift_agent_on_the_spare_box", "spark", ch("birchy", "Quest", 8, "waiting", "the_night_shift_agent_on_the_spare_box", "waiting for the next quest")),
			agent("quester", "spark", ch("quest_bot", "Quest", 8, "offline", "quester", null), ch("quest_bot", "Express", 6, "offline", "quester", null)),
			agent("elm", null),
			agent("maple", null, ch("maple_syrup", "Express", 6, "stopping", "maple", "stopping after this trip to the bank")));
		return v;
	}

	private static void layout(Component c)
	{
		if (c instanceof Container)
		{
			((Container) c).doLayout();
			for (Component k : ((Container) c).getComponents())
			{
				layout(k);
			}
		}
	}

	private static List<JLabel> labels(Container c)
	{
		List<JLabel> out = new ArrayList<>();
		for (Component k : c.getComponents())
		{
			if (!k.isVisible())
			{
				continue;
			}
			if (k instanceof JLabel)
			{
				out.add((JLabel) k);
			}
			else if (k instanceof Container)
			{
				out.addAll(labels((Container) k));
			}
		}
		return out;
	}
}
