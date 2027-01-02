package net.runelite.client.config;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import net.runelite.client.plugins.loottracker.LootMerge;

/**
 * academy: the plugins' settings and history (loot, XP, farming, banks) on this computer, so that nothing loses them:
 * - one place a user, whatever folder the game runs from ({@link #home}): on Windows that is wherever a zip was unpacked, and a newly
 *   downloaded one started with nothing. What an older client kept beside the game is taken in, and left where it is;
 * - written whole under another name and moved in, with a last line that says it is whole: a crash, a full disk or a power cut
 *   leaves the file before it;
 * - each write is this client's changes over what is on disk, under a lock: a second client, or the next build taking over from this
 *   one, loses nothing to it;
 * - copies kept beside it ({@link #BACKUPS}), one a day and one before loot is reset; one is read when the file itself can't be.
 */
public final class SettingsFile
{
	static final String NAME = "runelite-settings.properties", BACKUPS = "settings-backups", IMPORTED = "settings-imported.txt";
	private static final String WHOLE = "#whole", END = "#end ";
	private static final int DAYS = 14, MONTHS = 12;
	private static final Object WRITING = new Object();

	private final File dir, file, beside;

	/** [dir]: where the file is kept; [beside]: the game's folder, where clients before this kept it. */
	SettingsFile(File dir, File beside)
	{
		this.dir = dir;
		this.file = new File(dir, NAME);
		this.beside = new File(beside, NAME);
	}

	static SettingsFile here()
	{
		return new SettingsFile(home(), new File("."));
	}

	/** The folder this user's settings are kept in. */
	public static File home()
	{
		return home(System.getProperty("os.name", ""), System.getenv("LOCALAPPDATA"), new File("."), rt4.GlobalJsonConfig.brand());
	}

	/** [here], the game's folder, where that is one place a user already (Linux, the Mac's Application Support, a browser); on Windows %LOCALAPPDATA%\[brand]. */
	static File home(String os, String localAppData, File here, String brand)
	{
		if (!os.startsWith("Windows") || localAppData == null || localAppData.isEmpty())
		{
			return here;
		}
		File dir = new File(localAppData, brand);
		return dir.isDirectory() || dir.mkdirs() ? dir : here;
	}

	/** One of the client's other small settings files: in {@link #home}, with the one beside the game copied there when it has none. */
	public static File small(String name)
	{
		File now = new File(home(), name), was = new File(name);
		if (!now.exists() && was.isFile())
		{
			try
			{
				Files.copy(was.toPath(), now.toPath());
			}
			catch (IOException e)
			{
				System.err.println(name + " stays beside the game: " + e);
				return was;
			}
		}
		return now;
	}

	/** What the game's folder holds of this user's, taken into {@link #home} before the game is played from another: the settings and history, and the [small] files home has none of. */
	public static void bring(String... small)
	{
		SettingsFile f = here();
		if (f.separate() && f.beside.isFile())
		{
			f.load();
		}
		for (String name : small)
		{
			small(name);
		}
	}

	private static boolean web()
	{
		return "web".equals(System.getProperty("os.name"));
	}

	/** [bytes] as [file], whole or not at all. */
	public static void write(File file, byte[] bytes) throws IOException
	{
		if (web())
		{
			Files.write(file.toPath(), bytes); // the page stores it in one transaction (academy.web.Store)
			return;
		}
		File part = new File(file.getPath() + ".part");
		SettingsDisk.write(part, bytes);
		for (int tries = 0; ; tries++)
		{
			try
			{
				Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
				return;
			}
			catch (IOException e) // Windows: a virus scanner has it open for a moment
			{
				if (tries == 20)
				{
					throw e;
				}
				try
				{
					Thread.sleep(50);
				}
				catch (InterruptedException i)
				{
					Thread.currentThread().interrupt();
					throw e;
				}
			}
		}
	}

	/** What a settings file holds: legacy, from a client that did not mark it whole. */
	static final class Read
	{
		final Map<String, String> keys = new HashMap<>();
		boolean legacy;
	}

