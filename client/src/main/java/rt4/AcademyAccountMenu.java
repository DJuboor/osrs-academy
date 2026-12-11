package rt4;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * academy: the login screen's "Choose account" dropdown, drawn as 530's right-click menu (MiniMenu: a 0x5d5447 box, the
 * title on a black bar, rows 15 px apart): "Play as <name>" for each remembered account with a × beside it that removes
 * it from this computer (after a confirm), then "Add account". Its geometry and hit tests, apart from the drawing.
 * Welcome back's own (character first) is "Choose character": the account's characters by name, no ×,
 * then its extra rows (Add account, Remove ... from this computer).
 */
final class AcademyAccountMenu {
	static final String TITLE = "Choose account", CHARACTER_TITLE = "Choose character", ADD = "Add account", X = "×";
	static final int ROW = 15, X_GAP = 10;

	final List<String> names;
	final String title;
	final boolean removable;
	private final List<String> extras;
	private final java.util.function.UnaryOperator<String> label;
	final int x, y, w, h;
	private final int xWidth;

	/** The menu's right edge at [right], its top at [top]; [width] measures text in the menu's font (b12). */
	AcademyAccountMenu(List<String> names, int right, int top, ToIntFunction<String> width) {
		this(TITLE, names, AcademyAccountMenu::label, java.util.Collections.singletonList(ADD), true, right, top, width);
	}

	/** A menu titled [title] of [names] (each drawn as [label] gives it, with a × when [removable]), then [extras]. */
	AcademyAccountMenu(String title, List<String> names, java.util.function.UnaryOperator<String> label, List<String> extras, boolean removable,
		int right, int top, ToIntFunction<String> width) {
		this.title = title;
		this.names = new ArrayList<>(names);
		this.label = label;
		this.extras = new ArrayList<>(extras);
		this.removable = removable;
		xWidth = removable ? width.applyAsInt(X) : 0;
		int widest = 0;
		for (String e : extras) {
			widest = Math.max(widest, width.applyAsInt(e));
		}
		for (String n : names) {
			widest = Math.max(widest, width.applyAsInt(label.apply(n)));
		}
		w = Math.max(width.applyAsInt(title), widest + (removable ? X_GAP + xWidth : 0)) + 8;
		h = rows() * ROW + 22;
		x = right - w;
		y = top;
	}

	static String label(String name) {
		return "Play as " + name;
	}

	int rows() {
		return names.size() + extras.size();
	}

	/** Row [i]'s text: a name's, or an extra row (Add account, ...). */
	String text(int i) {
		return i < names.size() ? label.apply(names.get(i)) : extras.get(i - names.size());
	}

	/** Row [i]'s baseline. */
	int baseline(int i) {
		return y + 31 + i * ROW;
	}

	/** The × column's left edge. */
	int xLeft() {
		return x + w - 4 - xWidth;
	}

	/** The row under (px, py), or -1 (the title bar and outside). */
	int rowAt(int px, int py) {
		if (px < x || px >= x + w || py < y + 19) {
			return -1;
		}
		int i = (py - (y + 19)) / ROW;
		return i < rows() ? i : -1;
	}

	/** Whether (px, py) is on an account row's ×. */
	boolean onX(int px, int py) {
		int i = rowAt(px, py);
		return removable && i >= 0 && i < names.size() && px >= xLeft() - 4;
	}

	boolean contains(int px, int py) {
		return px >= x && px < x + w && py >= y && py < y + h;
	}
}
