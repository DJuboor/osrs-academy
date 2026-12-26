package net.runelite.client.config;

import com.google.common.base.Strings;
import com.google.common.collect.ComparisonChain;
import com.google.gson.Gson;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Proxy;
import java.lang.reflect.Type;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.util.ColorUtil;

/**
 * academy: RuneLite's ConfigManager without profiles or cloud sync: one properties file beside the jar
 * (runelite-settings.properties, as RuneLite's settings.properties), config proxies for @ConfigGroup interfaces,
 * their descriptors for the config panel, and ConfigChanged on the event bus. The "RS profile" is the logged-in
 * account's name, so per-account state (the XP tracker's save) stays apart.
 */
@Slf4j
public class ConfigManager
{
	private static final File FILE = new File("runelite-settings.properties");
	private static final String RSPROFILE_GROUP = "rsprofile";

	private final ConfigInvocationHandler handler = new ConfigInvocationHandler(this);
	private final Properties properties = new Properties();
	private final Map<Type, Serializer<?>> serializers = new ConcurrentHashMap<>();
	private final EventBus eventBus;
	private final Gson gson;
	/** The account the per-account keys are under, set at login by the client. */
	private volatile String rsProfile;

	public ConfigManager(EventBus eventBus, Gson gson)
	{
		this.eventBus = eventBus;
		this.gson = gson;
	}

	public void load()
	{
		if (!FILE.exists())
		{
			return;
		}
		try (InputStream in = new FileInputStream(FILE))
		{
			synchronized (properties)
			{
				properties.load(in);
			}
		}
		catch (IOException e)
		{
			log.warn("runelite-settings.properties not read", e);
		}
	}

	private void save()
	{
		try (OutputStream out = new FileOutputStream(FILE))
		{
			synchronized (properties)
			{
				properties.store(out, "RuneLite plugin settings (academy)");
			}
		}
		catch (IOException e)
		{
			log.warn("runelite-settings.properties not written", e);
		}
		rt4.AcademySync.changed();
	}

	/** academy: a key AcademySync keeps on the world: not an account's saved state, nor an overlay's place (this screen's), nor Bank Memory's saves (large, and this computer's). */
	public static boolean sharedKey(String wholeKey)
	{
		return !wholeKey.contains("." + RSPROFILE_GROUP + ".") && !wholeKey.startsWith("bankMemory.") && !wholeKey.matches("runelite\\.[^.]*_(preferred|origin).*");
	}

	/** academy: the config AcademySync keeps on the world, every shared key with its value. */
	public Map<String, String> shared()
	{
		Map<String, String> m = new java.util.TreeMap<>();
		synchronized (properties)
		{
			for (String k : properties.stringPropertyNames())
			{
				if (sharedKey(k))
				{
					m.put(k, properties.getProperty(k));
				}
			}
		}
		return m;
	}

	/**
	 * academy: AcademySync's copy over this config: each shared key it holds is set, with its ConfigChanged; none is unset,
	 * so a plugin only this client has keeps its settings. Written once.
	 */
	public void take(Map<?, ?> copy)
	{
		List<String[]> changed = new java.util.ArrayList<>();
		synchronized (properties)
		{
			for (Map.Entry<?, ?> e : copy.entrySet())
			{
				String k = String.valueOf(e.getKey());
				if (!(e.getValue() instanceof String) || !sharedKey(k) || k.indexOf('.') <= 0)
				{
					continue;
				}
				String old = (String) properties.setProperty(k, (String) e.getValue());
				if (!e.getValue().equals(old))
				{
					changed.add(new String[]{k, old, (String) e.getValue()});
				}
			}
		}
		if (changed.isEmpty())
		{
			return;
		}
		handler.invalidate();
		save();
		for (String[] c : changed)
		{
			int dot = c[0].indexOf('.');
			post(c[0].substring(0, dot), null, c[0].substring(dot + 1), c[1], c[2]);
		}
	}

	/** The client sets the account at login (null at logout). */
	public void setRSProfile(String accountName)
	{
		rsProfile = accountName == null ? null : RSPROFILE_GROUP + "." + accountName.toLowerCase().replace(' ', '_');
	}

	public String getRSProfileKey()
	{
		return rsProfile;
	}

