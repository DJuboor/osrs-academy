package net.runelite.client.config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.plugins.loottracker.LootMerge;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Nothing a player's computer does loses the plugins' settings and history. */
public class SettingsFileTest
{
	private static final String GUARD = "loottracker.rsprofile.bean.drops_NPC_Guard";

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();
	private File dir, game;

	@Before
	public void folders() throws Exception
	{
		dir = folder.newFolder("home");
		game = folder.newFolder("game");
	}

	private static String loot(String first, String last, int kills, int... drops)
	{
		return "{\"type\":\"NPC\",\"name\":\"Guard\",\"kills\":" + kills + ",\"first\":\"" + first + "\",\"last\":\"" + last + "\",\"drops\":" + Arrays.toString(drops).replace(" ", "") + "}";
	}

	private static final String OLD = loot("2026-12-19T10:00:00Z", "2026-12-27T10:00:00Z", 100, 995, 500, 526, 100);
	private static final String NEW = loot("2026-12-28T10:00:00Z", "2027-01-01T10:00:00.5Z", 7, 995, 30, 1205, 1);

	private static int kills(String json)
	{
		return new Gson().fromJson(json, com.google.gson.JsonObject.class).get("kills").getAsInt();
	}

	private ConfigManager client()
	{
		ConfigManager c = new ConfigManager(new EventBus(), new Gson(), new SettingsFile(dir, game));
		c.load();
		return c;
	}

	private File file()
	{
		return new File(dir, SettingsFile.NAME);
	}

	/** As the clients before this wrote it. */
	private static void old(File f, Map<String, String> keys) throws Exception
	{
		Properties p = new Properties();
		p.putAll(keys);
		try (FileOutputStream out = new FileOutputStream(f))
		{
			p.store(out, "RuneLite plugin settings (academy)");
		}
	}

	@Test
	public void whatIsSetIsThereAtTheNextStart()
	{
		ConfigManager c = client();
		c.setConfiguration("a", "b", "caf\u00e9 \u2014 #end 3");
		c.setConfiguration("a", "gone", "x");
		c.unsetConfiguration("a", "gone");
		assertTrue(c.flush());
		ConfigManager next = client();
		assertEquals("caf\u00e9 \u2014 #end 3", next.getConfiguration("a", "b"));
		assertNull(next.getConfiguration("a", "gone"));
	}

	@Test
	public void aChangeIsWrittenBySoonWithoutAnybodyAsking() throws Exception
	{
		client().setConfiguration("a", "b", "c");
		for (int i = 0; i < 50 && !file().isFile(); i++)
		{
			Thread.sleep(100);
		}
		assertEquals("c", client().getConfiguration("a", "b"));
	}

