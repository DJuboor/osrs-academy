package content.interfaces;

import core.plugin.Initializable;
import content.skill.crafting.LeatherCrafting;
import content.skill.crafting.LeatherCrafting.SoftLeather;
import core.game.interaction.NodeUsageEvent;
import core.game.interaction.UseWithHandler;
import core.plugin.Plugin;

/**
 * Represents the plugin used for crafting leather.
 * @author 'Vexia
 * @version 1.0
 */
@Initializable
public final class LeatherCraftPlugin extends UseWithHandler {

	/**
	 * Constructs a new {@code LeatherCraftPlugin} {@code Object}.
	 */
	public LeatherCraftPlugin() {
		super(LeatherCrafting.LEATHER, LeatherCrafting.HARD_LEATHER, LeatherCrafting.GREEN_LEATHER, LeatherCrafting.BLUE_LEATHER, LeatherCrafting.RED_LEATHER, LeatherCrafting.BLACK_LEATHER);
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		for (int needle : LeatherCrafting.NEEDLES) addHandler(needle, ITEM_TYPE, this); // academy: the sacred clay needles too
		return this;
	}

	@Override
	public boolean handle(NodeUsageEvent event) {
		if (event.getBaseItem().getId() == LeatherCrafting.LEATHER || event.getUsedItem().getId() == LeatherCrafting.LEATHER) {
			content.skill.Menus.softLeather(event.getPlayer()); // academy: OSRS's Make-X menu instead of 530's leather interface (154)
		} else if (event.getBaseItem().getId() == LeatherCrafting.HARD_LEATHER || event.getUsedItem().getId() == LeatherCrafting.HARD_LEATHER) {
			content.skill.Menus.hardLeather(event.getPlayer()); // academy: OSRS's Make-X menu instead of LeatherCraftDialogue
		} else {
			content.skill.Menus.dragonLeather(event.getPlayer(), event.getUsedItem().getId() == LeatherCrafting.NEEDLE ? event.getBaseItem().getId() : event.getUsedItem().getId()); // academy: OSRS's Make-X menu instead of LeatherCraftDialogue
		}
		return true;
	}
}