	@SuppressWarnings("unchecked")
	public <T extends Config> T getConfig(Class<T> clazz)
	{
		if (!Modifier.isPublic(clazz.getModifiers()))
		{
			throw new RuntimeException("Non-public configuration classes can't have default methods invoked");
		}
		Object made = AcademyConfigs.make(clazz, handler); // academy: the browser build's own implementation (no method handles there)
		if (made != null)
		{
			return (T) made;
		}
		return (T) Proxy.newProxyInstance(clazz.getClassLoader(), new Class<?>[]{clazz}, handler);
	}

	public static String getWholeKey(String groupName, String profile, String key)
	{
		return profile == null ? groupName + "." + key : groupName + "." + profile + "." + key;
	}

	public List<String> getConfigurationKeys(String prefix)
	{
		synchronized (properties)
		{
			return properties.stringPropertyNames().stream().filter(k -> k.startsWith(prefix)).collect(Collectors.toList());
		}
	}

	/** The keys (without group and profile) under a profile starting with a prefix. */
	public List<String> getRSProfileConfigurationKeys(String group, String profile, String keyPrefix)
	{
		String prefix = getWholeKey(group, profile, keyPrefix);
		int skip = getWholeKey(group, profile, "").length();
		return getConfigurationKeys(prefix).stream().map(k -> k.substring(skip)).collect(Collectors.toList());
	}

	public String getConfiguration(String groupName, String key)
	{
		return getConfiguration(groupName, null, key);
	}

	public String getConfiguration(String groupName, String profile, String key)
	{
		synchronized (properties)
		{
			return properties.getProperty(getWholeKey(groupName, profile, key));
		}
	}

	public String getRSProfileConfiguration(String groupName, String key)
	{
		return rsProfile == null ? null : getConfiguration(groupName, rsProfile, key);
	}

	@SuppressWarnings("unchecked")
	public <T> T getConfiguration(String groupName, String key, Type clazz)
	{
		return getConfiguration(groupName, null, key, clazz);
	}

	@SuppressWarnings("unchecked")
	public <T> T getRSProfileConfiguration(String groupName, String key, Type clazz)
	{
		return rsProfile == null ? null : getConfiguration(groupName, rsProfile, key, clazz);
	}

	@SuppressWarnings("unchecked")
	public <T> T getConfiguration(String groupName, String profile, String key, Type type)
	{
		String value = getConfiguration(groupName, profile, key);
		if (!Strings.isNullOrEmpty(value))
		{
			try
			{
				return (T) stringToObject(value, type);
			}
			catch (Exception e)
			{
				log.warn("Unable to unmarshal {} ", getWholeKey(groupName, profile, key), e);
			}
		}
		return null;
	}

	public void setConfiguration(String groupName, String profile, String key, String value)
	{
		if (Strings.isNullOrEmpty(value))
		{
			unsetConfiguration(groupName, profile, key);
			return;
		}
		String old;
		synchronized (properties)
		{
			old = (String) properties.setProperty(getWholeKey(groupName, profile, key), value);
		}
		if (Objects.equals(old, value))
		{
			return;
		}
		handler.invalidate();
		save();
		post(groupName, profile, key, old, value);
	}

	public void setConfiguration(String groupName, String key, String value)
	{
		setConfiguration(groupName, null, key, value);
	}

	public <T> void setConfiguration(String groupName, String profile, String key, T value)
	{
		setConfiguration(groupName, profile, key, objectToString(value));
	}

	public <T> void setConfiguration(String groupName, String key, T value)
	{
		setConfiguration(groupName, null, key, objectToString(value));
	}

	public <T> void setRSProfileConfiguration(String groupName, String key, T value)
	{
		if (rsProfile != null)
		{
			setConfiguration(groupName, rsProfile, key, objectToString(value));
		}
	}

	public void unsetConfiguration(String groupName, String profile, String key)
	{
		String old;
		synchronized (properties)
		{
			old = (String) properties.remove(getWholeKey(groupName, profile, key));
		}
		if (old == null)
		{
			return;
		}
		handler.invalidate();
		save();
		post(groupName, profile, key, old, null);
	}

	public void unsetConfiguration(String groupName, String key)
	{
		unsetConfiguration(groupName, null, key);
	}

	public void unsetRSProfileConfiguration(String groupName, String key)
	{
		if (rsProfile != null)
		{
			unsetConfiguration(groupName, rsProfile, key);
		}
	}

