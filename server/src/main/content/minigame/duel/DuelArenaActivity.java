package content.minigame.duel;

import java.util.ArrayList;
import java.util.List;

import core.game.component.Component;
import core.game.activity.ActivityPlugin;
import core.game.interaction.Option;
import core.game.node.Node;
import core.game.node.entity.Entity;
import core.game.node.entity.combat.CombatStyle;
import core.game.node.entity.impl.PulseManager;
import core.game.node.entity.player.Player;
import core.game.node.entity.player.link.request.RequestType;
import core.game.world.map.Location;
import core.game.world.map.zone.ZoneBorders;
import core.game.world.map.zone.ZoneBuilder;
import core.plugin.Initializable;
import core.plugin.ClassScanner;
import core.tools.RandomFunction;

import static core.api.ContentAPIKt.*;

/**
 * Handles the Duel Arena activity.
 * @author Emperor
 * @author Vexia
 * 
 */
@Initializable
public final class DuelArenaActivity extends ActivityPlugin {

	/**
	 * The friendly duel request.
	 */
	public static final RequestType FRIEND_REQUEST = new RequestType("Sending duel offer...", ":duelfriend:", new DuelReqModule(false));

	/**
	 * The staked duel request.
	 */
	public static final RequestType STAKE_REQUEST = new RequestType("Sending duel offer...", ":duelstake:", new DuelReqModule(true));

	/**
	 * The dueling areas.
	 */
	public static final DuelArea[] DUEL_AREAS = new DuelArea[] { new DuelArea(0, new ZoneBorders(3332, 3244, 3357, 3258), false, Location.create(3345, 3251, 0)), new DuelArea(1, new ZoneBorders(3364, 3244, 3388, 3259), true, Location.create(3378, 3251, 0)), new DuelArea(2, new ZoneBorders(3333, 3224, 3357, 3239), true, Location.create(3345, 3231, 0)), new DuelArea(3, new ZoneBorders(3364, 3225, 3388, 3240), false, Location.create(3376, 3231, 0)), new DuelArea(4, new ZoneBorders(3333, 3205, 3357, 3220), false, Location.create(3346, 3212, 0)), new DuelArea(5, new ZoneBorders(3364, 3206, 3388, 3221), true, Location.create(3377, 3213, 0)) };

	/**
	 * The challenge option.
	 */
	public static final Option CHALLENGE_OPTION = new Option("Challenge", 0);

	/**
	 * The select duel type component.
	 */
	public static final Component DUEL_TYPE_SELECT = new Component(640);

	/**
	 * The overlay.
	 */
	private static final Component OVERLAY = new Component(638);

	/**
	 * The scoreboard.
	 */
	private static final String[] SCOREBOARD = new String[50];

	/**
	 * Constructs a new {@code DuelArenaActivity} {@code Object}.
	 */
	public DuelArenaActivity() {
		super("Duel arena", false, false, true);
	}

	@Override
	public boolean enter(Entity e) {
		if (e instanceof Player) {
			Player player = (Player) e;
			// academy: the tournament lobby under the arena is this activity's too, with its own overlay
			if (platform.live.Tournaments.INSTANCE.getLOBBY().insideBorder(player)) Tournament.openOverlay(player);
			else player.getInterfaceManager().openOverlay(OVERLAY);
			// academy: a duel started from outside (the Group Finder's Fight: DuelSession.academyStart teleports straight into a ring)
			// enters this zone and the ring's at once: the ring's Fight must not be put back to Challenge
			if (player.getExtension(DuelSession.class) == null) player.getInteraction().set(CHALLENGE_OPTION);
                        setVarp(player, 286, 0);
		}
		boolean entered = super.enter(e);
		// academy: and the activity's home respawn must not overwrite the ring's hospital (DuelArea.enter ran first)
		if (e instanceof Player && ((Player) e).getExtension(DuelSession.class) != null) {
			e.getProperties().safeRespawn = core.tools.RandomFunction.getRandomElement(DuelArea.RESPAWN_LOCATIONS);
		}
		return entered;
	}

	@Override
	public boolean leave(Entity e, boolean logout) {
		if (e instanceof Player) {
			Player player = (Player) e;
			player.getInterfaceManager().closeOverlay();
			player.getInteraction().remove(CHALLENGE_OPTION);
		}
		return super.leave(e, logout);
	}

	@Override
	public ActivityPlugin newInstance(Player p) throws Throwable {
		return this;
	}

	@Override
	public Location getSpawnLocation() {
		return null;
	}

