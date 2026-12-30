package core.net.packet.out;

import core.game.node.entity.player.Player;
import core.net.packet.OutgoingPacket;
import core.net.packet.context.PlayerContext;

import java.nio.ByteBuffer;

/**
 * Handles the login outgoing packet.
 * @author Emperor
 */
public final class LoginPacket implements OutgoingPacket<PlayerContext> {

	@Override
	public void send(PlayerContext context) {
		Player p = context.getPlayer();
		ByteBuffer buffer = ByteBuffer.allocate(9);
		// academy: the account's own rights, also when its AI has the controls as it logs in (PlayerDetails.getRights): this is its person's client
		int right = Math.min(2, platform.live.AdminOnly.inForce(context.getPlayer().getDetails().accountInfo.getRights()));
		buffer.put((byte) (right));
		buffer.put((byte) 0); // Something with client scripts, maybe login //
		// screen?
		buffer.put((byte) 0); // No idea.
		buffer.put((byte) 0); // No idea.
		buffer.put((byte) 1); // Boolean, possibly members.
		buffer.putShort((short) p.getIndex());
		buffer.put((byte) 1); // No idea. (something with client scripts, again)
		p.getDetails().getSession().write(buffer);
	}

}