package core.net.event;

import core.cache.Cache;
import core.cache.misc.buffer.ByteBufferUtils;
import core.net.IoReadEvent;
import core.net.IoSession;

import java.nio.ByteBuffer;

/**
 * Handles JS-5 reading events.
 * @author Emperor
 */
public final class JS5ReadEvent extends IoReadEvent {

	/**
	 * Constructs a new {@code JS5ReadEvent}.
	 * @param session The session.
	 * @param buffer The buffer.
	 */
	public JS5ReadEvent(IoSession session, ByteBuffer buffer) {
		super(session, buffer);
	}

	/** academy: an index the cache has (255: the reference tables): another was a stack trace a request, the connection kept. */
	private static boolean cached(int index) {
		return index == 255 || index < Cache.getIndexes().length;
	}

	@Override
	public void read(IoSession session, ByteBuffer buffer) {
		while (buffer.hasRemaining()) {
			int opcode = buffer.get() & 0xFF;

			if (buffer.remaining() < 3) {
				queueBuffer(opcode);
				return;
			}
			switch (opcode) {
			case 0:
			case 1:
				int request = ByteBufferUtils.getMedium(buffer);

				int container = request >> 16 & 0xFF;

				int archive = request & 0xFFFF;

				if (!cached(container)) {
					session.disconnect();
					return;
				}
				session.getJs5Queue().queue(container, archive, opcode == 1);
				break;
			case 16: // a group past 65535 (prefetch, urgent): the archive, then the group in 4 bytes (the client's Js5NetQueue)
			case 17:
				if (buffer.remaining() < 5) {
					queueBuffer(opcode);
					return;
				}
				int wideContainer = buffer.get() & 0xFF;
				int wideArchive = buffer.getInt();
				if (!cached(wideContainer) || wideArchive < 0) {
					session.disconnect();
					return;
				}
				session.getJs5Queue().queue(wideContainer, wideArchive, opcode == 17);
				break;
			case 2: // music
			case 3: // Music
				buffer.get();
				buffer.getShort();
				break;
			case 4:
				session.setJs5Encryption(buffer.get());
				if (buffer.getShort() != 0) {
					session.disconnect();
					return;
				}
				break;
			case 5:
			case 9:
				if (buffer.remaining() < 4) {
					queueBuffer(opcode);
					return;
				}
				buffer.getInt();
				break;
			case 6:
				ByteBufferUtils.getMedium(buffer); // Value should be 3
				// buffer.getShort(); // Value should be 0
				break;
			case 10: // academy: the cache this client reads by (OlderCaches)
				session.getJs5Queue().reads(ByteBufferUtils.getMedium(buffer) & 0xFFFFFF);
				break;
			case 7:
				buffer.get();
				buffer.getShort();
				session.disconnect();
				return;
			default:

				buffer.get();
				buffer.getShort();
				break;
			}
		}
	}
}