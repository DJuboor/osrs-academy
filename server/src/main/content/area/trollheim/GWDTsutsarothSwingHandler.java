package content.area.trollheim;

import core.game.node.entity.Entity;
import core.game.node.entity.combat.BattleState;
import core.game.node.entity.combat.CombatStyle;
import core.game.node.entity.combat.CombatSwingHandler;
import core.game.node.entity.combat.InteractionType;
import core.game.node.entity.combat.equipment.ArmourSet;
import core.game.node.entity.impl.Animator.Priority;
import core.game.node.entity.impl.Projectile;
import core.game.node.entity.player.Player;
import core.game.world.update.flag.context.Animation;
import core.game.world.update.flag.context.Graphics;
import core.tools.RandomFunction;

import static core.api.ContentAPIKt.applyPoison;

/**
 * Handles K'ril Tsutsaroth's combat.
 * Academy, our call (no 2009 source: the wiki's K'ril page says only "melee and magic"): out of his melee reach he
 * rolls his attack as in reach, the magic (4 in 10, its projectile reaching across the chamber) going out and the melee turns
 * idle, as Graardor's slam. Open: content/open-notes.md.
 * @author Emperor
 */
public final class GWDTsutsarothSwingHandler extends CombatSwingHandler {

	/**
	 * The melee attack animation.
	 */
	private static final Animation MELEE_ATTACK = new Animation(6945, Priority.HIGH);

	/**
	 * The range attack animation.
	 */
	private static final Animation MAGIC_ATTACK = new Animation(6947, Priority.HIGH);

	/**
	 * The magic start graphic.
	 */
	private static final Graphics MAGIC_START = new Graphics(1210);

	/**
	 * If K'ril is performing its special attack.
	 */
	private boolean special;

	/**
	 * Constructs a new {@code GWDTsutsarothSwingHandler} {@Code Object}.
	 */
	public GWDTsutsarothSwingHandler() {
		super(CombatStyle.MELEE);
	}

	@Override
	public InteractionType canSwing(Entity entity, Entity victim) {
		// academy: out of his melee reach he rolls his attack as in reach (magic 4 in 10, its projectile reaching across the
		// chamber); a turn that rolls melee there is idle (swing), and he walks in for his melee all the while unless
		// frozen, as Graardor's
		InteractionType melee = CombatStyle.MELEE.getSwingHandler().canSwing(entity, victim);
		if (melee != InteractionType.STILL_INTERACT && victim instanceof Player && entity instanceof GodwarsBossNPC
				&& ((GodwarsBossNPC) entity).getChamber() != null && ((GodwarsBossNPC) entity).getChamber().insideBorder(victim.getLocation())
				&& CombatStyle.MAGIC.getSwingHandler().canSwing(entity, victim) == InteractionType.STILL_INTERACT) {
			return entity.getLocks().isMovementLocked() ? InteractionType.STILL_INTERACT : InteractionType.MOVE_INTERACT;
		}
		return melee;
	}

	@Override
	public int swing(Entity entity, Entity victim, BattleState state) {
		int ticks = 1;
		special = false;
		int hit = 0;
		CombatStyle style = CombatStyle.MELEE;
		boolean magic = RandomFunction.randomize(10) < 4;
		if (!magic && CombatStyle.MELEE.getSwingHandler().canSwing(entity, victim) != InteractionType.STILL_INTERACT) {
			entity.getProperties().getCombatPulse().setNextAttack(entity.getProperties().getAttackSpeed());
			return -1;
		}
		if (magic) {
			ticks += (int) Math.ceil(entity.getLocation().getDistance(victim.getLocation()) * 0.3);
			style = CombatStyle.MAGIC;
		} else if (victim instanceof Player && RandomFunction.randomize(10) == 0) {
		    Player player = (Player) victim;
		    special = player.hasProtectionPrayer(CombatStyle.MELEE);
		    if (special) {
			player.getPacketDispatch().sendMessage("K'ril Tsutsaroth slams through your protection prayer, leaving you feeling drained.");
			entity.sendChat("YARRRRRRR!");
		    }
		}
		if (style.getSwingHandler().isAccurateImpact(entity, victim)) {
			int max = style.getSwingHandler().calculateHit(entity, victim, special ? 1.08 : 1.0);
			hit = CombatSwingHandler.rollHit(max); // academy: max inclusive (439e69db)
			state.setMaximumHit(max);
			if (style == CombatStyle.MELEE) {
				applyPoison(victim, entity, 80);
			}
			if (special) {
			    victim.getSkills().decrementPrayerPoints((double) hit / 2);
			}
		}
		state.setEstimatedHit(hit);
		state.setStyle(style);
		return ticks;
	}

	/**
	 * Whether the last swing was the slam through protect from melee (academy: platform.rl.Boss reads it as the swing goes out).
	 * @return {@code True} if so.
	 */
	public boolean isSpecial() {
		return special;
	}

	@Override
	public void visualize(Entity entity, Entity victim, BattleState state) {
		if(entity == null || state == null || state.getStyle() == null){
			return;
		}
		if (state.getStyle() == CombatStyle.MELEE) {
			entity.animate(MELEE_ATTACK);
		} else {
			entity.visualize(MAGIC_ATTACK, MAGIC_START);
			Projectile.magic(entity, victim, 1211, 0, 0, 46, 1).send();
		}
	}

	@Override
	public ArmourSet getArmourSet(Entity e) {
		return getType().getSwingHandler().getArmourSet(e);
	}

	@Override
	public double getSetMultiplier(Entity e, int skillId) {
		return getType().getSwingHandler().getSetMultiplier(e, skillId);
	}

	@Override
	public void impact(Entity entity, Entity victim, BattleState state) {
		if (state.getStyle() == CombatStyle.MAGIC) {
			if (state.getEstimatedHit() > -1) {
				victim.getImpactHandler().handleImpact(entity, state.getEstimatedHit(), CombatStyle.MAGIC, state);
			}
			return;
		}
		state.getStyle().getSwingHandler().impact(entity, victim, state);
	}

	@Override
	public void visualizeImpact(Entity entity, Entity victim, BattleState state) {
		victim.animate(victim.getProperties().getDefenceAnimation());
	}

	@Override
	public void adjustBattleState(Entity entity, Entity victim, BattleState state) {
		super.adjustBattleState(entity, victim, state);
	}

	@Override
	protected int getFormattedHit(Entity entity, Entity victim, BattleState state, int hit) {
		if (!special) {
			if (state.getArmourEffect() != ArmourSet.VERAC && victim.hasProtectionPrayer(state.getStyle())) {
				hit *= entity instanceof Player ? 0.6 : 0;
			}
		}
		return formatHit(victim, hit);
	}

	@Override
	public int calculateAccuracy(Entity entity) {
		return getType().getSwingHandler().calculateAccuracy(entity);
	}

	@Override
	public int calculateDefence(Entity victim, Entity attacker) {
		return getType().getSwingHandler().calculateDefence(victim, attacker);
	}

	@Override
	public int calculateHit(Entity entity, Entity victim, double modifier) {
		return getType().getSwingHandler().calculateHit(entity, victim, modifier);
	}

}
