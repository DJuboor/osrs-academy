package content.skill.crafting;

import core.game.node.entity.skill.SkillPulse;
import core.game.node.entity.skill.Skills;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.world.update.flag.context.Animation;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.*;

/**
 * Represents the pulse used to craft jewllery.
 * @author 'Vexia
 */
public final class JewelleryPulse extends SkillPulse<Item> {

	/**
	 * Represents the animation to use.
	 */
	private static final Animation ANIMATION = new Animation(3243);

	/**
	 * Represents the data of jewellery.
	 */
	private JewelleryCrafting.JewelleryItem type;

	/**
	 * Represents the amount to make.
	 */
	private int amount;

	/**
	 * Represents the ticks.
	 */
	private int ticks;

	/**
	 * Constructs a new {@code CraftJewellery.java} {@code Object}.
	 * @param player the player.
	 * @param node the node.
	 */
	public JewelleryPulse(Player player, Item node, JewelleryCrafting.JewelleryItem data, int amount) {
		super(player, node);
		this.type = data;
		this.amount = amount;
	}

	@Override
	public boolean checkRequirements() {
		if (player.getSkills().getLevel(Skills.CRAFTING) < type.getLevel()) {
			return false;
		}
		platform.scaling.Batching.ready(player, getItems()); // academy: a set from noted ones
		return true;
	}

	@Override
	public void animate() {
		if (ticks % 5 == 0) {
			player.animate(ANIMATION);
			playAudioNearby(player, Sounds.FURNACE_2725);
		}
	}

	@Override
	public boolean reward() {
		if (++ticks % 5 != 0) {
			return false;
		}
		if (player.getInventory().remove(getItems())) {
			final Item item = new Item(type.getSendItem());
		    player.getInventory().add(item);
			int sets = 1 + platform.scaling.Batching.process(player, getItems(), item.getId(), item.getAmount()); // academy: a batch an action from a batch of sets
			player.getSkills().addExperience(Skills.CRAFTING, type.getExperience(), true);
			content.skill.SkillingTasks.gathered(player, content.skill.Kind.MAKE, item.getId(), sets, null, type.getExperience()); // academy: the Skilling master's task
		}
		amount--;
		return amount < 1;
	}

	/**
	 * Gets the items to remove.
	 * @return the items.
	 */
	private Item[] getItems() {
		Item items[] = new Item[type.getItems().length];
		int index = 0;
		for (int i = 0; i < type.getItems().length; i++) {
			items[index] = new Item(type.getItems()[i], 1);
			index++;
		}
		return items;
	}

}