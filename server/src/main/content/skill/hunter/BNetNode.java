package content.skill.hunter;

import core.cache.def.impl.NPCDefinition;
import core.game.container.impl.EquipmentContainer;
import core.game.node.entity.skill.Skills;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.world.update.flag.context.Graphics;

/**
 * A butterfly net node.
 * @author Vexia
 */
public class BNetNode {

	/**
	 * The butterfly jar item.
	 */
	private static final Item BUTTERFLY_JAR = new Item(10012);

	/** The nets: the butterfly net, the magic one and the Stealing Creation reward nets (academy). */
	private static final int[] NETS = { 10010, 11259, org.rs09.consts.Items.SACRED_CLAY_BUTTERFLY_NET_14110, org.rs09.consts.Items.VOLATILE_CLAY_BUTTERFLY_NET_14102 };

	private static boolean isNet(int id) {
		for (int net : NETS) if (net == id) return true;
		return false;
	}

	/**
	 * The impling jar item.
	 */
	protected static final Item IMPLING_JAR = new Item(11260);

	/**
	 * The npcs related to this node.
	 */
	private final int[] npcs;

	/**
	 * The levels needed.
	 */
	private final int[] levels;

	/**
	 * The experience gained.
	 */
	private final double[] experience;

	/**
	 * The graphics related to the node.
	 */
	private final Graphics[] graphics;

	/**
	 * The reward item.
	 */
	private final Item reward;

	/**
	 * How often it is caught (academy).
	 */
	private final CatchRate rate;

	/**
	 * Constructs a new {@code ButterflyNetNode} {@code Object}.
	 * @param npcs the npcs.
	 * @param levels the levels.
	 * @param experience the experience.
	 * @param graphics the graphics.
	 */
	public BNetNode(int[] npcs, int[] levels, double[] experience, Graphics[] graphics, Item reward, CatchRate rate) {
		this.npcs = npcs;
		this.levels = levels;
		this.experience = experience;
		this.graphics = graphics;
		this.reward = reward;
		this.rate = rate;
	}

	/**
	 * How often it is caught (academy).
	 */
	public CatchRate getRate() {
		return rate;
	}

	/**
	 * Rewards the player.
	 * @param player the player.
	 * @param npc the npc.
	 */
	public void reward(Player player, NPC npc, boolean bareHand) {
		if (!bareHand) {
			if (player.getInventory().remove(getJar())) {
				final Item item = getReward();
			    player.getInventory().add(item);
				player.getSkills().addExperience(Skills.HUNTER, getExperience(player), true);
			}
		} else {
			player.graphics(graphics[0]);
			player.getSkills().addExperience(Skills.HUNTER, getExperiences()[1], true);
			player.getSkills().addExperience(Skills.AGILITY, getExperiences()[2], true);
		}
	}

	/**
	 * Handles a message event.
	 * @param type the type.
	 * @param success the success.
	 */
	public void message(Player player, int type, boolean success, boolean bareHand) {
		if (!success) {
			return;
		}
		switch (type) {
		case 1:
			player.getPacketDispatch().sendMessage("You manage to catch the butterfly.");
			if (bareHand) {
				player.getPacketDispatch().sendMessage("You release the " + NPCDefinition.forId(npcs[0]).getName().toLowerCase() + " butterfly.");
			}
			break;
		}
	}

	/**
	 * Checks if the player has a jar.
	 * @param player the player.
	 * @return {@code True} if so.
	 */
	public boolean hasJar(Player player) {
		return player.getInventory().containsItem(getJar());
	}

	/**
	 * Checks if the player has a weapon.
	 * @param player the player.
	 * @return {@code True} if so.
	 */
	public boolean hasWeapon(Player player) {
		Item item = player.getEquipment().get(EquipmentContainer.SLOT_WEAPON);
		return item != null && !isNet(item.getId()); // academy: the sacred clay nets too
	}

	/**
	 * Checks if the player has a net.
	 * @param player the player.
	 * @return {@code True} if so.
	 */
	public boolean hasNet(Player player) {
		for (int net : NETS) if (player.getEquipment().contains(net, 1)) return true; // academy: the sacred clay nets too
		return content.item.Toolbelt.holds(player, org.rs09.consts.Items.BUTTERFLY_NET_10010) // academy: or one on the toolbelt
			|| content.item.Toolbelt.rewardTool(player, content.minigame.stealingcreation.StealingCreationRewards.NET) != -1;
	}

	/**
	 * Checks if the player is bare handed.
	 * @param player the player.
	 * @return {@code} True if so.
	 */
	public boolean isBareHand(Player player) {
		if (hasNet(player) && (hasJar(player) || player.getEquipment().get(EquipmentContainer.SLOT_WEAPON) != null)) { // academy: a net on the toolbelt is only used with a jar
			return false;
		}
		return player.getSkills().getLevel(Skills.HUNTER) >= getBareHandLevel() && player.getSkills().getLevel(Skills.AGILITY) >= getAgilityLevel();
	}

	/**
	 * Gets the experience in hunter.
	 * @return the exp.
	 */
	public double getExperience(Player player) {
		return experience[0];
	}

	/**
	 * Gets the hunter level.
	 * @return the level.
	 */
	public int getLevel() {
		return levels[0];
	}

	/**
	 * Gets the agility level.
	 * @return the level.
	 */
	public int getAgilityLevel() {
		return levels[2];
	}

	/**
	 * Gets the bare hand level.
	 * @return the level.
	 */
	public int getBareHandLevel() {
		return levels[1];
	}

	/**
	 * Gets the npcs.
	 * @return The npcs.
	 */
	public int[] getNpcs() {
		return npcs;
	}

	/**
	 * Gets the levels.
	 * @return The levels.
	 */
	public int[] getLevels() {
		return levels;
	}

	/**
	 * Gets the experience.
	 * @return The experience.
	 */
	public double[] getExperiences() {
		return experience;
	}

	/**
	 * Gets the graphics.
	 * @return The graphics.
	 */
	public Graphics[] getGraphics() {
		return graphics;
	}

	/**
	 * Gets the reward.
	 * @return The reward.
	 */
	public Item getReward() {
		return reward;
	}

	/**
	 * Gets the jar.
	 * @return the jar.
	 */
	public Item getJar() {
		return BUTTERFLY_JAR;
	}

}
