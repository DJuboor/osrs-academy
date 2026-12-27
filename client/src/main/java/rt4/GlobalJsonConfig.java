package rt4;

import com.google.gson.Gson;

import java.io.FileReader;

public class GlobalJsonConfig {
	public static GlobalJsonConfig instance = null;

	public static void load(String path) {
		Gson gson = new Gson();

		try {
			instance = gson.fromJson(new FileReader(path), GlobalJsonConfig.class);
			instance.worldFromPorts();
			instance.home = instance.world;
			PlayerSkillXpTable.rebuild(); // academy: the level curve may differ from the default
		} catch (Exception ex) {
			System.err.println("No config.json file, using defaults");
		}
	}

	// ----

	String ip_management;
	String ip_address;
	int world;
	int world_number; // academy: the number players see for that world (deploy/config.py's `number`); 0: unknown, the id is shown
	int server_port;
	int wl_port;
	int js5_port;
	boolean mouseWheelZoom = GlobalConfig.MOUSEWHEEL_ZOOM;
	public String pluginsFolder = "plugins"; // academy: the old plugins' folder, read for their on/off (LegacyPluginSettings)
	double xp_curve_divisor = 7.0; // academy: the config's world's level curve, until the world played says its own (xpCurveDivisor); see PlayerSkillXpTable
	int tick_ms = 600; // academy: the config's world's game tick, until the world played says its own (tickMs); movement is paced to it (NpcList.processMovement)

	int draw_distance = 40; // academy: tiles drawn around the camera in SD (the client's own was 25; the loaded map allows ~50)

	String copilot_url; // academy: the agent layer the co-pilot tab reads; default http://<ip_address>:<7790 + world>

	// academy: the world the config was written for. The phone plays every world from one config, whose copilot_url is that
	// world's agent layer (the tailnet's https for it): after a hop (AcademyHop sets world) the world's own port is asked,
	// or Beta's tests and a bug report went to that world, which knew no such login
	private transient int home;

	/**
	 * A config written as world 0 with the world's own game port as server_port (deploy/config.py's old form)
	 * in the form the world hopper reads (AcademyHop.port is server_port + id): the base port and the world's id. Read the
	 * old way, the hopper asked every world at 43600 + id, which nothing answers, and listed them all OFF.
	 */
	void worldFromPorts() {
		if (world == 0 && wl_port > GlobalConfig.DEFAULT_PORT) {
			world = wl_port - GlobalConfig.DEFAULT_PORT;
			server_port = GlobalConfig.DEFAULT_PORT;
		}
	}

	/** academy: the number players see for world [id] while the world list hasn't come yet: the config's own world's. */
	static int homeNumber(int id) {
		return instance != null && instance.world_number > 0 && id == instance.home ? instance.world_number : id;
	}

	public static String agentUrl() {
		// a public host's names (https://w<id>.play.<domain>, deploy/config.py public_url): the world hopped to, phone or
		// desktop, by its own name, since its agent port answers only on that machine
		java.util.regex.Matcher m = instance != null && instance.copilot_url != null
			? java.util.regex.Pattern.compile("^(https://w)" + instance.home + "(\\..*?)/*$").matcher(instance.copilot_url) : null;
		if (m != null && m.matches()) {
			return m.group(1) + instance.world + m.group(2);
		}
		// any other address is one world's own: the desktop keeps it; the phone, hopped away, asks the world at its port
		if (instance != null && instance.copilot_url != null && !(AcademyPhone.on && instance.world != instance.home)) {
			return instance.copilot_url.replaceAll("/+$", "");
		}
		String host = instance != null && instance.ip_address != null ? instance.ip_address : "127.0.0.1";
		return "http://" + host + ":" + (7790 + (instance != null ? instance.world : 0));
	}

	String orb_url; // academy: the orb (the World settings' preset endpoint); default the world's agent layer. An owner's changes are sent only over https or to this machine, so a world on another machine sets an https address here

	public static String orbUrl() {
		if (instance != null && instance.orb_url != null) {
			return instance.orb_url.replaceAll("/+$", "");
		}
		return agentUrl();
	}

