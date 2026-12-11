package content.area.desert;

import java.util.ArrayList;
import java.util.List;

import content.data.BossKillCounter;
import core.game.node.entity.Entity;
import core.game.node.entity.combat.BattleState;
import core.game.node.entity.combat.CombatStyle;
import core.game.node.entity.combat.CombatSwingHandler;
import core.game.node.entity.combat.InteractionType;
import core.game.node.entity.combat.equipment.ArmourSet;
import core.game.node.entity.impl.Projectile;
import core.game.node.entity.impl.Animator.Priority;
import core.game.node.entity.npc.AbstractNPC;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.system.task.Pulse;
import core.game.world.GameWorld;
import core.game.world.map.Location;
import core.game.world.map.RegionManager;
import core.game.world.update.flag.context.Animation;
import core.game.world.update.flag.context.Graphics;
import core.plugin.Initializable;
import core.plugin.Plugin;
import core.tools.RandomFunction;

import content.quest.dwarfcannon.DMCHandler;

/**
 * Handles the Kalphite Queen.
 * @author Emperor
 * @version 1.0
 *
 * academy: the 2009 Queen. Sources: the 2009 wiki snapshot (archive/wiki-2009-local/pages/Kalphite_Queen~3471) and
 * the OSRS wiki (Kalphite Queen) where 2009 is silent.
 * - 255 hitpoints in each form; every attack up to {@link #MAX_HIT} (2009 and OSRS).
 * - Her prayers (magic and missiles in the first form, melee in the second) harden her defence but stop nothing: "you CAN
 *   still hit her with the attack styles she's protecting against and at full damage" (2009); "These do not block fully.
 *   They give improved defence" (OSRS). The prayers stay up (hasProtectionPrayer), only
 *   {@link #protectionBlocks} says no; the harder defence is her npc_configs bonuses (100 against magic and ranged in the
 *   first form, against melee in the second).
 * - Her ranged spines hit every player near her target; her magic leaps from player to player (2009 and OSRS).
 * - Attacks every 4 ticks (npc_configs; OSRS). Kept as found: melee 40% of her swings beside her target.
 * - Not applied, OSRS only (2009 silent) and harder on boss_pvm's trained fight: her ranged and magic always landing, and a
 *   prayer point drained by each spine. Her accuracy rolls as any.
 */
@Initializable
public final class KalphiteQueenNPC extends AbstractNPC {

	/**
	 * academy: her max hit in every style.
	 */
	public static final int MAX_HIT = 31;

	@Override
	public boolean protectionBlocks(CombatStyle style) {
		return false;
	}

	/**
	 * The default spawn location.
	 */
	// 3474, 9495, 0
	private static final Location DEFAULT_SPAWN = Location.create(3222, 3217, 0);

	/**
	 * The transform animation.
	 */
	private static final Animation TRANSFORM_ANIM = new Animation(6270, Priority.HIGH);

	/**
	 * The combat swing handler.
	 */
	private CombatSwingHandler combatHandler = new KQCombatSwingHandler();

	/**
	 * Constructs a new {@code KalphiteQueenNPC} {@code Object}.
	 */
	public KalphiteQueenNPC() {
		this(1158, DEFAULT_SPAWN);
	}

	/**
	 * Constructs a new {@code KalphiteQueenNPC} {@code Object}.
	 */
	public KalphiteQueenNPC(int id, Location spawn) {
		super(id, spawn);
		super.setAggressive(true);
	}

	@Override
	public CombatSwingHandler getSwingHandler(boolean swing) {
		return combatHandler;
	}

	@Override
	public boolean hasProtectionPrayer(CombatStyle style) {
		if (getId() == 1158) {
			return style == CombatStyle.MAGIC || style == CombatStyle.RANGE;
		}
		return style == CombatStyle.MELEE;
	}

	@Override
	public void tick() {
		super.tick();
	}

	@Override
	public void init() {
		super.init();
		setRespawn(true);
		configureBossData();
	}

	@Override
	public void finalizeDeath(Entity killer) {
		if (getId() == 1160) {
			removeAttribute("disable:drop");
			super.finalizeDeath(killer);
			reTransform();
			BossKillCounter.addToBossKillCount((Player) killer, 1160);
			return;
		}
		BossKillCounter.addToBossKillCount((Player) killer, this.getId());
		setAttribute("disable:drop", true);
		super.finalizeDeath(killer);
		super.setRespawnTick(-1);
		super.getWalkingQueue().reset();
		super.getLocks().lockMovement(10);
		transform(1160);
		getProperties().setTeleportLocation(null);
		getAnimator().setPriority(Priority.LOW);
		visualize(TRANSFORM_ANIM, Graphics.create(1055));
		lock(TRANSFORM_ANIM.getDuration() + 1);
	}

