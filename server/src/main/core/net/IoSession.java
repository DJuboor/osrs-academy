package core.net;

import core.cache.crypto.ISAACPair;
import core.game.node.entity.player.Player;
import core.game.node.entity.player.info.ClientInfo;
import core.game.system.task.Pulse;
import core.auth.AuthResponse;
import core.game.world.GameWorld;
import core.net.producer.GameEventProducer;
import core.net.producer.HSEventProducer;
import core.net.producer.LoginEventProducer;
import core.game.world.repository.Repository;
import core.tools.Log;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.CancelledKeyException;
import java.nio.channels.SelectionKey;
import java.nio.channels.SocketChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import static core.api.ContentAPIKt.log;

/**
 * Represents a connected I/O session.
 * @author Emperor
 */
public class IoSession {

	/**
	 * The handshake event producer.
	 */
	private static final EventProducer HANDSHAKE_PRODUCER = new HSEventProducer();

	/**
	 * The selection key.
	 */
	private volatile SelectionKey key;

	public int isaacInputOpcode = 0;

	/**
	 * The executor service.
	 */
	private volatile ExecutorService service;

	/**
	 * The event producer.
	 */
	private EventProducer producer = HANDSHAKE_PRODUCER;

	/**
	 * The currently queued writing data.
	 */
	private List<ByteBuffer> writingQueue = new ArrayList<>(20);

	/**
	 * The currently queued reading data.
	 */
	private ByteBuffer readingQueue;

	/**
	 * The writing lock.
	 */
	private Lock writingLock = new ReentrantLock();

	/** academy: when the connection was made, and whether it is still at its handshake or login past the time one takes. */
	private long opened = System.currentTimeMillis();

	public long getOpened() {
		return opened;
	}

	/** academy: a session moved here with its player was made when its connection was (platform.relay.Passage). */
	public void setOpened(long opened) {
		this.opened = opened;
	}

	public boolean loginOverdue(long now) {
		return now - opened > IoEventHandler.LOGIN_WITHIN_MS && (producer instanceof HSEventProducer || producer instanceof LoginEventProducer);
	}

	/**
	 * academy: how long a client in the game may send nothing before it is taken for gone (it sends something every second).
	 * A browser's page sends and reads nothing while one long task holds its only thread, a minute at worst, and is then as
	 * it was; a connection that ends says so at once, so only one whose network vanished waits this out. Its player is back
	 * before that by logging in ([SILENT_MS], platform.live.Handover.resume).
	 */
	public static final long QUIET_MS = 90_000L;
	/** academy: and before the player's own next login takes its place, in place of "already logged in". */
	public static final long SILENT_MS = 5_000L;

	/** academy: the most a session may have queued to write: the largest cache files several times over. */
	public static final long MAX_QUEUED_BYTES = 16L << 20;

	/**
	 * academy: a tick's game packets leave in one socket write a session, not one each (66 bytes of headers on every small
	 * packet were most of a player's traffic). The tick's thread holds them from [holdTickWrites] to [releaseTickWrites];
	 * anything else (login responses, the cache, a write from another thread) goes at once, taking whatever is held
	 * ahead of it, so the order on the wire is the order written.
	 * The tick's thread encodes each of its packets into the session's queue itself (a few bytes copied) and the session's
	 * pool gets one task a session at the release, to write them: a task a packet, handed over one at a time to be
	 * encoded there, was 4% of the tick thread at 10,000 characters and the pool's queue the two threads' meeting point
	 * (WorldScaleBenchTest). Kept unencoded until the release instead, a tick's packets held their whole buffers
	 * (2 KB to 64 KB each): gigabytes at 10,000 characters.
	 */
	private static volatile Thread tickThread;
	private static final Set<IoSession> HELD = ConcurrentHashMap.newKeySet();
	private static final ThreadLocal<Boolean> HOLDING = ThreadLocal.withInitial(() -> false);

	/** academy: whether this tick has held a write for this session ([HELD] has it): the tick's thread's own note. */
	private boolean heldThisTick;

	/** academy: whether the tick's writes to this session are held: one with a socket (a bench's stands in without). */
	protected boolean holdsTickWrites() {
		return key != null || awaited;
	}

	/** academy: the socket writes this session has made. */
	private long socketWrites;

	public static void holdTickWrites() {
		tickThread = Thread.currentThread();
	}

