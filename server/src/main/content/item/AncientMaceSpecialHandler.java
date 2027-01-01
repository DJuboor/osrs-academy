package content.item;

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
 * Handles the ancient mace special attack "Favour of the War God".
 * @author Emperor
 * @version 1.0
 */
@Initializable
public final class AncientMaceSpecialHandler extends MeleeSwingHandler implements Plugin<Object> {

	/**
	 * The special energy required.
	 */
	private static final int SPECIAL_ENERGY = 100;

	/**
	 * The attack animation.
	 */
	private static final Animation ANIMATION = new Animation(6147, Priority.HIGH);

	/**
	 * The graphic.
	 */
	private static final Graphics GRAPHIC = new Graphics(1052);

	@Override
	public Object fireEvent(String identifier, Object... args) {
		return null;
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		CombatStyle.MELEE.getSwingHandler().register(11061, this);
		return this;
	}

	/** academy: rolled against the target's crush defence in any style, as in OSRS. */
	@Override
	protected int defenceStyle(Entity attacker) {
		return WeaponInterface.BONUS_CRUSH;
	}

	@Override
	public int swing(Entity entity, Entity victim, BattleState state) {
		if (!((Player) entity).getSettings().drainSpecial(SPECIAL_ENERGY)) {
			return -1;
		}
        state.setStyle(CombatStyle.MELEE);
		int hit = 0;
		if (isAccurateImpact(entity, victim, CombatStyle.MELEE)) {
			hit = RandomFunction.random(calculateHit(entity, victim, 1) + 1);
			// academy: OSRS's: above the Prayer level too, by this hit at most
			double prayer = entity.getSkills().getPrayerPoints();
			entity.getSkills().setPrayerPoints(Math.max(prayer, Math.min(prayer + hit, entity.getSkills().getStaticLevel(5) + hit)));
			victim.getSkills().decrementPrayerPoints(hit);
		}
		state.setEstimatedHit(hit);
		victim.setAttribute("ancient-mace-special", core.game.world.GameWorld.getTicks()); // academy: Another Slice of H.A.M.'s Sigmund loses his prayers to it
		return 1;
	}

	@Override
	protected int getFormattedHit(Entity entity, Entity victim, BattleState state, int hit) {
		// Disables protection prayers.
		return formatHit(victim, hit);
	}

	@Override
	public void visualize(Entity entity, Entity victim, BattleState state) {
		playGlobalAudio(entity.getLocation(), Sounds.GOBLIN_MACE_3592);
		entity.visualize(ANIMATION, GRAPHIC);
	}
}