	@Test
	public void aBlankedCutOrMissingFileIsReadFromTheCopy() throws Exception
	{
		ConfigManager c = client();
		c.setConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard", OLD);
		c.flush();
		client(); // the next start keeps the day's copy
		byte[] whole = Files.readAllBytes(file().toPath());
		byte[][] broken = {new byte[whole.length], new byte[0], Arrays.copyOf(whole, whole.length - 10), Arrays.copyOf(whole, 60), null};
		for (byte[] b : broken)
		{
			if (b == null)
			{
				file().delete();
			}
			else
			{
				Files.write(file().toPath(), b);
			}
			ConfigManager next = client();
			assertEquals(OLD, next.getConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard"));
			assertEquals(OLD, SettingsFile.read(file()).keys.get(GUARD));
		}
	}

	@Test
	public void aFileLostWhileTheClientRunsIsWrittenWholeAgain() throws Exception
	{
		ConfigManager c = client();
		c.setConfiguration("a", "b", "c");
		c.flush();
		Files.write(file().toPath(), new byte[500]);
		c.setConfiguration("a", "d", "e");
		c.flush();
		assertEquals("c", client().getConfiguration("a", "b"));
		assertEquals("e", client().getConfiguration("a", "d"));
	}

	@Test
	public void theKeyABlankedFileLeftIsDroppedAndNotSentToTheWorld() throws Exception
	{
		String zeroes = new String(new char[3000]);
		Map<String, String> keys = new HashMap<>();
		keys.put(zeroes, "");
		keys.put("a.b", "c");
		old(file(), keys);
		ConfigManager c = client();
		assertEquals(Map.of("a.b", "c"), c.shared());
		c.take(Map.of(zeroes, "", "a.d", "e"));
		assertEquals(Map.of("a.b", "c", "a.d", "e"), c.shared());
	}

	@Test
	public void twoClientsKeepEachOthersChanges()
	{
		ConfigManager one = client(), two = client();
		one.setConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard", OLD);
		one.setConfiguration("a", "x", "1");
		one.flush();
		two.setConfiguration("a", "y", "2");
		two.flush();
		assertEquals(OLD, two.getConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard"));
		two.unsetConfiguration("a", "x");
		two.flush();
		one.setConfiguration("a", "z", "3");
		one.flush();
		ConfigManager next = client();
		assertEquals(OLD, next.getConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard"));
		assertNull(next.getConfiguration("a", "x"));
		assertEquals("2", next.getConfiguration("a", "y"));
		assertEquals("3", next.getConfiguration("a", "z"));
	}

	@Test
	public void anOlderClientWritingOverTheFileTakesNothingAway() throws Exception
	{
		ConfigManager c = client();
		c.setConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard", OLD);
		c.setConfiguration("a", "b", "c");
		c.flush();
		String later = loot("2026-12-19T10:00:00Z", "2026-12-27T11:00:00Z", 103, 995, 530);
		old(file(), Map.of(GUARD, later)); // the client before the update, ending: three kills more, and none of the rest
		c.setRSProfile("bean");
		assertEquals(later, c.getRSProfileConfiguration("loottracker", "drops_NPC_Guard"));
		assertEquals("c", client().getConfiguration("a", "b"));
	}

	@Test
	public void everyGameFoldersHistoryIsTakenInOnce() throws Exception
	{
		old(new File(game, SettingsFile.NAME), Map.of(GUARD, OLD, "a.b", "old", "a.only", "1"));
		ConfigManager c = client();
		assertEquals(OLD, c.getConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard"));
		c.setConfiguration("a", "b", "new");
		c.flush();
		// a second download, played from with an older client
		File second = folder.newFolder("game2");
		old(new File(second, SettingsFile.NAME), Map.of(GUARD, NEW, "a.b", "other"));
		game = second;
		for (int i = 0; i < 2; i++)
		{
			ConfigManager next = client();
			assertEquals(107, kills(next.getConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard")));
			assertEquals("new", next.getConfiguration("a", "b"));
			assertEquals("1", next.getConfiguration("a", "only"));
		}
		assertTrue(new File(second, SettingsFile.NAME).isFile()); // a way back: an older client still finds its own
		// reset by the player: the folder's does not bring it back
		ConfigManager reset = client();
		reset.unsetConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard");
		reset.flush();
		assertNull(client().getConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard"));
	}

	@Test
	public void aCopyIsKeptBeforeLootIsReset()
	{
		ConfigManager c = client();
		c.setConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard", OLD);
		c.flush();
		c.unsetConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard");
		c.flush();
		File[] copies = new File(dir, SettingsFile.BACKUPS).listFiles();
		assertEquals(1, copies.length);
		assertEquals(OLD, SettingsFile.read(copies[0]).keys.get(GUARD));
	}

	@Test
	public void copiesAreKeptForTwoWeeksAndAYearOfMonths() throws Exception
	{
		File b = new File(dir, SettingsFile.BACKUPS);
		b.mkdirs();
		for (int m = 1; m <= 12; m++)
		{
			for (int d = 1; d <= 20; d++)
			{
				Files.write(new File(b, String.format("2025%02d%02d-120000.properties", m, d)).toPath(), SettingsFile.text(Map.of("a.b", "c")));
			}
		}
		Files.write(file().toPath(), SettingsFile.text(Map.of("a.b", "c")));
		client();
		List<String> left = Arrays.asList(b.list());
		assertEquals(left.toString(), 11 + 14, left.size()); // eleven months' first before the newest fourteen, this month's being one of those
		assertTrue(left.contains("20250301-120000.properties"));
		assertFalse(left.contains("20250302-120000.properties"));
	}

	@Test
	public void aWriteTheDiskRefusesIsMadeLater() throws Exception
	{
		ConfigManager c = client();
		File part = new File(dir, SettingsFile.NAME + ".part");
		assertTrue(part.mkdir());
		c.setConfiguration("a", "b", "c");
		assertFalse(c.flush());
		part.delete();
		assertTrue(c.flush());
		assertEquals("c", client().getConfiguration("a", "b"));
	}

	@Test
	public void onWindowsTheFileIsOneAUser()
	{
		assertEquals(new File(dir, "Rooscape"), SettingsFile.home("Windows 11", dir.getPath(), game, "Rooscape"));
		assertEquals(game, SettingsFile.home("Linux", dir.getPath(), game, "Rooscape"));
		assertEquals(game, SettingsFile.home("Windows 11", null, game, "Rooscape"));
	}

	/** A client ended in the middle of its writes, again and again: the file is always whole. */
	@Test
	public void aClientKilledWhileItWritesLeavesAWholeFile() throws Exception
	{
		Files.write(file().toPath(), SettingsFile.text(Map.of(GUARD, OLD)));
		for (int i = 0; i < 6; i++)
		{
			Process p = new ProcessBuilder(System.getProperty("java.home") + "/bin/java", "-cp", System.getProperty("java.class.path"), Writer.class.getName(), dir.getPath())
				.redirectError(ProcessBuilder.Redirect.DISCARD).start();
			assertEquals('w', p.getInputStream().read());
			Thread.sleep(40 + 37 * i);
			p.destroyForcibly().waitFor();
			SettingsFile.Read r = SettingsFile.read(file());
			assertEquals(OLD, r.keys.get(GUARD));
		}
	}

	public static final class Writer
	{
		public static void main(String[] a) throws Exception
		{
			SettingsFile f = new SettingsFile(new File(a[0]), new File(a[0]));
			System.out.print('w');
			System.out.flush();
			for (int i = 0; ; i++)
			{
				Map<String, String> m = new HashMap<>();
				for (int k = 0; k < 500; k++)
				{
					m.put("a.k" + k, i + "-" + "x".repeat(200));
				}
				f.save(m, m);
			}
		}
	}

	@Test
	public void twoRecordsBegunApartAreAddedUpOnce()
	{
		String both = LootMerge.merge(NEW, OLD);
		com.google.gson.JsonObject o = new Gson().fromJson(both, com.google.gson.JsonObject.class);
		assertEquals(107, kills(both));
		assertEquals("[995,530,1205,1,526,100]", o.get("drops").toString());
		assertEquals("2026-12-19T10:00:00Z", o.get("first").getAsString());
		assertEquals("2027-01-01T10:00:00.5Z", o.get("last").getAsString());
		assertEquals(both, LootMerge.merge(both, OLD));
		assertEquals(both, LootMerge.merge(both, NEW));
		assertEquals(both, LootMerge.merge(both, "junk"));
		assertEquals(OLD, LootMerge.merge("junk", OLD));
	}

	@Test
	public void aCharactersCopyHasItsOwnHistoryOnlyAndComesBackUnderANewName()
	{
		ConfigManager c = client();
		c.setConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard", OLD);
		c.setConfiguration("loottracker", "rsprofile.other", "drops_NPC_Guard", NEW);
		c.setConfiguration("loottracker", "priceType", "x");
		c.setConfiguration("bankMemory", "currentList", "[{\"account\":\"Bean\",\"world\":1,\"items\":\"995,1\"},{\"account\":\"other\",\"world\":1,\"items\":\"995,2\"}]");
		Map<String, String> copy = c.history("rsprofile.bean", true);
		assertEquals(2, copy.size());
		assertEquals("[{\"account\":\"Bean\",\"world\":1,\"items\":\"995,1\"}]", copy.get("bankMemory.currentList"));
		assertEquals(1, c.history("rsprofile.bean", false).size());

		dir = new File(dir, "another computer");
		dir.mkdirs();
		ConfigManager fresh = client();
		fresh.takeHistory("rsprofile.new_name", List.of(copy));
		fresh.takeHistory("rsprofile.new_name", List.of(copy));
		assertEquals(OLD, fresh.getConfiguration("loottracker", "rsprofile.new_name", "drops_NPC_Guard"));
		assertEquals(copy.get("bankMemory.currentList"), fresh.getConfiguration("bankMemory", "currentList"));
	}

	@Test
	public void theWorldsCopiesComeToANewComputerOnceAndWhatWasPutBackToAll()
	{
		String k = "loottracker.rsprofile.*.drops_NPC_Guard";
		Map<String, Object> answer = new HashMap<>();
		answer.put("copies", List.of(Map.of(k, NEW)));
		ConfigManager c = client();
		rt4.AcademyHistory.take(c, "rsprofile.bean", answer);
		assertEquals(NEW, c.getConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard"));
		c.unsetConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard");
		rt4.AcademyHistory.take(c, "rsprofile.bean", answer);
		assertNull("a reset stays one", c.getConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard"));
		c.setConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard", NEW);
		answer.put("restored", Map.of("dec27", Map.of(k, OLD)));
		for (int i = 0; i < 2; i++)
		{
			rt4.AcademyHistory.take(c, "rsprofile.bean", answer);
			assertEquals(107, kills(c.getConfiguration("loottracker", "rsprofile.bean", "drops_NPC_Guard")));
		}
	}
}