	/** academy: at the tick's end, after the queued packets went out: each session that held some writes them in one go. */
	public static void releaseTickWrites() {
		tickThread = null;
		for (IoSession session : HELD) {
			session.heldThisTick = false;
			if (HELD.remove(session) && !session.awaited) session.execute(session::write);
		}
	}

	public long getSocketWrites() {
		return socketWrites;
	}

	/**
	 * The ISAAC cipher pair.
	 */
	private ISAACPair isaacPair;

	/**
	 * academy: the random secret the client put in its login's RSA block (Login.secret): only that client and this world know
	 * it, so it proves a request for a login token came from the client that logged in (platform.live.Access.requireLogin).
	 */
	public String loginSecret = "";

	/**
	 * The name hash.
	 */
	private int nameHash;

	/**
	 * The server key.
	 */
	private long serverKey;

	/**
	 * The JS-5 encryption value.
	 */
	private int js5Encryption;

	/**
	 * The object.
	 */
	private Object object;

	/**
	 * If the session is active.
	 */
	private boolean active = true;

	/**
	 * The last ping time stamp.
	 */
	private long lastPing;

	/**
	 * The address.
	 */
	private final String address;

	/**
	 * The JS-5 queue.
	 */
	private final JS5Queue js5Queue;

	/**
	 * The client info.
	 */
	private ClientInfo clientInfo;

	public String associatedUsername;

	/** academy: the clients watching this session's player (platform.live.Watch); null when none. */
	public volatile platform.live.Watch.Watcher[] watchers;

	/**
	 * Constructs a new {@code IoSession}.
	 * @param key The selection key.
	 * @param service The executor service.
	 */
	public IoSession(SelectionKey key, ExecutorService service) {
		this(key, service, resolveRemoteAddress(key));
	}

	/**
	 * Constructs a new {@code IoSession} with an explicit remote address.
	 * @param key The selection key.
	 * @param service The executor service.
	 * @param remoteAddress The remote address.
	 */
	public IoSession(SelectionKey key, ExecutorService service, String remoteAddress) {
		this.key = key;
		this.service = service;
		this.address = normalizeRemoteAddress(remoteAddress);
		this.js5Queue = new JS5Queue(this);
	}

