package content.item;

import core.game.node.entity.Entity;
import core.game.node.entity.combat.BattleState;
import core.game.node.entity.combat.CombatStyle;
import core.game.node.entity.impl.Animator.Priority;
import core.game.node.entity.impl.Projectile;
import core.game.node.entity.player.Player;
import core.game.system.task.Pulse;
import core.game.world.update.flag.context.Animation;
import core.game.world.update.flag.context.Graphics;
import core.plugin.Initializable;
import core.plugin.Plugin;
import core.tools.RandomFunction;
import core.game.node.entity.combat.RangeSwingHandler;
import core.game.world.GameWorld;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.playGlobalAudio;

/**
 * Handles the magic shortbow special attack "Snapshot".
 * @author Emperor
 */
@Initializable
public final class SnapshotSpecialHandler extends RangeSwingHandler implements Plugin<Object> {

	/**
	 * The special energy required.
	 */
	private static final int SPECIAL_ENERGY = 55;

	/**
	 * academy: OSRS's accuracy, 10/7.
	 */
	private static final double ACCURACY = 10.0 / 7.0;

	/**
	 * The attack animation.
	 */
	private static final Animation ANIMATION = new Animation(1074, Priority.HIGH);

	/**
	 * The graphic.
	 */
	private static final Graphics GRAPHIC = new Graphics(256, 96); // academy: the two arrows drawn on the bow (was 249, the arrow in flight)

	@Override
	public Object fireEvent(String identifier, Object... args) {
		return null;
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		CombatStyle.RANGE.getSwingHandler().register(861, this);
		return this;
	}

	/** academy: OSRS's own formula for it (RangeSwingHandler.specialArrowHit). */
	@Override
	public int calculateHit(Entity entity, Entity victim, double modifier) {
		return Companion.specialArrowHit(entity, modifier);
	}

	/** academy: its own sound alone, without the weapon's ordinary one on top. */
	@Override
	public boolean getOwnAudio() {
		return true;
	}

	@Override
	public int swing(Entity entity, Entity victim, BattleState state) {
		Player p = (Player) entity;
		configureRangeData(p, state);
		if (state.getWeapon() == null || !Companion.hasAmmo(entity, state)) {
			entity.getProperties().getCombatPulse().stop();
			p.getSettings().toggleSpecialBar();
			return -1;
		}
		if (state.getWeapon().getAmmunition().getAmount() < 2) { // academy: it shoots two arrows, as in OSRS
			p.getPacketDispatch().sendMessage("There isn't enough ammo left in your quiver.");
			p.getProperties().getCombatPulse().stop();
			p.getSettings().toggleSpecialBar();
			return -1;
		}
		if (!((Player) entity).getSettings().drainSpecial(SPECIAL_ENERGY)) {
			return -1;
		}
        state.setStyle(CombatStyle.RANGE);
		int max = calculateHit(entity, victim, 1.0);
		state.setMaximumHit(max);
		int hit = 0;
		if (isAccurateImpact(entity, victim, CombatStyle.MELEE, ACCURACY, 1.0)) {
			hit = RandomFunction.random(max + 1);
		}
		state.setEstimatedHit(hit);
		hit = 0;
		if (isAccurateImpact(entity, victim, CombatStyle.MELEE, ACCURACY, 1.0)) {
			hit = RandomFunction.random(max + 1);
		}
		state.setSecondaryHit(hit);
		return 1 + (int) Math.ceil(entity.getLocation().getDistance(victim.getLocation()) * 0.3);
	}

	/** academy: both arrows are spent, each kept, dropped or lost by its own roll (one was spent, and two could drop). */
	@Override
	public void postSwing(Entity entity, Entity victim, BattleState state) {
		super.postSwing(entity, victim, state);
		configureRangeData(entity, state); // the quiver as the first arrow left it
		super.postSwing(entity, victim, state);
	}

	@Override
	public void impact(final Entity entity, final Entity victim, final BattleState state) {
		int hit = state.getEstimatedHit();
		victim.getImpactHandler().handleImpact(entity, hit, CombatStyle.RANGE, state);
		if (state.getSecondaryHit() > -1) {
			final int hitt = state.getSecondaryHit();
			if (victim.getLocation().withinDistance(entity.getLocation(), 2)) {
				victim.getImpactHandler().handleImpact(entity, hitt, CombatStyle.RANGE, state);
				return;
			}
			GameWorld.getPulser().submit(new Pulse(1, victim) {
				@Override
				public boolean pulse() {
					victim.getImpactHandler().handleImpact(entity, hitt, CombatStyle.RANGE, state);
					return true;
				}
			});
		}
	}

	@Override
	public void visualize(Entity entity, Entity victim, BattleState state) {
		playGlobalAudio(entity.getLocation(), Sounds.SNAPSHOT_2545);
		entity.visualize(ANIMATION, GRAPHIC);
		int speed = (int) (27 + (entity.getLocation().getDistance(victim.getLocation()) * 5));
		Projectile.create(entity, victim, 249, 40, 36, 20, speed, 15, 11).send();
		// the second arrow flies as the first, 30 cycles behind it (the client drops a projectile whose end is before its start)
		Projectile.create(entity, victim, 249, 40, 36, 50, speed + 30, 15, 11).send();
	}
}
