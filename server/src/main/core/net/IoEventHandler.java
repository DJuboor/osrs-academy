package core.net;

import core.game.world.repository.Repository;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;

/**
 * I/O event handling.
 * @author Emperor
 */
public class IoEventHandler {

	/**
	 * The executor service.
	 */
	protected final ExecutorService service;

	/** academy: whether every connection comes from the world's relay (platform.relay.RelayLine). */
	public boolean relayed;

	/**
	 * Constructs a new {@code IoEventHandler}.
	 * @param service The executor service used for handling events.
	 */
	public IoEventHandler(ExecutorService service) {
		this.service = service;
	}

	/**
	 * Called when making a new connection.
	 * @param key The selection key.
	 * @throws IOException When an I/O exception occurs.
	 */
	public void connect(SelectionKey key) throws IOException {
		/*
		 * empty.
		 */
	}

	/**
	 * Used for accepting a new connection.
	 * @param key The selection key.
	 * @param selector The selector.
	 * @throws IOException When an I/O exception occurs.
	 */
	public void accept(SelectionKey key, Selector selector) throws IOException {
		SocketChannel sc = ((ServerSocketChannel) key.channel()).accept();
		if (relayed) { // academy: from the world's relay, which keeps the limits below: its session once its preamble is read
			sc.configureBlocking(false);
			sc.socket().setTcpNoDelay(true);
			sc.register(selector, SelectionKey.OP_READ).attach(new platform.relay.RelayLine.Greeting());
			return;
		}
		// academy: an address has so many connections open and no more (a client holds two: the game's and the cache's)
		String address = sc.socket().getInetAddress().getHostAddress();
		if (perAddress.merge(address, 1, Integer::sum) > maxPerAddress) {
			// counted again before anyone is refused (at most four times a second): the count only goes up between sweeps,
			// and an address many clients share (a proxy in front, a world's restart) would be refused for ones long gone
			long now = System.currentTimeMillis();
			if (now - recounted >= 250) {
				recounted = now;
				sweep(selector, now);
				perAddress.merge(address, 1, Integer::sum);
			}
			if (perAddress.getOrDefault(address, 0) > maxPerAddress) {
				sc.close();
				return;
			}
		}
		sc.configureBlocking(false);
		sc.socket().setTcpNoDelay(true);
		// academy: its session from the start, so a connection that never sends a byte has an age too (sweep)
		SelectionKey k = sc.register(selector, SelectionKey.OP_READ);
		k.attach(new IoSession(k, service));
	}

	/** academy: the most connections one address may hold (world.connections_per_address), and how long one may take to log in. */
	public static int maxPerAddress = 30;
	public static final long LOGIN_WITHIN_MS = 30_000L;
	public static final long JS5_STALLED_MS = 60_000L;
	private Map<String, Integer> perAddress = new HashMap<>();
	private long recounted;

	/**
	 * academy: on the reactor's thread, every few seconds: the connections each address really holds are counted again
	 * (accept counts up, nothing counted down), and one that has not got past the handshake or the login in
	 * [LOGIN_WITHIN_MS] is closed. Nothing timed those out: any number of connections could be opened and left.
	 */
	public void sweep(Selector selector, long now) {
		Map<String, Integer> counts = new HashMap<>();
		boolean js5Full = JS5Queue.QUEUED.get() >= JS5Queue.TOTAL_BYTES;
		for (SelectionKey key : selector.keys()) {
			if (!key.isValid() || !(key.channel() instanceof SocketChannel) || !(key.attachment() instanceof IoSession)) {
				continue;
			}
			IoSession session = (IoSession) key.attachment();
			if (!session.isActive()) {
				continue;
			}
			if (session.loginOverdue(now)) {
				session.disconnect();
				continue;
			}
			// academy: a cache connection holding bytes it takes none of is closed: after [JS5_STALLED_MS], or after a few
			// seconds while all of them together hold their budget (JS5Queue.TOTAL_BYTES); the rest get their waiting
			// files back in line once there is room. Nothing timed these out, and a peer reading nothing held its files
			if (session.isJs5()) {
				long still = now - session.getLastWritten();
				if (session.getQueuedBytes() > 0 && (still > JS5_STALLED_MS || (js5Full && still > 5_000L))) {
					session.disconnect();
					continue;
				}
				session.getJs5Queue().unpark();
			}
			counts.merge(session.getAddress(), 1, Integer::sum);
		}
		perAddress = counts;
	}

	/** academy: the one buffer every read lands in (read only on the reactor's thread); a copy of the bytes read goes on. A new
	 *  100 KB buffer a read waited in the pool's queue for its turn: a segment a few bytes long held 100 KB. */
	private final ByteBuffer readBuffer = ByteBuffer.allocateDirect(100_000);

	/**
	 * Reads the incoming packet data.
	 * @param key The selection key.
	 * @throws IOException When an I/O exception occurs.
	 */
	public void read(SelectionKey key) throws IOException {
		ReadableByteChannel channel = (ReadableByteChannel) key.channel();
		ByteBuffer read = readBuffer;
		read.clear();
		if (key.attachment() instanceof platform.relay.RelayLine.Greeting) {
			if (channel.read(read) == -1) {
				key.channel().close();
				return;
			}
			read.flip();
			kotlin.Pair<IoSession, ByteBuffer> met = ((platform.relay.RelayLine.Greeting) key.attachment()).read(key, service, read);
			if (met == null) return;
			key.attach(met.getFirst());
			if (met.getSecond().hasRemaining()) service.execute(met.getFirst().getProducer().produceReader(met.getFirst(), met.getSecond()));
			return;
		}
		IoSession session = (IoSession) key.attachment();
		try {
			if (channel.read(read) == -1) {
				if (session != null && session.inputEnded()) return; // academy: going to another server
				if (session != null) {
					session.disconnect("the client closed it");
				}
				key.cancel();
				return;
			}
		} catch (IOException e) {
			if (session != null) session.disconnect("the client's end failed: " + e.getMessage());
			key.cancel();
			return;
		}
		read.flip();
		ByteBuffer buffer = ByteBuffer.allocate(read.remaining());
		buffer.put(read).flip();
		if (session == null) {
			key.attach(session = new IoSession(key, service));
		}
		try {
			service.execute(session.getProducer().produceReader(session, buffer));
		} catch (RejectedExecutionException e) {
			session.disconnect("the world closed it: its queue of reads and writes was full"); // academy: (NioReactor.QUEUE): this connection goes, not the heap
		}
	}

	/**
	 * Writes the outgoing packet data.
	 * @param key The selection key.
	 */
	public void write(SelectionKey key) {
		IoSession session = (IoSession) key.attachment();
		key.interestOps(key.interestOps() & ~SelectionKey.OP_WRITE);
		session.write();
	}

	/**
	 * Disconnects a connection.
	 * @param key The selection key.
	 * @param t The occurred exception (if any).
	 */
	public void disconnect(SelectionKey key, Throwable t) {
		try {
			if (!(key.attachment() instanceof IoSession)) { // academy: a relay's connection that never said whose it is
				key.channel().close();
				return;
			}
			IoSession session = (IoSession) key.attachment();
			String cause = "" + t;
			if (t != null && !(t instanceof ClosedChannelException || cause.contains("De externe host") || cause.contains("De software op uw") || cause.contains("An established connection was aborted") || cause.contains("An existing connection") || cause.contains("AsynchronousClose"))) {
				t.printStackTrace();
			}
			if (session != null) {
				session.disconnect(t == null ? "its connection had ended" : "its connection failed: " + t);
			}
		} catch (Throwable e) {
			e.printStackTrace();
		}
	}
}