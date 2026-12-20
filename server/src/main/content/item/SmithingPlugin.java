package content.item;

import content.skill.skillcapes.SkillcapePerks;
import core.cache.def.impl.SceneryDefinition;
import core.game.node.entity.skill.Skills;
import content.skill.smithing.SmithingBuilder;
import content.skill.smithing.Bar;
import core.game.interaction.NodeUsageEvent;
import core.game.interaction.OptionHandler;
import core.game.interaction.UseWithHandler;
import core.game.node.Node;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.node.scenery.Scenery;
import core.plugin.Plugin;
import core.plugin.Initializable;
import core.plugin.ClassScanner;
import content.data.Quests;

/**
 * Represents the option handler used for smithing.
 * @author 'Vexia
 * @version 1.0
 */
@Initializable
public final class SmithingPlugin extends UseWithHandler {

	/**
	 * The hammer item.
	 */
	private static final Item HAMMER = new Item(2347);

	/** academy: a hammer, or one of the Stealing Creation reward hammers */
	public static boolean hasHammer(Player player) {
		return player.getInventory().contains(HAMMER.getId(), 1) || player.getInventory().contains(org.rs09.consts.Items.SACRED_CLAY_HAMMER_14112, 1) || player.getInventory().contains(org.rs09.consts.Items.VOLATILE_CLAY_HAMMER_14104, 1);
	}

	/** academy: the anvil's bars (blurite among them), and the 530 anvils given OSRS's Smith (server/tools/cache Edits.kt ANVILS; 26817 is a lathe). */
	private static final int[] BARS = {2349, 9467, 2351, 2353, 2359, 2361, 2363};
	public static final int[] ANVILS = {2782, 2783, 4306, 6150, 22725, 26822, 37622};

	/** academy: why the anvil's Smith opens nothing for a player carrying [itemIds]: the lowest bar carried names the level it
	 *  needs; no bar at all, that there is none. */
	public static int smithingId(int id) {
		if (platform.scaling.Batching.INSTANCE.getBatch() > 1) {
			for (int bar : BARS) {
				if (id > 0 && core.cache.def.impl.ItemDefinition.forId(bar).getNoteId() == id) return bar;
			}
		}
		return id;
	}

	public static String whyNotSmithing(int[] itemIds) {
		Bar lowest = null;
		for (int input : itemIds) {
			int id = smithingId(input);
			Bar bar = java.util.Arrays.stream(BARS).anyMatch(b -> b == id) ? Bar.forId(id) : null;
			if (bar != null && (lowest == null || bar.getLevel() < lowest.getLevel())) {
				lowest = bar;
			}
		}
		return lowest == null ? "You have no bars to smith."
			: "You need a smithing level of at least " + lowest.getLevel() + " to work " + lowest.getProduct().getName().toLowerCase() + "s.";
	}

	/** academy: the highest-tier bar among [itemIds] that a smith of [level] can work, or null. */
	public static Bar smithableBar(int level, int[] itemIds) {
		Bar best = null;
		for (int input : itemIds) {
			int id = smithingId(input);
			Bar bar = java.util.Arrays.stream(BARS).anyMatch(b -> b == id) ? Bar.forId(id) : null;
			if (bar != null && bar.getLevel() <= level && (best == null || bar.getLevel() > best.getLevel())) {
				best = bar;
			}
		}
		return best;
	}

	/**
	 * Constructs a new {@code SmithingPlugin} {@code Object}.
	 */
	public SmithingPlugin() {
		super(2349, 2351, 2353, 2359, 2361, 2363, 2366, 2368, 9467, 11286, 1540, 11710, 11712, 11714, 11686, 11688, 11692);
	}