	private static String resolveRemoteAddress(SelectionKey key) {
		if (key == null || !(key.channel() instanceof SocketChannel)) {
			return "127.0.0.1";
		}
		try {
			return ((SocketChannel) key.channel()).getRemoteAddress().toString();
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static String normalizeRemoteAddress(String remoteAddress) {
		if (remoteAddress == null || remoteAddress.trim().isEmpty()) {
			return "127.0.0.1";
		}
		String normalized = remoteAddress.replace("/", "");
		int separator = normalized.lastIndexOf(':');
		if (separator > 0) {
			return normalized.substring(0, separator);
		}
		return normalized;
	}

	/**
	 * Fires a write event created using the current event producer.
	 * @param context The event context.
	 */
	public void write(Object context) {
		write(context, false);
	}

	/**
	 * Fires a write event created using the current event producer.
	 * @param context The event context.
	 * @param instant If the event should be instantly executed on this thread.
	 */
	public void write(Object context, boolean instant) {
		if (context == null) {
			throw new IllegalStateException("Invalid writing context!");
		}
		if (platform.relay.Passage.quiet > 0 && platform.relay.Passage.mutes(this)) return; // academy: a player come from another server
		// academy: a copy for each client watching this player, or the packet to a watcher's snapshot alone (platform.live.Watch)
		if ((watchers != null || platform.live.Watch.redirects > 0) && platform.live.Watch.intercept(this, context)) return;
		if (!(context instanceof AuthResponse) && producer instanceof LoginEventProducer) {
			// new Throwable().printStackTrace();
			return;
		}
		Runnable event = producer.produceWriter(this, context);
		if (tickThread == Thread.currentThread() && producer instanceof GameEventProducer && holdsTickWrites()) {
			if (!heldThisTick) {
				heldThisTick = true;
				HELD.add(this);
			}
			HOLDING.set(true);
			try {
				event.run();
			} finally {
				HOLDING.set(false);
			}
			return;
		}
		if (instant) {
			event.run();
			return;
		}
		execute(event);
	}

	/** academy: [task] on the connections' pool; when its queue is full (NioReactor.QUEUE) the session is closed instead. */
	private void execute(Runnable task) {
		try {
			service.execute(task);
		} catch (java.util.concurrent.RejectedExecutionException e) {
			disconnect("the world closed it: its queue of reads and writes was full");
		}
	}

	/**
	 * Sends the packet data (without write event encoding).
	 * @param buffer The buffer.
	 */
	public void queue(ByteBuffer buffer) {
		if (!lockWriting()) { // academy: not taken in a second, the queue was changed unlocked and the unlock threw
			disconnect("the world closed it: a write held it for a second");
			return;
		}
		// academy: a connection that takes nothing while asking for more (JS5 files, a player's updates) is closed, not
		// kept in memory without bound
		if (queuedBytes + buffer.remaining() > MAX_QUEUED_BYTES) {
			queued(-queuedBytes);
			writingQueue.clear();
			writingLock.unlock();
			disconnect("the world closed it: the client took nothing of " + (MAX_QUEUED_BYTES >> 20) + " MB");
			return;
		}
		writingQueue.add(buffer);
		queued(buffer.remaining());
		writingLock.unlock();
		if (!HOLDING.get() && !awaited) write();
	}

	/** academy: the writing lock, waited for a second at most. */
	private boolean lockWriting() {
		try {
			return writingLock.tryLock(1000L, TimeUnit.MILLISECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return false;
		}
	}

	/** academy: the bytes queued unsent, kept as they are queued and written (under the writing lock). */
	private volatile long queuedBytes;

	/** academy: when bytes of this session last went out (or it was made): a cache connection holding bytes it does not
	 *  take is closed after a while (IoEventHandler.sweep). */
	private volatile long lastWritten = System.currentTimeMillis();

	/** academy: a cache (JS5) connection: its queued bytes count in [JS5Queue.QUEUED]. */
	private volatile boolean js5;

	private void queued(long delta) {
		queuedBytes += delta;
		if (js5) JS5Queue.QUEUED.addAndGet(delta);
	}

	public long getQueuedBytes() {
		return queuedBytes;
	}

	public long getLastWritten() {
		return lastWritten;
	}

	public boolean isJs5() {
		return js5;
	}

	/**
	 * academy: behind the world's relay (platform.relay): this connection's id there, and its going to another server. [moving]:
	 * the relay sends no more of the client's bytes; [allRead]: all it had sent are read and handled; [leaving]: closed here,
	 * the player untouched, once what is queued is written; [awaited]: made for a connection that is still to come, writes waiting.
	 */
	public long relayId;
	private volatile boolean moving, allRead, leaving, awaited;

	/** academy: a session moved here with its player: its connection comes from the relay ([arrive]). */
	public static IoSession awaited(long relayId, String address) {
		IoSession session = new IoSession(null, null, address + ":0");
		session.relayId = relayId;
		session.awaited = true;
		return session;
	}

	public void arrive(SelectionKey key, ExecutorService service) {
		lastPing = System.currentTimeMillis();
		this.service = service;
		this.key = key;
		awaited = false;
		execute(this::write);
	}

	public void setMoving() {
		moving = true;
	}

	/** academy: the client's bytes are at their end: for a moving session, no disconnect. */
	public boolean inputEnded() {
		if (!moving) return false;
		key.interestOps(key.interestOps() & ~SelectionKey.OP_READ);
		execute(() -> allRead = true); // after the reads already handed to the pool
		return true;
	}

	public boolean isAllRead() {
		return allRead;
	}

	/** academy: a move called off: the session its player keeps, for the connection that comes back here (platform.relay.Crossing). */
	public IoSession again() {
		IoSession s = awaited(relayId, address);
		s.isaacPair = isaacPair;
		s.isaacInputOpcode = isaacInputOpcode;
		s.loginSecret = loginSecret;
		s.clientInfo = clientInfo;
		s.readingQueue = readingQueue;
		s.producer = producer;
		s.object = object;
		s.associatedUsername = associatedUsername;
		s.watchers = watchers;
		s.lastPing = System.currentTimeMillis();
		s.opened = opened;
		return s;
	}

	/** academy: its player is another server's now: the last bytes go out and the connection ends here, nobody logged out. */
	public void leave() {
		object = null;
		associatedUsername = null;
		leaving = true;
		if (service == null) return; // its connection never came
		execute(this::write);
	}

	/**
	 * Handles the writing of all buffers in the queue.
	 */
	public void write() {
		if (awaited) return;
		if (!key.isValid()) {
			disconnect("its connection had ended");
			return;
		}
		if (!lockWriting()) {
			return;
		}
		SocketChannel channel = (SocketChannel) key.channel();
		try {
			while (!writingQueue.isEmpty()) {
				// academy: everything queued in one gathering write
				ByteBuffer[] buffers = writingQueue.toArray(new ByteBuffer[0]);
				long written = channel.write(buffers);
				if (written > 0) {
					queued(-written);
					lastWritten = System.currentTimeMillis();
				}
				socketWrites++;
				int sent = 0;
				while (sent < buffers.length && !buffers[sent].hasRemaining()) sent++;
				writingQueue.subList(0, sent).clear();
				if (sent < buffers.length) {
					key.interestOps(key.interestOps() | SelectionKey.OP_WRITE);
					break;
				}
			}
			if (leaving && writingQueue.isEmpty() && active) {
				active = false;
				close();
			}
		} catch (IOException e) {
			disconnect("its connection failed: " + e.getMessage());
		} catch (CancelledKeyException e) { // academy: closed meanwhile, by another thread
			disconnect("its connection had ended");
		} finally {
			writingLock.unlock();
		}
		if (js5 && js5Queue.hasParked()) {
			js5Queue.unpark(); // academy: room again for the files it waits for
		}
	}

	/** academy: who ended it and why, in words for the log; null: where the world did ([told]). */
	private volatile String ended;

	/** academy: [disconnect], and its line in the log says [why]: who ended the connection, and what for. */
	public void disconnect(String why) {
		if (active) ended = why;
		disconnect();
	}

	/**
	 * academy: one line for each connection a character played on, as it ends. A handshake, a login that got no further, a cache
	 * connection and a watcher have none: strangers make those by the thousand.
	 */
	private void told() {
		if (!(producer instanceof GameEventProducer) || object instanceof platform.live.Watch.Watcher) return;
		Player player = getPlayer();
		String name = player != null ? player.getName() : associatedUsername;
		if (name == null) return;
		String why = ended != null ? ended : "the world closed it: " + StackWalker.getInstance().walk(frames -> frames
				.filter(f -> !f.getClassName().endsWith("IoSession")).findFirst().map(f -> f.getClassName() + "." + f.getMethodName()).orElse("?"));
		log(IoSession.class, Log.INFO, name + "'s connection ended after " + (System.currentTimeMillis() - opened) / 1000 + " s"
				+ (relayId != 0 ? " (relay's " + relayId + ")" : "") + (Repository.getDisconnectionQueue().contains(name) ? ", logged out" : "") + ": " + why);
	}

	/**
	 * Disconnects the session.
	 */
	public void disconnect() {
		try {
			if (!active) {
				return;
			}
			active = false;
			told();
			if (js5) { // academy: what it had queued and waiting no longer counts or waits
				writingLock.lock();
				queued(-queuedBytes);
				writingQueue.clear();
				writingLock.unlock();
				js5Queue.closed();
			}
			if (key != null) {
				if (HELD.remove(this)) {
					// academy: what this tick held for it (a logout) goes out first
					try {
						service.execute(() -> {
							write();
							try {
								close();
							} catch (IOException e) {
								e.printStackTrace();
							}
						});
					} catch (java.util.concurrent.RejectedExecutionException e) {
						close();
					}
				} else {
					close();
				}
			}
			if (getPlayer() != null) {
				try {
					getPlayer().clear();
				} catch (Exception e) {
					e.printStackTrace();
				}
			}
			object = null;
		} catch (IOException e) {
			e.printStackTrace();
			if (getPlayer() != null) getPlayer().clear();
		}
	}

	private void close() throws IOException {
		key.cancel();
		((SocketChannel) key.channel()).socket().close();
	}

	/**
	 * Gets the IP-address (without the port).
	 * @return The address.
	 */
	public String getAddress() {
		return address;
	}

	/**
	 * Gets the remote address of this session.
	 * @return The remote address, as a String.
	 */
	public String getRemoteAddress() {
		try {
			return ((SocketChannel) key.channel()).getRemoteAddress().toString();
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	/**
	 * Gets the current event producer.
	 * @return The producer.
	 */
	public EventProducer getProducer() {
		return producer;
	}

	/**
	 * Sets the event producer.
	 * @param producer The producer to set.
	 */
	public void setProducer(EventProducer producer) {
		this.producer = producer;
		if (producer instanceof core.net.producer.JS5EventProducer && !js5) {
			js5 = true;
			JS5Queue.QUEUED.addAndGet(queuedBytes);
		}
		// academy: a character plays on it from here: the relay's own line on its end names them
		if (producer instanceof GameEventProducer && relayId != 0 && associatedUsername != null) platform.relay.RelayLine.named(relayId, associatedUsername);
	}

	/**
	 * Gets the queued reading data.
	 * @return The readingQueue.
	 */
	public ByteBuffer getReadingQueue() {
		synchronized (this) {
			return readingQueue;
		}
	}

	/**
	 * Queues reading data.
	 * @param readingQueue The readingQueue to set.
	 */
	public void setReadingQueue(ByteBuffer readingQueue) {
		synchronized (this) {
			this.readingQueue = readingQueue;
		}
	}

	/**
	 * Gets the writing lock.
	 * @return The writing lock.
	 */
	public Lock getWritingLock() {
		return writingLock;
	}

	/**
	 * Gets the selection key.
	 * @return The selection key.
	 */
	public SelectionKey getKey() {
		return key;
	}

	/**
	 * @return The active.
	 */
	public boolean isActive() {
		return active;
	}

	/**
	 * @return The js5Encryption.
	 */
	public int getJs5Encryption() {
		return js5Encryption;
	}

	/**
	 * @param js5Encryption The js5Encryption to set.
	 */
	public void setJs5Encryption(int js5Encryption) {
		this.js5Encryption = js5Encryption;
	}

	/**
	 * @return The player.
	 */
	public Player getPlayer() {
		if (object == null) {
			// academy: only a player this session logged in: a refused second login of an online account closed its socket
			// and cleared the player the first session had in the world
			Player named = Repository.getPlayerByName(associatedUsername);
			if (named != null && named.getSession() == this) object = named;
		}
		return object instanceof Player ? ((Player) object) : null;
	}
	
	/**
	 * Gets the object.
	 * @return the object.
	 */
	public Object getObject() {
		return object;
	}

	/**
	 * @param object The object to set.
	 */
	public void setObject(Object object) {
		this.object = object;
	}

	/**
	 * Gets the lastPing.
	 * @return The lastPing.
	 */
	public long getLastPing() {
		return lastPing;
	}

	/**
	 * Sets the lastPing.
	 * @param lastPing The lastPing to set.
	 */
	public void setLastPing(long lastPing) {
		this.lastPing = lastPing;
	}

	/**
	 * Gets the nameHash.
	 * @return The nameHash.
	 */
	public int getNameHash() {
		return nameHash;
	}

	/**
	 * Sets the nameHash.
	 * @param nameHash The nameHash to set.
	 */
	public void setNameHash(int nameHash) {
		this.nameHash = nameHash;
	}

	/**
	 * Gets the serverKey.
	 * @return The serverKey.
	 */
	public long getServerKey() {
		return serverKey;
	}

	/**
	 * Sets the serverKey.
	 * @param serverKey The serverKey to set.
	 */
	public void setServerKey(long serverKey) {
		this.serverKey = serverKey;
	}

	/**
	 * Gets the isaacPair.
	 * @return The isaacPair.
	 */
	public ISAACPair getIsaacPair() {
		return isaacPair;
	}

	/**
	 * Sets the isaacPair.
	 * @param isaacPair The isaacPair to set.
	 */
	public void setIsaacPair(ISAACPair isaacPair) {
		this.isaacPair = isaacPair;
	}

	/**
	 * Gets the js5Queue.
	 * @return the js5Queue
	 */
	public JS5Queue getJs5Queue() {
		return js5Queue;
	}

	/**
	 * Gets the clientInfo value.
	 * @return The clientInfo.
	 */
	public ClientInfo getClientInfo() {
		return clientInfo;
	}

	/**
	 * Sets the clientInfo value.
	 * @param clientInfo The clientInfo to set.
	 */
	public void setClientInfo(ClientInfo clientInfo) {
		this.clientInfo = clientInfo;
	}

}
