package content.area.tzhaar;

import core.game.event.NPCKillEvent;
import core.game.activity.ActivityPlugin;
import content.data.BossKillCounter;
import core.game.interaction.Option;
import core.game.node.Node;
import core.game.node.entity.Entity;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.node.entity.player.link.diary.DiaryType;
import core.game.node.item.GroundItemManager;
import core.game.node.item.Item;
import core.game.node.scenery.Scenery;
import core.game.system.task.Pulse;
import core.game.world.map.Location;
import core.game.world.map.build.DynamicRegion;
import core.game.world.map.zone.ZoneRestriction;
import core.plugin.Initializable;
import core.tools.RandomFunction;
import core.game.world.GameWorld;
import core.game.world.repository.Repository;
import org.rs09.consts.NPCs;

import java.util.ArrayList;
import java.util.List;

/**
 * Handles the Tzhaar Fight caves plugin.
 * @author Emperor
 */
@Initializable
public final class TzhaarFightCavesPlugin extends ActivityPlugin {

	/**
	 * The waves data.
	 */
	private static final int[][] WAVES = { { 2734, 0 }, { 2736, 2 }, { 2739, 6 }, { 2741, 14 }, { 2743, 30 }, { 2745, 62 } };

	/**
	 * The spawn location offsets: north-west, centre, south-west, south-east, south.
	 * academy: the first four are as found; the south one was a tile north of the centre (38, 47) where OSRS has none, moved
	 * south (the OSRS wiki's rotation map names NW, C, SW, SE and S; no source gives the tiles).
	 */
	public static final Location[] SPAWN_LOCATIONS = { Location.create(8, 44, 0), Location.create(28, 28, 0), Location.create(5, 9, 0), Location.create(46, 21, 0), Location.create(30, 10, 0), };

	private static final int NW = 0, C = 1, SW = 2, SE = 3, S = 4;

	/**
	 * academy: the spawn cycle (OSRS wiki, TzHaar Fight Cave: "SE, SW, C, NW, SW, SE, S, NW, C, SE, SW, S, NW, C, S"). Each wave's
	 * strongest monster spawns at the next place in it from where the last wave's did, the others at the places after,
	 * strongest first; a run starts at a random place in it. TzTok-Jad lands at the cycle's next place, which is where wave
	 * 3's Tz-Kek and wave 62's second (in OSRS, off-coloured) Ket-Zek spawned (OSRS wiki, TzHaar Fight Cave).
	 */
	static final int[] SPAWN_CYCLE = { SE, SW, C, NW, SW, SE, S, NW, C, SE, SW, S, NW, C, S };

	/**
	 * academy: wave 62's second Ket-Zek, the one where TzTok-Jad lands: a Ket-Zek in every way but a lighter look (the cache's
	 * NPC 8728, from 2743), OSRS's off-coloured tell, which the 2009 cache's two identical Ket-Zeks lack.
	 */
	public static final int PALE_KET_ZEK = 8728;

	/**
	 * academy: the monsters of a wave (0 for the first), strongest first: each kind is worth 2^k - 1 (Tz-Kih 1, Tz-Kek 3,
	 * Tok-Xil 7, Yt-MejKot 15, Ket-Zek 31, Jad 63), at most two of a kind, and wave n's add up to n (the 2009 wiki's
	 * wave breakdown; its list drops wave 5's 45, 22, 22, which the count of 63 and OSRS's table have).
	 */
	public static List<Integer> waveNpcs(int wave) {
		List<Integer> ids = new ArrayList<>();
		int count = wave;
		for (int i = WAVES.length - 1; i >= 0; i--) {
			if (count >= WAVES[i][1]) {
				if (count > WAVES[i][1] * 2) {
					ids.add(WAVES[i][0] + 1);
					count -= (WAVES[i][1] + 1);
				}
				ids.add(WAVES[i][0]);
				count -= WAVES[i][1] + 1;
			}
		}
		if (wave == 61) {
			ids.set(1, PALE_KET_ZEK);
		}
		return ids;
	}

	/**
	 * academy: where the k-th monster (strongest first) of a wave spawns, as an index into {@link #SPAWN_LOCATIONS}, for a run
	 * whose cycle starts at [rotation].
	 */
	public static int spawnSpot(int rotation, int wave, int k) {
		return SPAWN_CYCLE[(rotation + wave + k) % SPAWN_CYCLE.length];
	}

