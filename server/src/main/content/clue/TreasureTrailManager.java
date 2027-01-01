package content.clue;

import core.api.LoginListener;
import core.api.PersistPlayer;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;

import core.tools.RandomFunction;
import org.jetbrains.annotations.NotNull;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;

/**
 * Handles the treasure trail of a player.
 * @author Vexia
 */
public final class TreasureTrailManager implements LoginListener, PersistPlayer {

	/**
	 * The ids of the clues.
	 */
	static final int[] IDS = new int[] { 2677, 2678, 2679, 2680, 2682, 2683, 2684, 2685, 2686, 2687, 2688, 2689, 2690, 2691, 2692, 2693, 2694, 2695, 2696, 2697, 2698, 2699, 2700, 2701, 2702, 2703, 2704, 2705, 2706, 2707, 2708, 2709, 2710, 2711, 2712, 2713, 2716, 2719, 2722, 2723, 2725, 2727, 2729, 2731, 2733, 2735, 2737, 2739, 2741, 2743, 2745, 2747, 2773, 2774, 2776, 2778, 2780, 2782, 2783, 2785, 2786, 2788, 2790, 2792, 2793, 2794, 2796, 2797, 2799, 2801, 2803, 2805, 2807, 2809, 2811, 2813, 2815, 2817, 2819, 2821, 2823, 2825, 2827, 2829, 2831, 2833, 2835, 2837, 2839, 2841, 2843, 2845, 2847, 2848, 2849, 2851, 2853, 2855, 2856, 2857, 2858, 3490, 3491, 3492, 3493, 3494, 3495, 3496, 3497, 3498, 3499, 3500, 3501, 3502, 3503, 3504, 3505, 3506, 3507, 3508, 3509, 3510, 3512, 3513, 3514, 3515, 3516, 3518, 3520, 3522, 3524, 3525, 3526, 3528, 3530, 3532, 3534, 3536, 3538, 3540, 3542, 3544, 3546, 3548, 3550, 3552, 3554, 3556, 3558, 3560, 3562, 3564, 3566, 3568, 3570, 3572, 3573, 3574, 3575, 3577, 3579, 3580, 3582, 3584, 3586, 3588, 3590, 3592, 3594, 3596, 3598, 3599, 3601, 3602, 3604, 3605, 3607, 3609, 3610, 3611, 3612, 3613, 3614, 3615, 3616, 3617, 3618, 7236, 7238, 7239, 7241, 7243, 7245, 7247, 7248, 7249, 7250, 7251, 7252, 7253, 7254, 7255, 7256, 7258, 7260, 7262, 7264, 7266, 7268, 7270, 7272, 7274, 7276, 7278, 7280, 7282, 7284, 7286, 7288, 7290, 7292, 7294, 7296, 7298, 7300, 7301, 7303, 7304, 7305, 7307, 7309, 7311, 7313, 7315, 7317, 10180, 10182, 10184, 10186, 10188, 10190, 10192, 10194, 10196, 10198, 10200, 10202, 10204, 10206, 10208, 10210, 10212, 10214, 10216, 10218, 10220, 10222, 10224, 10226, 10228, 10230, 10232, 10234, 10236, 10238, 10240, 10242, 10244, 10246, 10248, 10250, 10252, 10254, 10256, 10258, 10260, 10262, 10264, 10266, 10268, 10270, 10272, 10274, 10276, 10278, 13010, 13012, 13014, 13016, 13018, 13020, 13022, 13024, 13026, 13028, 13030, 13032, 13034, 13036, 13038, 13040, 13041, 13042, 13044, 13046, 13048, 13049, 13050, 13051, 13053, 13055, 13056, 13058, 13060, 13061, 13063, 13065, 13067, 13068, 13069, 13070, 13071, 13072, 13074, 13075, 13076, 13078, 13079, 13080 };

	/**
	 * The player.
	 */
	private final Player player;

