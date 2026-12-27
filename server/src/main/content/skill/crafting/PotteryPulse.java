package content.skill.crafting;

import core.game.world.map.Location;
import core.game.node.entity.skill.SkillPulse;
import core.game.node.entity.skill.Skills;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.world.update.flag.context.Animation;
import core.tools.StringUtils;

/**
 * Represents the skill pulse of the pottery unfired items.
 * @author 'Vexia
 */
public final class PotteryPulse extends SkillPulse<Item> {

	/**
	 * Represents the animation to use.
	 */
	private static final Animation ANIMATION = Animation.create(896);

	/**
	 * Represnets the soft clay item.
	 */
	private static final Item SOFT_CLAY = new Item(1761);

	/**
	 * Represents the pottery item to make.
	 */
	private final PotteryItem pottery;

	/**
	 * Represents the amount to make.
	 */
	private int amount;

	/**
	 * Represents the ticks passed.
	 */
	private int ticks;

	/**
	 * Constructs a new {@code PotteryPulse} {@code Object}.
	 * @param player the player.
	 * @param node the node.
	 * @param amount the amount.
	 * @param pottery the pottery.
	 */
	public PotteryPulse(Player player, Item node, int amount, final PotteryItem pottery) {
		super(player, node);
		this.pottery = pottery;
		this.amount = amount;
	}

	@Override
	public boolean checkRequirements() {
		if (!platform.scaling.Batching.ready(player, SOFT_CLAY)) { // academy: clay from noted ones
			player.getPacketDispatch().sendMessage("You need soft clay in order to do this.");
			return false;
		}
		if (player.getSkills().getLevel(Skills.CRAFTING) < pottery.getLevel()) {
			player.getPacketDispatch().sendMessage("You need a crafting level of " + pottery.getLevel() + " to make this.");
			return false;
		}
		// academy: pot lids are Tassie Slipcast's lesson in One Small Favour
		if (pottery == PotteryItem.LID && !content.quest.onesmallfavour.FavourListeners.canMakeLids(player)) {
			player.getPacketDispatch().sendMessage("You don't know how to make a lid that fits. A potter could show you.");
			return false;
		}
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
		if (player.getInventory().remove(SOFT_CLAY)) {
			if (pottery == PotteryItem.BOWL && player.getLocation().withinDistance(Location.create(3086,3410,0))) {
				player.setAttribute("/save:diary:varrock:spun-bowl", true);
			}
			// academy: Lumbridge beginner: make a pot on the potter's wheel in Barbarian Village
			if (pottery == PotteryItem.POT && player.getLocation().withinDistance(Location.create(3086,3410,0))) {
				player.getAchievementDiaryManager().finishTask(player, core.game.node.entity.player.link.diary.DiaryType.LUMBRIDGE, 0, 21);
			}
			final Item item = pottery.getUnfinished();
		    player.getInventory().add(item);
			int sets = 1 + platform.scaling.Batching.process(player, java.util.List.of(SOFT_CLAY), item.getId(), 1); // academy: a batch an action from a batch of clay
			player.getSkills().addExperience(Skills.CRAFTING, pottery.getExp(), true);
			content.skill.SkillingTasks.gathered(player, content.skill.Kind.MAKE, item.getId(), sets, null, pottery.getExp()); // academy: the Skilling master's task, the unfired pot
			player.getPacketDispatch().sendMessage("You make the soft clay into " + (StringUtils.isPlusN(pottery.getUnfinished().getName()) ? "an" : "a") + " " + pottery.getUnfinished().getName().toLowerCase() + ".");
		}
		amount--;
		return amount < 1;
	}

}
