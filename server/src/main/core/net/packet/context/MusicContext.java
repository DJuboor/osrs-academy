package core.net.packet.context;

import core.game.node.entity.player.Player;
import core.net.packet.Context;

/**
 * Packet context for music.
 * @author Emperor
 * @author SonicForce41
 */
public class MusicContext implements Context {

	/**
	 * The Player
	 */
	private Player player;

	/**
	 * The music Id
	 */
	private int musicId;

	/**
	 * The secondary music type.
	 */
	private boolean secondary;

	/**
	 * Constructs a new {@code MusicContext} {@code Object}.
	 * @param player The player.
	 * @param musicId The music id.
	 */
	public MusicContext(Player player, int musicId) {
		this(player, musicId, false);
	}

	/**
	 * Constructs a new {@code MusicContext} {@code Object}.
	 * @param player The player.
	 * @param musicId The music id.
	 * @param temporary The temporary music type.
	 */
	public MusicContext(Player player, int musicId, boolean temporary) {
		this.player = player;
		this.musicId = musicId;
		this.secondary = temporary;
	}

	/** academy: whether a jingle goes by the client's sound effects' volume, not its music's. */
	private boolean effect;

	/** academy: a jingle ([temporary]) that is a sound effect if [effect]. */
	public MusicContext(Player player, int musicId, boolean temporary, boolean effect) {
		this(player, musicId, temporary);
		this.effect = effect;
	}

	/** academy: whether the jingle is a sound effect. */
	public boolean isEffect() {
		return effect;
	}

	/**
	 * Gets the Music Id
	 * @return the musicId
	 */
	public final int getMusicId() {
		return musicId;
	}

	@Override
	public Player getPlayer() {
		return player;
	}

	/**
	 * Gets the secondary.
	 * @return The secondary.
	 */
	public boolean isSecondary() {
		return secondary;
	}

	/**
	 * Sets the secondary.
	 * @param secondary The secondary to set.
	 */
	public void setSecondary(boolean secondary) {
		this.secondary = secondary;
	}

}