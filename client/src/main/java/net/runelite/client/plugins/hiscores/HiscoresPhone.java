package net.runelite.client.plugins.hiscores;

import java.awt.Color;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import rt4.AcademyPhonePanel;

/**
 * The sidebar panel in the phone's form (rt4.AcademyPhonePanel): a row that asks for a name, and the page of the character
 * last looked up (by that row, or by "Lookup" on a player's menu), as rows.
 */
final class HiscoresPhone implements AcademyPhonePanel
{
	private static final Color GREY = new Color(0x9c, 0x94, 0x84);
	private static final NumberFormat NUMBER = NumberFormat.getIntegerInstance(Locale.US);

	private final HiscoresPlugin plugin;
	private volatile String looking, message;
	private volatile HiscoresProfile profile;

	HiscoresPhone(HiscoresPlugin plugin)
	{
		this.plugin = plugin;
	}

	void loading(String name)
	{
		profile = null;
		message = null;
		looking = name;
	}

	void message(String text)
	{
		looking = null;
		message = text;
	}

	void show(HiscoresProfile p)
	{
		looking = null;
		message = null;
		profile = p;
	}

	@Override
	public String name()
	{
		return "Look up a player";
	}

	@Override
	public List<Row> rows()
	{
		List<Row> out = new ArrayList<>();
		out.add(new Row("Search for a player").note("Or hold a finger on one and pick Lookup").ask("The player's name", plugin::lookup));
		HiscoresProfile p = profile;
		if (looking != null)
		{
			out.add(new Row("Reading " + HiscoresProfile.shown(looking) + "'s hiscores...").colour(GREY));
		}
		else if (message != null)
		{
			out.add(new Row(message).colour(GREY));
		}
		else if (p != null)
		{
			out.add(Row.heading(HiscoresProfile.shown(p.name) + (p.combat != null ? "  (combat " + p.combat + ")" : "")));
			for (HiscoresProfile.Skill s : p.skills)
			{
				out.add(new Row(s.skill).note(NUMBER.format(s.xp) + " XP" + (s.rank != null ? ", rank " + NUMBER.format(s.rank) : "")).right(NUMBER.format(s.level), null));
			}
			out.add(Row.heading("Account value"));
			out.add(new Row(NUMBER.format(p.wealth.value) + " gp").note(p.wealth.rank != null ? "rank " + NUMBER.format(p.wealth.rank) : ""));
			if (p.wealth.top != null)
			{
				for (HiscoresProfile.Item it : p.wealth.top)
				{
					out.add(new Row(it.name).note(it.count > 1 ? "x " + NUMBER.format(it.count) : "").right(NUMBER.format(it.value) + " gp", null));
				}
			}
			out.add(Row.heading("Boss kills"));
			for (HiscoresProfile.Kill k : p.kills)
			{
				out.add(new Row(k.boss).right(NUMBER.format(k.count), null));
			}
			out.add(Row.heading("Collection log  " + p.log.have + " / " + p.log.of));
			if (p.log.categories != null)
			{
				for (HiscoresProfile.Category c : p.log.categories)
				{
					out.add(new Row(c.name).note(c.tab).right(c.have + " / " + c.of, null));
				}
			}
			out.add(Row.heading("Quest speedruns"));
			for (HiscoresProfile.Run r : p.speedruns)
			{
				out.add(new Row(r.quest).note(r.rank != null ? "rank " + r.rank + (r.of != null ? " of " + r.of : "") : "").right(p.time(r.ticks), null));
			}
		}
		return out;
	}
}
