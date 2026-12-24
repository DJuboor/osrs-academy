package content.area.tzhaar;

import core.game.node.entity.Entity;
import core.game.node.entity.combat.BattleState;
import core.game.node.entity.combat.CombatStyle;
import core.game.node.entity.combat.CombatSwingHandler;
import core.game.node.entity.combat.InteractionType;
import core.game.node.entity.combat.ImpactHandler.HitsplatType;
import core.game.node.entity.combat.equipment.ArmourSet;
import core.game.node.entity.impl.Projectile;
import core.game.node.entity.impl.Animator.Priority;
import core.game.node.entity.npc.AbstractNPC;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.system.task.Pulse;
import core.game.world.map.Location;
import core.game.world.map.MapDistance;
import core.game.world.update.flag.context.Animation;
import core.game.world.update.flag.context.Graphics;
import core.tools.RandomFunction;

/**
 * Represents a fight caves NPC.
 * @author Emperor
 *
 * academy: the 2009 fight. Sources: the 2009 wiki snapshot (archive/wiki-2009-local: TzHaar_Fight_Cave~1802,
 * Tz-Kih, Tz-Kek, Tok-Xil, Yt-MejKot~6794, Ket-Zek, Yt-HurKot, TzTok-Jad~1842), the OSRS wiki where 2009 is silent, and
 * the 530 cache's own animations (archive/dumps/530/config/dump.seq).
 * - Max hits ({@link #MAX_HIT}), 2009 wiki: Tz-Kih 4, Tz-Kek 7 (the small ones 4), Tok-Xil 13, Yt-MejKot 25, Ket-Zek 49
 *   (both styles), TzTok-Jad 97, Yt-HurKot 14 (60 hitpoints). Attack speed (npc_configs) 4 ticks, Jad 8: OSRS wiki
 *   (2009 gives none).
 * - Tz-Kih: every hit drains the damage + 1 prayer, a 0 included (2009 wiki; OSRS drains 1).
 * - Tz-Kek (45): 1 recoil on every melee hit taken, through prayer (2009 wiki).
 * - Yt-MejKot: heals itself or an adjacent cave monster below half health, up to 10, in place of an attack and at most
 *   every other swing (OSRS wiki; 2009: "heal both itself and any other monsters around it once the targets drops below
 *   half health"). Guessed: the heal is 1-10 even.
 * - Yt-HurKot: four at Jad's half health; each undistracted one heals Jad 5 a swing (OSRS: "a flat 5 HP per healer",
 *   every 4 ticks); a hit from the player distracts it for good and it fights the player (2009: "If they are attacked
 *   from a distance (but not killed), they focus on attacking the player"). Killed while Jad is back above half, they
 *   come again when he next drops below it (2009 TzTok-Jad page).
 * - Jad's ranged and magic land {@link #JAD_HIT_DELAY} ticks after the animation wherever the player stands, and the
 *   protection prayer is read as they land: the cache's animations run 2.5 (ranged, seq 9276) and 3.5 ticks (magic, seq
 *   9300), so the hit comes as the boulder falls or the fireball arrives. Guessed: 4 (no source gives the tick count; it
 *   leaves three ticks to switch after the animation is seen). His melee lands the next tick (OSRS: "the Melee attack is
 *   instant").
 * - Unsourced and kept as found: Tok-Xil, Ket-Zek and Jad pick melee 40% of the time when the player is adjacent.
 * - Freezes, as found (neither wiki says): Ice Blitz (24 ticks) and Barrage (32) freeze every cave monster, Jad and his
 *   healers too; frozen, a monster cannot walk but still swings at a player it can reach (only WalkingQueue reads it).
 */
public final class TzhaarFightCaveNPC extends AbstractNPC {

	/**
	 * The NPC ids.
	 */
	private static final int[] NPC_IDS = { 2734, 2735, 2736, 2737, 2738, 2739, 2740, 2741, 2742, 2743, 2744, 2745, 2746, TzhaarFightCavesPlugin.PALE_KET_ZEK };

