package content.item;

import java.util.List;

import core.game.node.entity.Entity;
import core.game.node.entity.combat.BattleState;
import core.game.node.entity.combat.CombatStyle;
import core.game.node.entity.combat.MeleeSwingHandler;
import core.game.node.entity.impl.Animator.Priority;
import core.game.node.entity.player.Player;
import core.game.world.update.flag.context.Animation;
import core.game.world.GameWorld;
import core.game.world.update.flag.context.Graphics;
import core.plugin.Plugin;
import core.plugin.Initializable;
import core.tools.RandomFunction;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.playGlobalAudio;
import static core.game.node.entity.combat.MultihitTargetsKt.findMultihitTargets;

/**
 * Handles Vesta's Spear special attack - Spear Wall.
 * @author Splinter
 */
@Initializable
public final class SpearWallSpecialHandler extends MeleeSwingHandler implements Plugin<Object> {

	/**
	 * The special energy required.
	 */
	private static final int SPECIAL_ENERGY = 50;

	/** academy: the tick until which no melee hit hurts its wielder. */
	private static final String IMMUNE = "spear-wall:immune";

	/** academy: whether [player]'s Spear Wall still turns [style]'s hits aside. */
	public static boolean turnsAside(Player player, CombatStyle style) {
		return style == CombatStyle.MELEE && player.getAttribute(IMMUNE, 0) > GameWorld.getTicks();
	}

	/**
	 * The attack animation.
	 */
	private static final Animation ANIMATION = new Animation(10499, Priority.HIGH);

	/**
	 * The graphic.
	 */
	private static final Graphics GRAPHIC = new Graphics(1835);

	@Override
	public Object fireEvent(String identifier, Object... args) {
		return null;
	}

	@Override
	public void impact(Entity entity, Entity victim, BattleState state) {
		if (state != null && state.getTargets() != null) {
			for (BattleState s : state.getTargets()) {
				if (s != null) {
					s.getVictim().getImpactHandler().handleImpact(entity, s.getEstimatedHit(), CombatStyle.MELEE, s);
				}
			}
			return;
		}
		victim.getImpactHandler().handleImpact(entity, state.getEstimatedHit(), CombatStyle.MELEE, state);
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		CombatStyle.MELEE.getSwingHandler().register(13905, this);
		CombatStyle.MELEE.getSwingHandler().register(13907, this);
		return this;
	}

	@Override
	public int swing(Entity entity, Entity victim, BattleState state) {
		if (!((Player) entity).getSettings().drainSpecial(SPECIAL_ENERGY)) {
			return -1;
		}
		entity.setAttribute(IMMUNE, GameWorld.getTicks() + 8);
		boolean multi = entity.getProperties().isMultiZone();
		if (!multi) {
			return super.swing(entity, victim, state);
		}
		List<Entity> list = findMultihitTargets(victim, entity, CombatStyle.MELEE, 9); // academy: Vesta's spear: the target and nine more
		BattleState[] targets = new BattleState[list.size()];
		int count = 0;
		for (Entity e : list) {
			BattleState s = targets[count++] = new BattleState(entity, e);
			int hit = isAccurateImpact(entity, e, CombatStyle.MELEE) ? RandomFunction.random(calculateHit(entity, e, 1.0) + 1) : 0;
			s.setStyle(CombatStyle.MELEE);
			s.setEstimatedHit(hit);
		}
		state.setTargets(targets);
		return 1;
	}

	@Override
	public void visualize(Entity entity, Entity victim, BattleState state) {
		playGlobalAudio(entity.getLocation(), Sounds.CLEAVE_2529);
		entity.visualize(ANIMATION, GRAPHIC);
	}

	/** academy: each target's hit by that target's own prayers and hitpoints (all went by the first one's). */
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
}
