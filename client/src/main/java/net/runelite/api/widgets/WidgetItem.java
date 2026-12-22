package net.runelite.api.widgets;

import java.awt.Rectangle;
import lombok.Value;

/**
 * academy: an item in an interface slot, as RuneLite's WidgetItem: an IF1 inventory's slot (the inventory, worn
 * items) or an IF3 item component (the bank). Its widget is a component id (interface << 16 | child).
 */
@Value
public class WidgetItem
{
	int id;
	int quantity;
	/** The slot (RuneLite's index): an IF1 inventory's slot, an IF3 item's created component index. */
	int index;
	int widgetId;
	/** Where it was drawn on the canvas this frame, null if it wasn't. */
	Rectangle canvasBounds;
	/** The part of the canvas it was drawn in (a scrolled bank's rows end at the list's edge), null with the bounds. */
	Rectangle clip;
}
