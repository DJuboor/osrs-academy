package net.runelite.client.events;

import java.util.Collection;
import lombok.Value;
import net.runelite.api.NPCComposition;
import net.runelite.client.game.ItemStack;

/** An NPC's drop for this player (RuneLite's event; here from this client's LootManager). */
@Value
public class ServerNpcLoot
{
	NPCComposition composition;
	Collection<ItemStack> items;
}
