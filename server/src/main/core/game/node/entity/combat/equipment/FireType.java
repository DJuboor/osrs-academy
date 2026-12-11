package core.game.node.entity.combat.equipment;

import core.game.node.Node;
import core.game.node.entity.Entity;
import core.game.node.entity.impl.Animator.Priority;
import core.game.node.entity.player.Player;
import core.game.system.task.NodeTask;
import core.game.world.update.flag.context.Animation;
import core.tools.RandomFunction;

import static core.api.ContentAPIKt.*;

/**
 * The fire types.
 * @author Emperor
 */
public enum FireType {

	/**
	 * The normal dragonfire fire type.
	 */
	FIERY_BREATH(new Animation(81, Priority.HIGH), 393, new NodeTask(0) {
		@Override
		public boolean exec(Node node, Node... n) {
			return true;
		}
	}),

	/**
	 * The shocking breath fire type.
	 */
	SHOCKING_BREATH(new Animation(84, Priority.HIGH), 396, new NodeTask(0) {
		@Override
		public boolean exec(Node node, Node... n) {
			if (RandomFunction.random(10) < 3) {
				// academy: every combat stat down 2 (OSRS wiki, King Black Dragon; 2009: "can reduce your stats"); it took 5 off one
				for (int skill : new int[] { core.game.node.entity.skill.Skills.ATTACK, core.game.node.entity.skill.Skills.STRENGTH,
						core.game.node.entity.skill.Skills.DEFENCE, core.game.node.entity.skill.Skills.RANGE, core.game.node.entity.skill.Skills.MAGIC }) {
					((Entity) node).getSkills().updateLevel(skill, -2, 0);
				}
				if (node instanceof Player) {
					((Player) node).getPacketDispatch().sendMessage("You have been shocked.");
				}
			}
			return true;
		}
	}),

	/**
	 * The toxic breath fire type.
	 */
	TOXIC_BREATH(new Animation(82, Priority.HIGH), 394, new NodeTask(0) {
		@Override
		public boolean exec(Node node, Node... n) {
                        applyPoison ((Entity) node, (Entity) n[0], 40);
			return true;
		}
	}),

	/**
	 * The freezing breath fire type.
	 */
	ICY_BREATH(new Animation(83, Priority.HIGH), 395, new NodeTask(0) {
		@Override
		public boolean exec(Node node, Node... n) {
                        registerTimer((Entity) node, spawnTimer ("frozen", 10, true)); // academy: 10 ticks (OSRS wiki, King Black Dragon)
			return true;
		}
	});

	/**
	 * The attack animation.
	 */
	private final Animation animation;

	/**
	 * The projectile id.
	 */
	private final int projectileId;

	/**
	 * The breath effect.
	 */
	private final NodeTask task;

	/**
	 * Constructs a new {@code FireType} {@code Object}.
	 * @param animation The animation.
	 */
	private FireType(Animation animation, int projectileId, NodeTask breathEffect) {
		this.animation = animation;
		this.projectileId = projectileId;
		task = breathEffect;
	}

	/**
	 * Gets the animation.
	 * @return The animation.
	 */
	public Animation getAnimation() {
		return animation;
	}

	/**
	 * Gets the projectileId.
	 * @return The projectileId.
	 */
	public int getProjectileId() {
		return projectileId;
	}

	/**
	 * Gets the task.
	 * @return The task.
	 */
	public NodeTask getTask() {
		return task;
	}

}
