package content.area.wilderness;

import core.game.node.entity.Entity;
import core.game.node.entity.combat.ImpactHandler.HitsplatType;
import core.game.node.entity.impl.Projectile;
import core.game.node.entity.npc.AbstractNPC;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.system.task.Pulse;
import core.game.world.GameWorld;
import core.game.world.map.Location;
import core.game.world.map.RegionManager;
import core.game.world.map.path.Path;
import core.game.world.map.path.Pathfinder;
import core.plugin.Initializable;
import core.tools.RandomFunction;

import static core.api.ContentAPIKt.*;

/**
 * Handles the Dark Energy Core NPC.
 * @author Emperor, Player Name
 *
 * academy: 25 hitpoints (2009 wiki, npc_configs). Every 2 ticks it leeches 5-13 from each player within a tile
 * of it, through prayer, and heals the beast the whole of it (2009: "Any damage this deals will heal the beast"; OSRS
 * heals half). The range: 13 the 2009 infobox's max hit and OSRS's, 5 OSRS's least. After three leech turns (6 ticks)
 * with nobody next to it, it jumps to the beast's target within 8 tiles, unattackable in the air for 2 ticks (2009:
 * "the Core cannot be attacked while it is jumping after a player"). Unsourced and kept as found: the 8 tiles, the three
 * empty turns, and poison slowing it.
 */
@Initializable
public final class DarkEnergyCoreNPC extends AbstractNPC {

	/**
	 * academy: the least and the most a leech takes.
	 */
	public static final int MIN_HIT = 5, MAX_HIT = 13;

	/**
	 * The corporeal beast.
	 */
	private NPC master;

	/**
	 * The amount of ticks.
	 */
	private int ticks = 0;

	/**
	 * The amount of failed attacks.
	 */
	private int fails = 0;

	/**
	 * Constructs a new {@code DarkEnergyCoreNPC} {@code Object}.
	 */
	public DarkEnergyCoreNPC() {
		this(8127, null);
	}

	/**
	 * Constructs a new {@code DarkEnergyCoreNPC} {@code Object}.
	 *
	 * @param id The NPC id.
	 * @param location The location.
	 */
	public DarkEnergyCoreNPC(int id, Location location) {
		super(id, location, false);
	}

	@Override
	public AbstractNPC construct(int id, Location location, Object... objects) {
		DarkEnergyCoreNPC core = new DarkEnergyCoreNPC(id, location);
		if (objects.length > 0) {
			core.master = (NPC) objects[0];
		}
		core.setRespawn(false);
		return core;
	}

	@Override
	public boolean canStartCombat(Entity victim) {
		return false; //No combat needed.
	}

	@Override
	public void handleTickActions() {
		ticks++;
		boolean poisoned = isPoisoned(this);
		if (isStunned(this) || isInvisible()) {
			return;
		}
		if (fails == 0 && poisoned && (ticks % 100) != 0) {
			return;
		}
		if (ticks % 2 == 0) {
			boolean jump = true;
			for (Player p : CorporealBeastNPC.byIndex(location, core.game.world.map.MapDistance.RENDERING.getDistance())) { // academy: in index order
				if (p.getLocation().withinDistance(getLocation(), 1)) {
					jump = false;
					int hit = MIN_HIT + RandomFunction.random(MAX_HIT - MIN_HIT + 1);
					p.getImpactHandler().manualHit(master, hit, HitsplatType.NORMAL);
					master.getSkills().heal(hit);
					p.getPacketDispatch().sendMessage("The dark core creature steals some life from you for its master.");
				}
			}
			if (jump) {
				Entity victim = master.getProperties().getCombatPulse().getVictim();
				if (++fails >= 3 && victim != null && getLocation().withinDistance(victim.getLocation(), 8)) {
					Path path = Pathfinder.find(getLocation(), victim.getLocation(), 1);
					if (path.isSuccessful() || !path.isMoveNear()) {
						jump(victim.getLocation());
						fails = 0;
					}
				}
			} else {
				fails = 0;
			}
		}
	}

	/**
	 * Handles jumping towards a new location.
	 * @param location The location.
	 */
	private void jump(final Location location) {
		setInvisible(true);
		Projectile.create(getLocation(), location, 1828, 0, 0, 0, 60, 20, 0).send();
		GameWorld.getPulser().submit(new Pulse(2, this) {
			@Override
			public boolean pulse() {
				getProperties().setTeleportLocation(location);
				setInvisible(false);
				return true;
			}
		});
	}

	@Override
	public int[] getIds() {
		return new int[]{8127};
	}
}