	String wiki_url; // academy: the wiki the banner under the world map orb opens; default http://<ip_address>:7810 (the server's wiki/)

	public static String wikiUrl() {
		if (instance != null && instance.wiki_url != null) {
			return instance.wiki_url.replaceAll("/+$", "");
		}
		return "http://" + (instance != null && instance.ip_address != null ? instance.ip_address : "127.0.0.1") + ":7810";
	}

	String invite_note; // academy: a last line for the Friends list's Share invite (how a private world is reached); none by default
	String site_url; // academy: the public website, whose /download page the Friends list's Share copies (AcademyFriends); unset: the world's own download links

	public static String siteUrl() {
		return instance != null && instance.site_url != null ? instance.site_url.replaceAll("/+$", "") : null;
	}

	String discord_url; // academy: the community's Discord, which the login screen's button opens (config.yaml web.discord); unset: AcademyLinks.DISCORD

	public static String discordUrl() {
		return instance != null && instance.discord_url != null && !instance.discord_url.isEmpty() ? instance.discord_url : AcademyLinks.DISCORD;
	}

	boolean ai_play = true; // academy: players' own AIs play on this world (config.yaml defaults.ai_play); false: the client shows no AI play (AcademyAiPlay)

	public static boolean aiPlay() {
		return instance == null || instance.ai_play;
	}

	String brand; // academy: the server's name for the window title and the Friends list's Share (config.yaml web.name); unset: OSRS Academy

	public static String brand() {
		return instance != null && instance.brand != null && !instance.brand.isEmpty() ? instance.brand : "OSRS Academy";
	}

	String world_name; // academy: the world's name for the window title (deploy/config.py client) until the world list names it

	public static String worldName() {
		return instance != null ? instance.world_name : null;
	}

	boolean update_check; // academy: at launch, stage the world's shipped client jar beside this one when they differ (AcademyUpdate); the friends' bundle turns it on

	public static boolean updateCheck() {
		return instance != null && instance.update_check;
	}

	String update_url; // academy: where the client's files are served apart from the world (version.json, <build>/client.jar: deploy/client_files.py), asked before the world (AcademyUpdate); default site_url's /client, where a public host's proxy serves them

	public static String updateUrl() {
		if (instance != null && instance.update_url != null) {
			return instance.update_url.replaceAll("/+$", "");
		}
		String site = siteUrl();
		return site == null ? null : site + "/client"; // the installs from before update_url: a site_url is a public host's (deploy/config.py friends)
	}

	/** All Settings' draw distance, over config.json's (0: none set). */
	public static int drawDistanceOverride = 0;

	public static int drawDistance() {
		int d = drawDistanceOverride > 0 ? drawDistanceOverride : instance != null && instance.draw_distance > 0 ? instance.draw_distance : 40;
		return Math.max(25, Math.min(50, d));
	}

	private static final int VARP_TICK = 3991, VARP_CURVE = 3992; // the server's Access: its tick in ms, its level curve's divisor in hundredths

	/**
	 * The world played says its own tick and level curve as the player logs in: the config is one world's, and players go
	 * from it to every other. Paced to Express's tick, a run on Normal crossed its two tiles early and stood until the next.
	 */
	static void varpReceived(int id) {
		if (id == VARP_TICK || id == VARP_CURVE) {
			worldSaid();
		}
	}

	static void worldSaid() {
		net.runelite.api.Constants.GAME_TICK_LENGTH = tickMs();
		PlayerSkillXpTable.follow();
	}

	public static int tickMs() {
		int said = VarpDomain.varp[VARP_TICK];
		return said > 0 ? said : instance != null && instance.tick_ms > 0 ? instance.tick_ms : 600;
	}

	public static double xpCurveDivisor() {
		int said = VarpDomain.varp[VARP_CURVE];
		return said > 0 ? said / 100.0 : instance != null && instance.xp_curve_divisor > 0 ? instance.xp_curve_divisor : 7.0;
	}
}
