package java.util.concurrent;
public interface ScheduledExecutorService extends ExecutorService {
	ScheduledFuture<?> schedule(Runnable r, long delay, TimeUnit unit);
	<T> ScheduledFuture<T> schedule(Callable<T> c, long delay, TimeUnit unit);
	ScheduledFuture<?> scheduleAtFixedRate(Runnable r, long delay, long period, TimeUnit unit);
	ScheduledFuture<?> scheduleWithFixedDelay(Runnable r, long delay, long period, TimeUnit unit);
}
