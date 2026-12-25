package net.runelite.client.plugins.updates;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import net.runelite.client.ui.ColorScheme;
import rt4.AcademyPhonePanel;

/** The updates in the phone's form (it has no sidebar): rows of the plugin sheet, read when the sheet opens on them. */
final class UpdatesPhone implements AcademyPhonePanel
{
	private static final Color GREY = new Color(0x9c, 0x94, 0x84);
	private static final long AGAIN_MS = 60_000;
	private final Callable<List<UpdateList.Update>> source;
	private volatile List<UpdateList.Update> updates;
	private volatile boolean failed;
	private long asked;

	UpdatesPhone(Callable<List<UpdateList.Update>> source)
	{
		this.source = source;
	}

	@Override
	public String name()
	{
		return "Updates";
	}

	@Override
	public List<Row> rows()
	{
		long now = System.currentTimeMillis();
		if (now - asked > AGAIN_MS)
		{
			asked = now;
			new Thread(() ->
			{
				try
				{
					updates = source.call();
				}
				catch (Exception e)
				{
					failed = true;
					System.err.println("updates: not read: " + e);
				}
			}, "academy-updates").start();
		}
		List<Row> out = new ArrayList<>();
		List<UpdateList.Update> all = updates;
		if (all == null || all.isEmpty())
		{
			out.add(new Row(all != null ? "No updates listed on this world" : failed ? "The world did not answer" : "Loading...").colour(GREY));
			return out;
		}
		for (UpdateList.Update u : all)
		{
			Row title = new Row(u.title == null ? "" : u.title).wrapped().right(u.fresh ? "New" : "", ColorScheme.BRAND_ORANGE);
			out.add(Row.heading(u.when()));
			out.add(u.fresh ? title.colour(ColorScheme.BRAND_ORANGE) : title);
			for (String note : u.notes)
			{
				out.add(new Row("- " + note).wrapped().colour(GREY));
			}
		}
		return out;
	}
}
