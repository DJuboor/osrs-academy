package net.runelite.api.events;

import lombok.Value;

/** academy: RuneLite's VarbitChanged for a varp the world set (VarpDomain.set): its id and new value. */
@Value
public class VarbitChanged
{
	private final int varpId;
	private final int value;
}
