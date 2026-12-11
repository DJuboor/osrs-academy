package rt4;

import java.awt.Color;
import java.util.List;

/**
 * A plugin's side panel in the phone's form: what the desktop shows in the sidebar (a quest's steps, the loot of a
 * trip, the XP of a session) as rows of the phone's plugin sheet (AcademyPhonePlugins), behind the plugin's own row there.
 * The plugin gives the rows as they are now; the sheet asks again every half second while the panel is up.
 */
public interface AcademyPhonePanel {
	/** A row: a heading, or a line of text with a smaller note under it and a value at its right; a tap runs [tap]. */
	final class Row {
		public String text = "", note = "", right = "";
		public Color colour, rightColour;
		public boolean heading, wrap; // wrap: the text runs on over as many lines as it needs (a quest's step)
		public Runnable tap;
		/** A picture at the row's left (an item, as the game draws it: 36 by 32), or null. */
		public java.awt.Image icon;
		/** A tap asks for a typed line (the label, what is in it), which goes to [typed]. */
		public String ask;
		public java.util.function.Consumer<String> typed;

		public Row(String text) {
			this.text = text == null ? "" : text;
		}

		public static Row heading(String text) {
			Row r = new Row(text);
			r.heading = true;
			return r;
		}

		public Row note(String s) {
			note = s == null ? "" : s;
			return this;
		}

		public Row right(String s, Color c) {
			right = s == null ? "" : s;
			rightColour = c;
			return this;
		}

		public Row colour(Color c) {
			colour = c;
			return this;
		}

		public Row icon(java.awt.Image image) {
			icon = image;
			return this;
		}

		public Row wrapped() {
			wrap = true;
			return this;
		}

		public Row tap(Runnable r) {
			tap = r;
			return this;
		}

		public Row ask(String label, java.util.function.Consumer<String> to) {
			ask = label;
			typed = to;
			return this;
		}
	}

	/** The panel's name: its row in the plugin's settings and its title. */
	String name();

	List<Row> rows();
}
