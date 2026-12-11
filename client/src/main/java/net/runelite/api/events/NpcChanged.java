package net.runelite.api.events;

import lombok.Value;
import net.runelite.api.NPC;

/** RuneLite's NpcChanged (from this client's per-tick look at the NPC list). */
@Value
public class NpcChanged
{
	NPC npc;
}
