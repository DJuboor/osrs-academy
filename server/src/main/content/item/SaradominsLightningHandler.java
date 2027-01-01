package content.item;

import core.game.node.entity.Entity;
import core.game.node.entity.combat.equipment.WeaponInterface;
import core.game.node.entity.combat.BattleState;
import core.game.node.entity.combat.CombatStyle;
import core.game.node.entity.combat.MeleeSwingHandler;
import core.game.node.entity.impl.Animator.Priority;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.skill.Skills;
import core.game.node.entity.player.Player;
import core.game.world.update.flag.context.Animation;
import core.game.world.update.flag.context.Graphics;
import core.plugin.Plugin;
import core.plugin.Initializable;
import core.tools.RandomFunction;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.playGlobalAudio;

/**
 * Handles the Saradomin sword special attack.
 * @author Emperor
 */
@Initializable
public final class SaradominsLightningHandler extends MeleeSwingHandler implements Plugin<Object> {

	/**
	 * The special energy required.
	 */
	private static final int SPECIAL_ENERGY = 100;

	/**
	 * The attack animation.
	 */
	private static final Animation ANIMATION = new Animation(7072, Priority.HIGH);

	/**
	 * academy: the lightning on its target, and the splash of one that fails.
	 */
	private static final Graphics LIGHTNING = Graphics.create(1194);
	private static final Graphics SPLASH = new Graphics(85, 96);

	/**
	 * The graphic.
	 */
	private static final Graphics GRAPHIC = new Graphics(1224);

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		CombatStyle.MELEE.getSwingHandler().register(11730, this);
		return this;
	}

	/** academy: rolled against the target's slash defence in any style, as in OSRS. */
	@Override
	protected int defenceStyle(Entity attacker) {
		return WeaponInterface.BONUS_SLASH;
	}

	/**
	 * academy: a melee hit and, when it lands, one of 1 to 16 of magic, each of its own style (both were magic's): prayer
	 * against melee cuts the first alone, and Protect from Magic turns the second aside altogether, as in OSRS.
	 */
	@Override
	public int swing(Entity entity, Entity victim, BattleState state) {
		if (!((Player) entity).getSettings().drainSpecial(SPECIAL_ENERGY)) {
			return -1;
		}
		BattleState melee = new BattleState(entity, victim);
		BattleState magic = new BattleState(entity, victim);
		melee.setStyle(CombatStyle.MELEE);
		magic.setStyle(CombatStyle.MAGIC);
		int hit = 0;
		int lightning = 0;
		if (isAccurateImpact(entity, victim, CombatStyle.MELEE)) {
			hit = RandomFunction.random(calculateHit(entity, victim, 1.1) + 1);
			lightning = 1 + RandomFunction.random(16);
			if (victim instanceof Player && victim.hasProtectionPrayer(CombatStyle.MAGIC)) {
				lightning = 0;
			}
		}
		melee.setEstimatedHit(hit);
		magic.setEstimatedHit(lightning);
		state.setTargets(new BattleState[] { melee, magic });
		return 1;
	}

	/** academy: the melee hit's experience by the style in use, the lightning's in Magic (2 a point) and Hitpoints. */
	@Override
	public void addExperience(Entity entity, Entity victim, BattleState state) {
		if (state == null || state.getTargets() == null) {
			return;
		}
		super.addExperience(entity, victim, state.getTargets()[0]);
		int lightning = state.getTargets()[1].getEstimatedHit();
		if (lightning < 1 || !(entity instanceof Player) || (victim instanceof Player && entity.asPlayer().getIronmanManager().isIronman())) {
			return;
		}
		double rate = victim instanceof NPC ? victim.asNpc().behavior.getXpMultiplier(victim.asNpc(), entity.asPlayer()) : 1.0;
		entity.getSkills().addExperience(Skills.MAGIC, lightning * 2.0 * rate, true);
		entity.getSkills().addExperience(Skills.HITPOINTS, lightning * 1.33 * rate, true);
	}

	@Override
	public void impact(Entity entity, Entity victim, BattleState state) {
		for (BattleState s : state.getTargets()) {
			if (s.getStyle() == CombatStyle.MAGIC) {
				victim.graphics(s.getEstimatedHit() > 0 ? LIGHTNING : SPLASH);
			}
			victim.getImpactHandler().handleImpact(entity, s.getEstimatedHit(), s.getStyle(), s);
		}
	}

	@Override
	public void visualize(Entity entity, Entity victim, BattleState state) {
		playGlobalAudio(entity.getLocation(), Sounds.GODWARS_SARADOMIN_MAGIC_IMPACT_3853);
		entity.visualize(ANIMATION, GRAPHIC);
	}


	@Override
	public Object fireEvent(String identifier, Object... args) {
		return null;
	}
}