	private void post(String group, String profile, String key, String oldValue, String newValue)
	{
		ConfigChanged changed = new ConfigChanged();
		changed.setGroup(group);
		changed.setProfile(profile);
		changed.setKey(key);
		changed.setOldValue(oldValue);
		changed.setNewValue(newValue);
		eventBus.post(changed);
	}

	public ConfigDescriptor getConfigDescriptor(Config configurationProxy)
	{
		Class<?> inter = configurationProxy.getClass().getInterfaces()[0];
		ConfigGroup group = inter.getAnnotation(ConfigGroup.class);

		if (group == null)
		{
			throw new IllegalArgumentException("Not a config group");
		}

		final List<ConfigSectionDescriptor> sections = Arrays.stream(inter.getDeclaredFields())
			.filter(m -> m.isAnnotationPresent(ConfigSection.class) && m.getType() == String.class)
			.map(m ->
			{
				try
				{
					return new ConfigSectionDescriptor(String.valueOf(m.get(inter)), m.getDeclaredAnnotation(ConfigSection.class));
				}
				catch (IllegalAccessException e)
				{
					log.warn("Unable to load section {}::{}", inter.getSimpleName(), m.getName());
					return null;
				}
			})
			.filter(Objects::nonNull)
			.sorted((a, b) -> ComparisonChain.start()
				.compare(a.getSection().position(), b.getSection().position())
				.compare(a.getSection().name(), b.getSection().name())
				.result())
			.collect(Collectors.toList());

		final List<ConfigItemDescriptor> items = Arrays.stream(inter.getMethods())
			.filter(m -> m.getParameterCount() == 0 && m.isAnnotationPresent(ConfigItem.class))
			.map(m -> new ConfigItemDescriptor(
				m.getDeclaredAnnotation(ConfigItem.class),
				m.getGenericReturnType(),
				m.getDeclaredAnnotation(Range.class),
				m.getDeclaredAnnotation(Alpha.class),
				m.getDeclaredAnnotation(Units.class)
			))
			.sorted((a, b) -> ComparisonChain.start()
				.compare(a.getItem().position(), b.getItem().position())
				.compare(a.getItem().name(), b.getItem().name())
				.result())
			.collect(Collectors.toList());

		return new ConfigDescriptor(group, sections, items);
	}

