package content.area.wilderness;

import content.data.BossKillCounter;
import core.game.node.entity.Entity;
import core.game.node.entity.combat.*;
import core.game.node.entity.combat.ImpactHandler.HitsplatType;
import core.game.node.entity.combat.equipment.SwitchAttack;
import core.game.node.entity.combat.equipment.Weapon;
import core.game.node.entity.combat.equipment.WeaponInterface;
import core.game.node.entity.impl.Projectile;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.npc.NPCBehavior;
import core.game.node.entity.npc.agg.AggressiveBehavior;
import core.game.node.entity.npc.agg.AggressiveHandler;
import core.game.node.entity.player.Player;
import core.game.node.entity.skill.Skills;
import core.game.system.task.Pulse;
import core.game.world.GameWorld;
import core.game.world.map.Location;
import core.game.world.map.RegionManager;
import core.game.world.map.zone.ZoneBorders;
import core.game.world.update.flag.context.Animation;
import core.game.world.update.flag.context.Graphics;
import core.plugin.Initializable;
import core.tools.RandomFunction;
import org.rs09.consts.NPCs;

import java.util.ArrayList;
import java.util.List;

/**
 * Handles the Corporeal beast NPC.
 * @author Emperor
 *
 * academy: the 2009 beast. Sources: the 2009 wiki snapshot (archive/wiki-2009-local: Corporeal_Beast~258722,
 * Dark_energy_core, Ruby_bolts_(e), 15_October), the OSRS wiki (Corporeal Beast/Strategies, Dark energy core) where 2009
 * is silent.
 * - 2,000 hitpoints; at most 100 a hit (2009: "the Corporeal Beast can only receive 100 damage maximum").
 * - Half damage from melee and ranged but a spear's or halberd's stab ({@link #landsWhole}); magic whole (OSRS).
 * - Melee 51 (only when adjacent: the handler's melee-distance rule), magic 65, the draining magic 55 (Magic, Prayer or
 *   Summoning by 1-2: amount from OSRS, the skills from 2009), all 2009 max hits. Protect from melee blocks the melee;
 *   protect from magic takes 40% off every magic attack (2009: "only 40%").
 * - The splash: lands on the tile the player stood on, then {@link #SPLASH_COPIES} copies on tiles within two (2009: "it
 *   will fire off four smaller copies of itself"), each up to 42 on whoever stands on that tile.
 * - The stomp: 0-51 to everyone under him, through prayer, in place of a swing (2009, added 15 October 2008).
 * - Attack speed 4 ticks (npc_configs; OSRS wiki, 2009 gives none). He can be poisoned (2009 infobox: "immune to poison
 *   = No"); OSRS's note that he shook poison off quickly gives no rate, so poison runs its ordinary course.
 * - The dark energy core: see DarkEnergyCoreNPC; rolled 1/8 after a hit of 32 or more and at each swing below half
 *   health (OSRS wiki).
 * - A familiar in his lair lasts {@link #DEVOUR_TICKS} ticks while he stands, then he devours it and heals a quarter of
 *   its hitpoints ({@link #devour}).
 * - Freezes, as found (neither wiki says): Ice Blitz and Barrage freeze him; frozen, he still melees and stomps a player
 *   in reach and casts at the rest.
 */
@Initializable
public final class CorporealBeastNPC extends NPCBehavior {

	/**
	 * academy: the smaller copies the splash throws off where it lands (2009 wiki).
	 */
	public static final int SPLASH_COPIES = 4;

	/**
	 * academy: how long a familiar lasts in his lair before he devours it: about 10 seconds
	 * (https://www.youtube.com/watch?v=kOd6q5Q5ZKI) at 2009's 600 ms ticks, counted in ticks as combat is on any world's
	 * tick. Each familiar's ticks left are its {@link #DEVOUR} attribute, and the last tick he saw it in his lair its
	 * {@link #DEVOUR_SEEN}.
	 */
	public static final int DEVOUR_TICKS = 16;
	public static final String DEVOUR = "corp-time-remaining";
	public static final String DEVOUR_SEEN = "corp-devour-seen";

	/**
	 * academy: the attribute on the beast naming its splash's tiles still to land (List of {x, y, plane, tick it lands}).
	 */
	public static final String SPLASH = "corp:splash";

	/**
	 * The combat handler.
	 */
	private final MultiSwingHandler combatHandler = new CombatHandler();

	/**
	 * The dark energy core NPC.
	 */
	public NPC darkEnergyCore;

	/**
	 * Whether to force a dark core spawn roll on our next swing (only done if we just got hit >= 32 damage).
	 */
	public boolean forceCoreRoll = false;

