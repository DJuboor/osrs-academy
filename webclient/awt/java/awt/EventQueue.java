package java.awt;

/** Events are handed to their listeners as they arrive, so the queue is always empty. */
public class EventQueue {
	private static final java.util.concurrent.ExecutorService LATER = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "awt-later");
		t.setDaemon(true);
		return t;
	});

	public AWTEvent peekEvent() {
		return null;
	}

	public void postEvent(AWTEvent event) {
	}

	public static void invokeLater(Runnable r) {
		LATER.execute(() -> {
			try {
				r.run();
			} catch (Throwable t) {
				t.printStackTrace();
			}
		});
	}

	public static void invokeAndWait(Runnable r) throws InterruptedException, java.lang.reflect.InvocationTargetException {
		if (isDispatchThread()) {
			r.run();
			return;
		}
		try {
			LATER.submit(r).get();
		} catch (java.util.concurrent.ExecutionException e) {
			throw new java.lang.reflect.InvocationTargetException(e.getCause());
		}
	}

	public static boolean isDispatchThread() {
		return Thread.currentThread().getName().equals("awt-later");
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
