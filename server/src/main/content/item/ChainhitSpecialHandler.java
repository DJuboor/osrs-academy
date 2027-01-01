package content.item;

import core.game.node.entity.Entity;
import core.game.node.entity.combat.*;
import core.game.node.entity.combat.ImpactHandler.HitsplatType;
import core.game.node.entity.impl.Animator.Priority;
import core.game.node.entity.impl.Projectile;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.system.task.Pulse;
import core.game.world.map.Location;
import core.game.world.map.RegionManager;
import core.game.world.update.flag.context.Animation;
import core.game.world.update.flag.context.Graphics;
import core.plugin.Initializable;
import core.plugin.Plugin;
import core.tools.RandomFunction;
import core.game.world.GameWorld;
import core.game.world.repository.Repository;
import org.rs09.consts.Sounds;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static core.api.ContentAPIKt.playGlobalAudio;

/**
 * Handles the Rune throwing axe special attack "Chain-hit".
 * academy: as in OSRS: the axe flies on from its target to another within three tiles of it, and from that one to the
 * next, each at random and none twice, five at most, in a multicombat area alone; every throw rolls its own accuracy
 * and costs a tenth of the bar, and one that misses is the last. All of it is rolled on the tick of the attack.
 * @author Emperor
 */
@Initializable
public final class ChainhitSpecialHandler extends RangeSwingHandler implements Plugin<Object> {

	/**
	 * The special energy required.
	 */
	private static final int SPECIAL_ENERGY = 10;

	/**
	 * The targets one special can hit.
	 */
	private static final int TARGETS = 5;

	/**
	 * How far from its first target the axe can fly on.
	 */
	private static final int RADIUS = 3;

	/**
	 * The attack animation.
	 */
	private static final Animation ANIMATION = new Animation(1068, Priority.HIGH);

	/**
	 * The graphic.
	 */
	private static final Graphics GRAPHIC = new Graphics(257, 96);

	/**
	 * The door support locations.
	 */
	private static final Location[] DOOR_SUPPORTS = new Location[] { Location.create(2545, 10145, 0), Location.create(2545, 10141, 0),Location.create(2543, 10143, 0) };

	@Override
	public Object fireEvent(String identifier, Object... args) {
		return null;
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		CombatStyle.RANGE.getSwingHandler().register(805, this);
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
	public int swing(Entity entity, final Entity victim, BattleState state) {
		if (!((Player) entity).getSettings().drainSpecial(SPECIAL_ENERGY)) {
			return -1;
		}
		state.setStyle(CombatStyle.RANGE);
		if (victim instanceof NPC) {
			NPC npc = victim.asNpc();
			if (npc.getId() == 2440) {
				for (Location l : DOOR_SUPPORTS) {
					final NPC n = Repository.findNPC(l);
					if (n == null) {
						continue;
					}
					if (DeathTask.isDead(n) || n.getId() != n.getOriginalId()) {
						continue;
					}
					int speed = (int) (32 + (victim.getLocation().getDistance(n.getLocation()) * 5));
					Projectile.create(victim, n, 258, 40, 36, 32, speed, 5, 11).send();
					n.getSkills().heal(100);
					GameWorld.getPulser().submit(new Pulse(3) {

						@Override
						public boolean pulse() {
							n.getImpactHandler().manualHit(victim, 1, HitsplatType.NORMAL);
							return true;
						}

					});
				}
			}
		}
		state.setMaximumHit(MISSED);
		return super.swing(entity, victim, state);
	}

	/**
	 * A throw that missed, by its battle state's maximum hit (a hit that lands records its own).
	 */
	private static final int MISSED = -1;

	@Override
	public void postSwing(Entity entity, Entity victim, BattleState state) {
		super.postSwing(entity, victim, state);
		boolean support = victim.getId() == 2440 || victim.getId() == 2446 || victim.getId() == 2443;
		if (state.getMaximumHit() != MISSED && !support) {
			flyOn((Player) entity, victim, state.getMaximumHit());
		}
	}

	@Override
	public void visualize(Entity entity, Entity victim, BattleState state) {
		playGlobalAudio(entity.getLocation(), Sounds.CHAINSHOT_2528);
		entity.visualize(ANIMATION, GRAPHIC);
		int speed = (int) (32 + (entity.getLocation().getDistance(victim.getLocation()) * 5));
		Projectile.create(entity, victim, 258, 40, 36, 32, speed, 5, 11).send();
	}

	/**
	 * The axe's flight on from its first target.
	 * @param player The thrower.
	 * @param first The first target.
	 * @param max The special's maximum hit.
	 */
	private void flyOn(final Player player, Entity first, int max) {
		if (!player.getProperties().isMultiZone()) {
			return;
		}
		Entity from = first;
		double flown = player.getLocation().getDistance(first.getLocation());
		int hit = 1;
		for (final Entity e : targets(player, first)) {
			if (hit == TARGETS || player.getSettings().getSpecialEnergy() < SPECIAL_ENERGY) {
				return;
			}
			hit++;
			player.getSettings().setSpecialEnergy(player.getSettings().getSpecialEnergy() - SPECIAL_ENERGY);
			int start = (int) (32 + flown * 5);
			flown += from.getLocation().getDistance(e.getLocation());
			Projectile.create(from, e, 258, 40, 36, start, (int) (32 + flown * 5), 5, 11).send();
			final BattleState state = new BattleState(player, e);
			state.setStyle(CombatStyle.RANGE);
			boolean lands = isAccurateImpact(player, e, CombatStyle.RANGE);
			state.setMaximumHit(lands ? max : MISSED);
			state.setEstimatedHit(lands ? RandomFunction.random(max + 1) : 0);
			capAtSwing(player, e, state);
			adjustBattleState(player, e, state);
			addExperience(player, e, state);
			GameWorld.getPulser().submit(new Pulse(1 + (int) Math.ceil(flown * 0.3), player, e) {
				@Override
				public boolean pulse() {
					if (DeathTask.isDead(e) || DeathTask.isDead(player)) {
						return true;
					}
					visualizeImpact(player, e, state);
					impact(player, e, state);
					onImpact(player, e, state);
					return true;
				}
			});
			if (!lands) {
				return;
			}
			from = e;
		}
	}

	/**
	 * Those the axe can fly on to, in the order it goes for them.
	 * @param player The thrower.
	 * @param first The first target.
	 * @return The targets.
	 */
	private List<Entity> targets(Player player, Entity first) {
		List<? extends Entity> near = first instanceof NPC ? RegionManager.getLocalNPCs(first.getLocation(), RADIUS * 2) : RegionManager.getLocalPlayers(first.getLocation(), RADIUS * 2);
		List<Entity> targets = new ArrayList<>();
		for (Entity e : near) {
			if (e != first && e != player && !DeathTask.isDead(e) && e.getLocation().withinMaxnormDistance(first.getLocation(), RADIUS) && e.getProperties().isMultiZone()
				&& e.isAttackable(player, CombatStyle.RANGE, false) && CombatSwingHandler.Companion.isProjectileClipped(first, e, false)) {
				targets.add(e);
			}
		}
		Collections.shuffle(targets, RandomFunction.RANDOM);
		return targets;
	}
}
