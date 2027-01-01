package content.area.taverley;

import core.ServerConstants;
import core.cache.def.impl.SceneryDefinition;
import core.game.interaction.NodeUsageEvent;
import core.game.interaction.OptionHandler;
import core.game.interaction.UseWithHandler;
import core.game.node.Node;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.plugin.Plugin;
import core.plugin.ClassScanner;
import core.plugin.Initializable;
import core.tools.RandomFunction;

/**
 * Represents the plugin used for the crystal chest.
 * @author 'Vexia
 * @version 1.0
 */
@Initializable
public final class CrystalChestPlugin extends UseWithHandler {

	/**
	 * Represents the cyrstal key.
	 */
	private static final Item KEY = new Item(989);

	/**
	 * Constructs a new {@code CrystalChestPlugin} {@code Object}.
	 */
	public CrystalChestPlugin() {
		super(989);
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		addHandler(172, OBJECT_TYPE, this);
		ClassScanner.definePlugin(new OptionHandler() {

			@Override
			public Plugin<Object> newInstance(Object arg) throws Throwable {
				SceneryDefinition.forId(172).getHandlers().put("option:open", this);
				return this;
			}

			@Override
			public boolean handle(Player player, Node node, String option) {
				unlock(player);
				return true;
			}

		});
		return this;
	}

	@Override
	public boolean handle(NodeUsageEvent event) {
		unlock(event.getPlayer());
		return true;
	}

	/**
	 * Unlocks the chest.
	 * @param player the player,
	 * @return true if so.
	 */
	private boolean unlock(Player player) {
		if (!player.getInventory().contains(989, 1)) {
			player.getPacketDispatch().sendMessage("This chest is securely locked shut.");
			return true;
		}
		if (player.getInventory().freeSlots() == 0) {
			player.getPacketDispatch().sendMessage("Not enough inventory space.");
			return true;
		}
		if (player.getInventory().remove(KEY)) {
			Reward reward = Reward.getReward();
			platform.market.CoinFlow.loot(player, "chests", java.util.Arrays.asList(reward.getItems())); // academy: coins into the people
			for (Item i : reward.getItems()) {
				player.getInventory().add(i, player);
			}
			player.getPacketDispatch().sendMessage("You unlock the chest with your key.");
			player.getPacketDispatch().sendMessage("You find some treasure in the chest!");
		}
		return true;
	}

	/**
	 * What the chest holds, one of these a key, and always the dragonstone (the OSRS wiki's Crystal chest).
	 * @author 'Vexia
	 */
	public enum Reward {
		SPINACH_ROLL(39.69, 34, new Item(1969, 1), new Item(995, 2000)),
		DRAGONSTONE_ONLY(16.72, 17),
		SWORDFISH(10.57, 8, new Item(371, 5), new Item(995, 1000)),
		RUNES(7.73, 12, new Item(556, 50), new Item(555, 50), new Item(557, 50), new Item(554, 50), new Item(559, 50), new Item(558, 50), new Item(562, 10), new Item(560, 10), new Item(564, 10), new Item(561, 10), new Item(563, 10)),
		COAL(6.55, 10, new Item(454, 100)),
		GEMS(4.23, 12, new Item(1603, 2), new Item(1601, 2)),
		TOOTH_HALF(3.67, 5, new Item(985, 1), new Item(995, 750)),
		RUNITE_BARS(3.51, 12, new Item(2363, 3)),
		LOOP_HALF(3.26, 5, new Item(987, 1), new Item(995, 750)),
		IRON_ORE(2.75, 10, new Item(441, 150)),
		ADAMANT_SQ_SHIELD(1.06, 2, new Item(1183, 1)),
		RUNE_PLATELEGS(0.26, 0.5, new Item(1079, 1)),
		RUNE_PLATESKIRT(0.26, 0.5, new Item(1093, 1));

		/**
		 * Represents the item rewards, the dragonstone first.
		 */
		private final Item[] items;

		/**
		 * Represents the chance of getting the reward, as a share of all of them.
		 */
		private final double chance;

		/**
		 * academy: OSRS's chance, out of 128, on a world with ServerConstants.OSRS_CRYSTAL_CHEST.
		 */
		private final double osrsChance;

		/**
		 * Constructs a new {@code CrystalChestPlugin} {@code Object}.
		 * @param chance the chance.
		 * @param osrsChance OSRS's chance, out of 128.
		 * @param extra what comes with the dragonstone.
		 */
		Reward(double chance, double osrsChance, Item... extra) {
			this.chance = chance;
			this.osrsChance = osrsChance;
			this.items = new Item[extra.length + 1];
			this.items[0] = new Item(1631, 1);
			System.arraycopy(extra, 0, this.items, 1, extra.length);
		}

		/**
		 * Rolls a reward.
		 * @return the reward.
		 */
		public static Reward getReward() {
			double totalChance = 0;
			for (Reward r : values()) {
				totalChance += r.getChance();
			}
			return at(RandomFunction.randomDouble(totalChance));
		}

		/**
		 * Gets the reward a roll lands on. Whole numbers cut the rune legs' small chances to nothing.
		 * @param roll the roll, from 0 up to the sum of the chances.
		 * @return the reward.
		 */
		static Reward at(double roll) {
			for (Reward r : values()) {
				roll -= r.getChance();
				if (roll < 0) {
					return r;
				}
			}
			return DRAGONSTONE_ONLY;
		}

		/**
		 * Gets the items.
		 * @return The items.
		 */
		public Item[] getItems() {
			return items;
		}

		/**
		 * Gets the chance.
		 * @return The chance.
		 */
		public double getChance() {
			return ServerConstants.OSRS_CRYSTAL_CHEST ? osrsChance : chance;
		}

	}

}