	/**
	 * academy: each monster's max hit (2009 wiki), in {@link #NPC_IDS}' order.
	 */
	private static final int[] MAX_HIT = { 4, 4, 7, 7, 4, 13, 13, 25, 25, 49, 49, 97, 14, 49 };

	/**
	 * academy: the 600 ms ticks from Jad's ranged or magic animation to the hit, when the protection prayer is read; a world of
	 * shorter ticks counts as many more (Scaling.realTicks), as the animation and the fireball take as long there.
	 */
	public static final int JAD_HIT_DELAY = 4;

	/**
	 * academy: what an undistracted Yt-HurKot heals TzTok-Jad a swing.
	 */
	public static final int HEALER_HEAL = 5;

	/**
	 * academy: Jad's last swing, {tick it went out, CombatStyle ordinal, tick it lands}, for the RL observation (platform.rl.Caves).
	 */
	public static final String SWING = "fc:swing";

	/**
	 * academy: Jad's last swing to land, {tick it landed, 1 if the right overhead met it}, for the RL episode's prayer count.
	 */
	public static final String MET = "fc:met";

	/**
	 * The combat reward.
	 */
	private CombatAction combatAction;

	/**
	 * The activity plugin object.
	 */
	TzhaarFightCavesPlugin activity;

	/**
	 * If the NPC has spawned minions yet (used for Jad).
	 */
	private boolean spawnedMinions;

	/**
	 * academy: whether a Yt-MejKot healed on its last swing (it heals at most every other one).
	 */
	private boolean healedLast;

	/**
	 * Constructs a new {@code TzhaarFightCaveNPC} {@code Object}.
	 * @param id The NPC id.
	 * @param location The location.
	 */
	public TzhaarFightCaveNPC(int id, Location location, TzhaarFightCavesPlugin activity) {
		super(id, location);
		this.activity = activity;
	}

	/**
	 * Constructs a new {@code TzhaarFightCaveNPC} {@code Object}.
	 */
	public TzhaarFightCaveNPC() {
		super(2734, null);
	}

	/**
	 * academy: the max hit of a fight cave monster.
	 */
	public static int maxHit(int id) {
		for (int i = 0; i < NPC_IDS.length; i++) {
			if (NPC_IDS[i] == id) {
				return MAX_HIT[i];
			}
		}
		return 0;
	}

	@Override
	public CombatSwingHandler getSwingHandler(boolean swing) {
		return combatAction;
	}

	@Override
	public void tick() {
		super.tick();
		if (getId() != 2746 && activity != null && !getProperties().getCombatPulse().isAttacking()) {
			getProperties().getCombatPulse().attack(activity.getPlayer());
			face(activity.getPlayer());
		}
	}

	@Override
	public void configure() {
		super.configure();
		CombatStyle style = CombatStyle.MELEE;
		if (getId() == 2739 || getId() == 2740) {
			style = CombatStyle.RANGE;
		} else if (getId() == 2743 || getId() == 2744 || getId() == TzhaarFightCavesPlugin.PALE_KET_ZEK || getId() == 2745) {
			style = CombatStyle.MAGIC;
		}
		super.setAggressive(false);
		super.aggressiveHandler = null;
		combatAction = new CombatAction(this, style);
		getProperties().setCombatTimeOut(Integer.MAX_VALUE);
		super.setWalkRadius(64);
		if (activity != null) {
			activity.activeNPCs.add(this);
			if (getId() != 2746) {
				getProperties().getCombatPulse().attack(activity.getPlayer());
			}
		}
	}
    @Override
    public boolean shouldPreventStacking(Entity mover) {
        // academy: two of a wave put on one spawn place (the cycle comes back to a place within a five-monster span) walk apart:
        // one standing over another never blocks its step (they had stood stacked for good)
        return mover instanceof TzhaarFightCaveNPC && !core.game.world.map.path.Pathfinder.isStandingIn(mover.getLocation().getX(), mover.getLocation().getY(),
			mover.size(), mover.size(), getLocation().getX(), getLocation().getY(), size(), size());
    }