	@Override
	public boolean nodeAllowed(int id) {
		return super.nodeAllowed(smithingId(id));
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		addHandler(2782, OBJECT_TYPE, this);
		addHandler(2783, OBJECT_TYPE, this);
		addHandler(4306, OBJECT_TYPE, this);
		addHandler(6150, OBJECT_TYPE, this);
		addHandler(22725, OBJECT_TYPE, this);
		addHandler(26817, OBJECT_TYPE, this);
		addHandler(26822, OBJECT_TYPE, this);
		addHandler(37622, OBJECT_TYPE, this);
		addHandler(42027, OBJECT_TYPE, this);
		ClassScanner.definePlugin(new OptionHandler() {

			@Override
			public Plugin<Object> newInstance(Object arg) throws Throwable {
				SceneryDefinition.forId(42027).getHandlers().put("option:smith", this);
				for (int anvil : ANVILS) { // academy: every anvil's Smith, not 42027's alone
					SceneryDefinition.forId(anvil).getHandlers().put("option:smith", this);
				}
				return this;
			}

			@Override
			public boolean handle(Player player, Node node, String option) {
				// academy: Smith opens the anvil for the best bar carried that the player can work, as OSRS's
				int[] ids = java.util.Arrays.stream(player.getInventory().toArray()).filter(java.util.Objects::nonNull).mapToInt(Item::getId).toArray();
				Bar bar = smithableBar(player.getSkills().getLevel(Skills.SMITHING), ids);
				if (bar == null) {
					// academy: say why, as the use-a-bar path does: a bar carried above the level names its level
					// ("nothing interesting happens" tells nothing); with no bar, that there is none
					player.getPacketDispatch().sendMessage(whyNotSmithing(ids));
					return true;
				}
				SmithingPlugin.this.handle(new NodeUsageEvent(player, 10, new Item(bar.getProduct().getId()), node));
				return true;
			}

		});
		return this;
	}

	@Override
	public boolean handle(NodeUsageEvent event) {
		final Player player = event.getPlayer();
		if (((Scenery) event.getUsedWith()).getId() == 2782 && !player.getQuestRepository().isComplete(Quests.DORICS_QUEST)) {
			player.getDialogueInterpreter().sendDialogue("Property of Doric the Dwarf.");
			return true;
		}
		if (!hasHammer(player) && !SkillcapePerks.isActive(SkillcapePerks.BAREFISTED_SMITHING,player)) {
			player.getDialogueInterpreter().sendDialogue("You need a hammer to work the metal with.");
			return true;
		} else {
			if (event.getUsedItem().getId() == 2366 || event.getUsedItem().getId() == 2368) {
				if (player.getSkills().getLevel(Skills.SMITHING) < 60) {
					player.getDialogueInterpreter().sendDialogue("You need a smithing level of 60 to smith this.");
					return true;
				}
				if (!player.getInventory().contains(2366, 1) && !player.getInventory().contains(2368, 1)) {
					player.getDialogueInterpreter().sendDialogue("You need a shield left half and a shield right half.");
					return true;
				}
				player.getDialogueInterpreter().open(82127843, 1, event.getUsedItem().getId());
				return true;
			}
			if (event.getUsedItem().getId() == 11286 || event.getUsedItem().getId() == 1540) {
				if (player.getSkills().getLevel(Skills.SMITHING) < 90) {
					player.getDialogueInterpreter().sendDialogue("You need a smithing level of 90 to smith this.");
					return true;
				}
				if (!player.getInventory().contains(1540, 1) && !player.getInventory().contains(11286, 1)) {
					player.getDialogueInterpreter().sendDialogue("You need a draconic visage and a anti-dragon shield.");
					return true;
				}
				player.getDialogueInterpreter().open(82127843, 2, event.getUsedItem().getId());
				return true;
			}
			if (event.getUsedItem().getId() == 11710 || event.getUsedItem().getId() == 11712 || event.getUsedItem().getId() == 11714 || event.getUsedItem().getId() == 11686 || event.getUsedItem().getId() == 11688 || event.getUsedItem().getId() == 11692) {
				if (player.getSkills().getLevel(Skills.SMITHING) < 80) {
					player.getDialogueInterpreter().sendDialogue("You need a smithing level of 80 to smith this.");
					return true;
				}
				player.getDialogueInterpreter().open(62362, event.getUsedItem().getId());
				return true;
			}
			Bar bar = Bar.forId(smithingId(event.getUsedItem().getId()));
			if (event.getUsedItem().getId() == HAMMER.getId()) {
				for (Item i : player.getInventory().toArray())	{
					if (i == null) {
						continue;
					}
					bar = Bar.forId(smithingId(i.getId()));
					if (bar != null) {
						break;
					}
				}
			}
			if (bar == null) {
				return true;
			}
			if (player.getSkills().getLevel(Skills.SMITHING) < bar.getLevel()) {
				player.getDialogueInterpreter().sendDialogue("You need a smithing level of at least " + bar.getLevel() + " to work " + bar.getProduct().getName().toLowerCase() + "s.");
				return true;
			}
			final SmithingBuilder builder = new SmithingBuilder(bar.getProduct());
			builder.build(player);
		}
		return true;
	}

}
