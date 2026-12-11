package content.area.neitiznot;

import core.game.dialogue.SkillDialogueHandler;
import core.game.dialogue.SkillDialogueHandler.SkillDialogue;
import core.game.node.entity.skill.SkillPulse;
import core.game.node.entity.skill.Skills;
import content.skill.crafting.LeatherCrafting;
import core.game.interaction.NodeUsageEvent;
import core.game.interaction.UseWithHandler;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.world.update.flag.context.Animation;
import core.plugin.Plugin;
import content.quest.thefremennikisles.IslesLines;
import content.quest.thefremennikisles.IslesScript;

/**
 * Handles the crafting of yak armour.
 * @author Vexia
 */
public class YakArmourPlugin extends UseWithHandler {

	/**
	 * The body item.
	 */
	private static final Item BODY = new Item(10822);

	/**
	 * The legs item.
	 */
	private static final Item LEGS = new Item(10824);

	/** The Fremennik Isles transcript's crafting lines (IslesScript's "Crafting the armor"). */
	private static final java.util.List<content.quest.thefremennikisles.N> LINES = IslesScript.INSTANCE.L1936();

	/**
	 * Constructs a new {@code YakArmourPlugin} {@code Object}
	 */
	public YakArmourPlugin() {
		super(1733);
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		addHandler(10820, ITEM_TYPE, this);
		return this;
	}

	@Override
	public boolean handle(final NodeUsageEvent event) {
		final Player player = event.getPlayer();
		SkillDialogueHandler dialogue = new SkillDialogueHandler(player, SkillDialogue.TWO_OPTION, LEGS, BODY) {

			@Override
			public void create(final int amount, int index) {
				player.getPulseManager().run(new YakArmourPulse(player, index == 1 ? BODY : LEGS, index, amount));
			}

			@Override
			public int getAll(int index) {
				return player.getInventory().getAmount(event.getUsedItem());
			}

			@Override
			public content.skill.MakeX.Recipe recipeOf(int index) { // academy: the Make-X menu greys what can't be made (as YakArmourPulse checks)
				return new content.skill.MakeX.Recipe(core.game.node.entity.skill.Skills.CRAFTING, index == 1 ? 46 : 43, java.util.List.of(new Item(10820, index == 1 ? 2 : 1), LeatherCrafting.THREAD));
			}

		};
		dialogue.open();
		return true;
	}

	/**
	 * Handles the crafting of yak armour.
	 * @author Vexia
	 */
	public class YakArmourPulse extends SkillPulse<Item> {

		/**
		 * The index.
		 */
		private final int index;
		private final int YAK_BODY_INDEX = 1;

		/**
		 * The ticks.
		 */
		private int ticks;

		/**
		 * The amount.
		 */
		private int amount;

		/**
		 * Constructs a new {@code YakArmourPulse} {@code Object}
		 * @param player the player.
		 * @param node the node.
		 * @param index the index.
		 */
		public YakArmourPulse(Player player, Item node, int index, int amount) {
			super(player, node);
			this.index = index;
			this.amount = amount;
		}

		@Override
		public boolean checkRequirements() {
			int level = (index == YAK_BODY_INDEX ? 46 : 43);
			if (player.getSkills().getLevel(Skills.CRAFTING) < level) {
				IslesLines.say(player, LINES, 0, level == 43 || player.getSkills().getLevel(Skills.CRAFTING) < 43 ? "Without at least 43 Crafting:" : "Without 43-45 Crafting:"); // academy: The Fremennik Isles' own words
				return false;
			}
			if (!player.getInventory().contains(LeatherCrafting.NEEDLE, 1)) {
				return false;
			}
			if (!player.getInventory().containsItem(LeatherCrafting.THREAD)) {
				IslesLines.say(player, LINES, 0, "Using needle on cured yak-hide without thread:");
				return false;
			}
			int reqAmount = index == YAK_BODY_INDEX ? 2 : 1;
			if (!player.getInventory().contains(10820, reqAmount)) {
				if (index == YAK_BODY_INDEX) IslesLines.say(player, LINES, 0, "Trying to make a yak-hide body with only 1 piece of cured yak-hide:");
				else player.sendMessage("You don't have the required amount of yak-hide in order to do this."); // the transcript has no line for it
				return false;
			}
			player.getInterfaceManager().close();
			return true;
		}

		@Override
		public void animate() {
			if (ticks % 5 == 0) {
				player.animate(Animation.create(1249));
			}
		}

		@Override
		public boolean reward() {
			if (++ticks % 5 != 0) {
				return false;
			}
			int reqAmount = index == YAK_BODY_INDEX ? 2 : 1;
			if (player.getInventory().remove(new Item(10820, reqAmount))) {
			    player.getInventory().add(node);
				player.getSkills().addExperience(Skills.CRAFTING, 32, true);
				LeatherCrafting.decayThread(player);
				IslesLines.say(player, LINES, 0, index == YAK_BODY_INDEX ? "Making a yak-hide body:" : "Making yak-hide legs:");
			}
			amount--;
			return amount < 1;
		}

	}

}
