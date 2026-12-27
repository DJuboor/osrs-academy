package content.skill.crafting;

import core.game.node.entity.skill.SkillPulse;
import core.game.node.entity.skill.Skills;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.playAudio;
import static core.api.ContentAPIKt.playAudioNearby;

/**
 * Represents the pulse used to cut a gem.
 * @author 'Vexia
 */
public final class GemCutPulse extends SkillPulse<Item> {

	/**
	 * Represents the chisel item.
	 */
	private static final Item CHISEL = new Item(1755);

	/**
	 * Represents the gem to cut.
	 */
	private final Gems gem;

	/**
	 * Represents the amount to make.
	 */
	private int amount;

	/**
	 * Represents the ticks passed.
	 */
	private int ticks;

	/**
	 * Constructs a new {@code GemCuttingPulse} {@Code Object}
	 * @param player the player.
	 * @param item the item cut.
	 */
	public GemCutPulse(Player player, Item item, int ammount, final Gems gem) {
		super(player, item);
		this.amount = ammount;
		this.gem = gem;
		this.resetAnimation = false;
	}

	@Override
	public boolean checkRequirements() {
		if (!player.getInventory().containsItem(CHISEL)) {
			return false;
		}
		if (!platform.scaling.Batching.ready(player, gem.getUncut())) { // academy: a gem from noted ones
			return false;
		}
		if (player.getSkills().getLevel(Skills.CRAFTING) < gem.getLevel()) {
			player.getPacketDispatch().sendMessage("You need a crafting level of " + gem.getLevel() + " to craft this gem.");
			return false;
		}
		return true;
	}

	@Override
	public void animate() {
		if (ticks % 5 == 0 || ticks < 1) {
			playAudioNearby(player, Sounds.CHISEL_2586);
			player.animate(gem.getAnimation());
		}
	}

	@Override
	public boolean reward() {
		if (player.getInventory().remove(gem.getUncut())) {
			final Item item = gem.getGem();
		    player.getInventory().add(item);
			int sets = 1 + platform.scaling.Batching.process(player, java.util.Collections.singletonList(gem.getUncut()), item.getId(), item.getAmount()); // academy: a batch an action from a batch of gems
			player.getSkills().addExperience(Skills.CRAFTING, gem.getExp(), true);
			content.skill.SkillingTasks.gathered(player, content.skill.Kind.MAKE, item.getId(), sets, null, gem.getExp()); // academy: the Skilling master's task
			for (int i = 0; i < sets; i++) if (content.skill.skillcapes.SkillcapeFunctions.chance(player, Skills.CRAFTING, 10)) { // academy: the Crafting cape keeps the uncut gem 10% of the time, each gem
				core.api.ContentAPIKt.addItemOrDrop(player, gem.getUncut().getId(), 1); // academy: at his feet when the backpack is full
				player.sendMessage("Your cape lets you keep the uncut gem.");
			}
		}
		amount--;
		return amount < 1;
	}
}
