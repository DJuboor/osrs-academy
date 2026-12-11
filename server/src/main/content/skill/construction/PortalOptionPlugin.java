package content.skill.construction;


import static core.api.ContentAPIKt.*;
import core.cache.def.impl.SceneryDefinition;
import core.game.dialogue.DialogueInterpreter;
import core.game.dialogue.DialoguePlugin;
import core.game.interaction.OptionHandler;
import core.game.node.Node;
import core.game.node.entity.player.Player;
import core.game.node.scenery.Scenery;
import core.plugin.Initializable;
import core.plugin.Plugin;
import core.plugin.PluginManifest;
import core.plugin.PluginType;
import kotlin.Unit;
import core.game.world.repository.Repository;
import core.plugin.ClassScanner;

/**
 * Handles the house portal options.
 * @author Emperor
 *
 */
@Initializable
public final class PortalOptionPlugin extends OptionHandler {

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		for (HouseLocation hl : HouseLocation.values()) {
			SceneryDefinition.forId(hl.getPortalId()).getHandlers().put("option:enter", this);
			// academy: OSRS's Home, Build mode and Friend's house on every town's portal (server/tools/cache Edits.kt adds the options)
			SceneryDefinition.forId(hl.getPortalId()).getHandlers().put("option:home", this);
			SceneryDefinition.forId(hl.getPortalId()).getHandlers().put("option:build mode", this);
			SceneryDefinition.forId(hl.getPortalId()).getHandlers().put("option:friend's house", this);
		}
		SceneryDefinition.forId(13405).getHandlers().put("option:lock", this);
		SceneryDefinition.forId(13405).getHandlers().put("option:enter", this);
		SceneryDefinition.forId(13405).getHandlers().put("option:build mode", this); // academy: the exit portal switches building mode
		ClassScanner.definePlugin(new PortalDialogue());
		return this;
	}

	@Override
	public boolean handle(Player player, Node node, String option) {
		Scenery object = node.asScenery();
		if (object.getId() == 13405 && option.equals("enter")) {
			HouseManager.leave(player);
			return true;
		}
		if (object.getId() == 13405 && option.equals("build mode")) { // academy: building mode on or off from the exit portal
			content.skill.construction.HouseOptions.toggleBuildMode(player);
			return true;
		}
		switch (option) { // academy: the outside portal's own options, as its dialogue's
		case "home":
			enterOwn(player, object.getId(), false);
			return true;
		case "build mode":
			enterOwn(player, object.getId(), true);
			return true;
		case "friend's house":
			askFriend(player);
			return true;
		}
		if (option.equals("lock")) {
			if (player.getHouseManager().isInHouse(player)) {
				player.getHouseManager().setLocked(player.getHouseManager().isLocked() ? false : true);
				player.sendMessage("Your house is now "+(player.getHouseManager().isLocked() ? "locked." : "unlocked." ));
				return true;
			}
			player.sendMessage("This is not your house.");
			return true;
		}
		player.setAttribute("con:portal", object.getId());
		player.getDialogueInterpreter().open("con:portal");
		return true;
	}
	
	/**
	 * academy: the portal's "Go to your house" (Home) and its building-mode twin (Build mode), for the portal of
	 * portalId: in, if the house is here.
	 */
	public static void enterOwn(Player player, int portalId, boolean buildingMode) {
		//If the player does not have a house
		if (!player.getHouseManager().hasHouse()) {
			player.getPacketDispatch().sendMessage("<col=FF0000>You don't have a house, talk to an estate agent to purchase a house.");
			return;
		}
		//If the Player has a house, but does not have their house moved to the portal they are interacting with
		if (player.getHouseManager().getLocation().getPortalId() != portalId) {
			player.getPacketDispatch().sendMessage("<col=FF0000>Your house is in " + player.getHouseManager().getLocation().getName() + ".");
			player.sendMessage("<col=FF0000>Speak with an estate agent to change your house location.");
			return;
		}
		player.getHouseManager().enter(player, buildingMode);
	}

	/** academy: "Go to a friend's house" (Friend's house): asks for the name, then visitFriend. */
	public static void askFriend(Player player) {
		if (player.getIronmanManager().isIronman()) {
			sendMessage(player, "You can't do that as an ironman.");
			return;
		}
		sendInputDialogue(player, false, "Enter friend's name:", (value) -> {
			visitFriend(player, (String) value);
			return Unit.INSTANCE;
		});
	}

	/** academy: into the house of the player named value, if he is home, out of building mode and unlocked. */
	public static void visitFriend(Player player, String value) {
		Player p = Repository.getPlayerByName(value);
		if (p == null || !p.isActive()) {
			player.getPacketDispatch().sendMessage("This player is not online.");
			return;
		}
		if (p.getUsername().equals(player.getUsername())) {
			player.getPacketDispatch().sendMessage("You aren't a friend of yourself!");
			return;
		}
		if (!p.getHouseManager().isLoaded()) {
			player.getPacketDispatch().sendMessage("This player is not at home right now.");
			return;
		}
		if (p.getHouseManager().isBuildingMode()) {
			player.getPacketDispatch().sendMessage("This player is in building mode.");
			return;
		}
		if (p.getHouseManager().isLocked()) {
			player.getPacketDispatch().sendMessage("The other player has locked their house.");
			return;
		}
		p.setAttribute("poh_owner", value);
		p.getHouseManager().enter(player, false);
	}

	/**
	 * Handles the portal dialogue.
	 * @author Emperor
	 */
	@PluginManifest(type= PluginType.DIALOGUE)
	private class PortalDialogue extends DialoguePlugin {
		
		/**
		 * Constructs a new {@code PortalDialogue} {@code Object}
		 */
		public PortalDialogue() {
			
		}
		
		/**
		 * Constructs a new {@code PortalDialogue} {@code Object}
		 * @param player The player.
		 */
		public PortalDialogue(Player player) {
			super(player);
		}
		
		@Override
		public DialoguePlugin newInstance(Player player) {
			return new PortalDialogue(player);
		}

		@Override
		public boolean open(Object... args) {
			
			

			
				options("Go to your house", "Go to your house (building mode)", "Go to a friend's house", "Never mind");
				stage = 1;

			
			return true;
		}

		@Override
		public boolean handle(int interfaceId, int buttonId) {
			end();
			switch (stage) {
			case 1:
				switch (buttonId) {
				case 1:
				case 2:
					enterOwn(player, player.getAttribute("con:portal", -1), buttonId == 2); // academy: shared with the portal's own options
					break;
				case 3:
					askFriend(player); // academy: as above
					break;
				}
				break;
			}
			return true;
		}

		@Override
		public int[] getIds() {
			return new int[] { DialogueInterpreter.getDialogueKey("con:portal") };
		}
	}
}