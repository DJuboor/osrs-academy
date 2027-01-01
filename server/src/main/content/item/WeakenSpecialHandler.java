package content.item;

import core.game.node.entity.skill.Skills;
import core.game.node.entity.Entity;
import core.game.node.entity.combat.equipment.WeaponInterface;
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
 * Handles Darklight's special attack, Weaken.
 * @author Crash, based on Emperor's code for other special attacks
 */
@Initializable
public final class WeakenSpecialHandler extends MeleeSwingHandler implements Plugin<Object> {

	/**
	 * The special energy required.
	 */
	private static final int SPECIAL_ENERGY = 50;

	/**
	 * The attack animation.
	 */
	private static final Animation ANIMATION = new Animation(2890, Priority.HIGH);

	/**
	 * The graphic.
	 */
	private static final Graphics GRAPHIC = new Graphics(483);

	@Override
	public Object fireEvent(String identifier, Object... args) {
		return null;
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		CombatStyle.MELEE.getSwingHandler().register(6746, this);
		return this;
	}

	/** academy: rolled against the target's stab defence in any style, as in OSRS. */
	@Override
	protected int defenceStyle(Entity attacker) {
		return WeaponInterface.BONUS_STAB;
	}

	@Override
	public int swing(Entity entity, Entity victim, BattleState state) {
		if (!((Player) entity).getSettings().drainSpecial(SPECIAL_ENERGY)) {
			return -1;
		}
		state.setStyle(CombatStyle.MELEE);
		int hit = 0;
		if (isAccurateImpact(entity, victim, CombatStyle.MELEE, 1.0, 1.0)) {
			hit = RandomFunction.random(calculateHit(entity, victim, 1.0) + 1);
			if (victim instanceof Player) {
				((Player) victim).getPacketDispatch().sendMessage("You have been drained.");
			}
			// academy: Weaken drains Attack, Strength and Defence by 5%, and by 10% when the target is a demon
			String name = victim.getName() == null ? "" : victim.getName().toLowerCase();
			double drain = victim instanceof core.game.node.entity.npc.NPC && (name.contains("demon") || name.startsWith("agrith") || name.equals("delrith") || name.startsWith("k'ril")) ? 0.10 : 0.05;
			int lower = (int) (victim.getSkills().getStaticLevel(Skills.DEFENCE) * drain) + 1;
			victim.getSkills().updateLevel(Skills.DEFENCE, -lower, 0);
			lower = (int) (victim.getSkills().getStaticLevel(Skills.ATTACK) * drain) + 1;
			victim.getSkills().updateLevel(Skills.ATTACK, -lower, 0);
			lower = (int) (victim.getSkills().getStaticLevel(Skills.STRENGTH) * drain) + 1;
			victim.getSkills().updateLevel(Skills.STRENGTH, -lower, 0);
		}
		state.setEstimatedHit(hit);
		return 1;
	}

	@Override
	public void visualize(Entity entity, Entity victim, BattleState state) {
		entity.visualize(ANIMATION, GRAPHIC);
		playGlobalAudio(entity.getLocation(), Sounds.DARKLIGHT_WEAKEN_225);
	}
}
