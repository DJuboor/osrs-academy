package content.skill.construction;


import core.cache.def.impl.SceneryDefinition;
import core.game.component.Component;
import core.game.dialogue.DialogueInterpreter;
import core.game.dialogue.DialoguePlugin;
import core.game.interaction.OptionHandler;
import core.game.node.Node;
import core.game.node.entity.player.Player;
import core.game.node.scenery.Scenery;
import core.game.world.map.Location;
import core.game.world.map.RegionManager;
import core.plugin.Initializable;
import core.plugin.Plugin;
import core.tools.Log;
import core.plugin.ClassScanner;

import static core.api.ContentAPIKt.log;
import static core.api.ContentAPIKt.setAttribute;

/**
 * The build option handling plugin.
 * @author Emperor
 *
 */
@Initializable
public final class BuildOptionPlugin extends OptionHandler {

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		SceneryDefinition.setOptionHandler("build", this);
		SceneryDefinition.setOptionHandler("remove", this);
		ClassScanner.definePlugin(new RemoveDialogue());
		return this;
	}

	@Override
	public boolean handle(Player player, Node node, String option) {
		if (!player.getHouseManager().isBuildingMode()) {
			if (option.equals("remove") && content.skill.construction.HouseLastTeleport.travel(player, (Scenery) node)) {
				return true; // academy: the nexus' and jewellery box's Last-destination, in Remove's slot
			}
			player.getPacketDispatch().sendMessage("You have to be in building mode to do this.");
			return true;
		}
		Scenery object = ((Scenery) node);
		if (option.equals("remove")) {
			Decoration decoration = Decoration.getDecoration(player, object);
			if (decoration == null || !object.isActive()) {
				return false;
			}
			player.getDialogueInterpreter().open("con:removedec", object);
			return true;
		}
		setAttribute(player, ConstructionInterface.ATTRIBUTE_HOTSPOT_OBJ, node);
		if (BuildingUtils.isDoorHotspot(object)) {
			int[] pos = BuildingUtils.roomExists(player, object);
			if (pos != null) {
				player.getDialogueInterpreter().open("con:roomopts", (Object) pos); // academy: rotate, move or remove the room (content.skill.construction.RoomMover)
				return true;
			}
			if (player.getAttribute(content.skill.construction.RoomMover.MOVING, null) != null) { // academy: the room picked up with Move goes here
				int[] to = BuildingUtils.getRoomPosition(player, object);
				content.skill.construction.RoomMover.putDown(player, HouseManager.isInDungeon(player) ? 3 : player.getLocation().getZ(), to[0], to[1]);
				return true;
			}
			if (player.getHouseManager().getRoomAmount() < player.getHouseManager().getMaximumRooms(player)) {
				player.getInterfaceManager().open(new Component(402));
				
				
			} else {
				player.getPacketDispatch().sendMessage("You currently have the maximum amount of rooms available.");
			}
			return true;
		}
		Hotspot hotspot = player.getHouseManager().getHotspot(object);
		if (hotspot == null || !isBuildable(player, object, hotspot)) {
                        //log demoted from ERR to WARN June 16, 2023 -> It's the effect of an already-known issue. Reduced visibility to clean up server logs while still making the issue apparent in dev environs
			log(this.getClass(), Log.WARN,  "Construction (building):  " + hotspot +  " : " + object + " chunkX = " + object.getLocation().getChunkX() + ", chunkY = " + object.getLocation().getChunkY());
			return true;
		}

		BuildHotspot buildHotspot = hotspot.getHotspot();
		BuildHotspot[] linked = BuildHotspot.getLinkedHotspots(buildHotspot);
		if (linked != null && linked[0] != buildHotspot) {
			Location locObj = object.getLocation();
			Room room = player.getHouseManager().getRoom(locObj);
			if (room == null) return true;
			for (Hotspot h : room.getHotspots()) {
				if (h.getHotspot() == linked[0]) {
					int dx = h.getCurrentX() - locObj.getChunkOffsetX();
					int dy = h.getCurrentY() - locObj.getChunkOffsetY();
					Scenery primaryObj = RegionManager.getObject(locObj.transform(dx, dy, 0));
					if (primaryObj != null) {
						setAttribute(player, ConstructionInterface.ATTRIBUTE_HOTSPOT_OBJ, primaryObj);
						setAttribute(player, ConstructionInterface.ATTRIBUTE_HOTSPOT, h);
						BuildingUtils.openBuildInterface(player, linked[0]);
					}
					return true;
				}
			}
			return true;
		}

		setAttribute(player, ConstructionInterface.ATTRIBUTE_HOTSPOT, hotspot);
		BuildingUtils.openBuildInterface(player, buildHotspot);
		return true;
	}
	
	/**
	 * Checks if the hotspot can be used.
	 * @param player The player.
	 * @param hotspot The hotspot.
	 * @return {@code True} if so.
	 */
	private static boolean isBuildable(Player player, Scenery object, Hotspot hotspot) {
		Room room = player.getHouseManager().getRoom(object.getLocation());
		if (room == null) {
			return false;
		}
		return true; // academy: a hall's rug and stairs can both be built, as OSRS's (content.skill.construction.StairRug)
	}
	
	/**
	 * Handles the removing a decoration dialogue.
	 * @author Emperor
	 *
	 */
	private static class RemoveDialogue extends DialoguePlugin {

		/**
		 * The object.
		 */
		private Scenery object;

		/**
		 * Constructs a new {@code RemoveDialogue} {@code Object}.
		 */
		public RemoveDialogue() {
			super();
		}
		
		/**
		 * Constructs a new {@code RemoveDialogue} {@code Object}.
		 * @param player The player.
		 */
		public RemoveDialogue(Player player) {
			super(player);
		}
		
		@Override
		public DialoguePlugin newInstance(Player player) {
			return new RemoveDialogue(player);
		}

		@Override
		public boolean open(Object... args) {
			interpreter.sendOptions("Really remove it?", "Yes", "No");
			object = (Scenery) args[0];
			return true;
		}

		@Override
		public boolean handle(int interfaceId, int buttonId) {
			switch (buttonId) {
			case 1:
				BuildingUtils.removeDecoration(player, object);
				break;
			}
			end();
			return true;
		}

		@Override
		public int[] getIds() {
			return new int[] { DialogueInterpreter.getDialogueKey("con:removedec") };
		}
		
	}

}
