package content.area.trollheim;

import java.util.ArrayList;
import java.util.List;

import core.game.node.entity.Entity;
import core.game.node.entity.combat.BattleState;
import core.game.node.entity.combat.CombatStyle;
import core.game.node.entity.combat.CombatSwingHandler;
import core.game.node.entity.combat.InteractionType;
import core.game.node.entity.combat.equipment.ArmourSet;
import core.game.node.entity.impl.Projectile;
import core.game.node.entity.impl.Animator.Priority;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.world.map.RegionManager;
import core.game.world.map.zone.ZoneBorders;
import core.game.world.update.flag.context.Animation;
import core.tools.RandomFunction;

/**
 * Handles General Graardor's combat.
 * Academy, sources: out of melee reach the slam still comes, "hits everyone in the room" (the 2009 wiki's General Graardor
 * page), at the in-reach rate with the other turns idle; the rocks land 1 + ceil(0.3 a tile) ticks after
 * the slam (this handler's own, from 2009scape: no 2009 source checked); the overhead meets them as they land
 * (a player farther off has time to pray protect from missiles; no 2009 text). Open: content/open-notes.md.
 * @author Emperor
 */
public final class GWDGraardorSwingHandler extends CombatSwingHandler {

	/**
	 * The boss chamber.
	 */
	private static final ZoneBorders CHAMBER = new ZoneBorders(2864, 5351, 2876, 5369);

	/**
	 * The melee attack animation.
	 */
	private static final Animation MELEE_ATTACK = new Animation(7060, Priority.HIGH);

	/**
	 * The range attack animation.
	 */
	private static final Animation RANGE_ATTACK = new Animation(7063, Priority.HIGH);

	/**
	 * Constructs a new {@code GWDGraardorSwingHandler} {@Code Object}.
	 */
	public GWDGraardorSwingHandler() {
		super(CombatStyle.MELEE);
	}

	/**
	 * The boss's own chamber (academy: it moves with him in an engine copy, GodwarsBossNPC.getChamber).
	 */
	private static ZoneBorders chamber(Entity entity) {
		return entity instanceof GodwarsBossNPC && ((GodwarsBossNPC) entity).getChamber() != null ? ((GodwarsBossNPC) entity).getChamber() : CHAMBER;
	}

	/**
	 * Academy: out of his melee reach he still rolls his attack, and the ranged one "hits everyone in the room" (the 2009
	 * wiki's General Graardor page) at a target in his chamber: standing apart from him (a safespot, a frozen general) is no
	 * escape from it. Its rate is the one in reach (3 in 10); a turn that rolls melee out of reach is idle ([swing]). Melee
	 * is his main attack, so he walks in for it all the while: MOVE_INTERACT, which CombatPulse paths
	 * and swings on, unless he is frozen (it swings only on STILL_INTERACT then).
	 */
	@Override
	public InteractionType canSwing(Entity entity, Entity victim) {
		InteractionType melee = CombatStyle.MELEE.getSwingHandler().canSwing(entity, victim);
		if (melee != InteractionType.STILL_INTERACT && victim instanceof Player && chamber(entity).insideBorder(victim.getLocation())
				&& victim.isAttackable(entity, CombatStyle.RANGE, false)) {
			return entity.getLocks().isMovementLocked() ? InteractionType.STILL_INTERACT : InteractionType.MOVE_INTERACT;
		}
		return melee;
	}

	@Override
	public int swing(Entity entity, Entity victim, BattleState state) {
		int ticks = 1;
		boolean melee = RandomFunction.randomize(10) < 7;
		if (melee && CombatStyle.MELEE.getSwingHandler().canSwing(entity, victim) != InteractionType.STILL_INTERACT) {
			// academy: out of reach, the turn he would have meleed goes by with no attack (his attack timer runs as for a swing)
			entity.getProperties().getCombatPulse().setNextAttack(entity.getProperties().getAttackSpeed());
			return -1;
		}
		if (melee) {
			int hit = 0;
			if (CombatStyle.MELEE.getSwingHandler().isAccurateImpact(entity, victim, CombatStyle.MELEE)) {
				int max = CombatStyle.MELEE.getSwingHandler().calculateHit(entity, victim, 1.0);
				hit = CombatSwingHandler.rollHit(max); // academy: max inclusive (439e69db)
				state.setMaximumHit(max);
			}
			state.setEstimatedHit(hit);
			state.setStyle(CombatStyle.MELEE);
		} else {
			ticks += (int) Math.ceil(entity.getLocation().getDistance(victim.getLocation()) * 0.3);
			NPC npc = (NPC) entity;
			ZoneBorders chamber = chamber(entity);
			List<BattleState> list = new ArrayList<>(20);
			for (Player t : RegionManager.getLocalPlayers(npc.getLocation(), 28)) {
				if (!chamber.insideBorder(t.getLocation())) {
					continue;
				}
				if (t.isAttackable(npc, CombatStyle.RANGE, false)) {
					list.add(new BattleState(entity, t));
				}
			}
			BattleState[] targets;
			state.setStyle(CombatStyle.RANGE);
			state.setTargets(targets = list.toArray(new BattleState[0]));
			for (BattleState s : targets) {
				s.setStyle(CombatStyle.RANGE);
				int hit = 0;
				if (CombatStyle.RANGE.getSwingHandler().isAccurateImpact(entity, s.getVictim(), CombatStyle.RANGE)) {
					int max = CombatStyle.RANGE.getSwingHandler().calculateHit(entity, s.getVictim(), 1.0);
					s.setMaximumHit(max);
					hit = CombatSwingHandler.rollHit(max); // academy: max inclusive (439e69db)
				}
				s.setEstimatedHit(hit);
			}
		}
		return ticks;
	}

