package net.runelite.client.game;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemQuantityChanged;
import net.runelite.api.events.ItemSpawned;
import net.runelite.api.events.NpcDespawned;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ServerNpcLoot;

/**
 * academy: an NPC's drop, for the loot tracker. OSRS's server names it (ServerNpcLoot); 530's doesn't, but a drop is
 * private to the killer when it lands, so an item appearing where a fighting NPC has just vanished is this player's. The
 * world often sends the drop in the same tick as the NPC's removal, and ground items come before the NPC update, so an
 * item that landed just before counts as well as one landing just after. The windows are in time, not ticks, so a
 * world's tick length (100 ms on dev, 400 ms on prod) doesn't change them: they are prod's 3 ticks and 2.
 */
@Singleton
public class LootManager
{
	/** How long after the NPC vanishes its drop may still land. */
	private static final long WINDOW_MS = 1200;

	private static final class Death
	{
		final NPCComposition npc;
		final WorldPoint at;
		final List<ItemStack> items = new ArrayList<>();
		final long until;

		Death(NPCComposition npc, WorldPoint at, long until)
		{
			this.npc = npc;
			this.at = at;
			this.until = until;
		}

		boolean covers(WorldPoint p)
		{
			int size = npc.getSize();
			return p.getPlane() == at.getPlane() && p.getX() >= at.getX() && p.getX() < at.getX() + size && p.getY() >= at.getY() && p.getY() < at.getY() + size;
		}
	}

	/** How long an item that landed is kept for an NPC that vanishes just after it. */
	private static final long BEFORE_MS = 800;

	private static final class Landed
	{
		final WorldPoint at;
		final ItemStack item;
		final long until;

		Landed(WorldPoint at, ItemStack item, long until)
		{
			this.at = at;
			this.item = item;
			this.until = until;
		}
	}

	/** The time, in ms (tests set it). */
	java.util.function.LongSupplier clock = System::currentTimeMillis;
	private final EventBus eventBus;
	private final List<Death> deaths = new ArrayList<>();
	private final List<Landed> recent = new ArrayList<>();

	@Inject
	private LootManager(EventBus eventBus)
	{
		this.eventBus = eventBus;
		eventBus.register(this);
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned event)
	{
		NPC npc = event.getNpc();
		if (npc.isInCombat())
		{
			NPCComposition composition = frozen(npc.getComposition());
			if (composition.getName() == null)
			{
				return; // a vanished NPC without its type: nobody to credit
			}
			Death death = new Death(composition, npc.getWorldLocation(), clock.getAsLong() + WINDOW_MS);
			for (Iterator<Landed> it = recent.iterator(); it.hasNext(); )
			{
				Landed landed = it.next();
				if (death.covers(landed.at))
				{
					death.items.add(landed.item);
					it.remove();
				}
			}
			deaths.add(death);
		}
	}

	@Subscribe
	public void onItemSpawned(ItemSpawned event)
	{
		landed(event.getTile().getWorldLocation(), event.getItem().getId(), event.getItem().getQuantity());
	}

	@Subscribe
	public void onItemQuantityChanged(ItemQuantityChanged event)
	{
		if (event.getNewQuantity() > event.getOldQuantity())
		{
			landed(event.getTile().getWorldLocation(), event.getItem().getId(), event.getNewQuantity() - event.getOldQuantity());
		}
	}

	private void landed(WorldPoint where, int id, int quantity)
	{
		for (Death death : deaths)
		{
			if (death.covers(where))
			{
				death.items.add(new ItemStack(id, quantity));
				return;
			}
		}
		recent.add(new Landed(where, new ItemStack(id, quantity), clock.getAsLong() + BEFORE_MS));
	}

	/**
	 * academy: a kill's drops that the world put straight into a container (rt4.AcademyLoot, from the server
	 * content.collectors.ContainerLoot), at the tile they'd have landed on: counted as if they had landed there.
	 */
	public static final class ContainerLoot
	{
		final WorldPoint at;
		final List<ItemStack> items;

		public ContainerLoot(WorldPoint at, List<ItemStack> items)
		{
			this.at = at;
			this.items = items;
		}
	}

	@Subscribe
	public void onContainerLoot(ContainerLoot event)
	{
		for (ItemStack item : event.items)
		{
			landed(event.at, item.getId(), item.getQuantity());
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		long now = clock.getAsLong();
		recent.removeIf(landed -> now > landed.until);
		for (Iterator<Death> it = deaths.iterator(); it.hasNext(); )
		{
			Death death = it.next();
			if (now >= death.until)
			{
				it.remove();
				if (!death.items.isEmpty())
				{
					eventBus.post(new ServerNpcLoot(death.npc, death.items));
				}
			}
		}
	}

	/**
	 * The NPC's composition as it is now: the loot is posted ticks later, by when the client may have let the vanished
	 * NPC's type go (its name read null, and the Loot Tracker failed on every kill).
	 */
	static NPCComposition frozen(NPCComposition c)
	{
		final int id = c.getId(), level = c.getCombatLevel(), size = c.getSize();
		final String name = c.getName();
		final String[] actions = c.getActions();
		return new NPCComposition()
		{
			@Override
			public int getId()
			{
				return id;
			}

			@Override
			public String getName()
			{
				return name;
			}

			@Override
			public int getCombatLevel()
			{
				return level;
			}

			@Override
			public int getSize()
			{
				return size;
			}

			@Override
			public String[] getActions()
			{
				return actions;
			}
		};
	}
}
