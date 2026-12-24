package core.game.node.entity.combat;

import core.game.event.SelfDeathEvent;
import core.game.container.Container;
import core.game.container.ContainerType;
import core.game.node.Node;
import core.game.node.entity.Entity;
import core.game.node.entity.impl.Animator;
import core.game.node.entity.impl.PulseType;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.node.entity.player.link.IronmanMode;
import core.game.node.entity.player.link.audio.Audio;
import core.game.node.entity.player.link.prayer.PrayerType;
import core.game.node.item.Item;
import core.game.system.task.NodeTask;
import core.game.system.task.Pulse;
import core.game.world.GameWorld;
import core.game.world.map.Location;
import core.game.world.map.zone.ZoneType;

import static core.api.ContentAPIKt.playGlobalAudio;

/**
 * Handles an entity death task.
 * @author Emperor
 */
public final class DeathTask extends NodeTask {

	/**
	 * The death task singleton.
	 */
	private static final DeathTask SINGLETON = new DeathTask();

	/** academy: on a dying player whose death is a safe one: where they wake, or true for the usual place. */
	private static final String SAFE = "state:death:safe";

	/**
	 * Constructs a new {@code DeathTask} {@Code Object}.
	 */
	private DeathTask() {
		super(1);
	}

	@Override
	public void start(Node node, Node... n) {
		Entity e = (Entity) node;
		// NodeTask.schedule starts the pulse and PulseManager.run starts it again.
		// Dispatch one death per entity, including the boss and prayer callbacks.
		if (isDead(e)) return;
		e.getWalkingQueue().reset();
		e.setAttribute("state:death", true);
		e.setAttribute("tick:death", GameWorld.getTicks());
		// academy: a death is as safe as the place it began in: the game may end, and its zone be left, before it is over
		if (e instanceof Player && (e.getProperties().isSafeZone() || ((Player) e).getZoneMonitor().getType() == ZoneType.SAFE.getId())) e.setAttribute(SAFE, true);
		e.lock(50);
		e.face(null);
		Entity killer = n.length > 0 ? (Entity) n[0] : e;
		if (e instanceof NPC) {
			killer.removeAttribute("combat-time");
			Audio audio = e.asNpc().getAudio(2);
			if (audio != null) {
				playGlobalAudio(e.getLocation(), audio.id);
			}
		}
		e.graphics(Animator.RESET_G);
		e.visualize(e.getProperties().getDeathAnimation(), e.getProperties().deathGfx);
		e.getAnimator().forceAnimation(e.getProperties().getDeathAnimation());
		e.commenceDeath(killer);
		e.getImpactHandler().setDisabledTicks(50);
	}

	@Override
	public boolean exec(Node node, Node... n) {
		Entity e = (Entity) node;
		int ticks = e.getProperties().getDeathAnimation().getDuration();
		if (ticks < 1 || ticks > 30) {
			ticks = 6;
		}
		return e.getAttribute("tick:death", -1) <= GameWorld.getTicks() - ticks;
	}

	@Override
	public void stop(Node node, Node... n) {
		Entity e = (Entity) node;
		Entity killer = n.length > 0 ? (Entity) n[0] : e;
		e.removeAttribute("state:death");
		e.removeAttribute("tick:death");
		Object safe = e.getAttribute(SAFE);
		Location spawn = safe instanceof Location ? (Location) safe : e.getProperties().isSafeZone() ? e.getProperties().safeRespawn : e.getProperties().getSpawnLocation();
		e.getAnimator().forceAnimation(Animator.RESET_A);
		e.getProperties().setTeleportLocation(spawn);
		e.unlock();
		Object rolls = e instanceof core.game.node.entity.npc.NPC ? platform.rl.Rolls.own((core.game.node.entity.npc.NPC) e) : null; // academy: a boss chamber's NPC drops from its own rolls (platform.rl.Rolls.area)
		try { e.finalizeDeath(killer); } finally { platform.rl.Rolls.exit(rolls); e.removeAttribute(SAFE); }
		e.getImpactHandler().getNpcImpactLog().clear();// check if this needs to be before finalize
		e.getImpactHandler().getPlayerImpactLog().clear();// check if this needs to be before finalize
		e.getImpactHandler().getDealtToPlayers().clear(); // academy: as the logs above
		e.getImpactHandler().setDisabledTicks(4);
		e.dispatch(new SelfDeathEvent(killer));
	}