	@Override
	public void visualize(Entity entity, Entity victim, BattleState state) {
		if(state != null) {
			if (state.getStyle() == CombatStyle.MELEE) {
				entity.animate(MELEE_ATTACK);
			} else {
				entity.animate(RANGE_ATTACK);
				for (BattleState s : state.getTargets()) {
					Projectile.ranged(entity, s.getVictim(), 1200, 0, 0, 46, 1).send();
				}
			}
		}
	}

	@Override
	public ArmourSet getArmourSet(Entity e) {
		if(getType() != null)
			return getType().getSwingHandler().getArmourSet(e);
		else return ArmourSet.AHRIM;
	}

	@Override
	public double getSetMultiplier(Entity e, int skillId) {
		if(getType() != null)
			return getType().getSwingHandler().getSetMultiplier(e, skillId);
		else return 0.0;
	}

	@Override
	public void impact(Entity entity, Entity victim, BattleState state) {
		if (state != null && state.getStyle() != null && state.getStyle() == CombatStyle.MELEE) {
			state.getStyle().getSwingHandler().impact(entity, victim, state);
			return;
		}
		if(state != null && state.getTargets() != null) {
			for (BattleState s : state.getTargets()) {
				if (s == null || s.getEstimatedHit() < 0) {
					continue;
				}
				// academy: the slam (RANGE_ATTACK) is seen as it goes out and its rocks land 1 + 0.3 a tile later (swing's ticks):
				// protect from missiles on as they land stops them (GodwarsBossNPC.isIgnoreProtection keeps the swing's own
				// check off), the window a player farther off has to switch to it
				boolean prayed = s.getVictim().hasProtectionPrayer(CombatStyle.RANGE);
				int hit = prayed ? 0 : s.getEstimatedHit();
				platform.rl.Boss.landed(entity, s.getVictim(), CombatStyle.RANGE, hit, prayed);
				s.getVictim().getImpactHandler().handleImpact(entity, hit, CombatStyle.RANGE, s);
			}
		}
	}

	@Override
	public void visualizeImpact(Entity entity, Entity victim, BattleState state) {
		if (state.getStyle() == CombatStyle.MELEE) {
			victim.animate(victim.getProperties().getDefenceAnimation());
			return;
		}
		for (BattleState s : state.getTargets()) {
			s.getVictim().animate(s.getVictim().getProperties().getDefenceAnimation());
		}
	}

	@Override
	public void adjustBattleState(Entity entity, Entity victim, BattleState state) {
		if (state.getStyle() == CombatStyle.MELEE) {
			state.getStyle().getSwingHandler().adjustBattleState(entity, victim, state);
			return;
		}
		for (BattleState s : state.getTargets()) {
			CombatStyle.RANGE.getSwingHandler().adjustBattleState(entity, s.getVictim(), s);
		}
	}

	@Override
	public int calculateAccuracy(Entity entity) {
		if(getType() != null)
			return getType().getSwingHandler().calculateAccuracy(entity);
		else return -1;
	}

	@Override
	public int calculateDefence(Entity victim, Entity attacker) {
		if(getType() != null)
			return getType().getSwingHandler().calculateDefence(victim, attacker);
		else return -1;
	}

	@Override
	public int calculateHit(Entity entity, Entity victim, double modifier) {
		if(getType() != null)
			return getType().getSwingHandler().calculateHit(entity, victim, modifier);
		else return -1;
	}

}
