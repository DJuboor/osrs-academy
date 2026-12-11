package academy.ios;

import java.io.File;
import org.robovm.apple.foundation.NSBundle;
import org.robovm.apple.foundation.NSFileManager;
import org.robovm.apple.foundation.NSPathUtilities;
import org.robovm.apple.foundation.NSUserDefaults;

/** Starts the client as a desktop launch does: its main, on the bundled config, its cache under the app's own files. */
final class Game {
	static void start() {
		String app = NSPathUtilities.getHomeDirectory(); // the app's own folder; the runtime's user.home is empty
		System.setProperty("user.home", app);
		File home = new File(app, "Library/Application Support/client");
		home.mkdirs();
		System.setProperty("clientHomeOverride", home.getPath() + "/");
		// the client reads and writes beside itself (sprites/, title/, its settings): here, with the bundle's sprites
		String bundle = NSBundle.getMainBundle().getBundlePath();
		File title = new File(home, "title");
		title.mkdirs();
		keepOnThisPhone(title);
		File[] art = new File(bundle, "title-art").listFiles(); // the login's art, where the build had it; accounts.json is the phone's own
		for (File f : art == null ? new File[0] : art) {
			try {
				java.nio.file.Path link = new File(title, f.getName()).toPath();
				java.nio.file.Files.deleteIfExists(link);
				java.nio.file.Files.createSymbolicLink(link, f.toPath());
			} catch (java.io.IOException | RuntimeException e) {
				System.err.println("academy.ios: title art not linked: " + e);
			}
		}
		try {
			java.nio.file.Path link = new File(home, "sprites").toPath();
			java.nio.file.Files.deleteIfExists(link);
			java.nio.file.Files.createSymbolicLink(link, new File(bundle, "sprites").toPath());
		} catch (java.io.IOException | RuntimeException e) {
			System.err.println("academy.ios: sprites not linked: " + e);
		}
		NSFileManager.getDefaultManager().changeCurrentDirectoryPath(home.getPath());
		System.setProperty("user.dir", home.getPath());
		rt4.AcademyPhone.on = true; // the phone app's layout
		String config = config(bundle + "/config.json", home);
		Thread t = new Thread(() -> {
			rt4.client.main(new String[] {"--config", config});
			Log.sayLastRun(); // now: the client keeps its output's last lines for a bug report
		}, "client-main");
		t.start();
	}

	/**
	 * title/ holds accounts.json, the remembered accounts' login tokens: kept out of iCloud and computer backups, and
	 * readable only once the phone has been unlocked after a restart, its files made later inheriting that (security
	 * review C9). A failure is logged: the game still starts.
	 */
	private static void keepOnThisPhone(File title) {
		try {
			new org.robovm.apple.foundation.NSURL(title).setResourceValue(org.robovm.apple.foundation.NSURLFileSystemProperty.IsExcludedFromBackup,
				org.robovm.apple.foundation.NSNumber.valueOf(true));
			org.robovm.apple.foundation.NSFileAttributes protect = new org.robovm.apple.foundation.NSFileAttributes()
				.setProtection(org.robovm.apple.foundation.NSFileProtection.CompleteUntilFirstUserAuthentication);
			NSFileManager.getDefaultManager().setAttributesForItem(protect, title.getPath());
			File accounts = new File(title, "accounts.json");
			if (accounts.isFile()) {
				NSFileManager.getDefaultManager().setAttributesForItem(protect, accounts.getPath());
			}
		} catch (Exception e) {
			System.err.println("academy.ios: title/ not kept from backups: " + e);
		}
	}

	/**
	 * The bundled config, or a copy of it on the address set in the phone's Settings (the app's page there): the worlds'
	 * address, and the agent layer's, the orb's and the wiki's where they were on the bundled one.
	 */
	private static String config(String bundled, File home) {
		String address = NSUserDefaults.getStandardUserDefaults().getString("world_address");
		address = address == null ? "" : address.trim();
		if (address.isEmpty()) {
			return bundled;
		}
		try {
			com.google.gson.JsonObject c = com.google.gson.JsonParser.parseString(
				new String(java.nio.file.Files.readAllBytes(new File(bundled).toPath()), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
			String old = c.get("ip_address").getAsString();
			c.addProperty("ip_address", address);
			c.addProperty("ip_management", address);
			for (String k : new String[] {"copilot_url", "orb_url", "wiki_url"}) {
				if (c.has(k)) {
					c.addProperty(k, c.get(k).getAsString().replace("//" + old + ":", "//" + address + ":").replace("//" + old + "/", "//" + address + "/"));
				}
			}
			// off the player's own network the account's password would cross the internet readable: only over https (R13)
			for (String k : new String[] {"copilot_url", "orb_url", "wiki_url"}) {
				if (c.has(k) && rt4.AcademyLinks.plainAway(c.get(k).getAsString())) {
					rt4.AcademyLogin.setStatus("Settings' world address ignored: not https");
					System.err.println("academy.ios: the address from Settings not used: " + c.get(k).getAsString() + " is not https");
					return bundled;
				}
			}
			File f = new File(home, "config.json");
			java.nio.file.Files.write(f.toPath(), c.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
			System.out.println("academy.ios: the world's address from Settings: " + address);
			rt4.AcademyLogin.setStatus("World address from Settings: " + address); // seen before any password is typed
			return f.getPath();
		} catch (java.io.IOException | RuntimeException e) {
			System.err.println("academy.ios: the address from Settings not used: " + e);
			return bundled;
		}
	}
}
