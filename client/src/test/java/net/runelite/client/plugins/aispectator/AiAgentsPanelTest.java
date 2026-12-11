package net.runelite.client.plugins.aispectator;

import static net.runelite.client.plugins.aispectator.AiAgentsModelTest.agent;
import static net.runelite.client.plugins.aispectator.AiAgentsModelTest.ch;
import static org.junit.Assert.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.PluginPanel;
import org.junit.Test;
import rt4.AcademyAgents;

/** The Agents panel laid out at RuneLite's panel width: nothing clipped, nothing over the icons. */
public class AiAgentsPanelTest
{
	/** Every group open, long names and action lines: all of it inside the panel, every label whole, no text under an icon. */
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
		});
		AcademyAgents.View v = view();
		panel.show(v, "", "kestrel", 6, false);
		panel.toggle(null);
		for (AcademyAgents.Agent a : v.agents)
		{
			panel.toggle(a.name);
		}
		panel.setSize(PluginPanel.PANEL_WIDTH, panel.getPreferredSize().height);
		layout(panel);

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
		assertTrue("an icon per button", icons.size() > 20);
		for (Rectangle t : texts)
		{
			for (Rectangle i : icons)
			{
				assertTrue("text " + t + " clear of icon " + i, !t.intersects(i));
			}
		}
	}

	/** Shaped like a busy account: 10 characters on 4 worlds, 6 agents, long names and action lines. */
	static AcademyAgents.View view()
	{
		AcademyAgents.View v = new AcademyAgents.View();
		v.account = "kestrel";
		v.own = Arrays.asList(ch("kestrel", "Express", 6, "offline", null, null), ch("kestrel", "Normal", 5, "offline", null, null),
			ch("kestrel", "Beta", 9, "running", null, "testing the bank presets on Beta after the last update to the deposit boxes"),
			ch("bartholomew_the_brave", "Express", 6, "running", null, "killing green dragons in the Wilderness north of the Graveyard of Shadows"),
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