	/**
	 * Constructs a new {@code CorporealBeastNPC} {@code Object}.
	 */
	public CorporealBeastNPC() {
		super(new int[] { NPCs.CORPOREAL_BEAST_8133 });
	}

	@Override
	public void onCreation(NPC self) {
		// academy: each beast its own (its core, its forced roll, its swing handler's next attack): the registered behavior is one
		// object for every beast, so in a world of lair copies one beast's live core stopped every other's roll
		if (NPCBehavior.forId(self.getId()) == this) {
			self.behavior = new CorporealBeastNPC();
		}
		self.configureBossData();
		// academy: his target among a party drawn from the world's rolls, so a room's fight replays from its own
		AggressiveHandler h = new AggressiveHandler(self, ROOM);
		h.setChanceRatio(6); h.setAllowTolerance(false); h.setTargetSwitching(true); h.setRadius(64);
		self.setAggressiveHandler(h);
	}

	/**
	 * academy: while he stands, each familiar in his lair counts a tick down from {@link #DEVOUR_TICKS}, from its first tick
	 * there since it came in, and at 0 he devours it (dismissed: a beast of burden's load falls to the floor) and heals a
	 * quarter of its hitpoints. His lair is the real one or a lair copy's ({@link #inLair}).
	 */
	private static void devour(NPC self) {
		if (DeathTask.isDead(self)) {
			return;
		}
		int now = GameWorld.getTicks();
		for (NPC n : RegionManager.getLocalNPCs(self.getLocation(), 64)) {
			if (!(n instanceof content.skill.summoning.Familiar) || !inLair(self, n.getLocation())) {
				continue;
			}
			content.skill.summoning.Familiar f = (content.skill.summoning.Familiar) n;
			// A dismissed familiar may still be in a chunk's list. It cannot feed the
			// beast again or cause the owner's next familiar to be dismissed.
			if (!f.isActive() || f.getOwner().getFamiliarManager().getFamiliar() != f) {
				continue;
			}
			// a familiar that was out of the lair at his last tick (or one he did not see then: his death, his respawn wait) has
			// come in again: its count starts over
			int left = f.getAttribute(DEVOUR_SEEN, Integer.MIN_VALUE) == now - 1 ? f.getAttribute(DEVOUR, DEVOUR_TICKS) : DEVOUR_TICKS;
			f.setAttribute(DEVOUR_SEEN, now);
			if (left > 0) {
				f.setAttribute(DEVOUR, left - 1);
				continue;
			}
			int heal = f.getSkills().getLifepoints() / 4;
			f.getOwner().getFamiliarManager().dismiss();
			self.getSkills().heal(heal);
			f.getOwner().getPacketDispatch().sendMessage("The Beast devoured your familiar!");
		}
	}

	/**
	 * academy: {@link AggressiveBehavior#getLogicalTarget}'s choice, the lowest priority flag, with its tie among a
	 * party drawn evenly from RandomFunction over the tied players by index, where the game drew Math.random for each (the
	 * same odds): a room's fight then replays from its rolls (platform.rl.Rolls; research/rl/kernel's party at Corp). One player
	 * alone draws nothing, as before.
	 */
	public static final AggressiveBehavior ROOM = new AggressiveBehavior() {
		@Override
		public Entity getLogicalTarget(Entity entity, List<Entity> possibleTargets) {
			int best = Integer.MAX_VALUE;
			List<Entity> tied = new ArrayList<>();
			for (Entity e : possibleTargets) {
				int flag = getPriorityFlag(e);
				if (flag < best) {
					best = flag;
					tied.clear();
				}
				if (flag == best) {
					tied.add(e);
				}
			}
			if (tied.size() < 2) {
				return tied.isEmpty() ? null : tied.get(0);
			}
			tied.sort(java.util.Comparator.comparingInt(Entity::getIndex));
			return tied.get(RandomFunction.random(tied.size()));
		}
	};

	/**
	 * academy: the players about [l] within [distance] in index order, where RegionManager gives them by map chunk:
	 * each draws in turn (a stomp, a splash, a core's leech), so a room's draws are its players' order.
	 */
	public static List<Player> byIndex(Location l, int distance) {
		List<Player> out = new ArrayList<>(RegionManager.getLocalPlayers(l, distance));
		out.sort(java.util.Comparator.comparingInt(Player::getIndex));
		return out;
	}