	@Override
	public boolean continueAttack(Entity e, Node target, CombatStyle style, boolean message) {
		if (e.isPlayer() && e.asPlayer().getZoneMonitor().getZones().size() > 1) {
			return super.continueAttack(e, target, style, message);
		}
		return false;
	}

	@Override
	public boolean interact(Entity e, Node target, Option o) {
		if (e.isPlayer()) {
			switch (target.getId()) {
			case 3192:
				if (o.getName().equalsIgnoreCase("rated duel")) RatedDuel.INSTANCE.scoreboard(e.asPlayer()); // academy: the Ladder's kit builder
				else openScoreboard(e.asPlayer());
				return true;
			}
		}
		return super.interact(e, target, o);
	}

	@Override
	public boolean death(Entity e, Entity killer) {
		if (e.isPlayer() && e.asPlayer().getZoneMonitor().getZones().size() > 1) {
			return true;
		}
		if (e instanceof Player && killer instanceof Player) {
			e.getSkills().heal(100);
			PulseManager.cancelDeathTask(e);
			return true;
		}
		return true;
	}

	@Override
	public void configure() {
		for (DuelArea area : DUEL_AREAS) {
			ZoneBuilder.configure(area);
		}
		parseScoreboard();
		register(new ZoneBorders(3325, 3201, 3396, 3280));
		// academy: the tournament lobby under it (platform.live.Tournaments) is the arena's too: its champions take a Challenge there
		register(platform.live.Tournaments.INSTANCE.getLOBBY());
		ClassScanner.definePlugin(new DuelArea.ForfeitTrapdoorPlugin());
		ClassScanner.definePlugins(new DuelSession(null, null, false), new DuelComponentPlugin(), new ChallengeOptionPlugin());
	}

	/**
	 * Opens the scoreboard.
	 * @param player the player.
	 */
	public static void openScoreboard(Player player) {
		player.lock(2);
		parseScoreboard();
		player.getInterfaceManager().open(new Component(632));
		// academy: the RL champions standing in the lobby open the board (platform.live.Leaders), the last results after them
		java.util.List<String> lines = new java.util.ArrayList<>(platform.live.Leaders.INSTANCE.scoreboard());
		for (String s : SCOREBOARD) lines.add(s == null ? "" : s);
		for (int i = 16; i < 65; i++) {
			int index = i - 16;
			player.getPacketDispatch().sendString(index < lines.size() ? lines.get(index) : "", 632, i - 1);
		}
	}

	/**
	 * Parses the scoreboard data from the database.
	 */
	public static void parseScoreboard() {
		// academy: the last 50 results live in the server store (the SQL table this read was never set up)
		org.json.simple.JSONArray list = scoreboardEntries();
		for (int i = 0; i < SCOREBOARD.length; i++) {
			SCOREBOARD[i] = i < list.size() ? String.valueOf(list.get(i)) : null;
		}
	}

	/** academy: the stored entries, newest first. */
	private static org.json.simple.JSONArray scoreboardEntries() {
		org.json.simple.JSONObject archive = core.ServerStore.Companion.getArchive("duel-scoreboard");
		Object list = archive.get("entries");
		if (!(list instanceof org.json.simple.JSONArray)) {
			list = new org.json.simple.JSONArray();
			archive.put("entries", list);
		}
		return (org.json.simple.JSONArray) list;
	}

	/**
	 * Inserts an entry into the scoreboard.
	 * @param winner the winner.
	 * @param looser the looser.
	 */
	@SuppressWarnings("unchecked")
	public static void insertEntry(Player winner, Player looser) {
		// academy: "Winner (cb) beat Loser (cb)", newest first, the last 50 kept
		String entry = winner.getUsername() + " (" + winner.getProperties().getCurrentCombatLevel() + ") beat " + looser.getUsername() + " (" + looser.getProperties().getCurrentCombatLevel() + ")";
		org.json.simple.JSONArray list = scoreboardEntries();
		list.add(0, entry);
		while (list.size() > SCOREBOARD.length) {
			list.remove(list.size() - 1);
		}
	}

	/**
	 * Gets the dueling area.
	 * @param obstacles if we're using obstacles.
	 * @return {@code DuelArea} the area.
	 */
	public static DuelArea getDuelArea(boolean obstacles) {
		List<DuelArea> options = new ArrayList<>(20);
		for (DuelArea area : DUEL_AREAS) {
			if (!obstacles && area.isObstacles() || obstacles && !area.isObstacles()) {
				continue;
			}
			options.add(area);
		}
		return options.get(RandomFunction.random(options.size()));
	}

}