	/**
	 * academy: the Tokkul for a run that ended after [waves] waves (OSRS wiki, from Mod Kieren: 2 + 4 + ... = N(N + 1), and 4,000
	 * more for TzTok-Jad: 8,032 in all, the 2009 wiki's "8,000 Tokkul").
	 */
	public static int tokkul(int waves) {
		return waves * (waves + 1) + (waves >= 63 ? 4000 : 0);
	}

	/**
	 * academy: the attribute naming the cave a player fights in now (the newest, when a restart puts it in another).
	 */
	public static final String CAVE = "fc:cave";

	/**
	 * The currently active NPCs.
	 */
	public List<NPC> activeNPCs = new ArrayList<>(20);

	/**
	 * Constructs a new {@code TzhaarFightCavesPlugin} {@code Object}.
	 */
	public TzhaarFightCavesPlugin() {
		this(null);
	}

	/**
	 * Constructs a new {@code TzhaarFightCavesPlugin} {@code Object}.
	 * @param player The player.
	 */
	public TzhaarFightCavesPlugin(Player player) {
		super("fight caves", true, true, true, ZoneRestriction.CANNON, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.FOLLOWERS);
		super.player = player;
	}

	@Override
	public void register() {
		try {
			new TzhaarFightCaveNPC().newInstance(null);
		} catch (Throwable e) {
			e.printStackTrace();
		}
	}

	@Override
	public boolean canLogout(Player p) {
		if (!p.getAttribute("fc_safe_logout", false)) {
			p.setAttribute("fc_safe_logout", true);
			p.getPacketDispatch().sendMessage("<col=4C0E00>Your logout request has been received. The minigame will be paused at the end");
			p.getPacketDispatch().sendMessage("<col=4C0E00>of this wave.");
			p.getPacketDispatch().sendMessage("<col=4C0E00>If you try to logout before that, you will have to repeat this wave.");
			return false;
		}
		return super.canLogout(p);
	}

	@Override
	public boolean start(final Player player, boolean login, Object... args) {
		player.getAchievementDiaryManager().finishTask(player, DiaryType.KARAMJA, 0, 8);
		this.player = player;
		player.setAttribute(CAVE, this);
		player.lock(3);
		int offsetX = player.getAttribute("fc_offset", 45 << 8) >> 8;
		int offsetY = player.getAttribute("fc_offset", 61) & 0xff;
		player.removeAttribute("fc_offset");
		player.getProperties().setTeleportLocation(getBase().transform(offsetX, offsetY, 0));
		Pulse pulse;
		boolean practice = player.getAttribute("fc_practice_jad", false);
		if (!login && !practice) {
			// academy: the fight_caves_wave dial (31 in Express: Ket-Zek's first wave) is the wave a run starts on
			final int wave = startWave() - 1;
			player.setAttribute("fc_wave", wave);
			player.getWalkingQueue().reset();
			pulse = new Pulse(1, player) {
				int count = 0;

				@Override
				public boolean pulse() {
					if (count++ == 0) {
						player.getWalkingQueue().reset();
						player.getWalkingQueue().addPath(getBase().getX() + 44, getBase().getY() + 49, true);
						player.getWalkingQueue().addPath(getBase().getX() + 32, getBase().getY() + 32, true);
						String from = startLine(); // academy: said where a run does not start at wave 1
						if (from == null) player.getDialogueInterpreter().sendDialogues(2617, null, "You're on your own now, JalYt.", "Prepare to fight for your life!");
						else player.getDialogueInterpreter().sendDialogues(2617, null, "You're on your own now, JalYt.", "Prepare to fight for your life!", from);
					} else if (count == 16) {
						spawnWave(wave);
						return true;
					}
					return false;
				}
			};
		} else {
			if (practice) {
				player.setAttribute("fc_wave", 62);
			}
			if (player.getAttribute("fc_wave", 0) == 62) {
				player.getDialogueInterpreter().sendDialogues(2617, null, "Look out, here comes TzTok-Jad!");
			}
			pulse = new Pulse(16, player) {
				@Override
				public boolean pulse() {
					spawnWave(player.getAttribute("fc_wave", 0));
					return true;
				}
			};
		}
		player.setAttribute("fc:pulse", pulse);
		GameWorld.getPulser().submit(pulse);
		return true;
	}