	/**
	 * academy: with no player in his lair he is whole again and his core gone, at his tick (CorpAreaController's rule for
	 * the real lair, 2009scape's; OSRS wiki: "the beast also rapidly regenerates health when there are no players in the
	 * room"), for every beast in the lair he stands in: a copy's too, which CorpAreaController's static beast and players
	 * never reach. A dying beast's death goes on (his respawn makes him whole).
	 */
	@Override
	public boolean tick(NPC self) {
		if (!lairHolds(self)) {
			if (!DeathTask.isDead(self)) {
				self.getSkills().setLifepoints(self.getSkills().getMaximumLifepoints());
			}
			if (darkEnergyCore != null) {
				darkEnergyCore.clear();
				darkEnergyCore = null;
			}
		}
		devour(self);
		return true;
	}

	/** academy: whether a player stands in [self]'s lair ({@link #inLair}). */
	static boolean lairHolds(NPC self) {
		for (Player p : RegionManager.getLocalPlayers(self.getLocation(), 64)) {
			if (inLair(self, p.getLocation())) {
				return true;
			}
		}
		return false;
	}

	/**
	 * academy: whether [l] lies in [self]'s lair: CorpAreaController's borders on his plane, in his region (a copy lies
	 * whole regions from the real lair, on the same tiles of its region).
	 */
	static boolean inLair(NPC self, Location l) {
		Location at = self.getLocation();
		ZoneBorders b = CorpAreaController.Companion.getBorders();
		int dx = ((at.getX() >> 6) - (b.getSouthWestX() >> 6)) << 6, dy = ((at.getY() >> 6) - (b.getSouthWestY() >> 6)) << 6;
		return l.getZ() == at.getZ() && b.insideBorder(l.getX() - dx, l.getY() - dy);
	}

	@Override
	public CombatSwingHandler getSwingHandlerOverride(NPC self, CombatSwingHandler original) {
		return combatHandler;
	}

	/**
	 * academy: whether a hit lands whole on the beast: a spear's or halberd's stab (2009 wiki: weakness stab, the Zamorakian
	 * spear and dragon halberd its weapons; OSRS: half from every melee and ranged weapon but its stab ones). Magic is
	 * never halved (OSRS; the 2009 wiki is silent).
	 */
	public static boolean landsWhole(Entity attacker, BattleState state) {
		if (state.getStyle() != CombatStyle.MELEE && state.getStyle() != CombatStyle.RANGE) {
			return true;
		}
		if (state.getStyle() != CombatStyle.MELEE || !(attacker instanceof Player)
				|| attacker.getProperties().getAttackStyle().getBonusType() != WeaponInterface.BONUS_STAB) {
			return false;
		}
		Weapon w = state.getWeapon();
		String name = w != null && w.getName() != null ? w.getName().toLowerCase() : "";
		return name.contains("spear") || name.contains("hasta") || name.contains("halberd");
	}

	/**
	 * academy: a hit of the beast's after the victim's protection prayer: protect from melee blocks his melee; protect from
	 * magic takes 40% off every one of his magic attacks, the draining one too (2009 wiki: "only 40%").
	 */
	public static int protectedHit(Entity corp, Entity victim, BattleState state, CombatStyle style, int hit) {
		if (style != CombatStyle.MAGIC) {
			return (int) corp.getFormattedHit(state, hit);
		}
		return victim.hasProtectionPrayer(CombatStyle.MAGIC) ? (int) (hit * 0.6) : hit;
	}

	@Override
	public void beforeDamageReceived(NPC self, Entity attacker, BattleState state) {
		if (!landsWhole(attacker, state)) {
			if (state.getEstimatedHit() > 0) {
				state.setEstimatedHit(state.getEstimatedHit() / 2);
			}
			if (state.getSecondaryHit() > 0) {
				state.setSecondaryHit(state.getSecondaryHit() / 2);
			}
		}
		if (state.getEstimatedHit() >= 32) {
			CorporealBeastNPC corp = (CorporealBeastNPC) self.behavior;
			corp.forceCoreRoll = true;
		}
		if (state.getEstimatedHit() > 100) {
			state.setEstimatedHit(100);
		}
		if (state.getSecondaryHit() > 100) {
			state.setSecondaryHit(100);
		}
	}

	@Override
	public void onDeathFinished(NPC self, Entity killer) {
		BossKillCounter.addToBossKillCount((Player) killer, NPCs.CORPOREAL_BEAST_8133);
		if (darkEnergyCore != null) {
			darkEnergyCore.clear();
			darkEnergyCore = null;
		}
	}

	/**
	 * Handles the Corporeal beast's combat.
	 * @author Emperor
	 */
	static class CombatHandler extends MultiSwingHandler {

