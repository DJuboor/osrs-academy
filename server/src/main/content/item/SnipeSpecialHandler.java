package content.item;

import core.game.node.entity.Entity;
import core.game.node.entity.combat.BattleState;
import core.game.node.entity.combat.CombatStyle;
import core.game.node.entity.impl.Animator.Priority;
import core.game.node.entity.impl.Projectile;
import core.game.node.entity.player.Player;
import core.game.node.entity.skill.Skills;
import core.game.world.update.flag.context.Animation;
import core.game.world.update.flag.context.Graphics;
import core.plugin.Initializable;
import core.plugin.Plugin;
import core.tools.RandomFunction;
import core.game.node.entity.combat.RangeSwingHandler;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.playGlobalAudio;

/**
 * Represents the Dorgeshuun crossbow's special attack - snipe.
 * @author Splinter
 * @version 1.0
 */
@Initializable
public final class SnipeSpecialHandler extends RangeSwingHandler implements Plugin<Object> {

	/**
	 * The special energy required.
	 */
	private static final int SPECIAL_ENERGY = 75;

	/**
	 * The attack animation: academy: its own (was 4230, every crossbow's).
	 */
	private static final Animation ANIMATION = new Animation(4199, Priority.HIGH);

	/**
	 * academy: the graphic on the bow as it fires.
	 */
	private static final Graphics GRAPHIC = new Graphics(705, 96);

	@Override
	public Object fireEvent(String identifier, Object... args) {
		return null;
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		CombatStyle.RANGE.getSwingHandler().register(8880, this);
		return this;
	}

	/** academy: its own sound alone, without the weapon's ordinary one on top. */
	@Override
	public boolean getOwnAudio() {
		return true;
	}

	@Override
	public int swing(Entity entity, Entity victim, BattleState state) {
		Player p = (Player) entity;
		if (!content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.maySpecial(p)) { p.getSettings().toggleSpecialBar(); return -1; } // academy: Zanik teaches it (Death to the Dorgeshuun)
		configureRangeData(p, state);
		if (state.getWeapon() == null || !Companion.hasAmmo(entity, state)) {
			entity.getProperties().getCombatPulse().stop();
			p.getSettings().toggleSpecialBar();
			return -1;
		}
		if (!((Player) entity).getSettings().drainSpecial(SPECIAL_ENERGY)) {
			return -1;
		}
        state.setStyle(CombatStyle.RANGE);
		int hit = 0;
		if (!victim.getImpactHandler().lastHurtBy(entity) /* academy: an "unsuspecting" target, as in OSRS */ || isAccurateImpact(entity, victim, CombatStyle.RANGE)) {
			hit = RandomFunction.random(calculateHit(entity, victim, 1.0) + 1);
			if (victim.getSkills().getLevel(Skills.DEFENCE) >= victim.getSkills().getStaticLevel(Skills.DEFENCE)) // academy: only Defence nothing has lowered yet, as in OSRS
				victim.getSkills().updateLevel(Skills.DEFENCE, -hit, 0);
		}
		state.setEstimatedHit(hit);
		return 1 + (int) Math.ceil(entity.getLocation().getDistance(victim.getLocation()) * 0.3); // academy: it hit before the bolt had left the bow
	}

	@Override
	public void visualize(Entity entity, Entity victim, BattleState state) {
		playGlobalAudio(entity.getLocation(), Sounds.DTTD_BONE_CROSSBOW_SA_1080);
		entity.visualize(ANIMATION, GRAPHIC);
		Projectile.create(entity, victim, 698, 36, 25, 35, 72).send();
	}
}
