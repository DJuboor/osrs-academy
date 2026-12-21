package content.item;

import core.cache.def.impl.ItemDefinition;
import core.game.interaction.OptionHandler;
import core.game.node.Node;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.plugin.Initializable;
import core.plugin.Plugin;

/** Shop packs. The two Herblore supplies come out noted so one pack always frees enough space. */
@Initializable
public final class RunePackPlugin extends OptionHandler {
	private static final int FIRST = 16670;
	private static final int[] CONTENTS = {556, 555, 557, 554, 558, 562, 227, 221};
	public static final int SIZE = 100;

	public static int contents(int id) {
		return id >= FIRST && id < FIRST + CONTENTS.length ? CONTENTS[id - FIRST] : -1;
	}

	/** Shops sell the two Herblore packs directly as notes. Existing packs still open normally. */
	public static int shopNotes(int pack) {
		int id = contents(pack);
		if (id != 227 && id != 221) return -1;
		int note = ItemDefinition.forId(id).getNoteId();
		return note > 0 && ItemDefinition.forId(note).isStackable() ? note : -1;
	}

	@Override
	public Plugin<Object> newInstance(Object arg) {
		for (int id = FIRST; id < FIRST + CONTENTS.length; id++) {
			ItemDefinition.forId(id).getHandlers().put("option:open", this);
			ItemDefinition.forId(id).getHandlers().put("option:open-all", this);
		}
		return this;
	}

	@Override
	public boolean handle(Player player, Node node, String option) {
		if (!(node instanceof Item) || contents(node.getId()) == -1) return false;
		open(player, node.getId(), "open-all".equalsIgnoreCase(option));
		return true;
	}

	public static void open(Player player, int pack, boolean all) {
		int id = contents(pack);
		if (id < 0) return;
		ItemDefinition def = ItemDefinition.forId(id);
		int reward = def.isStackable() ? id : def.getNoteId();
		if (reward < 1 || !ItemDefinition.forId(reward).isStackable()) return;
		int count = player.getInventory().getAmount(pack);
		if (!all) count = Math.min(count, 1);
		if (count < 1) return;
		if (count > (Integer.MAX_VALUE - player.getInventory().getAmount(reward)) / SIZE) {
			player.sendMessage("You can't hold that many. Bank some first.");
			return;
		}
		if (player.getInventory().remove(new Item(pack, count))) {
			if (!player.getInventory().add(new Item(reward, SIZE * count))) {
				player.getInventory().add(new Item(pack, count));
			}
		}
	}
}
