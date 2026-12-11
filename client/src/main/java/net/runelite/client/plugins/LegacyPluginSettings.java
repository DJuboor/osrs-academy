package net.runelite.client.plugins;

import com.google.common.collect.ImmutableMap;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InvalidClassException;
import java.io.ObjectInputStream;
import java.io.ObjectStreamClass;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * academy: the on/off of the plugins the client once loaded from its plugins folder (2009scape's, each a
 * folder there), carried over to the RuneLite plugins they became. A plugin was on while its folder was in the plugins
 * folder (not moved into plugins/disabled), and Better Shift Drop also while plsto's "bsd-toggle" (its ::bsd) was not
 * false. An install with no plugins folder (new, or the phone's) carries nothing.
 */
final class LegacyPluginSettings
{
	/** The RuneLite plugin's enabled key (PluginManager.key) and the folder it was. */
	static final Map<String, String> FOLDERS = ImmutableMap.of(
		"bettershiftdropplugin", "BetterShiftDrop",
		"esccloseplugin", "EscClose");

	/** The keys of the plugins the old plugins folder had off. */
	static Set<String> turnedOff(File plugins)
	{
		Set<String> off = new TreeSet<>();
		if (!plugins.isDirectory())
		{
			return off;
		}
		for (Map.Entry<String, String> e : FOLDERS.entrySet())
		{
			if (!new File(plugins, e.getValue()).isDirectory())
			{
				off.add(e.getKey());
			}
		}
		File plsto = new File(plugins, "plsto");
		if (plsto.isFile())
		{
			try (InputStream in = new FileInputStream(plsto))
			{
				if (Boolean.FALSE.equals(readStorage(in).get("bsd-toggle")))
				{
					off.add("bettershiftdropplugin");
				}
			}
			catch (IOException | ClassNotFoundException | ClassCastException e)
			{
				// unreadable: its toggle stays as the folder says
			}
		}
		return off;
	}

	/** What plsto may hold: the plugins' settings are strings, booleans and numbers in a map. */
	private static final Set<String> STORAGE_CLASSES = new HashSet<>(Arrays.asList("java.util.HashMap", "java.util.ArrayList", "java.lang.String",
		"java.lang.Boolean", "java.lang.Number", "java.lang.Integer", "java.lang.Long", "java.lang.Double", "java.lang.Float",
		"java.lang.Short", "java.lang.Byte", "java.lang.Character"));

	/**
	 * plsto, deserialized with only {@link #STORAGE_CLASSES}: anything else in the file (a gadget chain written by
	 * whatever else runs as this user) is refused before it is made.
	 */
	@SuppressWarnings("unchecked")
	static HashMap<String, Object> readStorage(InputStream in) throws IOException, ClassNotFoundException
	{
		try (ObjectInputStream ois = new ObjectInputStream(in)
		{
			@Override
			protected Class<?> resolveClass(ObjectStreamClass desc) throws IOException, ClassNotFoundException
			{
				if (!STORAGE_CLASSES.contains(desc.getName()))
				{
					throw new InvalidClassException(desc.getName(), "not plugin storage");
				}
				return super.resolveClass(desc);
			}
		})
		{
			return (HashMap<String, Object>) ois.readObject();
		}
	}

	private LegacyPluginSettings()
	{
	}
}
