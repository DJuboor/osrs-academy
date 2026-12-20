package net.runelite.client.eventbus;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;

/**
 * academy: RuneLite's EventBus, by plain reflection: register an object and its @Subscribe methods (one parameter,
 * the event) receive posted events of that type, higher priority first; a subscriber's exception is logged, not
 * passed on.
 */
@Slf4j
public class EventBus
{
	private static final class Subscriber
	{
		final Object object;
		final Class<?> type;
		final float priority;
		final Consumer<Object> call;

		Subscriber(Object object, Class<?> type, float priority, Consumer<Object> call)
		{
			this.object = object;
			this.type = type;
			this.priority = priority;
			this.call = call;
		}
	}

	// A frame can post while a plugin starts on the EDT. Publish one sorted snapshot.
	private volatile List<Subscriber> subscribers = List.of();

	public synchronized void register(Object object)
	{
		List<Subscriber> added = new ArrayList<>();
		for (Class<?> c = object.getClass(); c != null && c != Object.class; c = c.getSuperclass())
		{
			for (Method method : c.getDeclaredMethods())
			{
				Subscribe sub = method.getAnnotation(Subscribe.class);
				if (sub == null)
				{
					continue;
				}
				if (method.getParameterCount() != 1)
				{
					throw new IllegalArgumentException("@Subscribe " + method + " takes one event");
				}
				method.setAccessible(true);
				added.add(new Subscriber(object, method.getParameterTypes()[0], sub.priority(), event -> invoke(method, object, event)));
			}
		}
		add(added);
	}

	/** A subscriber for one event type, as RuneLite's register(Class, Consumer, float). */
	public synchronized <T> Object register(Class<T> clazz, Consumer<T> subFn, float priority)
	{
		@SuppressWarnings("unchecked")
		Subscriber s = new Subscriber(subFn, clazz, priority, event -> subFn.accept((T) event));
		add(List.of(s));
		return s;
	}

	public synchronized void unregister(Object object)
	{
		List<Subscriber> kept = new ArrayList<>(subscribers);
		kept.removeIf(s -> s.object == object || s == object);
		subscribers = List.copyOf(kept);
	}

	public void post(Object event)
	{
		for (Subscriber s : subscribers)
		{
			if (s.type.isInstance(event))
			{
				try
				{
					s.call.accept(event);
				}
				catch (Exception e)
				{
					log.warn("Uncaught exception in event subscriber", e);
				}
			}
		}
	}

	private void add(List<Subscriber> added)
	{
		List<Subscriber> sorted = new ArrayList<>(subscribers);
		sorted.addAll(added);
		sorted.sort(Comparator.comparingDouble((Subscriber s) -> -s.priority));
		subscribers = List.copyOf(sorted);
	}

	private static void invoke(Method method, Object object, Object event)
	{
		try
		{
			method.invoke(object, event);
		}
		catch (InvocationTargetException e)
		{
			Throwable cause = e.getCause();
			throw cause instanceof RuntimeException ? (RuntimeException) cause : new RuntimeException(cause);
		}
		catch (IllegalAccessException e)
		{
			throw new RuntimeException(e);
		}
	}
}
