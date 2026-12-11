package academy.cache

/**
 * Soul Wars' island from 575 (content.minigame.soulwars), whole at its own coordinates:
 *  - the camp (7473), the battlefield (7218, 7474, 7730), its north shore (7475, 7731) and the rocks east (7986, 7987);
 *  - the open sea around them (terrain only).
 * The game's own locs, NPCs and objs keep the ids the server names (SoulWars.kt). Every other loc is in 59430-59599
 * (the camp, shores and rocks) or 63000-63399 (the battlefield). The new models are in
 * 80000-80999 (149 of them, 80000-80148); an NPC model that is 530's byte for byte stays 530's.
 */
private val SW_IDS = Rs575Ids(models = 80000..80999, locs = 59430..59599, npcs = 9100..9249, objs = 16700..17099,
    seqs = 12000..12199, spots = 2600..2699, framesets = 3360..3379, bases = 2800..2819, keep530 = true)

/** The battlefield's squares take their locs from 63000-63399, clear of the quests' 59600-59999. */
private val SW_FIELD_IDS = SW_IDS.copy(locs = 63000..63399)

private fun swLoc(rs575: Int, id: Int, note: String, options: List<String?>? = null) = Rs575Loc(rs575, SW_IDS, id = id, options = options, note = note)
private fun swNpc(rs575: Int, id: Int, bas: Int?, note: String, bas530: Boolean = false) = Rs575Npc(rs575, SW_IDS, id = id, bas = bas, bas530 = bas530, note = note)
private fun swObj(rs575: Int, id: Int, note: String) = Rs575Obj(rs575, SW_IDS, id = id, note = note)
private fun swSeq(rs575: Int, id: Int, note: String) = Rs575Seq(rs575, SW_IDS, id = id, note = note)

/** The squares with the island on them (the battlefield apart), and the sea around them (575 has terrain there and no locs). */
private val SW_FIELD = listOf(7218, 7474, 7730)
private val SW_ISLAND = listOf(7473, 7475, 7731, 7986, 7987)
private val SW_SEA = listOf(6961, 6962, 6963, 7216, 7217, 7219, 7472, 7728, 7729, 7985)

val SOULWARS_575: List<Rs575Port> = listOf(
    swLoc(42010, 59400, "Soul obelisk, nobody's"),
    swLoc(42011, 59401, "Soul obelisk, blue's"),
    swLoc(42012, 59402, "Soul obelisk, red's"),
    // the graveyards' barriers: east (42013 blue, 42016 red, 42019 nobody's) and west (42014, 42017, 42020); the bases' (42015, 42018)
    swLoc(42013, 59403, "east graveyard barrier, blue's"),
    swLoc(42014, 59404, "west graveyard barrier, blue's"),
    swLoc(42015, 59405, "blue base barrier"),
    swLoc(42016, 59406, "east graveyard barrier, red's"),
    swLoc(42017, 59407, "west graveyard barrier, red's"),
    swLoc(42018, 59408, "red base barrier"),
    swLoc(42019, 59409, "east graveyard barrier, nobody's"),
    swLoc(42020, 59410, "west graveyard barrier, nobody's"),
    swLoc(42029, 59411, "the lobby's blue barrier"),
    swLoc(42030, 59412, "the lobby's red barrier"),
    swLoc(42031, 59413, "balance portal"),
    // Edgeville's portal: 575 shows "Enter"
    swLoc(42219, 59414, "Soul Wars portal (Edgeville)", options = listOf("Enter", null, null, null, null)),
    swLoc(42220, 59415, "Edgeville portal (the camp)"),
    swLoc(42192, 59416, "bank chest"),
    swLoc(42021, 59417, "blue leave portal"),
    swLoc(42022, 59418, "red leave portal"),
    swLoc(42023, 59419, "bandage table, blue"), swLoc(42024, 59420, "bandage table, red"),
    swLoc(42025, 59421, "barricade table, blue"), swLoc(42026, 59422, "barricade table, red"),
    swLoc(42027, 59423, "potion table, blue"), swLoc(42028, 59424, "potion table, red"),

    swNpc(8591, 9100, 1700, "Nomad"),
    swNpc(8613, 9101, 1701, "Zimberfizz"),
    swNpc(8596, 9102, 1702, "Avatar of Destruction"),
    swNpc(8597, 9103, 1703, "Avatar of Creation"),
    // 530's own models (the pyrefiend's and a jelly's) on 530's own BAS (8, 12): 530's stands and walks move them right
    swNpc(8598, 9104, null, "pyrefiend", bas530 = true),
    swNpc(8599, 9105, null, "jelly", bas530 = true),
    swNpc(8600, 9106, 1706, "barricade, red"),
    swNpc(8601, 9107, 1707, "barricade, blue"),
    swNpc(8623, 9108, 1708, "ghost"),
    swNpc(8619, 9109, 1709, "creeping hand"),
    swNpc(8620, 9110, 1710, "minitrice"),
    swNpc(8621, 9111, 1711, "baby basilisk"),
    swNpc(8622, 9112, 1712, "baby kurask"),
    swNpc(8624, 9113, 1713, "abyssal minion"),

    swObj(14638, 16700, "bones"), swObj(14639, 16701, "soul fragment"), swObj(14640, 16702, "bandages"),
    swObj(14641, 16703, "red cape"), swObj(14642, 16704, "blue cape"), swObj(14643, 16705, "barricade"),
    swObj(14644, 16706, "explosive potion"), swObj(14647, 16707, "Soul wars guide"),
    swObj(14657, 16708, "creeping hand"), swObj(14658, 16709, "minitrice"), swObj(14659, 16710, "baby basilisk"),
    swObj(14660, 16711, "baby kurask"), swObj(14656, 16712, "abyssal minion"),
) + SW_FIELD.map { Rs575Region(it, SW_FIELD_IDS, note = "Soul Wars' battlefield") } +
    SW_ISLAND.map { Rs575Region(it, SW_IDS, note = "Soul Wars island") } +
    SW_SEA.map { Rs575Region(it, SW_IDS, note = "the sea around Soul Wars") } + listOf(
    // the avatars' fighting seqs: the 575 seqs beside their BAS's on the same framebase, in Jagex's stand, walk,
    // attack, block, death order (attack and block told apart by that order alone); fixed ids, which npc_configs names
    swSeq(11197, 12190, "Avatar of Destruction: attack"), swSeq(11198, 12191, "Avatar of Destruction: block"),
    swSeq(11199, 12192, "Avatar of Destruction: death"),
    swSeq(11202, 12193, "Avatar of Creation: attack"), swSeq(11203, 12194, "Avatar of Creation: block"),
    swSeq(11204, 12195, "Avatar of Creation: death"),
)