	/** Each item back to its default (override), or set to it where unset or unreadable, as RuneLite's does. */
	public <T extends Config> void setDefaultConfiguration(T proxy, boolean override)
	{
		Class<?> clazz = proxy.getClass().getInterfaces()[0];
		ConfigGroup group = clazz.getAnnotation(ConfigGroup.class);
		if (group == null)
		{
			return;
		}

		for (Method method : clazz.getDeclaredMethods())
		{
			ConfigItem item = method.getAnnotation(ConfigItem.class);
			if (item == null || method.getParameterCount() != 0)
			{
				continue;
			}
			if (!method.isDefault())
			{
				if (override && getConfiguration(group.value(), item.keyName()) != null)
				{
					unsetConfiguration(group.value(), item.keyName());
				}
				continue;
			}
			if (!override && getConfiguration(group.value(), item.keyName(), method.getGenericReturnType()) != null)
			{
				continue;
			}
			Object defaultValue;
			try
			{
				defaultValue = ConfigInvocationHandler.callDefaultMethod(proxy, method, null);
			}
			catch (Throwable ex)
			{
				log.warn(null, ex);
				continue;
			}
			String current = getConfiguration(group.value(), item.keyName());
			String valueString = objectToString(defaultValue);
			if (Objects.equals(current, valueString) || (Strings.isNullOrEmpty(current) && Strings.isNullOrEmpty(valueString)))
			{
				continue;
			}
			if (Strings.isNullOrEmpty(valueString))
			{
				unsetConfiguration(group.value(), item.keyName());
			}
			else
			{
				setConfiguration(group.value(), item.keyName(), valueString);
			}
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	Object stringToObject(String str, Type type)
	{
		if (type == boolean.class || type == Boolean.class)
		{
			return Boolean.parseBoolean(str);
		}
		if (type == int.class || type == Integer.class)
		{
			return Integer.parseInt(str);
		}
		if (type == long.class || type == Long.class)
		{
			return Long.parseLong(str);
		}
		if (type == double.class || type == Double.class)
		{
			return Double.parseDouble(str);
		}
		if (type == Color.class)
		{
			return ColorUtil.fromString(str);
		}
		if (type == Dimension.class)
		{
			String[] splitStr = str.split("x");
			return new Dimension(Integer.parseInt(splitStr[0]), Integer.parseInt(splitStr[1]));
		}
		if (type == Point.class)
		{
			String[] splitStr = str.split(":");
			return new Point(Integer.parseInt(splitStr[0]), Integer.parseInt(splitStr[1]));
		}
		if (type == Rectangle.class)
		{
			String[] s = str.split(":");
			return new Rectangle(Integer.parseInt(s[0]), Integer.parseInt(s[1]), Integer.parseInt(s[2]), Integer.parseInt(s[3]));
		}
		if (type instanceof Class && ((Class<?>) type).isEnum())
		{
			return Enum.valueOf((Class<? extends Enum>) type, str);
		}
		if (type == Instant.class)
		{
			return Instant.parse(str);
		}
		if (type == Keybind.class || type == ModifierlessKeybind.class)
		{
			String[] splitStr = str.split(":");
			int code = Integer.parseInt(splitStr[0]);
			int mods = Integer.parseInt(splitStr[1]);
			return type == ModifierlessKeybind.class ? new ModifierlessKeybind(code, mods) : new Keybind(code, mods);
		}
		if (type == WorldPoint.class)
		{
			String[] s = str.split(":");
			return new WorldPoint(Integer.parseInt(s[0]), Integer.parseInt(s[1]), Integer.parseInt(s[2]));
		}
		if (type == Duration.class)
		{
			return Duration.ofMillis(Long.parseLong(str));
		}
		if (type == byte[].class)
		{
			return Base64.getUrlDecoder().decode(str);
		}
		if (type instanceof ParameterizedType && ((ParameterizedType) type).getRawType() == Set.class)
		{
			return gson.fromJson(str, type);
		}
		if (type instanceof Class)
		{
			ConfigSerializer configSerializer = ((Class<?>) type).getAnnotation(ConfigSerializer.class);
			if (configSerializer != null)
			{
				return serializer(type, configSerializer).deserialize(str);
			}
		}
		return str;
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	String objectToString(Object object)
	{
		if (object instanceof Color)
		{
			return String.valueOf(((Color) object).getRGB());
		}
		if (object instanceof Enum)
		{
			return ((Enum) object).name();
		}
		if (object instanceof Dimension)
		{
			Dimension d = (Dimension) object;
			return d.width + "x" + d.height;
		}
		if (object instanceof Point)
		{
			Point p = (Point) object;
			return p.x + ":" + p.y;
		}
		if (object instanceof Rectangle)
		{
			Rectangle r = (Rectangle) object;
			return r.x + ":" + r.y + ":" + r.width + ":" + r.height;
		}
		if (object instanceof Instant)
		{
			return object.toString();
		}
		if (object instanceof Keybind)
		{
			Keybind k = (Keybind) object;
			return k.getKeyCode() + ":" + k.getModifiers();
		}
		if (object instanceof WorldPoint)
		{
			WorldPoint wp = (WorldPoint) object;
			return wp.getX() + ":" + wp.getY() + ":" + wp.getPlane();
		}
		if (object instanceof Duration)
		{
			return Long.toString(((Duration) object).toMillis());
		}
		if (object instanceof byte[])
		{
			return Base64.getUrlEncoder().encodeToString((byte[]) object);
		}
		if (object instanceof Set)
		{
			return gson.toJson(object, Set.class);
		}
		if (object != null)
		{
			ConfigSerializer configSerializer = object.getClass().getAnnotation(ConfigSerializer.class);
			if (configSerializer != null)
			{
				return ((Serializer) serializer(object.getClass(), configSerializer)).serialize(object);
			}
		}
		return object == null ? null : object.toString();
	}

	/** A @ConfigSerializer's serializer, made once by the injector (RuneLite's comes from Guice). */
	private Serializer<?> serializer(Type type, ConfigSerializer annotation)
	{
		return serializers.computeIfAbsent(type, t -> net.runelite.client.RuneLite.create(annotation.value()));
	}
}
