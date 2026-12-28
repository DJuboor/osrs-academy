package content.skill.crafting;

import core.game.node.entity.skill.SkillPulse;
import core.game.node.entity.skill.Skills;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.world.update.flag.context.Animation;

/**
 * Represents the pulse used to craft hard leather.
 * @author 'Vexia
 */
public final class HardCraftPulse extends SkillPulse<Item> {

	/**
	 * Represents the animation to use.
	 */
	private static final Animation ANIMATION = Animation.create(1249);

	/**
	 * Represents the amount to make.
	 */
	private int amount;

	/**
	 * Represents the ticks passed.
	 */
	private int ticks;

	/**
	 * Constructs a new {@code HardCraftPulse} {@code Object}.
	 * @param player the player.
	 * @param node the node.
	 * @param amount the amount.
	 */
	public HardCraftPulse(Player player, Item node, int amount) {
		super(player, node);
		this.amount = amount;
	}

	@Override
	public boolean checkRequirements() {
		if (player.getSkills().getLevel(Skills.CRAFTING) < 28) {
			player.getDialogueInterpreter().sendDialogue("You need a crafting level of " + 28 + " to make a hardleather body.");
			return false;
		}
		if (!LeatherCrafting.hasNeedle(player)) {
			return false;
		}
		if (!platform.scaling.Batching.ready(player, new Item(LeatherCrafting.HARD_LEATHER))) { // academy: leather from noted ones
			return false;
		}
		if (!player.getInventory().containsItem(LeatherCrafting.THREAD)) {
			player.getDialogueInterpreter().sendDialogue("You need thread to make this.");
			return false;
		}
		player.getInterfaceManager().close();
		return true;
	}

	@Override
	public void animate() {
		if (ticks % 5 == 0) {
			player.animate(ANIMATION);
		}
	}

	@Override
	public boolean reward() {
		if (++ticks % 5 != 0) {
			return false;
		}
		if (player.getInventory().remove(new Item(LeatherCrafting.HARD_LEATHER))) {
			Item item = new Item(1131);
		    player.getInventory().add(item);
			int sets = 1 + platform.scaling.Batching.process(player, java.util.Collections.singletonList(new Item(LeatherCrafting.HARD_LEATHER)), item.getId(), item.getAmount()); // academy: a batch an action from a batch of leather
			player.getSkills().addExperience(Skills.CRAFTING, 35, true);
			content.skill.SkillingTasks.gathered(player, content.skill.Kind.MAKE, item.getId(), sets, null, 35); // academy: the Skilling master's task
			for (int i = 0; i < sets; i++) LeatherCrafting.decayThread(player); // academy: thread for each
		}
		amount--;
		return amount < 1;
	}

}
