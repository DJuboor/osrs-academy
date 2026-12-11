package net.runelite.api.events;

import lombok.Value;
import net.runelite.api.NPC;

/** RuneLite's NpcSpawned (from this client's per-tick look at the NPC list). */
@Value
public class NpcSpawned
{
	NPC npc;
}