	/**
	 * Leaves the fight caves activity.
	 * @param player The player.
	 * @param wave The current wave.
	 */
	public void leave(Player player, int wave) {
		for (NPC n : new ArrayList<>(activeNPCs)) n.clear(); // academy: the wave goes too (a death's, Jad's healers): it had stood in the region for good
		activeNPCs.clear();
		player.getProperties().setTeleportLocation(getSpawnLocation());
		boolean practice = player.getAttribute("fc_practice_jad", false);
		if (wave == 63) {
			if (!practice) {
				content.system.CollectionLog.obtain(player, 6570, 1); // academy: the collection log's Fight Caves
				content.boss.UniqueDrop.got(player, java.util.List.of(new Item(6570))); // academy
				if (!player.getInventory().add(new Item(6570))) {
					GroundItemManager.create(new Item(6570), getSpawnLocation(), player);
				}
			} else {
				// give player the appearance fee back
				int amount = 8000;
				if (!player.getInventory().add(new Item(6529, amount))) {
					GroundItemManager.create(new Item(6529, amount), getSpawnLocation(), player);
				}
			}
			player.getPacketDispatch().sendMessage("You were victorious!");
			if (!practice) {
				BossKillCounter.addToBossKillCount(player, NPCs.TZTOK_JAD_2745);
				player.getDialogueInterpreter().sendDialogues(2617, null, "You even defeated TzTok-Jad, I am most impressed!", "Please accept this gift as a reward.");
				Repository.sendNews(player.getUsername() + " has been victorious in defeating TzTok-Jad for a firecape!");
			} else {
				player.getDialogueInterpreter().sendDialogues(2617, null, "You defeated TzTok-Jad. I am most impressed!", "Here is you TokKul back.", "Maybe next time you do all training, and get real reward...");
			}
		} else if (wave <= 1) {
			player.getDialogueInterpreter().sendDialogues(2617, null, "Well I suppose you tried... better luck next time.");
		} else {
			if (!practice) {
				player.getDialogueInterpreter().sendDialogues(2617, null, "Well done in the cave, here, take TokKul as reward.");
			} else {
				player.getDialogueInterpreter().sendDialogues(2617, null, "You both impatient and also failure.", "Better luck next time.");
			}
		}

		if (!practice) {
			int amount = tokkul(wave);
			if (amount > 0 && !player.getInventory().add(new Item(6529, amount))) {
				GroundItemManager.create(new Item(6529, amount), getSpawnLocation(), player);
			}
		}

	}

	@Override
	public boolean enter(final Entity e) {
		e.setAttribute("fight_caves", true);
		return super.enter(e);
	}

	@Override
	public boolean startDeath(Entity e, Entity killer) {
		if (platform.rl.Caves.intercept(e)) return false; // academy: an RL fight's death ends its episode, not the run
		return super.startDeath(e, killer);
	}

	@Override
	public boolean leave(final Entity e, boolean logout) {
		unregisterRegion(region.getId());
		// academy: this cave's monsters go with it (they stood in a region nobody would come back to)
		for (NPC n : new ArrayList<>(activeNPCs)) n.clear();
		activeNPCs.clear();
		// academy: a player put straight into a new cave (an RL episode's restart) leaves this one after the new one began:
		// the run's state is the new cave's now
		if (player.getAttribute(CAVE, null) != this) {
			return super.leave(e, logout);
		}
		if (logout) {
			Location l = player.getLocation();
			player.setAttribute("/save:fc_offset", (l.getX() - getBase().getX()) << 8 | (l.getY() - getBase().getY()));
		} else {
			player.removeAttribute("fc_offset");
			player.removeAttribute("fc_wave");
			player.removeAttribute("fc_rotation");
			player.removeAttribute("fc_practice_jad");
			player.removeAttribute("fc_safe_logout");
			player.removeAttribute(CAVE);
			Pulse pulse = player.getAttribute("fc:pulse");
			if (pulse != null) {
				pulse.stop();
				player.removeAttribute("fc:pulse");
			}
		}
		player.removeAttribute("fight_caves");
		return super.leave(e, logout);
	}

