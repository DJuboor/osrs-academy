package net.runelite.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import java.awt.Color;
import java.io.IOException;
import java.awt.Graphics2D;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import javax.inject.Inject;
import javax.inject.Provider;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.ClientUI;
import net.runelite.client.ui.laf.RuneLiteLAF;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.worldmap.WorldMapOverlay;

/**
 * academy: RuneLite's runtime in this client. RuneLite builds itself with Guice; here a small injector does the part
 * its plugins use: @Inject fields and constructors filled from the services below, any other class made once, and a
 * Config interface answered with its config proxy. The client's hooks (rt4.AcademyRuneLite) feed it events and frames.
 */
@Slf4j
public final class RuneLite
{
	private static final Map<Class<?>, Object> instances = new ConcurrentHashMap<>();
	private static volatile boolean running;

	private static EventBus eventBus;
	private static ConfigManager configManager;
	private static OverlayManager overlayManager;
	private static ClientUI clientUI;

	/** On the EDT, once the client is up: the look, the sidebar, the services and the built-in plugins. */
	public static void start(Client client)
	{
		try
		{
			if (!rt4.AcademyPhone.on) // academy: the phone has no Swing to give a look to (its panels do nothing)
			{
				RuneLiteLAF.setup();
			}
			eventBus = new EventBus();
			// Colors as RuneLite's Gson writes them ({"value": argb}); reflecting into java.awt.Color needs JVM flags here
			Gson gson = new GsonBuilder().registerTypeHierarchyAdapter(Color.class, new TypeAdapter<Color>()
			{
				@Override
				public void write(JsonWriter out, Color color) throws IOException
				{
					if (color == null)
					{
						out.nullValue();
						return;
					}
					out.beginObject().name("value").value(color.getRGB()).endObject();
				}

				@Override
				public Color read(JsonReader in) throws IOException
				{
					if (in.peek() == JsonToken.NULL)
					{
						in.nextNull();
						return null;
					}
					int argb = 0;
					in.beginObject();
					while (in.hasNext())
					{
						if (in.nextName().equals("value"))
						{
							argb = in.nextInt();
						}
						else
						{
							in.skipValue();
						}
					}
					in.endObject();
					return new Color(argb, true);
				}
			}).registerTypeAdapter(java.time.Instant.class, new TypeAdapter<java.time.Instant>()
			{
				@Override
				public void write(JsonWriter out, java.time.Instant instant) throws IOException
				{
					out.value(instant == null ? null : instant.toString());
				}

				@Override
				public java.time.Instant read(JsonReader in) throws IOException
				{
					if (in.peek() == JsonToken.NULL)
					{
						in.nextNull();
						return null;
					}
					return java.time.Instant.parse(in.nextString());
				}
			}).create();
			configManager = new ConfigManager(eventBus, gson);
			configManager.load();
			overlayManager = new OverlayManager();
			clientUI = new ClientUI();
			ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r ->
			{
				Thread t = new Thread(r, "runelite-executor");
				t.setDaemon(true);
				return t;
			});

			bind(Client.class, client);
			bind(EventBus.class, eventBus);
			bind(Gson.class, gson);
			bind(ConfigManager.class, configManager);
			bind(OverlayManager.class, overlayManager);
			bind(ClientUI.class, clientUI);
			bind(ClientToolbar.class, new ClientToolbar(clientUI));
			bind(ClientThread.class, new ClientThread());
			bind(ScheduledExecutorService.class, executor);

			PluginManager pluginManager = new PluginManager(configManager, eventBus);
			bind(PluginManager.class, pluginManager);
			WorldMapOverlay worldMapOverlay = getInstance(WorldMapOverlay.class); // academy: RuneLite's OverlayRenderer has it from the start
			overlayManager.add(worldMapOverlay);
			eventBus.register(worldMapOverlay);
			clientUI.attach();
			pluginManager.loadBuiltinPlugins();
			pluginManager.startPlugins();
			running = true;
			Runtime.getRuntime().addShutdownHook(new Thread(RuneLite::saveNow, "runelite-shutdown"));
		}
		catch (Exception | LinkageError e)
		{
			log.error("RuneLite plugins not started", e);
			e.printStackTrace();
		}
	}

	/** academy: what the plugins have not saved yet, saved and on the disk when this returns: as the client ends, and before an update's takes over from it. */
	public static void saveNow()
	{
		if (running)
		{
			eventBus.post(new net.runelite.client.events.ClientShutdown());
			configManager.flush();
		}
	}

	public static boolean isRunning()
	{
		return running;
	}

	public static net.runelite.client.input.KeyManager keyManager()
	{
		return getInstance(net.runelite.client.input.KeyManager.class);
	}

	public static net.runelite.client.input.MouseManager mouseManager()
	{
		return getInstance(net.runelite.client.input.MouseManager.class);
	}

	public static EventBus eventBus()
	{
		return eventBus;
	}

	public static ConfigManager configManager()
	{
		return configManager;
	}

	public static void renderOverlays(Graphics2D g, OverlayLayer layer)
	{
		overlayManager.render(g, layer);
	}

	public static boolean hasOverlays(OverlayLayer layer)
	{
		return running && overlayManager.has(layer);
	}

	public static void canvasResized()
	{
		if (clientUI != null)
		{
			clientUI.layout();
		}
	}

	private static <T> void bind(Class<T> type, T instance)
	{
		instances.put(type, instance);
	}

	/** An instance of a type: a bound service, its config proxy, or one made (once) and injected. */
	@SuppressWarnings("unchecked")
	public static <T> T getInstance(Class<T> type)
	{
		Object existing = instances.get(type);
		if (existing != null)
		{
			return (T) existing;
		}
		if (type.isInterface() && Config.class.isAssignableFrom(type))
		{
			T proxy = (T) configManager.getConfig((Class<? extends Config>) type);
			instances.put(type, proxy);
			return proxy;
		}
		synchronized (RuneLite.class)
		{
			existing = instances.get(type);
			if (existing != null)
			{
				return (T) existing;
			}
			T made = construct(type);
			instances.put(type, made);
			injectMembers(made);
			return made;
		}
	}

	/** A new instance of a type (not kept), injected: for a plugin's own objects made per use. */
	public static <T> T create(Class<T> type)
	{
		T made = construct(type);
		injectMembers(made);
		return made;
	}

	@SuppressWarnings("unchecked")
	private static <T> T construct(Class<T> type)
	{
		try
		{
			Constructor<?> chosen = null;
			for (Constructor<?> c : type.getDeclaredConstructors())
			{
				if (c.isAnnotationPresent(Inject.class))
				{
					chosen = c;
				}
			}
			if (chosen == null)
			{
				chosen = type.getDeclaredConstructor();
			}
			chosen.setAccessible(true);
			Type[] params = chosen.getGenericParameterTypes();
			Object[] args = new Object[params.length];
			for (int i = 0; i < params.length; i++)
			{
				args[i] = resolve(params[i]);
			}
			return (T) chosen.newInstance(args);
		}
		catch (ReflectiveOperationException e)
		{
			throw new IllegalStateException("cannot make " + type.getName(), e);
		}
	}

	/** Fills an object's @Inject fields (its own and its superclasses'). */
	public static void injectMembers(Object object)
	{
		for (Class<?> c = object.getClass(); c != null && c != Object.class; c = c.getSuperclass())
		{
			for (Field f : c.getDeclaredFields())
			{
				if ((f.isAnnotationPresent(Inject.class)) && !Modifier.isStatic(f.getModifiers()))
				{
					try
					{
						f.setAccessible(true);
						f.set(object, resolve(f.getGenericType()));
					}
					catch (IllegalAccessException e)
					{
						throw new IllegalStateException("cannot inject " + f, e);
					}
				}
			}
		}
	}

	private static Object resolve(Type type)
	{
		if (type instanceof ParameterizedType && ((ParameterizedType) type).getRawType() == Provider.class)
		{
			// as Guice's: a new instance each get, unless the type is a service or a singleton
			Class<?> of = (Class<?>) ((ParameterizedType) type).getActualTypeArguments()[0];
			return (Provider<Object>) () -> instances.containsKey(of) || of.isAnnotationPresent(javax.inject.Singleton.class) ? getInstance(of) : create(of);
		}
		if (type instanceof ParameterizedType)
		{
			type = ((ParameterizedType) type).getRawType();
		}
		return getInstance((Class<?>) type);
	}

	private RuneLite()
	{
	}
}