	/**
	 * Heals the NPC.
	 * @param amount The amount to heal.
	 */
	public void heal(int amount) {
		getSkills().heal(amount);
		// academy: healers killed while Jad is back above half come again when he next drops below it (2009 wiki)
		if (getId() == 2745 && getSkills().getLifepoints() >= (getSkills().getMaximumLifepoints() >> 1)) {
			spawnedMinions = false;
		}
	}

	/**
	 * academy: whether this Yt-HurKot was hit by the player and fights them instead of healing Jad.
	 */
	public boolean distracted() {
		return getAttribute("fc_distracted", false);
	}

	@Override
	public void onImpact(final Entity entity, final BattleState state) {
		if (getId() == 2746) {
			if (entity instanceof Player) {
				setAttribute("fc_distracted", true);
			}
			getPulseManager().run(new Pulse(1, entity) {
				@Override
				public boolean pulse() {
					getProperties().getCombatPulse().attack(entity);
					return true;
				}
			});
			return;
		}
		super.onImpact(entity, state);
		if (getId() == 2736 || getId() == 2737) {
			if (state.getStyle() == CombatStyle.MELEE && getSkills().getLifepoints() > 0) {
				entity.getImpactHandler().manualHit(this, 1, HitsplatType.NORMAL, 1); // academy: one hitpoint, through prayer (2009 wiki)
			}
		} else if (getId() == 2745 && !spawnedMinions && getSkills().getLifepoints() < (getSkills().getMaximumLifepoints() >> 1)) {
			spawnedMinions = true;
			if (activity != null) {
				int alive = 0;
				for (NPC n : activity.activeNPCs) {
					if (n.getId() == 2746) alive++;
				}
				for (int i = alive; i < 4; i++) {
					TzhaarFightCaveNPC npc = activity.spawn(2746);
					npc.getProperties().getCombatPulse().attack(this);
					npc.setAttribute("fc_jad", this);
				}
			}
		}
	}

	/**
	 * academy: what a Yt-MejKot heals in place of its swing: itself or a cave monster next to it, below half health; null to
	 * attack (none is, or it healed on its last swing).
	 */
	TzhaarFightCaveNPC mejKotHealTarget() {
		if (healedLast) {
			healedLast = false;
			return null;
		}
		TzhaarFightCaveNPC target = null;
		if (getSkills().getLifepoints() < (getSkills().getMaximumLifepoints() >> 1)) {
			target = this;
		} else if (activity != null) {
			for (NPC n : activity.activeNPCs) {
				if (n != this && n instanceof TzhaarFightCaveNPC && n.isActive() && n.getSkills().getLifepoints() < (n.getSkills().getMaximumLifepoints() >> 1)
						&& nextTo(n)) {
					target = (TzhaarFightCaveNPC) n;
					break;
				}
			}
		}
		healedLast = target != null;
		return target;
	}

	/**
	 * academy: whether [n] stands on a tile touching this monster's (diagonals too).
	 */
	private boolean nextTo(NPC n) {
		Location a = getLocation(), b = n.getLocation();
		return a.getZ() == b.getZ() && b.getX() <= a.getX() + size() && b.getX() + n.size() >= a.getX()
				&& b.getY() <= a.getY() + size() && b.getY() + n.size() >= a.getY();
	}

	@Override
	public int getWalkRadius() {
		return 64;
	}

	@Override
	public AbstractNPC construct(int id, Location location, Object... objects) {
		return new TzhaarFightCaveNPC(id, location, null);
	}

	@Override
	public int[] getIds() {
		return NPC_IDS;
	}

	public static int jadAnimation(CombatStyle style) {
		switch (style) {
		case RANGE: return 9276;
		case MAGIC: return 9300;
		default: return 9277;
		}
	}

