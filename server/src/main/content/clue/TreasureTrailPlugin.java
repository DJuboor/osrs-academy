package content.clue;

import core.cache.def.impl.ItemDefinition;
import core.cache.def.impl.SceneryDefinition;
import core.game.component.Component;
import core.game.component.ComponentDefinition;
import core.game.component.ComponentPlugin;
import core.game.interaction.OptionHandler;
import core.game.node.Node;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import content.skill.agility.AgilityHandler;
import core.game.node.item.GroundItem;
import core.game.node.item.Item;
import core.game.node.item.ItemPlugin;
import core.game.world.map.Location;
import core.game.world.update.flag.context.Animation;
import core.plugin.Initializable;
import core.plugin.Plugin;
import core.plugin.ClassScanner;

/**
 * Handles the clue scroll options.
 * @author Vexia
 */
@Initializable
public final class TreasureTrailPlugin extends OptionHandler {

	/**
	 * The ids of the clues.
	 */
	private static final int[] IDS = TreasureTrailManager.IDS;

	// attributes used to track Treasure Trails details TODO: move these to some Kotlin utils file and get rid of the plugin
	public static final String ATTR_TT_KILLED_AGENT = "killed-agent";
	public static final String ATTR_TT_URI = "uri";
	public static final String ATTR_TT_COMMENCE_EMOTE = "commence-emote";
	public static final String ATTR_TT_DOUBLE_AGENT = "double-agent";

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		for (int id : IDS) {
			ItemDefinition.forId(id).getHandlers().put("option:read", this);
			ItemDefinition.forId(id).getHandlers().put("option:check steps", this); // academy: OSRS's
		}
		for (ClueLevel level : ClueLevel.values()) {
			ItemDefinition.forId(level.getCasket().getId()).getHandlers().put("option:open", this);
		}
		ItemDefinition.forId(CoordinateClueScroll.SEXTANT.getId()).getHandlers().put("option:look through", this);
		ClassScanner.definePlugin(new MapCluePlugin());
		ClassScanner.definePlugin(new ClueItemPlugin());
		ClassScanner.definePlugin(new EmoteCluePlugin());
		ClassScanner.definePlugin(new TTrailOptionHandler());
		ClassScanner.definePlugin(new SextantComponentPlugin());
		ClassScanner.definePlugin(new CoordinateCluePlugin());
		ClassScanner.definePlugin(new content.clue.TextClues()); // academy: anagram, simple, cryptic and challenge clues
		ClassScanner.definePlugin(new content.clue.SearchClues()); // academy: search, dig and key clues
		ClassScanner.definePlugin(new SaradominWizardNPC());
		ClassScanner.definePlugin(new ZamorakWizardNPC());
		return this;
	}

	@Override
	public boolean handle(Player player, Node node, String option) {
		player.lock(1);
		switch (option) {
		case "read":
			final ClueScrollPlugin plugin = ClueScrollPlugin.getClueScrolls().get(node.getId());
			if (plugin == null) {
				player.sendMessage("Unused clue scroll item! Removed.");
				player.getInventory().remove((Item) node);
				return false;
			}
			plugin.read(player);
			break;
		case "check steps":
			ClueScrollPlugin clue = ClueScrollPlugin.getClueScrolls().get(node.getId());
			if (clue != null) {
				TreasureTrailManager.Trail trail = TreasureTrailManager.getInstance(player).getTrail(clue.getLevel());
				int steps = trail.getClueId() == node.getId() ? trail.getStage() : 0;
				player.sendMessage("You have completed " + steps + (steps == 1 ? " step" : " steps") + " on this " + clue.getLevel().getName().toLowerCase() + " clue scroll.");
			}
			break;
		case "open":
			if (!player.getInventory().containsItem(node.asItem())) {
				return true;
			}
			ClueLevel.open(player, (Item) node);
			break;
		case "look through":
			player.getInterfaceManager().open(new Component(365));
			return true;
		}
		return true;
	}

	@Override
	public boolean isWalk() {
		return false;
	}

	/**
	 * Handles options related to treasure trails.
	 * @author Vexia
	 */
	public static final class TTrailOptionHandler extends OptionHandler {

		@Override
		public Plugin<Object> newInstance(Object arg) throws Throwable {
			SceneryDefinition.forId(19171).getHandlers().put("option:squeeze-through", this);
			return this;
		}

		@Override
		public boolean handle(Player player, Node node, String option) {
			switch (node.getId()) {
			case 19171:
				Location start = player.getLocation().getX() <= 2522 ? node.getLocation() : node.getLocation().transform(1, 0, 0);
				player.lock(1);
				AgilityHandler.forceWalk(player, -1, start, start.transform(player.getLocation().getX() <= 2522 ? 1 : -1, 0, 0), Animation.create(2240), 5, 1, null, 0);
				break;
			}
			return true;
		}

	}

	/**
	 * Represents a clue scroll item.
	 * @author Vexia
	 */
	public final class ClueItemPlugin extends ItemPlugin {

		@Override
		public Plugin<Object> newInstance(Object arg) throws Throwable {
			register(IDS);
			return this;
		}

		@Override
		public boolean canPickUp(Player player, GroundItem item, int type) {
			if (hasClue(player, item)) {
				player.sendMessage("You already have a clue scroll of this tier."); // academy: OSRS's words
				return false;
			}
			return true;
		}

		@Override
		public boolean createDrop(Item item, Player player, NPC npc, Location l) {
			return !hasClue(player, item);
		}

		@Override
		public Item getItem(Item item, NPC npc) {
			return item;
		}

		/**
		 * academy: whether the player has a clue of the scroll's level (OSRS: one of each).
		 */
		private boolean hasClue(Player player, Item item) {
			ClueScrollPlugin clue = ClueScrollPlugin.getClueScrolls().get(item.getId());
			return clue != null && TreasureTrailManager.getInstance(player).hasClue(clue.getLevel());
		}

	}

	/**
	 * Handles the sextant interface.
	 * @author Vexia
	 */
	public class SextantComponentPlugin extends ComponentPlugin {

		@Override
		public Plugin<Object> newInstance(Object arg) throws Throwable {
			ComponentDefinition.forId(365).setPlugin(this);
			return this;
		}

		@Override
		public boolean handle(Player player, Component component, int opcode, int button, int slot, int itemId) {
			switch (button) {
			case 5:// horizon up
				break;
			case 4:// horizon down
				break;
			case 6:// sun down
				break;
			case 7:// sun up
				break;
			case 11:
				player.sendMessage("You need to get the horizon in the middle of the eye piece.");
				break;
			}
			return true;
		}

	}
}