		/**
		 * Constructs a new {@code CombatHandler} {@code Object}.
		 */
		public CombatHandler() {
			super(
				//Melee (crush)
				new SwitchAttack(CombatStyle.MELEE.getSwingHandler(), Animation.create(10057)).setMaximumHit(51),
				//Melee (slash)
				new SwitchAttack(CombatStyle.MELEE.getSwingHandler(), Animation.create(10058)).setMaximumHit(51),
				//Magic (drain skill, blocked by prayer)
				new SwitchAttack(CombatStyle.MAGIC.getSwingHandler(), Animation.create(10410), null, null, Projectile.create(null, null, 1823, 60, 36, 41, 46)).setMaximumHit(55),
				//Magic (location-based, hits through prayer)
				new SwitchAttack(CombatStyle.MAGIC.getSwingHandler(), Animation.create(10410), null, null, Projectile.create(null, null, 1824, 60, 36, 41, 46)).setMaximumHit(42),
				//Magic (hits through prayer)
				new SwitchAttack(CombatStyle.MAGIC.getSwingHandler(), Animation.create(10410), null, null, Projectile.create(null, null, 1825, 60, 36, 41, 46)).setMaximumHit(65)
			);
		}

		@Override
		public int swing(Entity entity, Entity victim, BattleState state) {
			// If we're below the right HP threshold, roll a chance to spawn the dark core
			CorporealBeastNPC corp = (CorporealBeastNPC) ((NPC) entity).behavior;
			// academy: a 1/8 roll after a hit of 32 or more, or at each swing below half health (OSRS wiki: under 1,000)
			if (corp.forceCoreRoll || entity.getSkills().getLifepoints() < (entity.getSkills().getMaximumLifepoints() >> 1)) {
				rollDarkCore(entity, corp, victim);
				corp.forceCoreRoll = false;
			}
			// If we can stomp, do that for our turn
			if (doStompAttack(entity)) {
				entity.getProperties().getCombatPulse().setNextAttack(entity.getProperties().getAttackSpeed());
				return -1;
			}
			// Location-based attack.
			if (super.getNext().getProjectile() != null && super.getNext().getProjectile().getProjectileId() == 1824) {
				setCurrent(getNext());
				CombatStyle style = getCurrent().getStyle();
				setType(style);
				int index = RandomFunction.randomize(super.getAttacks().length);
				SwitchAttack pick = getNext(entity, victim, state, index);
				setNext(pick);
				fireLocationBasedAttack(entity, victim.getLocation());
				entity.getProperties().getCombatPulse().setNextAttack(entity.getProperties().getAttackSpeed());
				return -1;
			}
			return super.swing(entity, victim, state);
		}

		/**
		 * Rolls a 1/8 chance to spawn a dark core.
		 * @param npc The corporeal beast NPC.
		 * @param victim The victim.
		 */
		private void rollDarkCore(Entity corp, final CorporealBeastNPC npc, Entity victim) {
			if (npc.darkEnergyCore != null && npc.darkEnergyCore.isActive() && !DeathTask.isDead(npc.darkEnergyCore)) {
				return;
			}
			if (!RandomFunction.roll(8)) {
				return;
			}
			Location l = RegionManager.getTeleportLocation(victim.getLocation(), 3);
			npc.darkEnergyCore = NPC.create(8127, l, corp);
			npc.darkEnergyCore.setActive(true);
			Projectile.create(corp.getLocation().transform(2, 2, 0), l, 1828, 60, 0, 0, 60, 20, 0).send();
			GameWorld.getPulser().submit(new Pulse(2, corp) {
				@Override
				public boolean pulse() {
					if (npc.darkEnergyCore == null)
						return true;
					npc.darkEnergyCore.init();
					return true;
				}
			});
		}

		/**
		 * Fires the location based magic attack.
		 * @param entity The corporeal beast.
		 * @param location The location.
		 */
		/**
		 * academy: the splash's tiles still to land, each {x, y, plane, tick it lands}, for the RL observation (platform.rl.Caves).
		 */
		private static void splash(Entity entity, List<Location> tiles, int lands) {
			List<int[]> out = new ArrayList<>();
			for (Location l : tiles) out.add(new int[] { l.getX(), l.getY(), l.getZ(), lands });
			entity.setAttribute(SPLASH, out);
		}

