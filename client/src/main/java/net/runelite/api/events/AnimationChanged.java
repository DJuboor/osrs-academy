package net.runelite.api.events;

import lombok.Data;
import net.runelite.api.Player;

/** RuneLite's AnimationChanged, for the local player only (this client has no Actor for other players). */
@Data
public class AnimationChanged
{
	private Player actor;
}
