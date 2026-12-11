package net.runelite.api.events;

import lombok.Value;
import net.runelite.api.NPC;

/** An NPC left the scene (RuneLite's event). */
@Value
public class NpcDespawned
{
	NPC npc;
}
