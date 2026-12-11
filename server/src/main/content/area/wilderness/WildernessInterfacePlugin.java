package content.area.wilderness;

import core.api.ContentAPIKt;
import core.game.component.Component;
import core.game.component.ComponentDefinition;
import core.game.component.ComponentPlugin;
import core.game.node.Node;
import core.game.node.entity.impl.ForceMovement;
import core.game.node.entity.player.Player;
import core.game.node.entity.player.link.WarningMessages;
import core.game.node.scenery.Scenery;
import core.game.world.map.Location;
import core.game.world.update.flag.context.Animation;
import core.plugin.Plugin;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.playAudio;

/**
 * Represents the wilderness interface plugin.
 * @author Emperor
 * @version 1.0
 */
public final class WildernessInterfacePlugin extends ComponentPlugin {

	/**
	 * The animation.
	 */
	private static final Animation ANIMATION = Animation.create(6132);

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		ComponentDefinition.put(382, this);
		return this;
	}

	@Override
	public boolean handle(Player player, Component component, int opcode, int button, int slot, int itemId) {
		if (button == DONT_ASK) {
			WarningMessages.toggle(player, WarningMessages.WILDERNESS_DITCH);
			return true;
		}
		player.getInterfaceManager().close();
		if (button != 18) {
			return true;
		}
		if (player.getAttribute("wildy_ditch") != null)
			handleDitch(player);
		else if(player.getAttribute("wildy_gate") != null)
			handleGate(player);
		return true;
	}

	/** The warning's "Don't ask me this again" box (382:28), inside its layer 382:26. */
	private static final int DONT_ASK = 28, DONT_ASK_LAYER = 26;

	/**
	 * The Wilderness warning before the jump in: counted as seen, and with its "Don't ask me this again" box once it has
	 * been seen often enough to turn off (the Doomsayer turns it on again).
	 */
	public static void warn(Player player) {
		WarningMessages.seen(player, WarningMessages.WILDERNESS_DITCH);
		player.getInterfaceManager().open(new Component(382));
		WarningMessages.send(player);
		ContentAPIKt.setComponentVisibility(player, 382, DONT_ASK_LAYER,
			WarningMessages.state(player, WarningMessages.WILDERNESS_DITCH) < WarningMessages.CAN_TOGGLE);
	}

	/**
	 * Method used to handle the ditch interface.
	 * @param player the player.
	 */
	public static void handleDitch(final Player player) {
		Scenery ditch = player.getAttribute("wildy_ditch");
		player.removeAttribute("wildy_ditch");
		Location l = ditch.getLocation();
		int x = player.getLocation().getX();
		int y = player.getLocation().getY();
		if (ditch.getRotation() % 2 == 0) {
			if (y <= l.getY()) {
				ForceMovement.run(player, Location.create(x, l.getY() - 1, 0), Location.create(x, l.getY() + 2, 0), ANIMATION, 20).setEndAnimation(null);
			} else {
				ForceMovement.run(player, Location.create(x, l.getY() + 2, 0), Location.create(x, l.getY() - 1, 0), ANIMATION, 20).setEndAnimation(null);
			}
		} else {
			if (x > l.getX()) {
				ForceMovement.run(player, Location.create(l.getX() + 2, y, 0), Location.create(l.getX() - 1, y, 0), ANIMATION, 20).setEndAnimation(null);
			} else {
				ForceMovement.run(player, Location.create(l.getX() - 1, y, 0), Location.create(l.getX() + 2, y, 0), ANIMATION, 20).setEndAnimation(null);
			}
		}
		playAudio(player, Sounds.JUMP2_2462, 30);
	}
	public static void handleGate(final Player player){
		Scenery gate = player.getAttribute("wildy_gate");
		// Cleanup
		player.removeAttribute("wildy_gate");
		// Move player through gate/door
		ContentAPIKt.handleAutowalkDoor(player, gate);
	}
}
