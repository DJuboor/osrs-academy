package net.runelite.client.plugins.droptable;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import rt4.AcademyPhonePanel;

/**
 * The sidebar panel in the phone's form (rt4.AcademyPhonePanel): a row that asks for a monster's name, and the drops of the
 * monster last looked up (by that row, or by "Drops" on a monster's menu): each item with its quantity, its rate and
 * what one is worth.
 */
final class DropTablePhone implements AcademyPhonePanel
{
	private static final Color GREY = new Color(0x9c, 0x94, 0x84);

	private final DropTablePlugin plugin;
	private volatile String looking, message;
	private volatile DropTable table;
	private volatile int world;
	private final java.util.Map<String, java.awt.Image> pictures = new java.util.HashMap<>(); // a drop's picture, made once

	DropTablePhone(DropTablePlugin plugin)
	{
		this.plugin = plugin;
	}

	void loading(String name)
	{
		table = null;
		message = null;
		looking = name;
	}

	void message(String text)
	{
		looking = null;
		message = text;
	}

	void show(DropTable t, int world)
	{
		pictures.clear();
		looking = null;
		message = null;
		this.world = world;
		table = t;
	}

	@Override
	public String name()
	{
		return "Look up drops";
	}

	@Override
	public List<Row> rows()
	{
		List<Row> out = new ArrayList<>();
		out.add(new Row("Search for a monster").note("Or hold a finger on one and pick Drops").ask("The monster's name", name -> plugin.lookup(-1, name)));
		DropTable t = table;
		if (looking != null)
		{
			out.add(new Row("Reading " + looking + "'s drops...").colour(GREY));
		}
		else if (message != null)
		{
			out.add(new Row(message).colour(GREY));
		}
		else if (t != null)
		{
			out.add(Row.heading(t.getTitle() + (t.getLevel() > 0 ? "  (level " + t.getLevel() + ")" : "")));
			out.add(new Row(t.note(rt4.AcademyHop.number(world))).colour(GREY));
			for (DropTable.Drop d : t.getDrops())
			{
				String note = (d.getQuantity() == null || d.getQuantity().isEmpty() ? "" : "x " + d.getQuantity()) + (d.getValue() == null || d.getValue().isEmpty() ? "" : "   " + d.getValue() + " gp each");
				out.add(new Row(d.getName()).note(note.trim()).right(d.getRate(), null)
					.icon(pictures.computeIfAbsent(d.getItem() + "|" + d.getName() + "|" + d.getQuantity(), k -> plugin.image(d))));
			}
		}
		return out;
	}
}
