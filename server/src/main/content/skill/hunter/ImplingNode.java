package content.skill.hunter;

import core.game.container.impl.EquipmentContainer;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.skill.Skills;
import core.game.node.entity.player.Player;
import core.game.node.item.ChanceItem;
import core.game.node.item.Item;
import core.tools.RandomFunction;

import java.util.Random;

/**
 * Handles the impling node.
 * @author Vexia
 */
public final class ImplingNode extends BNetNode {

	/** How many Hunter levels bare hands take over a net's (academy; OSRS). */
	public static final int BARE_HAND_LEVELS = 10;

	/** OSRS's words (academy). */
	public static final String NO_JAR = "You don't have an empty impling jar in which to keep an impling.";
	private static final String NO_SPACE = "You'll need to clear some space in your pack to catch this impling without a jar.";

	/**
	 * The loot from an imp.
	 */
	private final ChanceItem[] loot;

	/**
	 * The respawn time.
	 */
	private final int respawnTime;

	/**
	 * Constructs a new {@code ImplingNode} {@code Object}.
	 * @param npcs the npcs.
	 * @param level the level.
	 * @param exp the exp.
	 * @param puroExp the puro exp.
	 * @param reward the reward.
	 * @param loot the loot.
	 */
	public ImplingNode(int[] npcs, int level, double exp, double puroExp, Item reward, CatchRate rate, final int respawnTime, final ChanceItem... loot) {
		super(npcs, new int[] { level, level + BARE_HAND_LEVELS }, new double[] { exp, puroExp }, null, reward, rate);
		this.loot = loot;
		this.respawnTime = respawnTime;
	}

	/**
	 * Constructs a new {@code ImplingNode} {@code Object}.
	 * @param npcs the npcs.
	 * @param level the level.
	 * @param exp the exp.
	 * @param puroExp the puro exp.
	 * @param reward the reward.
	 * @param loot the loot.
	 */
	public ImplingNode(int[] npcs, int level, double exp, double puroExp, Item reward, CatchRate rate, final ChanceItem... loot) {
		this(npcs, level, exp, puroExp, reward, rate, 16, loot);
	}

	/**
	 * Loots an imp jar.
	 * @param player the player.
	 * @param item the item.
	 */
	public void loot(final Player player, final Item item) {
		player.lock(1);
		if (player.getInventory().freeSlots() < 1) {
			player.getPacketDispatch().sendMessage("You don't have enough inventory space.");
			return;
		}
		final Item reward = RandomFunction.getChanceItem(getLoot()).getRandomItem();
		if (player.getInventory().remove(item)) {
			if (isBroken(player)) {
				player.sendMessage("You break the jar as you try and open it. You throw the shattered remains away.");
			} else {
				player.getInventory().add(IMPLING_JAR);
			}
			player.getInventory().add(reward, player);
		}
	}

	/**
	 * Checks if the item will break.
	 * @param player the player.
	 * @return {@code True} if so.
	 */
	private boolean isBroken(Player player) {
		int strengthLevel = player.getSkills().getLevel(Skills.STRENGTH);
		strengthLevel /= 0.5;
		int level = getLevel();
		int currentLevel = RandomFunction.random(strengthLevel) + 1;
		double ratio = (double) currentLevel / (core.tools.RandomFunction.RANDOM.nextInt(level + 5) + 1); // academy: the seeded generator
		return Math.round(ratio * strengthLevel) < level;
	}

	@Override
	public void message(Player player, int type, boolean success, boolean bareHand) {
		if (!success) {
			return;
		}
		if(type == 1){
			player.sendMessage("You manage to catch the impling and squeeze it into a jar.");
		}
	}

	/**
	 * Into a jar where the player has one; bare-handed outside Puro-Puro it is looted at once without one, as in OSRS (academy).
	 */
	@Override
	public void reward(Player player, NPC npc, boolean bareHand) {
		if (!lootsAtOnce(player, bareHand)) {
			super.reward(player, npc, false);
			return;
		}
		Item loot = content.item.ImplingLoot.Companion.roll(player, getReward().getId());
		if (loot == null) {
			loot = RandomFunction.getChanceItem(getLoot()).getRandomItem(); // the pirate impling's
		}
		core.api.ContentAPIKt.addItemOrDrop(player, loot.getId(), loot.getAmount());
		player.getSkills().addExperience(Skills.HUNTER, getExperience(player), true);
	}

	/** If a catch now is looted at once, for want of a jar (academy). */
	public boolean lootsAtOnce(Player player, boolean bareHand) {
		return bareHand && !hasJar(player) && !inPuroPuro(player);
	}

	/** Why the player can't catch it with bare hands, or null (academy): Puro-Puro asks for a jar, and loot for room. */
	public String bareHandRefusal(Player player) {
		if (hasJar(player)) {
			return null;
		}
		return inPuroPuro(player) ? NO_JAR : player.getInventory().freeSlots() < 1 ? NO_SPACE : null;
	}

	/** The Hunter level the player lacks: a net's where they have one, else bare hands' (academy). */
	public String levelMessage(Player player) {
		boolean net = hasNet(player);
		return "You need a Hunter level of at least " + (net ? getLevel() : getBareHandLevel()) + " to catch this impling" + (net ? "" : " barehanded") + ".";
	}

	private static boolean inPuroPuro(Player player) {
		return player.getZoneMonitor().isInZone("puro puro");
	}

	@Override
	public double getExperience(Player player) {
		return inPuroPuro(player) ? getExperiences()[1] : super.getExperience(player);
	}

	@Override
	public boolean isBareHand(Player player) { // academy: with no net worn, and the levels for it (a net on the toolbelt serves below them)
		return player.getEquipment().get(EquipmentContainer.SLOT_WEAPON) == null && player.getSkills().getLevel(Skills.HUNTER) >= getBareHandLevel();
	}

	@Override
	public Item getJar() {
		return IMPLING_JAR;
	}

	/**
	 * Gets the loot.
	 * @return The loot.
	 */
	public ChanceItem[] getLoot() {
		return loot;
	}

	/**
	 * Gets the respawnTime.
	 * @return The respawnTime.
	 */
	public int getRespawnTime() {
		return respawnTime;
	}
}
