package javax.swing;

import java.util.ArrayList;
import java.util.List;

/** Buttons of which one is selected at a time. */
public class ButtonGroup {
	private final List<AbstractButton> buttons = new ArrayList<>();

	public void add(AbstractButton b) {
		buttons.add(b);
		b.group = this;
	}

	public void remove(AbstractButton b) {
		buttons.remove(b);
		b.group = null;
	}

	void selected(AbstractButton b) {
		for (AbstractButton o : buttons) {
			if (o != b) {
				o.setSelected(false);
			}
		}
	}
}
