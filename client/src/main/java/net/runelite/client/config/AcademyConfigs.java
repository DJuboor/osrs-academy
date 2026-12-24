package net.runelite.client.config;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * academy: config interfaces without java.lang.reflect.Proxy's need of method handles. RuneLite calls a config
 * interface's default method (an item's default value) on the proxy through a method handle, which the browser's
 * runtime has not. There the build (webclient/tools/Backport) writes a class for every config interface, Name$Academy: each
 * method goes to the handler as a proxy's would (call), and each default method has a twin, name$default, that runs
 * the interface's own body, which callDefault finds by reflection. make is rewritten by that build to construct them;
 * on the desktop it returns null and the proxy is used as before.
 */
public final class AcademyConfigs
{
	private static final Map<String, Method> METHODS = new ConcurrentHashMap<>();

	/** The generated implementation of a config interface, or null where the build made none (the desktop). */
	public static Object make(Class<?> type, InvocationHandler handler)
	{
		return null;
	}

	/** A generated implementation's method, called: to the handler, as a proxy's. */
	public static Object call(InvocationHandler handler, Object self, String name, Class<?>[] parameters)
	{
		return call(handler, self, name, parameters, null);
	}

	public static Object call(InvocationHandler handler, Object self, String name, Class<?>[] parameters, Object[] args)
	{
		Class<?> type = self.getClass().getInterfaces()[0];
		try
		{
			Method method = METHODS.get(type.getName() + "." + name + parameters.length);
			if (method == null)
			{
				method = type.getMethod(name, parameters);
				METHODS.put(type.getName() + "." + name + parameters.length, method);
			}
			return handler.invoke(self, method, args != null && args.length == 0 ? null : args); // none: null, as a proxy passes
		}
		catch (RuntimeException | Error e)
		{
			throw e;
		}
		catch (Throwable e)
		{
			throw new RuntimeException(e);
		}
	}

	/** The interface's own body of a default method, on a generated implementation; null when self is not one. */
	static Method defaultOf(Object self, Method method)
	{
		try
		{
			return self.getClass().getName().endsWith("$Academy") ? self.getClass().getMethod(method.getName() + "$default", method.getParameterTypes()) : null;
		}
		catch (NoSuchMethodException e)
		{
			return null;
		}
	}

	static Object callDefault(Method twin, Object self, Object[] args) throws Throwable
	{
		try
		{
			return twin.invoke(self, args == null ? new Object[0] : args);
		}
		catch (InvocationTargetException e)
		{
			throw e.getCause();
		}
	}

	public static boolean z(Object o)
	{
		return o != null && (Boolean) o;
	}

	public static int i(Object o)
	{
		return o == null ? 0 : ((Number) o).intValue();
	}

	public static long j(Object o)
	{
		return o == null ? 0 : ((Number) o).longValue();
	}

	public static float f(Object o)
	{
		return o == null ? 0 : ((Number) o).floatValue();
	}

	public static double d(Object o)
	{
		return o == null ? 0 : ((Number) o).doubleValue();
	}

	public static char c(Object o)
	{
		return o == null ? 0 : (Character) o;
	}

	private AcademyConfigs()
	{
	}
}