	@Override
	public void sendImpact(BattleState state) {
		if (state.getEstimatedHit() > 31) {
			state.setEstimatedHit(RandomFunction.random(1, 12));
		}
		if (state.getVictim() instanceof Player) {
			Player player = state.getVictim().asPlayer();
			DMCHandler handler = player.getAttribute("dmc");
			if (handler != null && handler.getCannon() != null && handler.getCannon().isActive()) {

			}
		}
	}

	@Override
	public AbstractNPC construct(int id, Location location, Object... objects) {
		return new KalphiteQueenNPC(id, location);
	}

	@Override
	public int[] getIds() {
		return new int[] { 1158, 1160 };
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		for (int id : getIds()) {
			mapping.put(id, this);
		}
		return this;
	}

	/**
	 * Handles the Kalphite Queen combat swings.
	 * @author Emperor
	 */
	static class KQCombatSwingHandler extends CombatSwingHandler {

		/**
		 * The melee attack anim for the first form.
		 */
		private static final Animation MELEE_ATTACK_1 = new Animation(6241, Priority.HIGH);

		/**
		 * The range/magic attack anim for the first form.
		 */
		private static final Animation RANGE_ATTACK_1 = new Animation(6240, Priority.HIGH);

		/**
		 * The magic graphic for the first form.
		 */
		private static final Graphics MAGIC_GFX_1 = Graphics.create(278);

		/**
		 * The melee attack anim for the first form.
		 */
		private static final Animation MELEE_ATTACK_2 = new Animation(6235, Priority.HIGH);

		/**
		 * The range/magic attack anim for the first form.
		 */
		private static final Animation RANGE_ATTACK_2 = new Animation(6234, Priority.HIGH);

		/**
		 * The magic graphic for the first form.
		 */
		private static final Graphics MAGIC_GFX_2 = Graphics.create(279);

		/**
		 * The end graphic for magic.
		 */
		private static final Graphics MAGIC_END_GFX = Graphics.create(281);

		/**
		 * The style.
		 */
		private CombatStyle style = CombatStyle.RANGE;

		/**
		 * Constructs a new {@code KalphiteQueenNPC} {@code Object}.
		 */
		public KQCombatSwingHandler() {
			super(CombatStyle.RANGE);
		}

		@Override
		public InteractionType canSwing(Entity entity, Entity victim) {
			return getType().getSwingHandler().canSwing(entity, victim);
		}

		/**
		 * Gets the range targets.
		 * @param e The entity.
		 * @param victim The victim.
		 * @return The targets array.
		 */
		private BattleState[] getRangeTargets(Entity e, Entity victim) {
			List<BattleState> list = new ArrayList<>(20);
			for (Player t : RegionManager.getLocalPlayers(victim.getLocation(), -1 + (int) e.getCenterLocation().getDistance(victim.getLocation()))) {
				if (t.isAttackable(e, CombatStyle.RANGE, false)) {
					list.add(new BattleState(e, t));
				}
			}
			return list.toArray(new BattleState[list.size()]);
		}

		@Override
		public int swing(Entity entity, Entity victim, BattleState state) {
			style = super.getType();
			super.setType(CombatStyle.values()[1 + RandomFunction.RANDOM.nextInt(2)]);
			int ticks = 1;
			if (CombatStyle.MELEE.getSwingHandler().canSwing(entity, victim) != InteractionType.NO_INTERACT && RandomFunction.random(10) < 4) {
				style = CombatStyle.MELEE;
			} else {
				ticks += (int) Math.ceil(entity.getLocation().getDistance(victim.getLocation()) * (style == CombatStyle.MAGIC ? 0.5 : 0.3));
			}
			BattleState[] targets = new BattleState[] { state };
			if (style == CombatStyle.RANGE) {
				targets = getRangeTargets(entity, victim);
				state.setTargets(targets);
			}
			state.setStyle(style);
			// academy: her max is 31 in every style (it was a random 5-27 above it); magic's calculateHit is one above its max
			int max = Math.min(MAX_HIT, calculateHit(entity, victim, 1.0) - (style == CombatStyle.MAGIC ? 1 : 0));
			for (BattleState s : targets) {
				int hit = 0;
				s.setStyle(style);
				if (isAccurateImpact(entity, s.getVictim())) {
					s.setMaximumHit(max);
					hit = CombatSwingHandler.rollHit(max);
				}
				// academy: each target's own prayer against this swing's style (it read the first target's protect from missiles
				// for every style: that prayer stopped her melee too)
				if (s.getVictim().hasProtectionPrayer(style)) {
					s.setEstimatedHit(0);
				} else {
					s.setEstimatedHit(hit);
				}
			}
			return ticks;
		}