	/** [f] read; null when there is none, or it is empty, cut short or not a settings file. */
	static Read read(File f)
	{
		if (!f.isFile())
		{
			return null;
		}
		try
		{
			byte[] bytes = Files.readAllBytes(f.toPath());
			String text = new String(bytes, StandardCharsets.ISO_8859_1);
			if (text.trim().isEmpty() || text.indexOf('\0') >= 0)
			{
				return null;
			}
			Read r = new Read();
			r.legacy = !text.startsWith(WHOLE);
			Properties p = new Properties();
			p.load(new ByteArrayInputStream(bytes));
			if (!r.legacy && !text.endsWith("\n" + END + p.size() + "\n"))
			{
				return null;
			}
			for (String k : p.stringPropertyNames())
			{
				if (named(k)) // the one key a file of zeroes made once an older client had read and written it
				{
					r.keys.put(k, p.getProperty(k));
				}
			}
			return r;
		}
		catch (IOException | IllegalArgumentException e)
		{
			System.err.println(f + " not read: " + e);
			return null;
		}
	}

	/** Whether [wholeKey] is a key at all: group.key, with no control characters. */
	static boolean named(String wholeKey)
	{
		return wholeKey.indexOf('.') > 0 && wholeKey.chars().noneMatch(Character::isISOControl);
	}

	static byte[] text(Map<String, String> keys) throws IOException
	{
		Properties p = new Properties();
		p.putAll(keys);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write((WHOLE + "\n").getBytes(StandardCharsets.ISO_8859_1));
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		p.store(body, "RuneLite plugin settings (academy)");
		out.write(body.toString("ISO-8859-1").replace("\r\n", "\n").getBytes(StandardCharsets.ISO_8859_1));
		out.write((END + p.size() + "\n").getBytes(StandardCharsets.ISO_8859_1));
		return out.toByteArray();
	}

	/** At start: the settings, from the newest good copy when the file itself is lost or broken, with what lies beside the game taken in. */
	Map<String, String> load()
	{
		synchronized (WRITING)
		{
			try (AutoCloseable lock = lock())
			{
				Read r = read(file);
				boolean lost = r == null;
				if (lost)
				{
					keepBroken();
					r = newestBackup();
				}
				Map<String, String> keys = r == null ? new HashMap<>() : r.keys;
				if (!keys.isEmpty())
				{
					backup(keys, false);
				}
				boolean imported = importBeside(keys);
				if (imported || lost && r != null)
				{
					write(file, text(keys));
					imported();
				}
				return keys;
			}
			catch (Exception e)
			{
				System.err.println("settings: " + e);
				Read r = read(file); // what can be read is played on
				return r == null ? new HashMap<>() : r.keys;
			}
		}
	}

	/**
	 * This client's [changes] (null: the key is gone) onto the disk, over what another client has written there since; what the file then
	 * holds. [mine]: every key as this client has it, for a file that is no longer there or does not read.
	 */
	Map<String, String> save(Map<String, String> changes, Map<String, String> mine) throws IOException
	{
		synchronized (WRITING)
		{
			try (AutoCloseable lock = lock())
			{
				Read r = read(file);
				if (r == null)
				{
					keepBroken();
				}
				Map<String, String> was = r == null ? null : new HashMap<>(r.keys);
				Map<String, String> keys = r == null ? new HashMap<>(mine) : r.keys;
				if (r != null && r.legacy) // an older client wrote all it had over the file: its loot is added, its gaps are not taken for resets
				{
					Map<String, String> theirs = r.keys;
					keys = new HashMap<>(mine);
					takeIn(keys, theirs, false);
				}
				if (changes.entrySet().stream().anyMatch(c -> c.getValue() == null && LootMerge.isLoot(c.getKey())) && was != null)
				{
					backup(was, true);
				}
				for (Map.Entry<String, String> c : changes.entrySet())
				{
					if (c.getValue() == null)
					{
						keys.remove(c.getKey());
					}
					else
					{
						keys.put(c.getKey(), c.getValue());
					}
				}
				boolean imported = importBeside(keys);
				if (!keys.equals(was) || r.legacy)
				{
					write(file, text(keys));
				}
				if (imported)
				{
					imported();
				}
				return keys;
			}
			catch (IOException | RuntimeException e)
			{
				throw e;
			}
			catch (Exception e)
			{
				throw new IOException(e);
			}
		}
	}

	private AutoCloseable lock()
	{
		return web() ? () -> { } : SettingsDisk.lock(new File(dir, NAME + ".lock"));
	}

	/**
	 * [theirs] into [mine]: keys mine has not; loot both have is added up, or the further one kept where one is a copy of the other
	 * ({@link LootMerge}). [newer]: theirs are the later ones, and win.
	 */
	static void takeIn(Map<String, String> mine, Map<String, String> theirs, boolean newer)
	{
		for (Map.Entry<String, String> e : theirs.entrySet())
		{
			String m = mine.get(e.getKey());
			if (m == null)
			{
				mine.put(e.getKey(), e.getValue());
			}
			else if (LootMerge.isLoot(e.getKey()))
			{
				mine.put(e.getKey(), LootMerge.merge(m, e.getValue()));
			}
			else if (newer)
			{
				mine.put(e.getKey(), e.getValue());
			}
		}
	}

