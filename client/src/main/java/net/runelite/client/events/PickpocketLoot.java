package net.runelite.client.events;

import java.util.Collection;
import lombok.Value;
import net.runelite.client.game.ItemStack;

/** academy: what a pickpocket took, from the world (rt4.AcademyLoot), for the Loot Tracker's PICKPOCKET records. */
@Value
public class PickpocketLoot
{
	String name;
	int combatLevel;
	Collection<ItemStack> items;
}
