package net.runelite.client.plugins.notes;

import java.util.ArrayList;
import java.util.List;
import rt4.AcademyPhonePanel;

/**
 * The sidebar panel in the phone's form (rt4.AcademyPhonePanel; the phone has no text area): the notes a line a row. The
 * first row adds a note; a tap on a note asks for what it becomes, and nothing typed removes it. Kept where the
 * desktop's panel keeps its text (NotesConfig.notesData).
 */
final class NotesPhone implements AcademyPhonePanel
{
	private final NotesConfig config;

	NotesPhone(NotesConfig config)
	{
		this.config = config;
	}

	@Override
	public String name()
	{
		return "Notes";
	}

	@Override
	public List<Row> rows()
	{
		List<String> notes = lines(config.notesData());
		List<Row> out = new ArrayList<>();
		out.add(new Row("Add a note").note(notes.isEmpty() ? "Nothing written yet" : "Tap a note to change it").ask("A note", text -> set(notes.size(), text)));
		for (int i = 0; i < notes.size(); i++)
		{
			int at = i;
			out.add(new Row(notes.get(i)).wrapped().ask("What it becomes (nothing removes it)", text -> set(at, text)));
		}
		return out;
	}

	/** The notes with line [at] now [text]: added past the last, gone when empty. */
	private void set(int at, String text)
	{
		config.notesData(with(config.notesData(), at, text));
	}

	static String with(String data, int at, String text)
	{
		List<String> notes = lines(data);
		if (at < notes.size())
		{
			notes.remove(at);
		}
		if (!text.trim().isEmpty())
		{
			notes.add(Math.min(at, notes.size()), text.trim());
		}
		return String.join("\n", notes);
	}

	private static List<String> lines(String data)
	{
		List<String> out = new ArrayList<>();
		for (String line : (data == null ? "" : data).split("\n"))
		{
			if (!line.trim().isEmpty())
			{
				out.add(line.trim());
			}
		}
		return out;
	}
}
