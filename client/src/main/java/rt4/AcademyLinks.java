package rt4;

import java.net.URI;

/**
 * academy: the Discord's address, and what the phone app lets a world send it to, and where it lets its Settings point it. A link
 * opens only when it is http or https on one of this config's own hosts (the agent layer's, the orb's, the wiki's, the
 * website's, or a name under the website's domain); any other scheme (tel:, a custom app's) or host is dropped. The
 * world address typed in the phone's Settings is taken as given only on the player's own network; elsewhere the
 * services must be https, or the account's password would cross the internet readable.
 */
public final class AcademyLinks {
	/** The community's Discord where the client's config names none (GlobalJsonConfig.discordUrl): the desktop login screen's button opens it. */
	static final String DISCORD = "https://discord.gg/pMwCrBfNNs";

	private AcademyLinks() {
	}

	/** Whether [url] may be opened: http(s) on one of [ownUrls]' hosts, or under [site]'s domain. */
	static boolean own(String url, String site, String... ownUrls) {
		String host = host(url, true);
		if (host == null) {
			return false;
		}
		String siteHost = host(site, true);
		if (siteHost != null && (host.equals(siteHost) || host.endsWith("." + siteHost))) {
			return true;
		}
		for (String u : ownUrls) {
			if (host.equals(host(u, true))) {
				return true;
			}
		}
		return false;
	}

	/** [own] against this client's config. */
	public static boolean own(String url) {
		return own(url, GlobalJsonConfig.siteUrl(), GlobalJsonConfig.agentUrl(), GlobalJsonConfig.orbUrl(), GlobalJsonConfig.wikiUrl());
	}

	/** An address on the player's own network (or a Tailscale one): loopback, the private ranges, .local, 100.64/10, ts.net. */
	public static boolean local(String address) {
		String a = address.trim().toLowerCase();
		if (a.equals("localhost") || a.endsWith(".local") || a.endsWith(".ts.net") || a.startsWith("127.") || a.startsWith("10.") || a.startsWith("192.168.")) {
			return true;
		}
		String[] p = a.split("\\.");
		try {
			int x = Integer.parseInt(p[0]), y = p.length > 1 ? Integer.parseInt(p[1]) : -1;
			return x == 172 && y >= 16 && y <= 31 || x == 100 && y >= 64 && y <= 127;
		} catch (NumberFormatException e) {
			return false;
		}
	}

	/** Whether [url] is plain http to a host off the player's own network. */
	public static boolean plainAway(String url) {
		String host = host(url, false);
		return url != null && url.startsWith("http://") && host != null && !local(host);
	}

	private static String host(String url, boolean webOnly) {
		try {
			URI u = new URI(url);
			String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase();
			if (webOnly && !scheme.equals("http") && !scheme.equals("https")) {
				return null;
			}
			return u.getHost() == null ? null : u.getHost().toLowerCase();
		} catch (Exception e) {
			return null;
		}
	}
}
