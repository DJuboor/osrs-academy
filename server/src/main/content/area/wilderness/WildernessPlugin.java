package content.area.wilderness;

import core.cache.def.impl.SceneryDefinition;
import core.game.component.Component;
import core.game.global.action.ClimbActionHandler;
import core.game.interaction.OptionHandler;
import core.game.node.Node;
import core.game.node.entity.player.Player;
import core.game.node.entity.player.link.TeleportManager;
import core.game.node.entity.player.link.TeleportManager.TeleportType;
import core.game.node.scenery.Scenery;
import core.game.world.map.Location;
import core.game.world.update.flag.context.Animation;
import core.plugin.Initializable;
import core.plugin.Plugin;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.*;
import content.data.Quests;

/**
 * Represents a plugin used to handle wilderness nodes.
 * 
 * @author 'Vexia
 * @author Splinter
 * @version 1.0
 */
@Initializable
public final class WildernessPlugin extends OptionHandler {

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		new KBDPlugin().newInstance(arg);
		SceneryDefinition.forId(37749).getHandlers().put("option:go-through", this);
		SceneryDefinition.forId(37928).getHandlers().put("option:go-through", this);
		SceneryDefinition.forId(37929).getHandlers().put("option:go-through", this);
		SceneryDefinition.forId(38811).getHandlers().put("option:go-through", this);
		SceneryDefinition.forId(39191).getHandlers().put("option:climb-up", this);
		SceneryDefinition.forId(39188).getHandlers().put("option:open", this);
		return this;
	}

	@Override
	public boolean handle(Player player, Node node, String option) {
		if (content.quest.summersend.BeastRealm.goThrough(player, node)) return true; // academy: Summer's End's own copy of the cave
		switch (node.getId()) {
		case 37749:
			player.teleport(Location.create(2885, 4372, 2));
			break;
		case 39191:
			ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_UP, Location.create(3239, 3606, 0), "You climb up the ladder to the surface.");
			break;
		case 39188:
                        if (content.quest.defenderofvarrock.DefenderListeners.Companion.lockedTrapdoor(player)) break; // academy: Defender of Varrock's trapdoor before the key is in it
                        if (!hasRequirement(player, Quests.DEFENDER_OF_VARROCK))
                            break;
			ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_DOWN, Location.create(3241, 9991, 0), "You descend into the cavern below.");
			break;
		case 37928:
			player.teleport(Location.create(3214, 3782, 0));
			break;
		case 38811:
		case 37929:
			if(player.getLocation().getX() < node.getLocation().getX()){
				player.getInterfaceManager().open(new Component(650));
			} else {
				player.teleport(player.getLocation().transform(player.getLocation().getX() < node.getLocation().getX() ? 4 : -4, 0, 0));
			}
			break;
		}
		return true;
	}

	/**
	 * Represents the plugin used to handle kbd nodes.
	 * 
	 * @author 'Vexia
	 * @author Player Name
	 * @version 1.1
	 */
	public static final class KBDPlugin extends OptionHandler {

		/**
		 * Represents the locations used for kbd interactions.
		 */
		private static final Location[] LOCATIONS = new Location[] { new Location(3017, 3849, 0), Location.create(3069, 10257, 0), new Location(3069, 3856, 0), new Location(3017, 3850, 0), Location.create(2272, 4680, 0), Location.create(3067, 10253, 0), new Location(3069, 10256, 0) };

		@Override
		public Plugin<Object> newInstance(Object arg) throws Throwable {
			SceneryDefinition.forId(1765).getHandlers().put("option:climb-down", this);// ladder
			SceneryDefinition.forId(1766).getHandlers().put("option:climb-up", this);// ladder
			SceneryDefinition.forId(1816).getHandlers().put("option:pull", this);// kbd
			SceneryDefinition.forId(1816).getHandlers().put("option:private", this);// academy: kbd's instance
			SceneryDefinition.forId(1817).getHandlers().put("option:pull", this);// kbd
			return this;
		}

		@Override
		public boolean handle(Player player, Node node, String option) {
			int id = ((Scenery) node).getId();
			switch (option) {
			case "climb-down":
				switch (id) {
				case 1765:// kbd ladder.
					if (node.getLocation().equals(LOCATIONS[0])) {
						ClimbActionHandler.climb(player, new Animation(827), LOCATIONS[1]);
					} else {
						ClimbActionHandler.climbLadder(player, (Scenery) node, option);
						return true;
					}
					break;
				}
				break;
			case "climb-up":
				switch (id) {
				case 1766:// kbd leave ladder.
					if (node.getLocation().equals(LOCATIONS[6])) {
						ClimbActionHandler.climb(player, new Animation(828), LOCATIONS[3]);
					} else {
						ClimbActionHandler.climbLadder(player, (Scenery) node, option);
						return true;
					}
					break;
				}
				break;
			case "private": // academy: the King Black Dragon lever's own option for an instance, as OSRS's
				if (id == 1816 && player.getLocation().withinDistance(LOCATIONS[5])) {
					content.boss.instances.BossInstances.INSTANCE.privately(player, content.boss.instances.BossInstances.INSTANCE.room("kbd"), () -> kotlin.Unit.INSTANCE);
				}
				break;
			case "pull":
				switch (id) {
				case 1816:// kbd lever.
					if (player.getLocation().withinDistance(LOCATIONS[5])) {
						kotlin.jvm.functions.Function0<kotlin.Unit> lair = () -> {
							animate(player, 2140, false);
							playAudio(player, Sounds.LEVER_2400);
							player.getPacketDispatch().sendMessage("You pull the lever...");
							player.getTeleporter().send(LOCATIONS[4], TeleportType.NORMAL, TeleportManager.WILDY_TELEPORT);
							player.getPacketDispatch().sendMessage("... and teleport into the lair of the King Black Dragon!", 5);
							return kotlin.Unit.INSTANCE;
						};
						content.boss.instances.BossInstances bi = content.boss.instances.BossInstances.INSTANCE;
						// academy: a person's Pull is the public lair at once, as 2009's; a private instance is the lever's
						// Private option (content.boss.instances). A playing agent or bot goes where its team is.
						if (bi.automatic(player)) bi.door(player, bi.room("kbd"), () -> kotlin.Unit.INSTANCE, lair);
						else if (!platform.live.Update.INSTANCE.refuse(player, "boss fights")) lair.invoke();
					}
					break;
				case 1817:
					if (player.getLocation().withinDistance(LOCATIONS[4])) {
						animate(player, 2140, false);
						playAudio(player, Sounds.LEVER_2400);
						player.getPacketDispatch().sendMessage("You pull the lever...");
						player.getTeleporter().send(LOCATIONS[5], TeleportType.NORMAL);
						player.getPacketDispatch().sendMessage("... and teleport out of the lair of the King Black Dragon!", 5);
					}
					break;
				}
				break;
			}
			return true;
		}

		@Override
		public Location getDestination(Node node, Node n) {
			return null;
		}
	}
}
