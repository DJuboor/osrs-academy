package content.item;

import core.game.interaction.NodeUsageEvent;
import core.game.interaction.UseWithHandler;
import core.game.node.item.Item;
import core.plugin.Initializable;
import core.plugin.Plugin;

/**
 * Represents the water skin refilling plugin.
 * @author 'Vexia
 * @version 1.0
 */
@Initializable
public final class WaterSkinPlugin extends UseWithHandler {

	/**
	 * Represents the full skin item.
	 */
	private static final int FULL_SKIN = 1823;

	/**
	 * Represents data of water skin filling vessils: full, emptied, and (academy) the doses each holds, as in OSRS.
	 */
	private final int[][] data = new int[][] { { 1937, 1935, 2 }, { 1929, 1925, 4 }, { 1921, 1923, 3 }, { 227, 229, 1 } };

	/**
	 * Constructs a new {@code WaterSkinPlugin} {@code Object}.
	 */
	public WaterSkinPlugin() {
		super(1825, 1827, 1829, 1831);
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		for (int i = 0; i < data.length; i++) {
			addHandler(data[i][0], ITEM_TYPE, this);
		}
		return this;
	}

	@Override
	public boolean handle(NodeUsageEvent event) {
		final Item waterSkin = event.getUsedItem().getName().contains("skin") ? event.getUsedItem() : event.getBaseItem();
		final Item vessil = !event.getUsedItem().getName().contains("skin") ? event.getUsedItem() : event.getBaseItem();
		if (event.getPlayer().getInventory().remove(waterSkin)) {
			for (int i = 0; i < data.length; i++) {
				if (data[i][0] == vessil.getId() && event.getPlayer().getInventory().remove(vessil)) {
					event.getPlayer().getInventory().add(new Item(Math.max(FULL_SKIN, waterSkin.getId() - 2 * data[i][2])));
					event.getPlayer().getInventory().add(new Item(data[i][1]));
				}
			}
		}
		return true;
	}

}
