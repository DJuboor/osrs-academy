package core.net.packet.out;

import core.game.node.entity.player.Player;
import core.game.world.map.Location;
import core.net.packet.IoBuffer;
import core.net.packet.OutgoingPacket;
import core.net.packet.PacketHeader;
import core.net.packet.context.AreaPositionContext;

/**
 * Handles the update area position packet.
 * @author Emperor
 */
public final class UpdateAreaPosition implements OutgoingPacket<AreaPositionContext> {

	/**
	 * Gets the region chunk update buffer. academy: this thread's scratch buffer, its bytes made a packet by {@link #packet}:
	 * a fresh 64 KB buffer for each chunk in view of each player each tick, written to or not, was most of a render's
	 * allocation.
	 * @param player The player.
	 * @param base The base location of the chunk.
	 * @return The buffer.
	 */
	public static IoBuffer getChunkUpdateBuffer(Player player, Location base) {
		int x = base.getSceneX(player.getPlayerFlags().getLastSceneGraph());
		int y = base.getSceneY(player.getPlayerFlags().getLastSceneGraph());
		return SCRATCH.get().clear().putA(y).putS(x);
	}

	private static final ThreadLocal<IoBuffer> SCRATCH = ThreadLocal.withInitial(() -> new IoBuffer(230, PacketHeader.SHORT));

	/** academy: the chunk update written in {@link #getChunkUpdateBuffer}'s buffer, as a packet of its own size. */
	public static IoBuffer packet(IoBuffer scratch) {
		return core.game.world.update.PlayerRenderer.packet(230, scratch);
	}

	/**
	 * Gets the region chunk update buffer.
	 * @param player The player.
	 * @param base The base location of the chunk.
	 * @return The buffer.
	 */
	public static IoBuffer getBuffer(Player player, Location base) {
		int x = base.getSceneX(player.getPlayerFlags().getLastSceneGraph());
		int y = base.getSceneY(player.getPlayerFlags().getLastSceneGraph());
		return new IoBuffer(26).putC(x).put(y);
	}

	@Override
	public void send(AreaPositionContext context) {
		IoBuffer buffer = getBuffer(context.getPlayer(),context.getLocation());
		buffer.cypherOpcode(context.getPlayer().getSession().getIsaacPair().getOutput());context.getPlayer().getSession().write(buffer);
	}

}