package net.runelite.client.events;

import lombok.Value;

/** Outcomes with no PickpocketLoot line. Empty pockets are successful when stunTicks is zero. */
@Value
public class ThievingResult
{
	public enum Kind { PICK, STALL, CHEST }

	Kind kind;
	int stunTicks;
	String target;
}
