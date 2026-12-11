package net.runelite.client.plugins;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InvalidClassException;
import java.io.ObjectOutputStream;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashMap;
import java.util.Set;
import java.util.TreeSet;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class LegacyPluginSettingsTest
{
	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	private static byte[] write(HashMap<String, Object> m) throws Exception
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (ObjectOutputStream o = new ObjectOutputStream(out))
		{
			o.writeObject(m);
		}
		return out.toByteArray();
	}

	private File plugins(boolean bsdToggle, String... folders) throws Exception
	{
		File dir = tmp.newFolder();
		for (String f : folders)
		{
			new File(dir, f).mkdirs();
		}
		HashMap<String, Object> m = new HashMap<>();
		m.put("bsd-toggle", bsdToggle);
		Files.write(new File(dir, "plsto").toPath(), write(m));
		return dir;
	}

	private static Set<String> keys(String... keys)
	{
		Set<String> s = new TreeSet<>();
		Collections.addAll(s, keys);
		return s;
	}

	@Test
	public void bothShippedAndOnCarryNothing() throws Exception
	{
		assertEquals(keys(), LegacyPluginSettings.turnedOff(plugins(true, "BetterShiftDrop", "EscClose")));
	}

	@Test
	public void aFolderMovedToDisabledOrBsdOffTurnsThatPluginOff() throws Exception
	{
		assertEquals(keys("esccloseplugin"), LegacyPluginSettings.turnedOff(plugins(true, "BetterShiftDrop", "disabled/EscClose")));
		assertEquals(keys("bettershiftdropplugin"), LegacyPluginSettings.turnedOff(plugins(false, "BetterShiftDrop", "EscClose")));
	}

	@Test
	public void noPluginsFolderCarriesNothing()
	{
		assertEquals(keys(), LegacyPluginSettings.turnedOff(new File(tmp.getRoot(), "plugins")));
	}

	/** plsto is read with only the classes plugins stored in it. */
	@Test
	public void storageReadsSettingsAndRefusesAnyOtherClass() throws Exception
	{
		HashMap<String, Object> m = new HashMap<>();
		m.put("bsd-toggle", true);
		m.put("chatbox-helmets", "{\"on\":1}");
		m.put("count", 3);
		assertEquals(m, LegacyPluginSettings.readStorage(new ByteArrayInputStream(write(m))));
		m.put("planted", new java.util.Date());
		try
		{
			LegacyPluginSettings.readStorage(new ByteArrayInputStream(write(m)));
			fail("read a class plugins never store");
		}
		catch (InvalidClassException expected)
		{
			// refused
		}
	}
}
