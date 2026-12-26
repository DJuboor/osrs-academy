package content.skill.summoning;

import core.game.system.config.ItemConfigParser;
import core.plugin.Initializable;
import content.skill.summoning.SummoningScroll;
import core.game.node.entity.combat.equipment.WeaponInterface;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.world.update.flag.context.Animation;
import core.game.world.update.flag.context.Graphics;

/**
 * Represents the Pack Yak familiar.
 * @author Aero
 */
@Initializable
public class PackYakNPC extends BurdenBeast {

	/**
	 * Constructs a new {@code PackYakNPC} {@code Object}.
	 */
	public PackYakNPC() {
		this(null, 6873);
	}

	/**
	 * Constructs a new {@code PackYakNPC} {@code Object}.
	 * @param owner The owner.
	 * @param id The id.
	 */
	public PackYakNPC(Player owner, int id) {
		super(owner, id, 5800, 12093, 12, 30, WeaponInterface.STYLE_AGGRESSIVE);
	}

	@Override
	public Familiar construct(Player owner, int id) {
		return new PackYakNPC(owner, id);
	}

	@Override
	protected boolean specialMove(FamiliarSpecial special) {
		Player player = owner;
		Item item = special.getItem();
		if (item.getId() == SummoningScroll.WINTER_STORAGE_SCROLL.getItemId()) {
			return false;
		}
		if (!item.getDefinition().getConfiguration(ItemConfigParser.BANKABLE, true)) {
			player.sendMessage("A magical force prevents you from banking this item.");
			return false;
		}
		if (player.getBank().addItem(item.getSlot(), 1) > 0) { // academy: the bank's own deposit, so its charge goes with it
			player.getDialogueInterpreter().close();
			graphics(Graphics.create(1358));
			player.getPacketDispatch().sendMessage("The pack yak has sent an item to your bank.");
		} else {
			player.getPacketDispatch().sendMessage("The pack yak can't send that item to your bank.");
		}
		return true;
	}

	@Override
	public void visualizeSpecialMove() {
		owner.visualize(Animation.create(7660), Graphics.create(1316));
	}

	@Override
	public int[] getIds() {
		return new int[] { 6873, 6874 };
	}

	@Override
	protected String getText() {
		return "Baroo!";
	}

}
