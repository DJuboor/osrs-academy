package content.clue;

import core.game.component.Component;
import core.game.container.access.InterfaceContainer;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import org.rs09.consts.Items;
import core.tools.RandomFunction;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;

import core.api.IfaceSettingsBuilder;

import core.game.system.config.ClueRewardParser;

import static core.api.ContentAPIKt.addItemOrDrop;

/**
 * A clue scroll level: its reward casket and how many steps its trails take (academy: OSRS's, both ends included).
 */
public enum ClueLevel {
	EASY(Items.CASKET_2714, 2, 4, 2, 4),
	MEDIUM(Items.CASKET_2717, 3, 5, 3, 5),
	HARD(Items.CASKET_2720, 4, 6, 4, 6),
	UNKNOWN(0, 0, 0, 0, 0)
	;

	/** academy: a hard casket's rare roll is a discontinued rare 1 time in this many. */
	public static final int DISCONTINUED_IN = 10;

	/**
	 * academy: a hard casket rolls the rare table 1 time in this many. OSRS's chances over its five rewards: the glory (t)
	 * 1 in 325, gilded 1 in 650, third age 1 in 3,250 (clue_rewards.json's rare weights hold their shares).
	 */
	public static final int RARE_IN = 203;

	/** academy: a hard casket rolls the rare table 1 time in this many here: at even odds in 100. */
	public static int rareIn() {
		return ClueRewardParser.getEven() ? 100 : RARE_IN;
	}

	public int casketId, minSteps, maxSteps;
	/** academy: how many rewards its casket holds (OSRS's, both ends included, each as likely). */
	public final int minRewards, maxRewards;

	private ClueLevel(int casketId, int minSteps, int maxSteps, int minRewards, int maxRewards) {
		this.casketId = casketId;
		this.minSteps = minSteps;
		this.maxSteps = maxSteps;
		this.minRewards = minRewards;
		this.maxRewards = maxRewards;
	}

	private static ClueLevel getLevelForCasket(Item casket) {
		switch (casket.getId()) {
			case Items.CASKET_2714:
				return ClueLevel.EASY;
			case Items.CASKET_2717:
				return ClueLevel.MEDIUM;
			case Items.CASKET_2720:
				return ClueLevel.HARD;
		}

		return ClueLevel.UNKNOWN;
	}

	public static void open(Player player, Item casket) {
		if (casket == null || !player.getInventory().containsItem(casket)) {
			return;
		}

		TreasureTrailManager playerTrails = TreasureTrailManager.getInstance(player);

		ClueLevel clueLevel = getLevelForCasket(casket);

		Item newClue = playerTrails.openStepCasket(clueLevel); // academy: a casket kept from when they stood between steps too

		if (newClue == null) {
			List<Item> rewards = rollLoot(player, clueLevel);

			player.getInterfaceManager().open(new Component(364));

			if (player.getInventory().remove(casket)) {
				long rewardValue = 0L;

				for (Item reward : rewards) {
					addItemOrDrop(player, reward.getId(), reward.getAmount());
					if (reward.getId() == 995) platform.market.CoinFlow.into(player, "clues", reward.getAmount()); // academy: coins into the people
					rewardValue += reward.getValue();
				}

				playerTrails.incrementClues(clueLevel);
				content.system.CollectionLog.obtain(player, rewards); // academy: the collection log's Treasure Trails

				player.sendMessage("Well done, you've completed the Treasure Trail!");
				player.sendMessage(
						getChatColor(clueLevel)
						+ "You have completed " 
						+ playerTrails.getCompletedClues(clueLevel) 
						+ " " 
						+ clueLevel.getName().toLowerCase() 
						+ " Treasure Trails."
				);

				player.sendMessage(
						"<col=990000>Your treasure is worth around " 
						+ NumberFormat.getInstance().format(rewardValue) 
						+ " coins!</col>"
				);

				int clueIfaceSettings = new IfaceSettingsBuilder().enableAllOptions().build();
				player.getPacketDispatch().sendIfaceSettings(clueIfaceSettings, 4, 364, 0, 6);
				InterfaceContainer.generateItems(
						player, 
						rewards.toArray(new Item[] {}), 
						new String[] {""}, 
						364, 4, 3, 3
				);
			}
			return;
		}

		if (casket != null && player.getInventory().remove(casket, casket.getSlot(), true)) {
			player.getInventory().replace(newClue, casket.getSlot());
		} else {
			player.getInventory().add(newClue);
		}

		player.getDialogueInterpreter().sendItemMessage(newClue, "You've found another clue!");
	}

	public static List<Item> rollLoot(Player player, ClueLevel level) {
		ArrayList<Item> loot = new ArrayList();
		// academy: OSRS's 2-4, 3-5 and 4-6; at even odds 1-5, a hard one the more of that and 4-5
		int itemCount = !ClueRewardParser.getEven() ? RandomFunction.random(level.minRewards, level.maxRewards + 1)
			: Math.max(RandomFunction.random(1, 6), level == ClueLevel.HARD ? RandomFunction.random(4, 6) : 1);

		for (; itemCount > 0; itemCount--) {
			switch (level) {
				case EASY:
					loot.addAll(ClueRewardParser.getEasyTable().roll(player));
					break;
				case MEDIUM:
					loot.addAll(ClueRewardParser.getMedTable().roll(player));
					break;
				case HARD:
					loot.addAll(ClueRewardParser.getHardTable().roll(player));
					break;
			}
		}

		if (level == ClueLevel.HARD && platform.scaling.Drops.roll(rareIn())) { // academy: boosted by the drop dials
			// academy: 1 rare roll in DISCONTINUED_IN gives a discontinued rare in place of the third-age or dyed-hide one
			// (none with the holiday seasons on: content.event.holiday.Seasons)
			if (!core.ServerConstants.HOLIDAY_SEASONS && RandomFunction.random(DISCONTINUED_IN) == 0) loot.addAll(ClueRewardParser.getDiscontinuedTable().roll(player));
			else
			loot.addAll(ClueRewardParser.getRareTable().roll(player));
		}

		content.activity.courtcases.CourtCases.onePerPlayer(player, loot); // academy: Court Cases' summons from hard clues (2010), one, to one who can take a case
		return loot;
	}

	/**
	 * Gets the Chat color to send on completed clues.
	 * @param level The clue level.
	 * @return the chat color.
	 */
	public static String getChatColor(ClueLevel level) {
		if (level == ClueLevel.HARD) {
			return "<col=ff1a1a>";
		}
		if (level == ClueLevel.MEDIUM) {
			return "<col=b38f00>";
		}
		return "<col=00e673>";
	}
	/**
	 * Gets the maximum length.
	 *
	 * @return the length.
	 */
	public int getMaximumLength() {
		return maxSteps;
	}

	/**
	 * Gets the minimum length.
	 *
	 * @return the length.
	 */
	public int getMinimumLength() {
		return minSteps;
	}

	/**
	 * Gets the bcasket.
	 *
	 * @return the casket
	 */
	public Item getCasket() {
		return new Item(casketId);
	}

	/**
	 * Gets the name of the clue level.
	 * @return the name.
	 */
	public String getName() {
		return toString();
	}
}
