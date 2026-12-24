package content.skill.crafting;

import content.skill.crafting.FirePotteryPulse;
import content.skill.crafting.PotteryItem;
import core.cache.def.impl.SceneryDefinition;
import core.plugin.Initializable;
import core.game.dialogue.SkillDialogueHandler;
import core.game.dialogue.SkillDialogueHandler.SkillDialogue;
import content.skill.crafting.PotteryPulse;
import core.game.interaction.NodeUsageEvent;
import core.game.interaction.OptionHandler;
import core.game.interaction.UseWithHandler;
import core.game.node.Node;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.plugin.Plugin;

/**
 * Represents the plugin used to handle pottery actions.
 * @author 'Vexia
 * @version 1.0
 */
@Initializable
public final class PotteryPlugin extends UseWithHandler {

	/**
	 * Represents the soft clay item.
	 */
	private static final Item SOFT_CLAY = new Item(1761);

	/**
	 * Represents the oven ids.
	 */
	private static final int[] OVENS = new int[] { 2643, 4308, 11601, 34802 };

	/**
	 * Constructs a new {@code PotteryPlugin} {@code Object}.
	 */
	public PotteryPlugin() {
		super(1761);
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		new FireOvenPlugin().newInstance(arg);
		addHandler(2642, OBJECT_TYPE, this);
		addHandler(4310, OBJECT_TYPE, this);
		addHandler(20375, OBJECT_TYPE, this);
		addHandler(34801, OBJECT_TYPE, this);
		return this;
	}

	@Override
	public boolean handle(final NodeUsageEvent event) {
		final Player player = event.getPlayer();
		if (content.skill.prayer.UrnMenu.atWheel(player)) { // academy: 2011's urns beside the pottery
			core.api.ContentAPIKt.openDialogue(player, new content.skill.prayer.UrnMenu(false, () -> pottery(player, event)), new Object[0]);
			return true;
		}
		pottery(player, event);
		return true;
	}

	private void pottery(final Player player, final NodeUsageEvent event) {
		new SkillDialogueHandler(player, SkillDialogue.FIVE_OPTION, getPottery(false)) {

			@Override
			public void create(final int amount, int index) {
				player.getPulseManager().run(new PotteryPulse(player, event.getUsedItem(), amount, PotteryItem.values()[index]));
			}

			@Override
			public int getAll(int index) {
				return platform.scaling.Batching.held(player, SOFT_CLAY.getId()); // academy: noted ones too
			}

			@Override
			public content.skill.MakeX.Recipe recipeOf(int index) { // academy: the Make-X menu greys what can't be made
				return new content.skill.MakeX.Recipe(core.game.node.entity.skill.Skills.CRAFTING, PotteryItem.values()[index].getLevel(), java.util.List.of(SOFT_CLAY));
			}

		}.open();
	}

	/**
	 * Gets the pottery items.
	 * @param finished if not.
	 * @return the items.
	 */
	private Item[] getPottery(boolean finished) {
		final Item[] items = new Item[PotteryItem.values().length];
		for (int i = 0; i < items.length; i++) {
			items[i] = finished ? PotteryItem.values()[i].getProduct() : PotteryItem.values()[i].getUnfinished();
		}
		return items;
	}

	/**
	 * Represents the fire oven plugin.
	 * @author 'Vexia
	 * @version 1.0
	 */
	public class FireOvenPlugin extends OptionHandler {

		@Override
		public Plugin<Object> newInstance(Object arg) throws Throwable {
			for (int id : OVENS) {
				SceneryDefinition.forId(id).getHandlers().put("option:fire", this);
			}
			new FireUseHandler().newInstance(arg);
			return this;
		}

		@Override
		public boolean handle(final Player player, Node node, String option) {
			if (content.skill.prayer.UrnMenu.atOven(player)) { // academy: 2011's urns fire here too
				core.api.ContentAPIKt.openDialogue(player, new content.skill.prayer.UrnMenu(true, () -> getSkillHandler(player).open()), new Object[0]);
				return true;
			}
			getSkillHandler(player).open();
			return true;
		}

		/**
		 * Represents the fire use with handler.
		 * @author 'Vexia
		 * @version 1.0
		 */
		public final class FireUseHandler extends UseWithHandler {

			/**
			 * Constructs a new {@code FireUseHandler} {@code Object}.
			 */
			public FireUseHandler() {
				super(1787, 1789, 1791, 5352, 4438);
			}

			@Override
			public Plugin<Object> newInstance(Object arg) throws Throwable {
				addHandler(2643, OBJECT_TYPE, this);
				addHandler(4308, OBJECT_TYPE, this);
				addHandler(11601, OBJECT_TYPE, this);
				addHandler(34802, OBJECT_TYPE, this);
				return this;
			}

			@Override
			public boolean handle(NodeUsageEvent event) {
				final Player player = event.getPlayer();
				getSkillHandler(player).open();
				return true;
			}

		}

		/**
		 * Gets the skill handler dialogue.
		 * @param player the player.
		 * @return the dialogue handler.
		 */
		public SkillDialogueHandler getSkillHandler(final Player player) {
			return new SkillDialogueHandler(player, SkillDialogue.FIVE_OPTION, getPottery(true)) {

				@Override
				public void create(final int amount, final int index) {
					player.getPulseManager().run(new FirePotteryPulse(player, PotteryItem.values()[index].getUnfinished(), PotteryItem.values()[index], amount));
				}

				@Override
				public int getAll(int index) {
					return platform.scaling.Batching.held(player, PotteryItem.values()[index].getUnfinished().getId()); // academy: noted ones too
				}

				@Override
				public content.skill.MakeX.Recipe recipeOf(int index) { // academy: the Make-X menu greys what can't be made
					PotteryItem p = PotteryItem.values()[index];
					return new content.skill.MakeX.Recipe(core.game.node.entity.skill.Skills.CRAFTING, p.getLevel(), java.util.List.of(new Item(p.getUnfinished().getId())));
				}
			};
		}

	}

}