	@Override
	public boolean death(Entity e, Entity killer) {
		if (e instanceof NPC) {
			NPC n = (NPC) e;
			if (n.getId() == 2736 || n.getId() == 2737) {
				new TzhaarFightCaveNPC(2738, n.getLocation(), this).init();
				new TzhaarFightCaveNPC(2738, n.getLocation().transform(1, 0, 0), this).init();
			}
			if (activeNPCs.contains(n)) {
				activeNPCs.remove(n);
				if (n.getId() == 2745) {
					player.setAttribute("/save:fc_wave", 63);
					leave((Player) killer, 63);
				} else if (activeNPCs.isEmpty()) {
					final int wave = player.getAttribute("fc_wave", 0) + 1;
					player.setAttribute("/save:fc_wave", wave);
					if (player.getAttribute("fc_safe_logout", false)) {
						player.getPacketDispatch().sendLogout();
					} else {
						if (wave == 62) {
							player.getDialogueInterpreter().sendDialogues(2617, null, "Look out, here comes TzTok-Jad!");
						}
						Pulse pulse = new Pulse(9, player) {
							@Override
							public boolean pulse() {
								spawnWave(wave);
								return true;
							}
						};
						player.setAttribute("fc:pulse", pulse);
						GameWorld.getPulser().submit(pulse);
					}
				}
			}
			e.clear();
		} else {
			leave((Player) e, e.getAttribute("fc_wave", 0));
		}

		/* Kludge to fix this plugin overriding the base NPC death finalization
		 * resulting in not dispatching the proper NPC kill event. */
		if (e instanceof NPC)
			killer.dispatch(new NPCKillEvent(e.asNpc()));
		return true;
	}

	/** academy: the wave a run starts on, 1 to 63 (the fight_caves_wave dial: 31 in Express, Ket-Zek's first). */
	public static int startWave() {
		return Math.max(1, Math.min(63, ((Number) platform.scaling.Preset.INSTANCE.getDials().get("fight_caves_wave")).intValue()));
	}

	/** academy: what TzHaar-Mej-Jal says of where the fight starts, before a player goes in and as they do; null where it starts at wave 1. */
	public static String startLine() {
		return startWave() <= 1 ? null : "Here the fight starts at wave " + startWave() + " of 63.";
	}

	/**
	 * Spawns the wave for the player.
	 * @param wave The wave to spawn.
	 */
	public void spawnWave(int wave) {
		// academy: a wave comes only into the cave its player fights in now: not after a logout (the login's cave brings it), nor
		// into a cave the player was put out of before it entered (an RL episode's restart, a logout before the teleport landed)
		if (!player.isActive() || player.getAttribute(CAVE, null) != this) {
			return;
		}
		player.setAttribute("/save:fc_wave", wave);
		// academy: the run's place in the spawn cycle, kept over a logout
		int rotation = player.getAttribute("fc_rotation", -1);
		if (rotation < 0) {
			rotation = RandomFunction.random(SPAWN_CYCLE.length);
			player.setAttribute("/save:fc_rotation", rotation);
		}
		List<Integer> ids = waveNpcs(wave);
		for (int k = 0; k < ids.size(); k++) {
			spawn(ids.get(k), spawnSpot(rotation, wave, k));
		}
		player.getPacketDispatch().sendMessage("Current wave: " + (wave + 1) + ".");
	}

	/**
	 * Spawns a tzhaar NPC at a random one of the spawn places (Jad's healers).
	 * @param npcId The NPC.
	 * @return The NPC.
	 */
	public TzhaarFightCaveNPC spawn(int npcId) {
		return spawn(npcId, RandomFunction.random(SPAWN_LOCATIONS.length));
	}

	/**
	 * academy: spawns a tzhaar NPC at a spawn place, on its tile (no scatter: a scattered Jad could land in a rock).
	 */
	public TzhaarFightCaveNPC spawn(int npcId, int spot) {
		TzhaarFightCaveNPC npc = new TzhaarFightCaveNPC(npcId, getBase().transform(SPAWN_LOCATIONS[spot]), this);
		npc.init();
		return npc;
	}

	@Override
	public boolean interact(Entity e, Node target, Option option) {
		if (target instanceof Scenery && ((Scenery) target).getId() == 9357) {
			leave((Player) e, e.getAttribute("fc_wave", 0));
			player.removeAttribute("fc_wave");
			player.removeAttribute("fc_offset");
			player.removeAttribute("fc_practice_jad");
			return true;
		}
		return false;
	}

	@Override
	public ActivityPlugin newInstance(Player p) throws Throwable {
		return new TzhaarFightCavesPlugin(p);
	}

	@Override
	public Location getSpawnLocation() {
		return Location.create(2438, 5169, 0);
	}

	@Override
	public void configure() {
		region = DynamicRegion.create(9551);
		setRegionBase();
		registerRegion(region.getId());
		region.setMusicId(473);
	}

}