		private void fireLocationBasedAttack(final Entity entity, final Location location) {
			entity.animate(getCurrent().getAnimation());
			Projectile.create(entity, null, 1824, 60, 0, 41, 0).transform(entity, location, true, 46, 10).send();
			int ticks = 1 + (int) Math.ceil(entity.getLocation().getDistance(location) * 0.5);
			splash(entity, java.util.Collections.singletonList(location), GameWorld.getTicks() + ticks);
			GameWorld.getPulser().submit(new Pulse(ticks) {
				boolean secondStage = false;
				List<Player> players = byIndex(entity.getLocation(), core.game.world.map.MapDistance.RENDERING.getDistance()); // academy: in index order
				Location[] locations = null;

				@Override
				public boolean pulse() {
					// academy: the splash's rolls are the beast's fight's (platform.rl.Rolls: an RL fight's own generators), as
					// its swings' are; from the world's, a fight from one seed played out differently each time
					Object scope = platform.rl.Rolls.enter(entity);
					try {
						return land();
					} finally {
						platform.rl.Rolls.exit(scope);
					}
				}

				private boolean land() {
					if (!secondStage) {
						for (Player p : players) {
							if (p.getLocation().equals(location)) {
								hit(p);
							}
						}
						locations = new Location[SPLASH_COPIES];
						for (int i = 0; i < locations.length; i++) {
							locations[i] = location.transform(-2 + RandomFunction.random(5), -2 + RandomFunction.random(5), 0);
							Projectile.create(location, locations[i], 1824, 60, 0, 25, 56, 0, 0).send();
						}
						splash(entity, java.util.Arrays.asList(locations), GameWorld.getTicks() + 2);
						setDelay(2);
						secondStage = true;
						return false;
					}
					for (int i = 0; i < locations.length; i++) {
						Location l = locations[i];
						Graphics.send(Graphics.create(1806), l.transform(-1, -1, 0));
						for (Player p : players) {
							if (p.getLocation().equals(l)) {
								hit(p);
							}
						}
					}
					players.clear();
					players = null;
					locations = null;
					return true;
				}

				private void hit(Player p) {
					int hit = 0;
					if (isAccurateImpact(entity, p)) {
						hit = CombatSwingHandler.rollHit(42); // academy: 42 can land
						if (p.hasProtectionPrayer(CombatStyle.MAGIC)) {
							hit = (int) (hit * 0.6);
						}
					}
					p.getImpactHandler().handleImpact(entity, hit, CombatStyle.MAGIC);
				}
			});
		}

		/**
		 * Attempts to do a stomp attack if needed.
		 * @param entity The corporeal beast.
		 * @return {@code True} if a stomp attack is being done.
		 */
		public boolean doStompAttack(Entity entity) {
			Location l = entity.getLocation();
			List<Player> stompTargets = null;
			for (Player player : byIndex(entity.getLocation(), 5)) { // academy: in index order
				Location p = player.getLocation();
				if (p.getX() >= l.getX() && p.getY() >= l.getY() && p.getX() < l.getX() + entity.size() && p.getY() < l.getY() + entity.size()) {
					if (stompTargets == null) {
						stompTargets = new ArrayList<>(20);
					}
					stompTargets.add(player);
				}
			}
			if (stompTargets != null) {
				entity.visualize(Animation.create(10496), Graphics.create(1834));
				for (Player p : stompTargets) {
					p.getImpactHandler().manualHit(entity, RandomFunction.random(52), HitsplatType.NORMAL, 1);
				}
				return true;
			}
			return false;
		}

		@Override
		public void adjustBattleState(Entity entity, Entity victim, BattleState state) {
			super.adjustBattleState(entity, victim, state);
			if (getCurrent().getProjectile() != null && getCurrent().getProjectile().getProjectileId() == 1823) {
				if (state.getEstimatedHit() > 0) {
					int random = RandomFunction.random(3);
					int skill = random == 0 ? Skills.PRAYER : random == 1 ? Skills.MAGIC : Skills.SUMMONING;
					int drain = 1 + RandomFunction.random(2); // academy: 1 or 2 (OSRS wiki; 2009: "a small amount")
					if ((skill == Skills.PRAYER ? victim.getSkills().getPrayerPoints() : victim.getSkills().getLevel(skill)) < 1) {
						victim.getImpactHandler().manualHit(entity, drain, HitsplatType.NORMAL, 2);
						((Player) victim).getPacketDispatch().sendMessage("Your Hitpoints have been slightly drained!");
					} else {
						if (skill == Skills.PRAYER) {
							victim.getSkills().decrementPrayerPoints(drain);
						} else {
							victim.getSkills().updateLevel(skill, -drain, 0);
						}
						if (victim instanceof Player) {
							((Player) victim).getPacketDispatch().sendMessage("Your " + Skills.SKILL_NAME[skill] + " has been slightly drained!");
						}
					}
				}
			}
		}

		@Override
		protected int getFormattedHit(Entity entity, Entity victim, BattleState state, int hit) {
			return formatHit(victim, protectedHit(entity, victim, state, getCurrent().getStyle(), hit));
		}
	}
}