	/**
	 * academy: a trail's place: the clue it is on, the steps done and its length in steps (0 until its first step is done).
	 */
	public static final class Trail {
		int clueId, stage, length;

		public int getClueId() { return clueId; }

		public int getStage() { return stage; }

		public int getLength() { return length; }
	}

	/**
	 * academy: a trail for each level, as OSRS has: a player can be on an easy, a medium and a hard one at once.
	 */
	private final Trail[] trails = { new Trail(), new Trail(), new Trail() };

	/**
	 * academy: levels whose casket may be from before caskets were only a trail's reward (it stood between steps too):
	 * such a casket opens to the next clue, once. Set when a save of that time is read.
	 */
	private final boolean[] stepCaskets = new boolean[3];

	/**
	 * The amount of completed clues.
	 */
	private final int[] completedClues = new int[3];

	/**
	 * Constructs a new {@Code TreasureTrailManager} {@Code
	 * Object}
	 * @param player the player.
	 */
	public TreasureTrailManager(Player player) {
		this.player = player;
	}

	public TreasureTrailManager() {this.player = null;}

	@Override
	public void login(@NotNull Player player) {
		TreasureTrailManager instance = new TreasureTrailManager(player);
		player.setAttribute("tt-manager", instance);
	}

	@Override
	public void parsePlayer(@NotNull Player player, @NotNull JSONObject data) {
		JSONObject ttData = (JSONObject) data.get("treasureTrails");
		if (ttData != null) getInstance(player).parse(ttData);
	}

	@Override
	public void savePlayer(@NotNull Player player, @NotNull JSONObject save) {
		save.put("treasureTrails", getInstance(player).toJson());
	}

	JSONObject toJson() {
		JSONObject data = new JSONObject();
		JSONArray saved = new JSONArray();
		JSONArray steps = new JSONArray();
		JSONArray completed = new JSONArray();
		for (int i = 0; i < trails.length; i++) {
			JSONObject trail = new JSONObject();
			trail.put("clueId", Integer.toString(trails[i].clueId));
			trail.put("length", Integer.toString(trails[i].length));
			trail.put("stage", Integer.toString(trails[i].stage));
			saved.add(trail);
			steps.add(stepCaskets[i]);
			completed.add(Integer.toString(completedClues[i]));
		}
		data.put("trails", saved);
		data.put("stepCaskets", steps);
		data.put("completedClues", completed);
		return data;
	}

	void parse(JSONObject data) {
		JSONArray cc = (JSONArray) data.get("completedClues");
		for (int i = 0; i < cc.size(); i++) {
			completedClues[i] = Integer.parseInt(cc.get(i).toString());
		}
		JSONArray saved = (JSONArray) data.get("trails");
		if (saved != null) {
			JSONArray steps = (JSONArray) data.get("stepCaskets");
			for (int i = 0; i < trails.length; i++) {
				read(trails[i], (JSONObject) saved.get(i));
				stepCaskets[i] = Boolean.TRUE.equals(steps.get(i));
			}
			return;
		}
		// a save from before a trail for each level: one trail, whose level is its clue's
		java.util.Arrays.fill(stepCaskets, true);
		JSONObject trail = (JSONObject) data.get("trail");
		if (trail == null) return;
		Trail old = new Trail();
		read(old, trail);
		ClueScrollPlugin clue = ClueScrollPlugin.getClueScrolls().get(old.clueId);
		if (clue == null) return;
		int level = clue.getLevel().ordinal();
		if (old.stage >= old.length) {
			stepCaskets[level] = false; // finished: its casket is the reward
		} else {
			trails[level].clueId = old.clueId;
			trails[level].stage = old.stage;
			trails[level].length = old.length;
		}
	}

	private static void read(Trail trail, JSONObject data) {
		trail.clueId = Integer.parseInt(data.get("clueId").toString());
		trail.length = Integer.parseInt(data.get("length").toString());
		trail.stage = Integer.parseInt(data.get("stage").toString());
	}

