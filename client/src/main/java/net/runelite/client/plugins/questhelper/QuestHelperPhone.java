package net.runelite.client.plugins.questhelper;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import rt4.AcademyPhonePanel;

/**
 * The sidebar panel in the phone's form (rt4.AcademyPhonePanel): the quest being helped with (its requirements, each green
 * when met, its current step and the steps around it, as QuestOverviewPanel lays them out) with a row that stops, then
 * the world's quest list by the panel's own filter and order; a tap on a quest starts helping with it.
 */
final class QuestHelperPhone implements AcademyPhonePanel
{
	private static final Color IN_PROGRESS = new Color(240, 207, 123), STOP = new Color(0xe0, 0x60, 0x50);

	private final QuestHelperPlugin plugin;
	private final QuestHelperConfig config;

	QuestHelperPhone(QuestHelperPlugin plugin, QuestHelperConfig config)
	{
		this.plugin = plugin;
		this.config = config;
	}

	@Override
	public String name()
	{
		return "Quests";
	}

	@Override
	@SuppressWarnings("unchecked")
	public List<Row> rows()
	{
		List<Row> out = new ArrayList<>();
		String selected = plugin.getSelectedQuest();
		if (selected != null)
		{
			out.add(Row.heading(selected));
			Map<String, Object> h = plugin.getHelper();
			if (h == null)
			{
				out.add(new Row(plugin.getUnreachable() != null ? "The world's quest steps can't be read right now." : "Reading the quest's steps..."));
			}
			else
			{
				Map<String, Object> req = (Map<String, Object>) h.get("requirements");
				if (req != null)
				{
					requirements(out, "General requirements", QuestOverviewPanel.general(req));
					if (!"done".equals(h.get("state")))
					{
						requirements(out, "Item requirements", QuestOverviewPanel.items((List<Map<String, Object>>) req.get("items")));
						requirements(out, "Recommended items", QuestOverviewPanel.items((List<Map<String, Object>>) req.get("recommended")));
					}
				}
				String notes = QuestOverviewPanel.notes(h);
				if (!notes.isEmpty())
				{
					out.add(Row.heading("Notes"));
					out.add(new Row(notes).colour(Color.LIGHT_GRAY).wrapped());
				}
				for (QuestOverviewPanel.Section s : QuestOverviewPanel.sections(h))
				{
					out.add(Row.heading(s.title));
					for (int i = 0; i < s.rows.size(); i++)
					{
						out.add(new Row(s.rows.get(i)).colour(i == s.current || s.open ? Color.WHITE : Color.LIGHT_GRAY).wrapped());
					}
				}
			}
			out.add(new Row("Stop helping with this quest").colour(STOP).tap(() -> plugin.select(null)));
		}
		List<Map<String, Object>> quests = plugin.getQuests();
		if (quests.isEmpty())
		{
			out.add(new Row(plugin.getUnreachable() != null ? "The world's quest list can't be read right now." : "Reading the quest list..."));
			return out;
		}
		QuestHelperPanel.sections(quests, "", config.filterListBy(), config.orderListBy(), config.showCompletedQuests()).forEach((title, list) ->
		{
			out.add(Row.heading(title));
			for (Map<String, Object> q : list)
			{
				String quest = String.valueOf(q.get("quest")), state = String.valueOf(q.get("state"));
				Row row = new Row(quest)
					.colour("done".equals(state) ? QuestOverviewPanel.PASS : "in progress".equals(state) ? IN_PROGRESS : Color.WHITE)
					.note(!Boolean.TRUE.equals(q.get("implemented")) ? "Not implemented on this world"
						: q.get("helper") == null ? "No step guide yet: shows the quest journal" : "")
					.tap(() -> plugin.select(quest));
				if (quest.equals(selected))
				{
					row.right("Helping", QuestOverviewPanel.PASS);
				}
				out.add(row);
			}
		});
		return out;
	}

	private static void requirements(List<Row> out, String title, List<QuestOverviewPanel.Row> rows)
	{
		if (rows.isEmpty())
		{
			return;
		}
		out.add(Row.heading(title));
		for (QuestOverviewPanel.Row r : rows)
		{
			out.add(new Row(r.text).colour(r.colour).note(r.tip));
		}
	}
}
