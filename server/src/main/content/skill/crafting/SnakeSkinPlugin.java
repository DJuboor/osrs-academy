package content.skill.crafting;

import content.skill.crafting.SnakeSkin;
import content.skill.crafting.SnakeSkinPulse;
import core.plugin.Initializable;
import core.game.dialogue.SkillDialogueHandler;
import core.game.dialogue.SkillDialogueHandler.SkillDialogue;
import core.game.interaction.NodeUsageEvent;
import core.game.interaction.UseWithHandler;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.plugin.Plugin;

/**
 * Handles snake skin plugin.
 * @author Vexia
 */
@Initializable
public class SnakeSkinPlugin extends UseWithHandler {

	/**
	 * Constructs a new {@Code SnakeSkinPlugin} {@Code Object}
	 */
	public SnakeSkinPlugin() {
		super(content.skill.crafting.LeatherCrafting.NEEDLES); // academy: the sacred clay needles too
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		addHandler(6289, ITEM_TYPE, this);
		return this;
	}

	@Override
	public boolean handle(final NodeUsageEvent event) {
		final Player player = event.getPlayer();
		new SkillDialogueHandler(player, SkillDialogue.FIVE_OPTION, getSkins()) {

			@Override
			public void create(final int amount, int index) {
				player.getPulseManager().run(new SnakeSkinPulse(player, event.getUsedItem(), amount, SnakeSkin.values()[index]));
			}

			@Override
			public int getAll(int index) {
				return platform.scaling.Batching.held(player, 6289); // academy: noted ones too
			}

			@Override
			public content.skill.MakeX.Recipe recipeOf(int index) { // academy: the Make-X menu greys what can't be made
				SnakeSkin s = SnakeSkin.values()[index];
				return new content.skill.MakeX.Recipe(core.game.node.entity.skill.Skills.CRAFTING, s.getLevel(), java.util.List.of(new Item(6289, s.getRequiredAmount()), content.skill.crafting.LeatherCrafting.THREAD));
			}

			@Override
			public String getName(Item item) {
				return item.getId() == 6328 ? "Boots" : item.getId() == 6330 ? "Vambs" : item.getId() == 6326 ? "Bandana" : item.getId() == 6324 ? "Chaps" : "Body";
			}

		}.open();
		return true;
	}

	/**
	 * Gets the skins.
	 * @return the item.
	 */
	public Item[] getSkins() {
		Item[] items = new Item[SnakeSkin.values().length];
		for (int i = 0; i < items.length; i++) {
			items[i] = SnakeSkin.values()[i].getProduct();
		}
		return items;
	}

}
