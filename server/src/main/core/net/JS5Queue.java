package core.net;

import core.cache.OlderCaches;

import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Handles the JS5 queue for a session.
 * @author Techdaan
 */
public final class JS5Queue {

	public static AtomicBoolean RUNNING = new AtomicBoolean(true);

	private static final Js5QueueHandler handler = new Js5QueueHandler();

	private static class Js5QueueHandler extends Thread {
		private final LinkedBlockingDeque<Js5Request> requests = new LinkedBlockingDeque<>();

		@Override
		public void run() {
			while (RUNNING.get()) {
				try {
					Js5Request request = requests.take();

					JS5Queue queue = request.queue;
					// academy: a session holding its share unsent, or all sessions together the budget, waits for its own writes
					// to drain (IoSession.write) or the sweep (IoEventHandler.sweep): its file is neither read nor queued meanwhile
					if (queue.session.isActive() && (queue.session.getQueuedBytes() >= SESSION_BYTES || QUEUED.get() >= TOTAL_BYTES)) {
						queue.park(request);
						continue;
					}
					queue.waiting.decrementAndGet();

					if (queue.session.isActive()) {
						// academy: read and queued on this thread, not the one that reads and writes every connection: a flood
						// of requests held every player's packets behind its disk reads
						queue.session.write(new int[]{request.index, request.archive, request.priority ? 1 : 0}, true);
					}
				} catch (Exception e) {
					e.printStackTrace();
				} catch (Throwable t) { // academy: a request that fails otherwise (a bad archive) ends its own session, never this thread
					t.printStackTrace();
				}
			}
		}
	}

	static {
		try {
			handler.start();
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	private static class Js5Request {
		private final JS5Queue queue;
		private final int index;
		private final int archive;
		private final boolean priority;

		public Js5Request(JS5Queue queue, int index, int archive, boolean priority) {
			this.queue = queue;
			this.index = index;
			this.archive = archive;
			this.priority = priority;
		}
	}

	/**
	 * The I/O session.
	 */
	private final IoSession session;

	/** academy: this session's requests not yet answered, and the most it may have. */
	private final java.util.concurrent.atomic.AtomicInteger waiting = new java.util.concurrent.atomic.AtomicInteger();
	public static final int MAX_WAITING = 500;

	/**
	 * academy: the most a cache connection may have queued unsent before its next file waits (a client has 40 requests out
	 * at most, files mostly under 32 KB), and the most all of them together may. A peer that reads nothing held 16 MB a
	 * connection, 30 connections an address; now 2 MB, and the sweep closes one that takes nothing for a while.
	 */
	public static final long SESSION_BYTES = 2L << 20;
	public static final long TOTAL_BYTES = 256L << 20;

	/** academy: the bytes queued unsent on every cache connection (IoSession's count, for its JS5 sessions). */
	public static final java.util.concurrent.atomic.AtomicLong QUEUED = new java.util.concurrent.atomic.AtomicLong();

	/** academy: this session's requests waiting for room ([SESSION_BYTES], [TOTAL_BYTES]). */
	private final java.util.ArrayDeque<Js5Request> parked = new java.util.ArrayDeque<>();

	private void park(Js5Request request) {
		synchronized (parked) {
			parked.add(request);
		}
	}

	/** academy: this session's waiting requests go back in line, if it and all sessions have room now. */
	public void unpark() {
		if (session.getQueuedBytes() >= SESSION_BYTES || QUEUED.get() >= TOTAL_BYTES) {
			return;
		}
		synchronized (parked) {
			handler.requests.addAll(parked);
			parked.clear();
		}
	}

	/** academy: whether requests of this session wait for room. */
	public boolean hasParked() {
		synchronized (parked) {
			return !parked.isEmpty();
		}
	}

	/** academy: which cache's files this connection is given (OlderCaches). */
	private final OlderCaches.Asker asker = new OlderCaches.Asker();

	/** academy: the file from the cache this session's client started with, where it is not the same in all; else null. */
	public byte[] older(int container, int archive) {
		OlderCaches older = OlderCaches.getHere();
		return older == null ? null : older.file(asker, session.getAddress(), session.getJs5Encryption() != 0, container, archive);
	}

	/** academy: this session's client says which cache it reads by. */
	public void reads(int cache) {
		OlderCaches older = OlderCaches.getHere();
		if (older != null) {
			older.reads(asker, cache);
		}
	}

	/** academy: the session closed: its waiting requests go. */
	public void closed() {
		OlderCaches older = OlderCaches.getHere();
		if (older != null) {
			older.closed(asker, session.getAddress());
		}
		synchronized (parked) {
			parked.clear();
		}
	}

	/**
	 * Constructs a new {@code JS5Queue} {@code Object}.
	 * @param session The I/O session.
	 */
	public JS5Queue(IoSession session) {
		this.session = session;
	}

	/**
	 * Queues a JS-5 request.
	 * Timers:
	 * 1000ms queue up files for this long
	 * 100ms  release a file from the queue
	 *
	 * @param container The container.
	 * @param archive The archive.
	 * @param highPriority If the request is high priority.
	 *
	 */
	public void queue(int container, int archive, boolean highPriority) {
		// academy: a client asks for 20 urgent and 20 prefetch files at most at once; one that has this many waiting is no client
		if (waiting.incrementAndGet() > MAX_WAITING) {
			session.disconnect();
			return;
		}
		Js5Request request = new Js5Request(this, container, archive, highPriority);
		handler.requests.add(request);
	}

	/**
	 * Gets the session.
	 * @return the session
	 */
	public IoSession getSession() {
		return session;
	}


}