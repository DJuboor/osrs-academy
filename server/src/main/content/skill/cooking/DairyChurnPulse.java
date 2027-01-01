package content.skill.cooking;

import content.area.rellekka.RellekkaUtils;
import content.area.rellekka.RellekkaZone;
import core.game.event.ResourceProducedEvent;
import core.game.node.entity.player.Player;
import core.game.node.entity.player.link.diary.DiaryType;
import core.game.node.entity.skill.SkillPulse;
import core.game.node.entity.skill.Skills;
import core.game.node.item.GroundItemManager;
import core.game.node.item.Item;
import core.game.world.map.Location;
import core.game.world.update.flag.context.Animation;
import core.tools.StringUtils;
import org.rs09.consts.Items;

import static core.api.ContentAPIKt.location;
import static core.api.ContentAPIKt.sendMessage;

/**
 * Represents the skill pulse used to make a dairy product.
 * @author 'Vexia
 */
public final class DairyChurnPulse extends SkillPulse<Item> {

	/**
	 * Represents the animation.
	 */
	private static final Animation ANIMATION = new Animation(2793);

	/**
	 * Represents the bucket of milk item.
	 */
	private static final Item BUCKET_OF_MILK = new Item(1927, 1);

	/**
	 * Represents the bucket item.
	 */
	private static final Item BUCKET = new Item(1925, 1);

	/**
	 * Represents the dairy product we're making.
	 */
	private final DairyProduct dairy;

	/**
	 * Represent the amount to make.
	 */
	private int amount;

	/**
	 * Constructs a new {@code DairyChurnPulse} {@code Object}.
	 * @param player the player.
	 * @param item the item.
	 * @param product the product.
	 * @param amount the amount.
	 */
	public DairyChurnPulse(Player player, Item item, DairyProduct product, int amount) {
		super(player, item);
		super.setDelay(8);
		this.amount = amount;
		this.dairy = product;
	}

	@Override
	public boolean checkRequirements() {
		player.getInterfaceManager().closeChatbox();
        boolean hasAnyInput = false;
        for(Item input : dairy.getInputs()) {
            if(player.getInventory().containsItem(input)) {
                hasAnyInput = true;
                node = input;
                break;
            }
        }
        if (!hasAnyInput) {
            for (Item input : dairy.getInputs()) {
                if (platform.scaling.Batching.ready(player, input)) {
                    hasAnyInput = true;
                    node = input;
                    break;
                }
            }
        }
		int uses = content.boss.early.MilkBucket.count(player, Items.BUCKET_OF_MILK_1927); // academy: a bottomless milk bucket's
		if (!hasAnyInput && uses > 0) {
			hasAnyInput = true;
			node = BUCKET_OF_MILK;
		}
		if (!hasAnyInput) {
			player.getPacketDispatch().sendMessage("You need a bucket of milk.");
			return false;
		}
		if (player.getSkills().getLevel(Skills.COOKING) < dairy.getLevel()) {
			player.getPacketDispatch().sendMessage("You need a cooking level of " + dairy.getLevel() + " to cook this.");
			return false;
		}
		int carried = player.getInventory().getAmount(node) + (node.getId() == Items.BUCKET_OF_MILK_1927 ? Math.min(28, uses) : 0);
		if (amount > carried) {
			amount = carried;
		}
		if (amount < 1) {
			return false;
		}
		animate();
		return true;
	}

	@Override
	public void animate() {
		player.animate(ANIMATION);
	}

	@Override
	public boolean reward() {
		amount--;
        boolean churned = false;
        for(Item input : dairy.getInputs()) {
            if (player.getInventory().remove(input)) {
                churned = true;
                // Since we've just removed the input, there's always enough room for the primary output
                player.getInventory().add(dairy.getProduct());
                // But if we were churning milk, we might need to drop the bucket on the floor if there isn't enough space
                if(input.getId() == Items.BUCKET_OF_MILK_1927) {
                    if(!player.getInventory().add(BUCKET)) {
                        // https://runescape.wiki/w/Pat_of_butter?oldid=2043294
                        // "using milk with a full inventory will auto-drop the buckets"
                        GroundItemManager.create(BUCKET, player);
                    }
                }
                player.getPacketDispatch().sendMessage("You make " + (StringUtils.isPlusN(dairy.getProduct().getName().toLowerCase()) ? "an" : "a") + " " + dairy.getProduct().getName().toLowerCase() + ".");
				player.dispatch(new ResourceProducedEvent(dairy.getProduct().getId(), 1, node, input.getId()));
                player.getSkills().addExperience(Skills.COOKING, dairy.getExperience(), true);
				break;
            }
        }
        if (!churned) { // academy: a use of a bottomless milk bucket, which keeps its place in the pack
            if (!content.boss.early.MilkBucket.take(player, Items.BUCKET_OF_MILK_1927)) return true;
            if (!player.getInventory().add(dairy.getProduct())) GroundItemManager.create(dairy.getProduct(), player);
            player.getPacketDispatch().sendMessage("You make a " + dairy.getProduct().getName().toLowerCase() + ".");
            player.dispatch(new ResourceProducedEvent(dairy.getProduct().getId(), 1, node, Items.BUCKET_OF_MILK_1927));
            player.getSkills().addExperience(Skills.COOKING, dairy.getExperience(), true);
        }

		return amount < 1;
	}

}
