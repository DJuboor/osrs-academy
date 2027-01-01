package content.npc;

import core.cache.def.impl.SceneryDefinition;
import core.game.interaction.NodeUsageEvent;
import core.game.interaction.OptionHandler;
import core.game.interaction.UseWithHandler;
import core.game.node.Node;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.node.scenery.Scenery;
import core.game.system.task.Pulse;
import core.game.world.update.flag.context.Animation;
import core.plugin.Plugin;
import core.plugin.Initializable;
import core.plugin.ClassScanner;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.*;

/**
 * Represents the plugin used to milk a cow.
 * @author 'Vexia
 * @version 1.0
 */
@Initializable
public final class CowMilkingPlugin extends OptionHandler {

	/**
	 * Represents the animation to use;
	 */
	private static final Animation ANIMATION = new Animation(2305);

	/**
	 * Represents the items related to cow milking plugin.
	 */
	private static final Item[] ITEMS = new Item[] { new Item(1925, 1), new Item(3727, 1), new Item(1927, 1) };

	@Override
	public boolean handle(final Player player, Node node, String option) {
		if (option.equalsIgnoreCase("steal-cowbell")) {
			if (content.quest.coldwar.ColdWarItems.stealCowbell(player, (Scenery) node)) return true; // academy: Cold War
			player.getDialogueInterpreter().open(70099, "You need to have started the Cold War quest to attempt this.");
			return true;
		}
		milk(player, (Scenery) node);
		return true;
	}

	/**
	 * Milks a cow.
	 * @param player the player.
	 * @param object the object.
	 * @return {@code True} if milked.
	 */
	public boolean milk(final Player player, final Scenery object) {
		if (!player.getInventory().contains(1925, 1) && !player.getInventory().contains(3727, 1)) {
			if (content.boss.early.MilkBucket.canMilk(player)) { bottomless(player, 2); return true; } // academy: Brutus's bottomless bucket
			if (content.boss.early.MilkBucket.isFull(player)) {
				player.getPacketDispatch().sendMessage("Your bottomless milk bucket, surprisingly, is full.");
				return true;
			}
			player.getDialogueInterpreter().open(3807, true, true);
			return true;
		}

		player.animate(ANIMATION);
		playAudio(player, Sounds.MILK_COW_372);
		player.getPulseManager().run(new Pulse(8, player) {
			@Override
			public boolean pulse() {
				if (player.getInventory().remove(ITEMS[0]) || player.getInventory().remove(ITEMS[1])) {
					player.getInventory().add(ITEMS[2]);
					player.getPacketDispatch().sendMessage("You milk the cow.");
				}
				if (player.getInventory().contains(1925, 1) || player.getInventory().contains(3727, 1)) {
					player.animate(ANIMATION);
					playAudio(player, Sounds.MILK_COW_372);
					return false;
				}
				if (content.boss.early.MilkBucket.canMilk(player)) { // academy: then the bottomless one
					bottomless(player, content.boss.early.MilkBucket.milkingTicks(player));
					return false;
				}
				return true;
			}

			@Override
			public void stop() {
				super.stop();
				player.animate(new Animation(-1));
			}
		});
		return true;
	}

	/** academy: milks into a bottomless milk bucket, a use in [first] ticks and then every seven (six with the cowbell amulet), till it is full. */
	private static void bottomless(final Player player, int first) {
		player.animate(ANIMATION);
		playAudio(player, Sounds.MILK_COW_372);
		player.getPulseManager().run(new Pulse(first, player) {
			@Override
			public boolean pulse() {
				if (!content.boss.early.MilkBucket.milk(player)) return true;
				if (!content.boss.early.MilkBucket.canMilk(player)) {
					player.getPacketDispatch().sendMessage("Your bottomless milk bucket, surprisingly, is full.");
					return true;
				}
				setDelay(content.boss.early.MilkBucket.milkingTicks(player));
				player.animate(ANIMATION);
				playAudio(player, Sounds.MILK_COW_372);
				return false;
			}

			@Override
			public void stop() {
				super.stop();
				player.animate(new Animation(-1));
			}
		});
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		SceneryDefinition.forId(8689).getHandlers().put("option:milk", this);
		SceneryDefinition.forId(12111).getHandlers().put("option:milk", this);
		SceneryDefinition.setOptionHandler("steal-cowbell", this);
		ClassScanner.definePlugin(new BucketHandler());
		return this;
	}

	/**
	 * The use with handler for buckets.
	 * @author Vexia
	 */
	public class BucketHandler extends UseWithHandler {

		/**
		 * Constructs a new {@code BucketHandler} {@code Object}
		 */
		public BucketHandler() {
			super(1925, content.boss.early.MilkBucket.EMPTY, content.boss.early.MilkBucket.FILLED);
		}

		@Override
		public Plugin<Object> newInstance(Object arg) throws Throwable {
			addHandler(8689, OBJECT_TYPE, this);
			addHandler(12111, OBJECT_TYPE, this);
			return this;
		}

		@Override
		public boolean handle(NodeUsageEvent event) {
			milk(event.getPlayer(), (Scenery) event.getUsedWith());
			return true;
		}

	}

}