		@Override
		public void visualize(Entity entity, Entity victim, BattleState state) {
			boolean secondForm = entity instanceof NPC && ((NPC) entity).getId() == 1160;
			switch (state.getStyle()) {
			case MELEE:
				entity.animate(secondForm ? MELEE_ATTACK_2 : MELEE_ATTACK_1);
				break;
			case RANGE:
				for (BattleState s : state.getTargets()) {
					if (s != null) {
						Projectile.ranged(entity, s.getVictim(), secondForm ? 289 : 288, 41, 36, 50, 15).send();
					}
				}
				entity.animate(secondForm ? RANGE_ATTACK_2 : RANGE_ATTACK_1);
				break;
			case MAGIC:
				Projectile.magic(entity, victim, 280, 41, 36, 50, 15).send();
				entity.visualize(secondForm ? RANGE_ATTACK_2 : RANGE_ATTACK_1, secondForm ? MAGIC_GFX_2 : MAGIC_GFX_1);
				break;
			}
		}

		@Override
		public void visualizeImpact(Entity entity, Entity victim, BattleState state) {
			if (state.getStyle() == CombatStyle.MAGIC) {
				victim.graphics(MAGIC_END_GFX);
			}
			state.getStyle().getSwingHandler().visualizeImpact(entity, victim, state);
		}

		@Override
		public void adjustBattleState(Entity entity, Entity victim, BattleState state) {
			state.getStyle().getSwingHandler().adjustBattleState(entity, victim, state);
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
			return style.getSwingHandler().calculateHit(entity, victim, modifier);
		}

		@Override
		public void impact(Entity entity, Entity victim, BattleState state) {
			CombatStyle style = state.getStyle();
			if (style == CombatStyle.RANGE && state.getTargets() != null) {
				for (BattleState s : state.getTargets()) {
					style.getSwingHandler().impact(entity, s.getVictim(), s);
				}
				return;
			}
			if (style == CombatStyle.MAGIC) {
				List<Player> localPlayers = RegionManager.getLocalPlayers(entity.getLocation());
				BattleState[] states = new BattleState[localPlayers.size() + 1];
				int index = 1;
				for (Player p : localPlayers) {
					if (p != victim) {
						states[index++] = new BattleState(entity, p);
					}
				}
				states[0] = new BattleState();
				handleMagicImpact(entity, entity, victim, states, 0);
				return;
			}
			style.getSwingHandler().impact(entity, victim, state);
		}

		/**
		 * Handles a magic impact.
		 * @param e The entity.
		 * @param last The last entity to receive the impact.
		 * @param victim The victim.
		 * @param targets The list of targets.
		 * @param index The current target index.
		 */
		private void handleMagicImpact(final Entity e, final Entity last, final Entity victim, final BattleState[] targets, int index) {
			if (targets == null || index >= targets.length) {
				return;
			}
			BattleState s = targets[index];
			if (s == null) {
				return;
			}
			int hit = 0;
			if (CombatStyle.MAGIC.getSwingHandler().isAccurateImpact(e, victim)) {
				hit = CombatSwingHandler.rollHit(MAX_HIT); // academy: up to 31 (it rolled 0-31 already)
			}
			if (victim.hasProtectionPrayer(CombatStyle.MAGIC)) {
				hit = 0;
			}
			s.setEstimatedHit(hit);
			CombatStyle.MAGIC.getSwingHandler().adjustBattleState(e, victim, s);
			victim.getImpactHandler().handleImpact(e, s.getEstimatedHit(), CombatStyle.MAGIC, s);
			CombatStyle.MAGIC.getSwingHandler().onImpact(e, victim, s);
			while (++index < targets.length && (s = targets[index]) == null)
				;
			if (s == null || index >= targets.length) {
				return;
			}
			final BattleState t = s;
			final int targetIndex = index;
			t.getVictim().graphics(MAGIC_END_GFX);
			Projectile.create(victim, t.getVictim(), 280, 41, 36, 0, 30, 15, 11).send();
			GameWorld.getPulser().submit(new Pulse(1, t.getVictim()) {
				@Override
				public boolean pulse() {
					handleMagicImpact(e, victim, t.getVictim(), targets, targetIndex);
					return true;
				}
			});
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
