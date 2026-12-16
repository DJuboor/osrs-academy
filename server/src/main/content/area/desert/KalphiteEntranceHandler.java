package content.area.desert;

import core.cache.def.impl.SceneryDefinition;
import core.game.interaction.NodeUsageEvent;
import core.game.interaction.OptionHandler;
import core.game.interaction.UseWithHandler;
import core.game.node.Node;
import core.game.node.entity.player.Player;
import core.game.node.scenery.Scenery;
import core.game.node.scenery.SceneryBuilder;
import core.game.system.task.Pulse;
import core.game.world.GameWorld;
import core.game.world.map.Location;
import core.game.world.update.flag.context.Animation;
import core.plugin.Initializable;
import core.plugin.Plugin;

/**
 * Handles the Kalphite hive entrance.
 * @author Emperor
 */
@Initializable
public final class KalphiteEntranceHandler extends OptionHandler {

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		UseWithHandler handler = new UseWithHandler(954) {
			@Override
			public boolean handle(NodeUsageEvent event) {
				return tie(event.getPlayer(), (Scenery) event.getUsedWith());
			}

			@Override
			public Plugin<Object> newInstance(Object arg) throws Throwable {
				return this;
			}
		};
		UseWithHandler.addHandler(3827, UseWithHandler.OBJECT_TYPE, handler);
		UseWithHandler.addHandler(23609, UseWithHandler.OBJECT_TYPE, handler);
		SceneryDefinition.forId(3828).getHandlers().put("option:climb-down", this);
		SceneryDefinition.forId(3829).getHandlers().put("option:climb-up", this);
		SceneryDefinition.forId(23610).getHandlers().put("option:climb-down", this);
		SceneryDefinition.forId(3832).getHandlers().put("option:climb-up", this);
		return this;
	}

	@Override
	public boolean handle(final Player player, Node node, String option) {
		Scenery object = (Scenery) node;
		Location destination = null;
		switch (object.getId()) {
		case 3828:
			destination = Location.create(3483, 9509, 2);
			break;
		case 3829:
			destination = Location.create(3229, 3109, 0);
			break;
		case 23610:
			destination = Location.create(3508, 9493, 0);
			break;
		case 3832:
			destination = Location.create(3509, 9496, 2);
			break;
		}
		final Location dest = destination;
		if (object.getId() == 23610) { // academy: down to the Queen: the public lair or a private instance (content.boss.instances)
			content.boss.instances.BossInstances.INSTANCE.door(player, content.boss.instances.BossInstances.INSTANCE.room("kq"), () -> kotlin.Unit.INSTANCE, () -> {
				climb(player, dest);
				return kotlin.Unit.INSTANCE;
			});
			return true;
		}
		climb(player, dest);
		return true;
	}

	/** The tunnel (3827) or the crack down to the Queen (23609) with [player]'s rope tied to it, as using a rope on it does; false
	 *  when it is neither or no rope is carried. */
	public static boolean tie(Player player, Scenery object) {
		if (object.getId() != 3827 && object.getId() != 23609) return false;
		if (!player.getInventory().remove(new core.game.node.item.Item(954))) return false;
		SceneryBuilder.replace(object, object.transform(object.getId() + 1), platform.scaling.Scaling.waits(500)); // academy: shuts again after a wait for a person (wait_scale)
		return true;
	}

	private static void climb(final Player player, final Location dest) {
		player.lock(2);
		player.animate(Animation.create(828));
		GameWorld.getPulser().submit(new Pulse(1, player) {
			@Override
			public boolean pulse() {
				player.getProperties().setTeleportLocation(dest);
				return true;
			}
		});
	}

}
