package java.util.concurrent;
/** Not a JDK name: the one thread behind every executor here (a browser has one anyway; TeaVM's threads take turns on it). */
final class Executor2 implements ScheduledExecutorService, Runnable {
	private final java.util.PriorityQueue<Task<?>> tasks = new java.util.PriorityQueue<>();
	private final ThreadFactory threads;
	private Thread thread;
	private boolean stopped;
	private long order;

	Executor2(ThreadFactory threads) {
		this.threads = threads;
	}

	final class Task<T> extends FutureTask<T> implements ScheduledFuture<T>, Comparable<Task<?>> {
		private final long number = order++;
		private final long period; // ms; negative: that long after the last run ended; 0: once
		private long at;

		Task(Callable<T> what, long at, long period) {
			super(what);
			this.at = at;
			this.period = period;
		}

		@Override
		public int compareTo(Task<?> o) {
			return at != o.at ? Long.compare(at, o.at) : Long.compare(number, o.number);
		}

		@Override
		public long getDelay(TimeUnit unit) {
			return unit.convert(at - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
		}
	}

	private synchronized <T> Task<T> add(Callable<T> what, long delay, long period) {
		if (stopped) {
			throw new RejectedExecutionException("shut down");
		}
		Task<T> t = new Task<>(what, System.currentTimeMillis() + Math.max(0, delay), period);
		tasks.add(t);
		if (thread == null) {
			thread = threads.newThread(this);
			thread.start();
		}
		notifyAll();
		return t;
	}

	@Override
	public void run() {
		for (; ; ) {
			Task<?> t;
			synchronized (this) {
				for (; ; ) {
					t = tasks.peek();
					long wait = t == null ? 0 : t.at - System.currentTimeMillis();
					if (t != null && wait <= 0) {
						tasks.poll();
						break;
					}
					if (t == null && stopped) {
						return;
					}
					try {
						if (t == null) {
							wait();
						} else {
							wait(wait);
						}
					} catch (InterruptedException e) {
						// shutdownNow: seen at the top
					}
				}
			}
			if (t.isCancelled()) {
				continue;
			}
			if (t.period == 0) {
				t.run();
			} else if (t.runAgain()) {
				synchronized (this) {
					t.at = t.period > 0 ? t.at + t.period : System.currentTimeMillis() - t.period;
					if (!stopped) {
						tasks.add(t);
					}
				}
			}
		}
	}

	private static Callable<Object> of(Runnable r) {
		return () -> {
			r.run();
			return null;
		};
	}

	@Override
	public void execute(Runnable r) {
		add(() -> {
			try {
				r.run();
			} catch (Throwable t) {
				t.printStackTrace();
			}
			return null;
		}, 0, 0);
	}

	@Override
	public Future<?> submit(Runnable r) {
		return add(of(r), 0, 0);
	}

	@Override
	public <T> Future<T> submit(Callable<T> c) {
		return add(c, 0, 0);
	}

	@Override
	public ScheduledFuture<?> schedule(Runnable r, long delay, TimeUnit unit) {
		return add(of(r), unit.toMillis(delay), 0);
	}

	@Override
	public <T> ScheduledFuture<T> schedule(Callable<T> c, long delay, TimeUnit unit) {
		return add(c, unit.toMillis(delay), 0);
	}

	@Override
	public ScheduledFuture<?> scheduleAtFixedRate(Runnable r, long delay, long period, TimeUnit unit) {
		return add(of(r), unit.toMillis(delay), Math.max(1, unit.toMillis(period)));
	}

	@Override
	public ScheduledFuture<?> scheduleWithFixedDelay(Runnable r, long delay, long period, TimeUnit unit) {
		return add(of(r), unit.toMillis(delay), -Math.max(1, unit.toMillis(period)));
	}

	@Override
	public synchronized void shutdown() {
		stopped = true;
		tasks.removeIf(t -> t.period != 0);
		notifyAll();
	}

	@Override
	public synchronized java.util.List<Runnable> shutdownNow() {
		java.util.List<Runnable> left = new java.util.ArrayList<>(tasks);
		tasks.clear();
		shutdown();
		return left;
	}

	@Override
	public synchronized boolean isShutdown() {
		return stopped;
	}

	@Override
	public synchronized boolean isTerminated() {
		return stopped && tasks.isEmpty();
	}

	@Override
	public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
		long end = System.currentTimeMillis() + unit.toMillis(timeout);
		while (!isTerminated() && System.currentTimeMillis() < end) {
			Thread.sleep(5);
		}
		return isTerminated();
	}
}
