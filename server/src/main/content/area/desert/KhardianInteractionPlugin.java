package content.area.desert;

import content.scenery.SlashWebPlugin;
import core.cache.def.impl.SceneryDefinition;
import core.game.container.impl.EquipmentContainer;
import core.game.node.entity.combat.equipment.WeaponInterface;
import core.plugin.Initializable;
import core.game.node.entity.skill.Skills;
import core.game.interaction.OptionHandler;
import core.game.node.Node;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.node.scenery.Scenery;
import core.game.node.scenery.SceneryBuilder;
import core.game.world.map.RegionManager;
import core.game.world.update.flag.context.Animation;
import core.plugin.Plugin;
import core.tools.RandomFunction;

import static core.api.ContentAPIKt.playAudio;

/**
 * Represents the khardian node interaction plugin.
 * @author 'Vexia
 * @date 06/11/2013
 */
@Initializable
public final class KhardianInteractionPlugin extends OptionHandler {

	/**
	 * Represents the hydrateable waterskin items.
	 */
	private static final Item[] WATER_SKINS = new Item[] { new Item(1825), new Item(1827), new Item(1829), new Item(1831) };

	/**
	 * Represents the animation of cutting a cactus.
	 */
	private static final Animation ANIMATION = new Animation(911);

	/** academy: the same with a weapon (human_axe_hack); the sounds of the cut and of water going into the skin. */
	private static final Animation WEAPON_ANIMATION = new Animation(395);
	private static final int CUT_SOUND = 2500;
	private static final int WATER_SOUND = 2401;

	/**
	 * Represents the dry cactus object id.
	 */
	private static final int DRY_CACTUS = 2671;

	/**
	 * Represents the item used to cut a cactus.
	 */
	private static final Item KNIFE = new Item(946);

	/**
	 * Represents the delay a cactus spawns at.
	 */
	private static final int SPAWN_DELAY = 45;

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		SceneryDefinition.forId(2670).getHandlers().put("option:cut", this);
		SceneryDefinition.forId(63626).getHandlers().put("option:cut", this); // its 2010 look
		return this;
	}

	@Override
	public boolean handle(Player player, Node node, String option) {
		switch (option) {
		case "cut":
			if (!canCut(player)) {
				player.getPacketDispatch().sendMessage("You need a knife or a slash weapon to cut this Cactus...");
				return true;
			}
			boolean failed = false;
			if (RandomFunction.random(3) == 1) {
				failed = true;
				player.getPacketDispatch().sendMessage("You fail to cut the cactus correctly and it gives you no water this time.");
			}
			if (!failed) {
				final Item remove = getWaterSkin(player);
				if (remove != null && player.getInventory().remove(remove)) {
					player.getInventory().add(new Item(remove.getId() - 2));
					playAudio(player, WATER_SOUND);
					player.getPacketDispatch().sendMessage("You top up your skin with water from the cactus.");
				} else {
					player.getPacketDispatch().sendMessage("You have no empty waterskins to put the water in.");
				}
			}
			player.lock(3);
			player.animate(player.getInventory().containsItem(KNIFE) ? ANIMATION : WEAPON_ANIMATION);
			playAudio(player, CUT_SOUND);
			if (!failed) {
				player.getSkills().addExperience(Skills.WOODCUTTING, 10, true);
			}
			SceneryBuilder.replace(((Scenery) node), new Scenery(DRY_CACTUS, node.getLocation()), SPAWN_DELAY + RandomFunction.random(RegionManager.getLocalPlayers(player.getLocation()).size() / 2));
			break;
		}
		return true;
	}

	/**
	 * Whether the player has a knife or a slash weapon, worn or carried, as a web asks; a whip doesn't cut a cactus.
	 * @param player the player.
	 * @return {@code True} if so.
	 */
	private static boolean canCut(final Player player) {
		if (player.getInventory().containsItem(KNIFE) || slashes(player.getEquipment().get(EquipmentContainer.SLOT_WEAPON))) {
			return true;
		}
		for (Item item : player.getInventory().toArray()) {
			if (item != null && (item.getDefinition().hasAction("wield") || item.getDefinition().hasAction("equip")) && slashes(item)) {
				return true;
			}
		}
		return false;
	}

	private static boolean slashes(final Item item) {
		return SlashWebPlugin.checkEquipmentWeapon(item) != null && WeaponInterface.getWeaponInterface(item) != WeaponInterface.WeaponInterfaces.WHIP;
	}

	/**
	 * Method used to get a waterskin <code>Item</code>.
	 * @param player the <code>Player</code>.
	 * @return the <code>Item</code> or <code>Null</code>.
	 */
	public final Item getWaterSkin(final Player player) {
		for (Item item : WATER_SKINS) {
			if (player.getInventory().containsItem(item)) {
				return item;
			}
		}
		return null;
	}

}