	// ---- the file an older client kept beside the game

	private String besideNow()
	{
		return beside.getAbsoluteFile().toPath().normalize() + "\t" + beside.lastModified() + "\t" + beside.length();
	}

	private List<String> importedLines()
	{
		try
		{
			File f = new File(dir, IMPORTED);
			return f.isFile() ? new ArrayList<>(Files.readAllLines(f.toPath())) : new ArrayList<>();
		}
		catch (IOException e)
		{
			return new ArrayList<>();
		}
	}

	private boolean separate()
	{
		return !file.getAbsoluteFile().toPath().normalize().equals(beside.getAbsoluteFile().toPath().normalize());
	}

	/** What is beside the game and not taken in yet (an older client may still be writing there as this one takes over from it), into [keys]. */
	private boolean importBeside(Map<String, String> keys)
	{
		if (!separate() || !beside.isFile())
		{
			return false;
		}
		String now = besideNow();
		List<String> lines = importedLines();
		if (lines.contains(now))
		{
			return false;
		}
		Read r = read(beside);
		if (r == null)
		{
			return false;
		}
		String path = now.substring(0, now.indexOf('\t') + 1);
		takeIn(keys, r.keys, lines.stream().anyMatch(l -> l.startsWith(path)));
		importing = now;
		return true;
	}

	private String importing;

	/** What was taken in is on the disk: not again. */
	private void imported() throws IOException
	{
		if (importing == null)
		{
			return;
		}
		String path = importing.substring(0, importing.indexOf('\t') + 1);
		List<String> lines = importedLines();
		lines.removeIf(l -> l.startsWith(path));
		lines.add(importing);
		importing = null;
		write(new File(dir, IMPORTED), (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
	}

	// ---- copies

	private static String stamp()
	{
		return new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date());
	}

	/** The copies, oldest first (their names are their times). */
	private File[] backups()
	{
		File[] f = new File(dir, BACKUPS).listFiles((d, n) -> n.matches("\\d{8}-\\d{6}\\.properties"));
		f = f == null ? new File[0] : f;
		Arrays.sort(f);
		return f;
	}

	private Read newestBackup()
	{
		List<File> f = new ArrayList<>(Arrays.asList(backups()));
		Collections.reverse(f);
		for (File b : f)
		{
			Read r = read(b);
			if (r != null)
			{
				System.err.println("settings: read from the copy " + b.getName());
				return r;
			}
		}
		return null;
	}

	/** A file that does not read is kept aside: some of it may be wanted. */
	private void keepBroken() throws IOException
	{
		if (file.isFile() && file.length() > 0 && !web())
		{
			File to = new File(dir, BACKUPS + "/broken-" + stamp() + ".properties");
			to.getParentFile().mkdirs();
			Files.copy(file.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/** A copy of [keys]: the day's first, or now ([now]). Kept: the newest {@link #DAYS}, and each month's first for {@link #MONTHS}. */
	private void backup(Map<String, String> keys, boolean now)
	{
		if (web())
		{
			return; // a browser's storage is one thing, kept or lost whole: the world's copy is its backup
		}
		try
		{
			File[] have = backups();
			String stamp = stamp();
			if (!now && have.length > 0 && have[have.length - 1].getName().startsWith(stamp.substring(0, 8)))
			{
				return;
			}
			File to = new File(dir, BACKUPS + "/" + stamp + ".properties");
			to.getParentFile().mkdirs();
			write(to, text(keys));
			have = backups();
			Map<String, File> months = new TreeMap<>();
			for (File f : have)
			{
				months.putIfAbsent(f.getName().substring(0, 6), f);
			}
			List<File> keep = new ArrayList<>(months.values());
			keep = new ArrayList<>(keep.subList(Math.max(0, keep.size() - MONTHS), keep.size()));
			keep.addAll(Arrays.asList(have).subList(Math.max(0, have.length - DAYS), have.length));
			for (File f : have)
			{
				if (!keep.contains(f))
				{
					f.delete();
				}
			}
		}
		catch (IOException e)
		{
			System.err.println("settings: no copy kept: " + e);
		}
	}

	/** The file as it is, for a bug report. */
	public static File current()
	{
		return new File(home(), NAME);
	}
}
