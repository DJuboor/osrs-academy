package java.awt;

import java.util.ArrayDeque;
import java.util.function.BooleanSupplier;

/** The panels' one thread, and what it still has to do. The game's canvas takes its events as they arrive, not through here. */
public class EventQueue {
	private static final ArrayDeque<Runnable> TODO = new ArrayDeque<>();
	private static Thread thread;

	public static void invokeLater(Runnable r) {
		synchronized (TODO) {
			TODO.add(r);
			if (thread == null) {
				thread = new Thread(() -> pump(() -> false), "awt-later");
				thread.setDaemon(true);
				thread.start();
			}
			TODO.notifyAll();
		}
	}

	/** Runs what is asked for until [done]: the thread's life, or a dialog's that something waits on. */
	static void pump(BooleanSupplier done) {
		while (!done.getAsBoolean()) {
			Runnable r;
			synchronized (TODO) {
				while ((r = TODO.poll()) == null) {
					try {
						TODO.wait();
					} catch (InterruptedException e) {
						return;
					}
				}
			}
			try {
				r.run();
			} catch (Throwable t) {
				t.printStackTrace();
			}
		}
	}

	/** Shows [w] until it is closed, on the panels' thread with everything else going on, or on another that just waits. */
	public static void during(Window w) {
		if (isDispatchThread()) {
			pump(() -> !w.isVisible());
			return;
		}
		while (w.isVisible()) {
			try {
				Thread.sleep(50);
			} catch (InterruptedException e) {
				return;
			}
		}
	}

	public static void invokeAndWait(Runnable r) throws InterruptedException, java.lang.reflect.InvocationTargetException {
		if (isDispatchThread()) {
			r.run();
			return;
		}
		Throwable[] thrown = {null};
		boolean[] done = {false};
		invokeLater(() -> {
			try {
				r.run();
			} catch (Throwable t) {
				thrown[0] = t;
			}
			synchronized (done) {
				done[0] = true;
				done.notifyAll();
			}
		});
		synchronized (done) {
			while (!done[0]) {
				done.wait();
			}
		}
		if (thrown[0] != null) {
			throw new java.lang.reflect.InvocationTargetException(thrown[0]);
		}
	}

	public static boolean isDispatchThread() {
		return Thread.currentThread() == thread;
	}

	public AWTEvent peekEvent() {
		return null;
	}

	public void postEvent(AWTEvent event) {
	}

	/** A loop that would run events while its caller waits: here it does not wait at all. */
	public SecondaryLoop createSecondaryLoop() {
		return new SecondaryLoop() {
			@Override
			public boolean enter() {
				return false;
			}

			@Override
			public boolean exit() {
				return false;
			}
		};
	}
}
