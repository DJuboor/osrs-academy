package net.runelite.client.plugins.bankedexperience;

import java.awt.Color;
import java.awt.Image;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import net.runelite.api.Experience;
import net.runelite.api.Skill;
import net.runelite.client.util.QuantityFormatter;
import rt4.AcademyPhonePanel;

/** academy: the Banked Experience panel on the phone: the skill, the bank's items and their XP, an item's uses behind a tap on it, and the secondaries. */
class BankedExperiencePhone implements AcademyPhonePanel
{
	private static final Color GREY = new Color(0x9c9484), SHORT = new Color(0xe06050);

	private final BankedExperiencePlugin plugin;
	private final BiFunction<Integer, Integer, Image> images; // an item's picture with its count
	private final Map<Long, Image> pictures = new HashMap<>();
	private boolean choosing = true; // the list of skills is up
	private int item = -1; // the item whose uses are up

	BankedExperiencePhone(BankedExperiencePlugin plugin, BiFunction<Integer, Integer, Image> images)
	{
		this.plugin = plugin;
		this.images = images;
	}

	@Override
	public String name()
	{
		return "Banked XP";
	}

	@Override
	public List<Row> rows()
	{
		List<Row> out = new ArrayList<>();
		if (choosing || plugin.getSkill() == null)
		{
			out.add(Row.heading("Choose a skill"));
			for (Skill s : BankedExperiencePlugin.SKILLS)
			{
				out.add(new Row(s.getName()).tap(() ->
				{
					choosing = false;
					item = -1;
					plugin.open(s);
				}));
			}
			return out;
		}
		plugin.wanted();
		out.add(new Row("Skill").right(plugin.getSkill().getName(), null).tap(() -> choosing = true));
		String message = plugin.message();
		if (message != null)
		{
			out.add(new Row(message).colour(GREY).wrapped());
			return out;
		}
		BankedXp banked = plugin.banked();
		BankedXp.Item open = banked.shown().stream().filter(i -> i.id == item).findFirst().orElse(null);
		if (open != null)
		{
			uses(out, banked, open);
			return out;
		}
		double total = banked.total();
		int endXp = BankedExperiencePlugin.endXp(plugin.xp(), total);
		out.add(new Row("Total banked").right(xp(total), null));
		out.add(new Row("Level").right(plugin.level() + " to " + Experience.getLevelForXp(endXp), null));
		out.add(Row.heading("Items"));
		for (BankedXp.Item i : banked.shown())
		{
			BankedXp.Use use = banked.chosen(i);
			boolean off = banked.ignored(i) || use == null;
			out.add(new Row(i.name + " x " + QuantityFormatter.formatNumber(banked.amount(i))).icon(picture(i.id, banked.amount(i))).colour(off ? GREY : null)
				.note(banked.ignored(i) ? "Ignored" : use == null ? "Unusable at current level" : use.name + "   " + xp(use.xp) + " each")
				.right(off ? "" : xp(banked.xp(i)), null).tap(() -> item = i.id));
		}
		Map<Integer, BankedXp.Need> needs = banked.secondaries();
		if (!needs.isEmpty())
		{
			out.add(Row.heading("Secondaries"));
			needs.forEach((id, n) -> out.add(new Row(n.name).icon(picture(id, 1)).note(QuantityFormatter.formatNumber(n.banked) + " banked")
				.right(QuantityFormatter.formatNumber(n.needed), n.banked >= n.needed ? Color.GREEN : SHORT)));
		}
		return out;
	}

	private void uses(List<Row> out, BankedXp banked, BankedXp.Item open)
	{
		out.add(new Row("All items").tap(() -> item = -1));
		out.add(new Row(open.name + " x " + QuantityFormatter.formatNumber(banked.amount(open))).icon(picture(open.id, banked.amount(open))).right(xp(banked.xp(open)), null));
		boolean ignored = banked.ignored(open);
		out.add(new Row("Counted in the total").right(ignored ? "No" : "Yes", ignored ? GREY : Color.GREEN).tap(() -> plugin.ignore(open, !ignored)));
		out.add(Row.heading(plugin.getSkill() == Skill.PRAYER ? "Activity for all bones" : "Activity"));
		for (BankedXp.Use u : banked.uses(open))
		{
			boolean on = u == banked.chosen(open);
			out.add(new Row(u.name).icon(picture(u.makes == null ? open.id : u.makes.id, 1)).note("Level " + u.level + "   " + xp(u.xp) + (u.take > 1 ? " from " + u.take : ""))
				.right(on ? "Chosen" : "", Color.GREEN).tap(() -> plugin.pick(open, u)));
		}
	}

	private static String xp(double xp)
	{
		return BankedCalculatorPanel.XP_FORMAT_COMMA.format(xp) + " xp";
	}

	private Image picture(int id, int amount)
	{
		return pictures.computeIfAbsent((long) id << 32 | amount, k -> images.apply(id, amount));
	}
}
