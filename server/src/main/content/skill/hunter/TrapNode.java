package content.skill.hunter;

import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.node.entity.skill.Skills;
import core.game.node.item.Item;

/**
 * Represents a node for a trap.
 * @author Vexia
 */
public class TrapNode {

	/**
	 * The npc ids related to the node.
	 */
	private final int[] npcIds;

	/**
	 * The level required.
	 */
	private final int level;

	/**
	 * The experience received.
	 */
	private final double experience;

	/**
	 * The object ids for this node.
	 */
	private final int[] objectIds;

	/**
	 * The rewards received.
	 */
	private final Item[] rewards;

	/**
	 * How often it is caught, and the baits it likes (academy).
	 */
	private final CatchRate rate;
	private final int[] baits;

	/**
	 * Constructs a new {@code TrapNode} {@code Object}.
	 * @param npcIds the npc ids.
	 * @param level the level.
	 * @param experience the experience.
	 * @param rewards the rewards.
	 * @param rate how often it is caught.
	 * @param baits the baits it likes.
	 */
	public TrapNode(int[] npcIds, int level, double experience, int[] objectIds, Item[] rewards, CatchRate rate, int... baits) {
		this.npcIds = npcIds;
		this.level = level;
		this.experience = experience;
		this.objectIds = objectIds;
		this.rewards = rewards;
		this.rate = rate;
		this.baits = baits;
	}

	/**
	 * How often it is caught (academy).
	 */
	public CatchRate getRate() {
		return rate;
	}

	/**
	 * If a trap's bait is the one this creature likes (academy).
	 */
	public boolean likes(int bait) {
		for (int id : baits) {
			if (id == bait) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Has the requirements to catch the node.
	 * @param wrapper the wrapper.
	 * @param npc the npc.
	 * @return {@code True} if so.
	 * @note Override for quests.
	 */
	public boolean canCatch(TrapWrapper wrapper, final NPC npc) {
		final Player player = wrapper.getPlayer();
		if (wrapper.isCaught() || wrapper.isBusy() || wrapper.isFailed()) {
			return false;
		}
		return player.skills.getStaticLevel(Skills.HUNTER) >= level && !npc.isInvisible();
	}

	/**
	 * Gets the transform id.
	 * @return the id.
	 */
	public int getTransformId() {
		return objectIds[0];
	}

	/**
	 * Gets the final id.
	 * @return the id.
	 */
	public int getFinalId() {
		return objectIds[1];
	}

	/**
	 * Gets the npcIds.
	 * @return The npcIds.
	 */
	public int[] getNpcIds() {
		return npcIds;
	}

	/**
	 * Gets the level.
	 * @return The level.
	 */
	public int getLevel() {
		return level;
	}

	/**
	 * Gets the experience.
	 * @return The experience.
	 */
	public double getExperience() {
		return experience;
	}

	/**
	 * Gets the rewards.
	 * @return The rewards.
	 */
	public Item[] getRewards() {
		return rewards;
	}

	/**
	 * Gets the objectIds.
	 * @return The objectIds.
	 */
	public int[] getObjectIds() {
		return objectIds;
	}

}
