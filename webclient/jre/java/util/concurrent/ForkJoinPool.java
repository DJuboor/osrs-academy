package java.util.concurrent;
/** One core: the client's parallel image work then runs in one piece. */
public class ForkJoinPool {
	public static int getCommonPoolParallelism() {
		return 1;
	}
}