	/**
	 * academy: the trail of a level.
	 */
	public Trail getTrail(ClueLevel level) {
		return trails[level.ordinal()];
	}

	/**
	 * academy: the clue is solved: the item it earns, the trail's next clue or, on its last step, the reward casket. A clue the
	 * level's trail is not on (a new one) starts a trail, its length rolled as OSRS's: easy 2 to 4 steps, medium 3 to 5, hard 4 to 6.
	 */
	public Item step(ClueScrollPlugin clue) {
		ClueLevel level = clue.getLevel();
		Trail trail = getTrail(level);
		if (trail.length == 0 || trail.clueId != clue.getClueId()) {
			trail.length = level.getMinimumLength() + RandomFunction.random(level.getMaximumLength() - level.getMinimumLength() + 1);
			trail.stage = 0;
			trail.clueId = clue.getClueId();
		}
		trail.stage++;
		if (trail.stage >= trail.length) {
			clear(trail);
			stepCaskets[level.ordinal()] = false;
			return level.getCasket();
		}
		return next(level);
	}

	/**
	 * academy: the level's next clue, never the one just solved; the trail is on it.
	 */
	private Item next(ClueLevel level) {
		Trail trail = getTrail(level);
		Item next;
		do {
			next = ClueScrollPlugin.getClue(level);
		} while (next.getId() == trail.clueId);
		trail.clueId = next.getId();
		return next;
	}

	/**
	 * academy: the next clue out of a casket from between two steps ([stepCaskets]), or null when the level's casket is a reward.
	 */
	public Item openStepCasket(ClueLevel level) {
		if (!stepCaskets[level.ordinal()]) return null;
		stepCaskets[level.ordinal()] = false;
		return next(level);
	}

	private static void clear(Trail trail) {
		trail.clueId = 0;
		trail.stage = 0;
		trail.length = 0;
	}

	/**
	 * academy: whether the player has a clue of the level in the pack or the bank (OSRS: one of each level; reward caskets don't count).
	 */
	public boolean hasClue(ClueLevel level) {
		if (player == null) {
			return true;
		}
		if (stepCaskets[level.ordinal()] && player.hasItem(level.getCasket())) {
			return true;
		}
		for (int id : IDS) {
			ClueScrollPlugin clue = ClueScrollPlugin.getClueScrolls().get(id);
			if (clue != null && clue.getLevel() == level && (player.getInventory().contains(id, 1) || player.getBank().contains(id, 1))) {
				return true;
			}
		}
		return false;
	}

	/**
	 * academy: the drop tables' clue slots of the levels the player has no room for another scroll box of, which a table leaves out for them.
	 */
	public int[] heldSlots() {
		return java.util.stream.IntStream.range(0, trails.length).filter(i -> player == null || ScrollBoxes.room(player, ClueLevel.values()[i]) == 0)
			.map(i -> core.api.utils.WeightBasedTable.Companion.getCLUE_SCROLL_SLOTS()[i]).toArray();
	}

	/**
	 * Incremented the clues.
	 */
	public void incrementClues(ClueLevel level) {
		completedClues[level.ordinal()]++;
	}

	/**
	 * Gets the amount of completed clues for the level.
	 * @param level the level.
	 * @return the amount.
	 */
	public int getCompletedClues(ClueLevel level) {
		return completedClues[level.ordinal()];
	}

	/**
	 * Gets the completed clue amount.
	 * @return the completed clues.
	 */
	public int[] getCompletedClues() {
		return completedClues;
	}

	/**
	 * Gets the bplayer.
	 * @return the player
	 */
	public Player getPlayer() {
		return player;
	}

	public static TreasureTrailManager getInstance(Player player)
	{
		return player.getAttribute("tt-manager", new TreasureTrailManager());
	}
}