	/** Playback creates plain NPCs for later waves. Use the same telegraph for a recorded swing as a live one. */
	public static void visualizeSwing(Entity entity, Entity victim, CombatStyle style) {
		switch (style) {
		case MELEE:
			entity.animate(entity.getProperties().getAttackAnimation());
			break;
		case RANGE:
			if (entity.getId() == 2745) {
				entity.visualize(new Animation(jadAnimation(style), Priority.HIGH), Graphics.create(1625));
			} else {
				Projectile.ranged(entity, victim, 1616, 41, 36, 50, 15).send();
				entity.animate(new Animation(9243, Priority.HIGH));
			}
			break;
		case MAGIC:
			if (entity.getId() == 2745) {
				// academy: the fireball leaves as the animation ends and lands with the hit, JAD_HIT_DELAY ticks (30 client cycles each) after it began
				// (both cycles count from the packet: the client drops a projectile whose end is before its start)
				Projectile.create(entity, victim, 1627, 96, 36, 70, JAD_HIT_DELAY * 30).send();
				entity.visualize(new Animation(jadAnimation(style), Priority.HIGH), Graphics.create(1626));
			} else {
				Projectile.magic(entity, victim, 1623, 41, 36, 50, 15).send();
				entity.visualize(new Animation(9266, Priority.HIGH), Graphics.create(1622));
			}
			break;
		}
	}

	/**
	 * Handles a fight cave NPC's combat reward.
	 * @author Emperor
	 */
	static class CombatAction extends CombatSwingHandler {

		/**
		 * The NPC instance.
		 */
		private TzhaarFightCaveNPC npc;

		/**
		 * The main combat style.
		 */
		private CombatStyle main;

		/**
		 * The current combat style.
		 */
		private CombatStyle style;

		/**
		 * If the NPC is TzTok-Jad.
		 */
		boolean jad;

		/**
		 * Constructs a new {@code TzhaarFightCaveNPC} {@code Object}.
		 * @param npc The NPC.
		 * @param main The main combat style.
		 */
		public CombatAction(TzhaarFightCaveNPC npc, CombatStyle main) {
			super(main);
			this.npc = npc;
			this.jad = npc.getId() == 2745;
			this.main = main;
			this.style = getType();
		}

		@Override
		public InteractionType canSwing(Entity entity, Entity victim) {
			if (getType() != CombatStyle.MELEE) {
				if (!isProjectileClipped(entity, victim, false)) {
					return InteractionType.NO_INTERACT;
				}
				int distance = MapDistance.RENDERING.getDistance();
				if (victim.getCenterLocation().withinDistance(entity.getCenterLocation(), getCombatDistance(entity, victim, distance)) && super.canSwing(entity, victim) != InteractionType.NO_INTERACT) {
					entity.getWalkingQueue().reset();
					return InteractionType.STILL_INTERACT;
				}
				return InteractionType.NO_INTERACT;
			}
			if(getType() != null)
				return getType().getSwingHandler().canSwing(entity, victim);
			else return InteractionType.NO_INTERACT;
		}

		@Override
		public int swing(Entity entity, Entity victim, BattleState state) {
			if(super.getType() != null)
				style = super.getType();
			int ticks = 1;
			if (jad) {
				main = CombatStyle.values()[1 + RandomFunction.RANDOM.nextInt(2)];
			}
			if (main != CombatStyle.MELEE) {
				style = main;
				if (CombatStyle.MELEE.getSwingHandler().canSwing(entity, victim) != InteractionType.NO_INTERACT && RandomFunction.random(10) < 4) {
					style = CombatStyle.MELEE;
				} else if (jad) {
					ticks = platform.scaling.Scaling.realTicks(JAD_HIT_DELAY); // academy: a fixed telegraph, wherever the player stands
				} else {
					ticks += (int) Math.ceil(entity.getLocation().getDistance(victim.getLocation()) * 0.4);
				}
			}
			int max = calculateHit(entity, victim, 1.0);
			int hit = 0;
			// academy: a heal in place of the swing: an undistracted Yt-HurKot heals Jad, a Yt-MejKot itself or a hurt neighbour
			TzhaarFightCaveNPC healed = null;
			if (npc.getId() == 2746) {
				NPC j = npc.getAttribute("fc_jad", null);
				if (j instanceof TzhaarFightCaveNPC && !npc.distracted() && victim == j) {
					healed = (TzhaarFightCaveNPC) j;
				}
			} else if (npc.getId() == 2741 || npc.getId() == 2742) {
				healed = npc.mejKotHealTarget();
			}
			if (healed != null) {
				state.setVictim(healed);
				state.setStyle(null);
				state.setMaximumHit(max);
				state.setEstimatedHit(npc.getId() == 2746 ? HEALER_HEAL : RandomFunction.random(1, 11));
				return 1;
			}
			state.setStyle(style);
			if (isAccurateImpact(entity, victim)) {
				state.setMaximumHit(max);
				hit = RandomFunction.random(max + 1); // academy: the max hit can land
			}
			state.setEstimatedHit(hit);
			if (jad) { // academy: what the RL observation reads of the telegraph: when it went out, its style, when it lands
				npc.setAttribute(SWING, new int[] { core.game.world.GameWorld.getTicks(), style.ordinal(), core.game.world.GameWorld.getTicks() + ticks });
			}
			return ticks;
		}

