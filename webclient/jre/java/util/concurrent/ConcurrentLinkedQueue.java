package java.util.concurrent;
/** One thread runs at a time and gives way only where it waits, so the plain queue is already safe. */
public class ConcurrentLinkedQueue<E> extends java.util.ArrayDeque<E> {
}
