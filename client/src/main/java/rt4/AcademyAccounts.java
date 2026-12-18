package rt4;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * academy: the accounts this computer remembers (title/accounts.json, readable by this user alone), per world address
 * ("host:world"): each a name, the world's login token when "Remember me" was ticked (never a password), and when it last
 * played; the most recent first. In place of title/last-login.json (its name is taken over once and the file deleted, with
 * any password an older client kept in it) and RememberMyLogin's name in the plugins' storage.
 *
 * Worlds that take the same logins (one account group: live, Beta, Questing, Normal) keep one list, under the group's
 * lowest world: a world list that names the group ([group]) files each of its worlds there and merges what they had,
 * and the file remembers it for the next start (Beta showed none of Express's accounts).
 */
public final class AcademyAccounts {
	static final String FILE = "title/accounts.json";
	static final String OLD_FILE = "title/last-login.json";

	/** One remembered account. */
	public static final class Account {
		public String name;
		public String token; // null: the name only (the next login asks for the password)
		public long lastPlayed;
		/** The character of this account last chosen or played (its name; null: the account's own) and its world
		 *  (0: none yet): what Welcome back shows and plays (character first, then the world). */
		public String character;
		public int world;

		Account(String name, String token, long lastPlayed) {
			this.name = name;
			this.token = token;
			this.lastPlayed = lastPlayed;
		}
	}

	/** What the file holds. */
	static final class Data {
		boolean remember = true; // the Remember me tick, as the player last left it
		Map<String, List<Account>> worlds = new LinkedHashMap<>();
		String computer; // the world's token for this computer, once an account gave its two-factor code here; it names none of them
		Map<String, String> groups = new LinkedHashMap<>(); // a world address -> the address its group's accounts are kept under
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private Data data = new Data();

	static AcademyAccounts parse(String json) {
		AcademyAccounts a = new AcademyAccounts();
		try {
			Data d = GSON.fromJson(json, Data.class);
			if (d != null && d.worlds != null) {
				a.data = d;
			}
		} catch (JsonSyntaxException e) { // a broken file is a fresh start, not a crash at the title screen
		}
		if (a.data.groups == null) {
			a.data.groups = new LinkedHashMap<>();
		}
		a.data.worlds.values().removeIf(l -> l == null);
		for (List<Account> l : a.data.worlds.values()) {
			l.removeIf(x -> x == null || x.name == null || x.name.trim().isEmpty());
		}
		return a;
	}

	String json() {
		return GSON.toJson(data) + "\n";
	}

	/** The folder the file is kept under: [dir]'s answer for this computer. */
	public static File dir() {
		return dir(System.getProperty("os.name", ""), System.getenv("LOCALAPPDATA"), new File("."));
	}

	/**
	 * Beside the game ([here]: the Mac app's Application Support, the phone's own files), except on Windows: there the
	 * game's folder is wherever the zip was unpacked (the Desktop, Documents, a shared drive) and a file's permissions are
	 * not this user's alone, so the tokens go under %LOCALAPPDATA%\<the client's brand: OSRS Academy>, the file beside
	 * the game moved there once.
	 */
	static File dir(String os, String localAppData, File here) {
		if (!os.startsWith("Windows") || localAppData == null || localAppData.isEmpty()) {
			return here;
		}
		File dir = new File(localAppData, GlobalJsonConfig.brand());
		File was = new File(here, FILE), now = new File(dir, FILE);
		try {
			if (was.isFile() && !now.exists()) {
				now.getParentFile().mkdirs();
				Files.move(was.toPath(), now.toPath());
			}
		} catch (IOException e) {
			System.err.println("academy login: the accounts stay beside the game: " + e);
			return here;
		}
		return dir;
	}

	/** The file, with last-login.json's name taken over for [world] the first time (its password, if any, is dropped). */
	public static AcademyAccounts load(File dir, String world) {
		File f = new File(dir, FILE), old = new File(dir, OLD_FILE);
		AcademyAccounts a = new AcademyAccounts();
		try {
			if (f.isFile()) {
				a = parse(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
			}
			if (old.isFile()) {
				String name = oldName(new String(Files.readAllBytes(old.toPath()), StandardCharsets.UTF_8));
				if (!name.isEmpty() && a.list(world).isEmpty()) {
					a.list(world).add(new Account(name, null, 0L));
				}
				a.save(dir);
				Files.delete(old.toPath());
			}
		} catch (IOException e) {
			System.err.println("academy login: " + e);
		}
		return a;
	}

	/** The name in a last-login.json; whatever else it holds (a remembered password) is not read. */
	static String oldName(String s) {
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"username\"\\s*:\\s*\"([^\"]*)\"").matcher(s);
		return m.find() ? m.group(1).trim() : "";
	}

	/** Writes the file, readable and writable by this user only (it holds tokens). */
	public void save(File dir) {
		File f = new File(dir, FILE);
		try {
			if (f.getParentFile() != null) {
				f.getParentFile().mkdirs();
			}
			if (!f.exists()) {
				f.createNewFile();
			}
			f.setReadable(false, false);
			f.setWritable(false, false);
			f.setReadable(true, true);
			f.setWritable(true, true);
			Files.write(f.toPath(), json().getBytes(StandardCharsets.UTF_8));
		} catch (IOException e) {
			System.err.println("academy login: could not remember the accounts: " + e);
		}
	}

	private List<Account> list(String world) {
		return data.worlds.computeIfAbsent(data.groups.getOrDefault(world, world), k -> new ArrayList<>());
	}

	/**
	 * [worlds] (addresses, the group's lowest first) take the same logins: each is filed under the first, and what it
	 * kept is merged in (one per name: the latest played, with a token if either had one). True when anything changed.
	 */
	public boolean group(List<String> worlds) {
		if (worlds.isEmpty()) {
			return false;
		}
		String home = worlds.get(0);
		boolean changed = false;
		for (String w : worlds) {
			if (!home.equals(data.groups.put(w, home))) {
				changed = true;
			}
			List<Account> theirs = w.equals(home) ? null : data.worlds.remove(w);
			if (theirs == null) {
				continue;
			}
			changed = true;
			List<Account> ours = list(home);
			for (Account a : theirs) {
				Account have = find(home, a.name);
				if (have == null) {
					ours.add(a);
					continue;
				}
				Account newer = a.lastPlayed > have.lastPlayed ? a : have, older = newer == a ? have : a;
				have.lastPlayed = newer.lastPlayed;
				have.token = newer.token != null ? newer.token : older.token;
			}
			ours.sort((x, y) -> Long.compare(y.lastPlayed, x.lastPlayed));
		}
		return changed;
	}

	public boolean remember() {
		return data.remember;
	}

	public void setRemember(boolean on) {
		data.remember = on;
	}

	/** This computer's token, which the worlds take with a right password in place of a two-factor code; "" before it has one. */
	public String computer() {
		return data.computer == null ? "" : data.computer;
	}

	public void setComputer(String token) {
		data.computer = token;
	}

	/** Every account remembered for [world], the most recent first. */
	public List<Account> all(String world) {
		return new ArrayList<>(list(world));
	}

	/** The accounts with a token: one click each. */
	public List<Account> oneClick(String world) {
		List<Account> out = new ArrayList<>();
		for (Account a : list(world)) {
			if (a.token != null) {
				out.add(a);
			}
		}
		return out;
	}

	public Account find(String world, String name) {
		for (Account a : list(world)) {
			if (a.name.equalsIgnoreCase(name.trim()) || key(a.name).equals(key(name))) {
				return a;
			}
		}
		return null;
	}

	public static String key(String name) {
		return name.trim().toLowerCase().replace(' ', '_');
	}

	/** A login went through: the account goes first (a new name joins with no token), its token kept. */
	public void played(String world, String name, long now) {
		Account a = find(world, name);
		list(world).remove(a);
		if (a == null) {
			a = new Account(name.trim(), null, now);
		}
		a.lastPlayed = now;
		list(world).add(0, a);
	}

	/** [name]'s chosen character is [character], last on world [id] (0 keeps the world it had). */
	public void setCharacter(String world, String name, String character, int id) {
		Account a = find(world, name);
		if (a != null) {
			a.character = character;
			if (id > 0) {
				a.world = id;
			}
		}
	}

	public void setToken(String world, String name, String token) {
		Account a = find(world, name);
		if (a != null) {
			a.token = token;
		}
	}

	/** "Remove from this computer": the account goes from the list; the token it had, for the world to revoke. */
	public String remove(String world, String name) {
		Account a = find(world, name);
		if (a == null) {
			return null;
		}
		list(world).remove(a);
		return a.token;
	}
}