		@Override
		public void adjustBattleState(Entity entity, Entity victim, BattleState state) {

		}

		@Override
		public void visualize(Entity entity, Entity victim, BattleState state) {
			if (state == null || state.getStyle() == null) {
				return;
			}
			visualizeSwing(entity, victim, state.getStyle());
		}

		@Override
		public void impact(Entity entity, Entity victim, BattleState state) {
			if (state != null && state.getStyle() == null) {
				// academy: a heal lands on whom the swing chose (the state's victim), never on the player's target
				if (state.getVictim() instanceof TzhaarFightCaveNPC) {
					TzhaarFightCaveNPC n = (TzhaarFightCaveNPC) state.getVictim();
					n.heal(state.getEstimatedHit());
					n.graphics(new Graphics(444, 96));
				}
				return;
			}
			boolean met = state != null && state.getStyle() != null && victim.hasProtectionPrayer(state.getStyle());
			if (met) {
				state.setEstimatedHit(0);
			}
			if (jad && state != null && state.getStyle() != null) { // academy: the RL episode counts Jad's swings met by the right overhead
				npc.setAttribute(MET, new int[] { core.game.world.GameWorld.getTicks(), met ? 1 : 0 });
			}
			if (state != null && state.getEstimatedHit() > 0) {
				state.setEstimatedHit(formatHit(victim, state.getEstimatedHit()));
				if (jad && state.getStyle() == CombatStyle.MAGIC) { // academy: the fireball's flames; his rock is still falling
					victim.graphics(Graphics.create(157));
				}
			}
			if (state != null && (npc.getId() == 2734 || npc.getId() == 2735) && victim instanceof Player) {
				double before = victim.getSkills().getPrayerPoints();
				victim.getSkills().decrementPrayerPoints(state.getEstimatedHit() + 1); // academy: the damage + 1, a 0 included (2009 wiki)
				victim.setAttribute(platform.rl.Caves.DRAINED, victim.getAttribute(platform.rl.Caves.DRAINED, 0.0) + before - victim.getSkills().getPrayerPoints()); // academy: an RL episode's count
			}
			style.getSwingHandler().impact(entity, victim, state);
		}

		@Override
		public void visualizeImpact(Entity entity, Entity victim, BattleState state) {
			if (state != null && state.getStyle() == null) {
				return;
			} else if (state != null && state.getStyle() == CombatStyle.MAGIC && !jad) {
				victim.graphics(Graphics.create(1624));
			} else if (state != null && jad && state.getStyle() == CombatStyle.RANGE) {
				victim.graphics(Graphics.create(451));
			}
			style.getSwingHandler().visualizeImpact(entity, victim, state);
		}

		@Override
		public int calculateAccuracy(Entity entity) {
			return style.getSwingHandler().calculateAccuracy(entity);
		}

		@Override
		public int calculateDefence(Entity victim, Entity attacker) {
			return style.getSwingHandler().calculateDefence(victim, attacker);
		}

		@Override
		public int calculateHit(Entity entity, Entity victim, double modifier) {
			return maxHit(npc.getId()); // academy: the 2009 wiki's max hits, not the level formula's
		}

		@Override
		public ArmourSet getArmourSet(Entity e) {
			return style.getSwingHandler().getArmourSet(e);
		}

		@Override
		public double getSetMultiplier(Entity e, int skillId) {
			return style.getSwingHandler().getSetMultiplier(e, skillId);
		}

	}
}
