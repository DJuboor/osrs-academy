package net.runelite.api.events;

import lombok.Data;
import net.runelite.api.Player;

/** RuneLite's GraphicChanged (a spotanim), for the local player only. */
@Data
public class GraphicChanged
{
	private Player actor;
}
