package core.net.packet.context;

import core.game.node.entity.player.Player;
import core.net.packet.Context;

/**
 * The update scene graph packet context.
 * @author Emperor
 */
public class SceneGraphContext implements Context {

	/**
	 * The player.
	 */
	private final Player player;

	/**
	 * If we are logging in.
	 */
	private final boolean login;

	/** academy: where the scene is built about (a watcher's: where the player's was last built) and where the player stands
	 *  in it (a watcher's first plain scene before an instance's); null: the player's location (platform.live.Watch). */
	public core.game.world.map.Location anchor, at;

	/**
	 * Constructs a new {@code SceneGraphContext} {@code Object}.
	 * @param player The player.
	 * @param login If we are logging in.
	 */
	public SceneGraphContext(Player player, boolean login) {
		this.player = player;
		this.login = login;
	}

	@Override
	public Player getPlayer() {
		return player;
	}

	/**
	 * Gets the login.
	 * @return The login.
	 */
	public boolean isLogin() {
		return login;
	}

}