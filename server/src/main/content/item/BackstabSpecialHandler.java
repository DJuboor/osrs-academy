package content.item;

import core.game.node.entity.skill.Skills;
import core.game.node.entity.Entity;
import core.game.node.entity.combat.BattleState;
import core.game.node.entity.combat.CombatStyle;
import core.game.node.entity.combat.MeleeSwingHandler;
import core.game.node.entity.impl.Animator.Priority;
import core.game.node.entity.player.Player;
import core.game.world.update.flag.context.Animation;
import core.game.world.update.flag.context.Graphics;
import core.plugin.Plugin;
import core.plugin.Initializable;
import core.tools.RandomFunction;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.playGlobalAudio;

/**
 * Handles the Bone dagger special attack "Backstab".
 * @author Emperor
 */
@Initializable
public final class BackstabSpecialHandler extends MeleeSwingHandler implements Plugin<Object> {

	/**
	 * The special energy required.
	 */
	private static final int SPECIAL_ENERGY = 75;

	/**
	 * The attack animation.
	 */
	private static final Animation ANIMATION = new Animation(4198, Priority.HIGH);

	/**
	 * The graphic.
	 */
	private static final Graphics GRAPHIC = new Graphics(704);

	@Override
	public Object fireEvent(String identifier, Object... args) {
		return null;
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		CombatStyle.MELEE.getSwingHandler().register(8872, this);
		CombatStyle.MELEE.getSwingHandler().register(8874, this);
		CombatStyle.MELEE.getSwingHandler().register(8876, this);
		CombatStyle.MELEE.getSwingHandler().register(8878, this);
		return this;
	}

	@Override
	public int swing(Entity entity, Entity victim, BattleState state) {
		if (!content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.maySpecial((Player) entity)) { ((Player) entity).getSettings().toggleSpecialBar(); return -1; } // academy: Death to the Dorgeshuun
		if (!((Player) entity).getSettings().drainSpecial(SPECIAL_ENERGY)) {
			return -1;
		}
        state.setStyle(CombatStyle.MELEE);
		int hit = 0;
		if (!victim.getImpactHandler().lastHurtBy(entity) /* academy: an "unsuspecting" target, as in OSRS */ || isAccurateImpact(entity, victim, CombatStyle.MELEE)) {
			hit = RandomFunction.random(calculateHit(entity, victim, 1.0) + 1);
			if (victim.getSkills().getLevel(Skills.DEFENCE) >= victim.getSkills().getStaticLevel(Skills.DEFENCE)) // academy: only Defence nothing has lowered yet, as in OSRS
				victim.getSkills().updateLevel(Skills.DEFENCE, -hit, 0);
		}
		state.setEstimatedHit(hit);
		return 1;
	}

	@Override
	public void visualize(Entity entity, Entity victim, BattleState state) {
		playGlobalAudio(entity.getLocation(), Sounds.DTTD_BONE_DAGGER_STAB_1084);
		entity.visualize(ANIMATION, GRAPHIC);
	}
}