	@Override
	public boolean removeFor(String s, Node node, Node... n) {
		return false;
	}

	/**
	 * Gets the player's death containers.
	 * @param player The player.
	 * @return The containers, index 0 = kept items, index 1 = lost items.
	 */
	public static Container[] getContainers(Player player) {
		return getContainers(player, content.item.PvpRules.inPvpZone(player)); // academy: as a death where the player stands would have it
	}

	/** academy: [pvp] is a death under the PvP rule (content.item.PvpRules.pvpDeath): 2009's kept three decide for everything, and nothing is always kept. */
	public static Container[] getContainers(Player player, boolean pvp) {
		Container[] containers = new Container[3]; // academy: [2] holds content.item.KeptOnDeath's, kept beyond the normal count
		Container wornItems = new Container(42, ContainerType.ALWAYS_STACK);
		Container alwaysKept = new Container(42, ContainerType.DEFAULT); // academy: taken out before the most valuable are chosen
		for (Container held : new Container[] { player.getInventory(), player.getEquipment() }) {
			for (Item item : held.toArray()) {
				if (item == null) continue;
				if (!pvp && content.item.KeptOnDeath.isAlwaysKept(item.getId())) alwaysKept.add(new Item(item.getId(), item.getAmount(), item.getCharge()), false);
				else wornItems.add(item, false);
			}
		}
		containers[2] = alwaysKept;
		int count = 3;
		if (player.getSkullManager().isSkulled()) {
			count -= 3;
		}
		if (player.getPrayer().get(PrayerType.PROTECT_ITEMS)) {
			count += 1;
		}
		Container keptItems = new Container(count, ContainerType.NEVER_STACK);
		containers[0] = keptItems;
		if (player.getIronmanManager().getMode() != IronmanMode.ULTIMATE) {
			for (int i = 0; i < count; i++) {
				for (int j = 0; j < 42; j++) {
					Item item = wornItems.get(j);
					if (item != null) {
						for (int x = 0; x < count; x++) {
							Item kept = keptItems.get(x);
							if (kept == null || kept != null && kept.getDefinition().getAlchemyValue(true) <= item.getDefinition().getAlchemyValue(true)) {
								keptItems.replace(new Item(item.getId(), 1, item.getCharge()), x);
								x++;
								while (x < count) {
									Item newKept = keptItems.get(x);
									keptItems.replace(kept, x++);
									kept = newKept;
								}
								if (kept != null) {
									wornItems.add(kept, false);
								}
								item = wornItems.get(j);
								wornItems.replace(new Item(item.getId(), item.getAmount() - 1, item.getCharge()), j);
								break;
							}
						}
					}
				}
			}
		}
		containers[1] = new Container(42, ContainerType.DEFAULT);
		containers[1].addAll(wornItems);
		return containers;
	}

	/**
	 * Starts the death task for an entity.
	 * @param entity The entity.
	 * @param killer The entity's killer.
	 */
	@SuppressWarnings("deprecation")
	public static void startDeath(Entity entity, Entity killer) {
		if (!isDead(entity)) {
			if (killer == null) {
				killer = entity;
			}
			Pulse pulse = new DeathTask().schedule(entity, killer);
			entity.getPulseManager().run(pulse, PulseType.STRONG);
		}
	}

	/**
	 * Checks if the entity is dead.
	 * @param e The entity.
	 * @return {@code True} if so.
	 */
	public static boolean isDead(Entity e) {
		if (e instanceof NPC) return ((NPC) e).getRespawnTick() > GameWorld.getTicks() || e.getAttribute("state:death", false);
		else return e.getAttribute("state:death", false);
	}

	/** academy: a game that lets go of [player] while they die there keeps the death a safe one; they wake at [respawn]. */
	public static void keepSafe(Player player, Location respawn) {
		if (isDead(player)) player.setAttribute(SAFE, respawn);
	}

	/** academy: whether the death [player] is in the middle of is a safe one, wherever it ends. */
	public static boolean isSafe(Player player) {
		return player.getAttribute(SAFE) != null;
	}

	/**
	 * Gets the singleton.
	 * @return The singleton.
	 */
	public static DeathTask getSingleton() {
		return SINGLETON;
	}

}
