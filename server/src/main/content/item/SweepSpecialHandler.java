package content.item;

import java.util.ArrayList;
import java.util.List;

import core.plugin.Initializable;
import core.game.node.entity.Entity;
import core.game.node.entity.combat.equipment.WeaponInterface;
import core.game.node.entity.combat.BattleState;
import core.game.node.entity.combat.CombatStyle;
import core.game.node.entity.combat.MeleeSwingHandler;
import core.game.node.entity.impl.Animator.Priority;
import core.game.node.entity.player.Player;
import core.game.world.map.Direction;
import core.game.world.update.flag.context.Animation;
import core.game.world.update.flag.context.Graphics;
import core.plugin.Plugin;
import core.tools.RandomFunction;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.playGlobalAudio;
import static core.game.node.entity.combat.MultihitTargetsKt.findMultihitTargetsForDragonHalberd;

/**
 * Handles the Dragon halberd special attack.
 * @author Emperor
 */
@Initializable
public final class SweepSpecialHandler extends MeleeSwingHandler implements Plugin<Object> {

	/**
	 * The special energy required.
	 */
	private static final int SPECIAL_ENERGY = 30;

	/**
	 * The attack animation.
	 */
	private static final Animation ANIMATION = new Animation(1203, Priority.HIGH);

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		CombatStyle.MELEE.getSwingHandler().register(3204, this);
		return this;
	}

	@Override
	public Object fireEvent(String identifier, Object... args) {
		return null;
	}

	/** academy: rolled against the target's slash defence in any style, as in OSRS. */
	@Override
	protected int defenceStyle(Entity attacker) {
		return WeaponInterface.BONUS_SLASH;
	}

	@Override
	public int swing(Entity entity, Entity victim, BattleState state) {
		if (!((Player) entity).getSettings().drainSpecial(SPECIAL_ENERGY)) {
			return -1;
		}
		BattleState[] targets = getTargets(entity, victim, state);
		state.setTargets(targets);
		for (BattleState s : targets) {
			s.setStyle(CombatStyle.MELEE);
			int hit = 0;
			if (isAccurateImpact(entity, s.getVictim(), CombatStyle.MELEE)) {
				hit = RandomFunction.random(calculateHit(entity, s.getVictim(), 1.1) + 1);
			}
			s.setEstimatedHit(hit);
			if (s.getVictim().size() > 1) {
				hit = 0;
				if (isAccurateImpact(entity, s.getVictim(), CombatStyle.MELEE, 0.75, 1.0)) {
					hit = RandomFunction.random(calculateHit(entity, s.getVictim(), 1.1) + 1);
				}
				s.setSecondaryHit(hit);
			}
		}
		return 1;
	}

	/**
	 * Gets the targets.
	 * @param entity The entity.
	 * @param victim The victim.
	 * @param state The battle state.
	 * @return The targets array.
	 */
	private BattleState[] getTargets(Entity entity, Entity victim, BattleState state) {
		if (!entity.getProperties().isMultiZone() || !victim.getProperties().isMultiZone()) {
			return new BattleState[]{state};
		}
		List<BattleState> l = new ArrayList<>(20);
		l.add(new BattleState(entity, victim));
		List<Entity> list = findMultihitTargetsForDragonHalberd(victim, entity);
		for (Entity n : list) {
			l.add(new BattleState(entity, n));
		}
		return l.toArray(new BattleState[l.size()]);
	}

	@Override
	public void adjustBattleState(Entity entity, Entity victim, BattleState state) {
		if (state.getTargets() != null) {
			for (BattleState s : state.getTargets()) {
				if (s != null) {
					super.adjustBattleState(entity, s.getVictim(), s);
				}
			}
			return;
		}
		super.adjustBattleState(entity, victim, state);
	}

	@Override
	public void impact(Entity entity, Entity victim, BattleState state) {
		if (state != null && state.getTargets() != null) {
			for (BattleState s : state.getTargets()) {
				if (s != null) {
					s.getVictim().getImpactHandler().handleImpact(entity, s.getEstimatedHit(), CombatStyle.MELEE, s);
					if (s.getSecondaryHit() > -1) {
						s.getVictim().getImpactHandler().handleImpact(entity, s.getSecondaryHit(), CombatStyle.MELEE, s);
					}
				}
			}
			return;
		}
		victim.getImpactHandler().handleImpact(entity, state.getEstimatedHit(), CombatStyle.MELEE, state);
		if (state.getSecondaryHit() > -1) {
			victim.getImpactHandler().handleImpact(entity, state.getSecondaryHit(), CombatStyle.MELEE, state);
		}
	}

	@Override
	public void visualizeImpact(Entity entity, Entity victim, BattleState state) {
		if (state != null && state.getTargets() != null) {
			for (BattleState s : state.getTargets()) {
				if (s != null) {
					s.getVictim().animate(s.getVictim().getProperties().getDefenceAnimation());
				}
			}
			return;
		}
		victim.animate(victim.getProperties().getDefenceAnimation());
	}

	@Override
	public void visualize(Entity entity, Entity victim, BattleState state) {
		playGlobalAudio(entity.getLocation(), Sounds.HALBERD_SWIPE_2533);
		entity.animate(ANIMATION);
		// academy: the sweep's arc, one of four graphics by the way it faces, on the tile in front (it was the southern one on the wielder whichever way it went)
		int dx = victim.getCenterLocation().getX() - entity.getLocation().getX();
		int dy = victim.getCenterLocation().getY() - entity.getLocation().getY();
		Direction way = Math.abs(dx) >= Math.abs(dy) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dy > 0 ? Direction.NORTH : Direction.SOUTH);
		Graphics.send(new Graphics(way == Direction.SOUTH ? 282 : way == Direction.NORTH ? 283 : way == Direction.EAST ? 284 : 285, 96), entity.getLocation().transform(way));
	}

}
