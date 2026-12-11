package academy.cache

/**
 * The Curse of Arrav (21 July 2009) and The Temple at Senntisten (3 December 2009) from 575 (content:
 * quest/curseofarrav, quest/templeatsenntisten). Fixed ids: npcs 8850-8899, objs from 16353 (contiguous after Missing
 * My Mummy's and The Tale of the Muspah's), the four locs the server spawns into 530's squares 59600-59603. The squares'
 * other locs take 61000-61999, models 65200-65535 (the client reads a model id as u16), seqs 11500-11599, spotanims 2425-2449, framesets
 * 3220-3299, framebases 2760-2799, BAS 1570-1579.
 *
 * Two squares' loc files can't be read from 575 (OpenRS2 holds no key for them before build 619, September 2010), so
 * rs575/map holds what out/q/export619.py took from build 619 (cache 267): the Ghorrock dungeon (11681) whole, as its
 * 619 terrain differs from 575's, and Zemouregal's inner base (13212) as 575's terrain with 619's locs (619's terrain is
 * the same). Every loc either names is defined in 575.
 */
private val B_IDS = Rs575Ids(models = 65200..65535, locs = 59604..59999, npcs = 8850..8899, objs = 16353..16449, seqs = 11500..11599,
    spots = 2425..2449, framesets = 3220..3299, bases = 2760..2799)
private val B_MAP = B_IDS.copy(locs = 61000..61999)

private val B_OBJS = listOf(
    15103 to "Stone tablet", 15104 to "Granite tablet", 15105 to "Slate tablet", 15106 to "Shale tablet", 15107 to "Base plans",
    15108 to "Base key", 15109 to "Oil in a canopic jar", 15110 to "Oil and berries in a jar", 15111 to "Full canopic jar",
    15112 to "Empty canopic jar", 15113 to "Heart in a canopic jar", 15114 to "Code key", 15115 to "Decoder strips",
    15116 to "Notes (a-j)", 15117 to "Notes (k-z)", 15378 to "Barrows icon", 15379 to "Heat globe", 15383 to "Imperfect heat globe",
    15385 to "Relic", 15386 to "Frostenhorn", 15387 to "Ruined backpack", 15388 to "Battered letter", 15389 to "Experience lamp",
    15390 to "Combat lamp", 15391 to "Ancient hymnal", 15392 to "Restoration certificate",
)

/**
 * 575's varbits the quests' multilocs keep, as ours (Edits.kt's NEW_VARBITS, on varp 3630 above the stages' bits):
 * Ghorrock's entrance pedestal and ice block (0 inert, 1 a globe may go in, 2 radiant and melted), the courtyard's
 * globe-holder (0 smashed, 1 globe in, 2-5 thawed), the Frostenhorn on its table (0 none, 1 there), the vault's heart
 * pedestal (0 the heart, 1 taken) and the dungeon floor's heat globe (0 there, 1 taken).
 */
val QUESTS_575_B_VARBITS = mapOf(6783 to 5860, 6782 to 5861, 6805 to 5862, 6289 to 5863, 6815 to 5864)

/** The squares' locs the quests' code names, pinned to the ids it uses (other ports placed before these must not move them). */
private val B_PINNED = listOf(
    44206 to 61060, 44180 to 61052, 44181 to 61053, 44192 to 61054, 44197 to 61055, 44198 to 61056, 44207 to 61061, 44241 to 61062, 44242 to 61063, 44243 to 61064,
    44215 to 61144, 44216 to 61145, 44219 to 61146, 44220 to 61147, 44221 to 61148, 44222 to 61149, 44225 to 61150, 44228 to 61151, 44229 to 61152, 44231 to 61153, 44232 to 61154, 44233 to 61155, 44236 to 61156, 44237 to 61159, 44245 to 61160, 44246 to 61161,
    44223 to 61172, 44224 to 61173, 44244 to 61174,
    47125 to 61085, 47145 to 61086, 47148 to 61087, 47149 to 61088, 47154 to 61089, 47155 to 61090, 47156 to 61091, 47158 to 61092, 47161 to 61093, 47162 to 61094, 47164 to 61095, 47166 to 61096, 47168 to 61097, 47176 to 61100, 47177 to 61101, 47178 to 61102, 47179 to 61103, 47180 to 61104, 47181 to 61105, 47182 to 61106, 47183 to 61107, 47184 to 61108, 47185 to 61109,
)

val QUESTS_575_B: List<Rs575Port> = listOf(
    // spawned by the server into 530's own squares, which stay as they are
    Rs575Loc(44204, B_IDS, id = 59600, note = "Cave entrance to Lamistard's tunnels (Trollweiss, 2808,3860)"),
    Rs575Loc(44227, B_IDS, id = 59601, note = "Metal door (Zemouregal's base, 3256,10044,1 and 3255,10007,0)"),
    Rs575Loc(44247, B_IDS, id = 59602, note = "Stairs up (Zemouregal's base, 3258,10006,1)"),
    Rs575Loc(44248, B_IDS, id = 59603, note = "Stairs down (Zemouregal's base, 3259,10006,2)"),
    Rs575Npc(9044, B_IDS, id = 8850, bas = 1577, note = "Assassin (the Temple at Senntisten, by the winch)"),
    Rs575Npc(9046, B_IDS, id = 8851, note = "Dr Nabanik"),
    Rs575Npc(9047, B_IDS, id = 8852, bas = 1578, note = "Azzanadra (the temple)"),
    Rs575Npc(9052, B_IDS, id = 8853, bas = 1570, note = "Ice demon"),
    Rs575Npc(9054, B_IDS, id = 8854, bas = 1571, note = "Waterfiend (the melted ice's)"),
    Rs575Npc(9066, B_IDS, id = 8855, bas = 1572, note = "Icefiend (a waterfiend frozen again)"),
    Rs575Npc(9077, B_IDS, id = 8856, bas = 1571, note = "Waterfiend (134, entombed by the rune crate)"),
    Rs575Npc(9079, B_IDS, id = 8857, note = "Zaros (the communion's chathead)"),
    Rs575Npc(9082, B_IDS, id = 8858, bas = 1573, note = "Monk of Zamorak (the statue cutscene)"),
    Rs575Npc(9049, B_IDS, id = 8864, note = "Digsite workman (the temple)"),
    Rs575Npc(9160, B_IDS, id = 8859, bas = 1574, note = "Arrav (talk)"),
    Rs575Npc(9161, B_IDS, id = 8860, bas = 1574, note = "Arrav (the fight)"),
    Rs575Npc(9162, B_IDS, id = 8861, bas = 1575, note = "Armoured zombie (patrol)"),
    Rs575Npc(9163, B_IDS, id = 8862, bas = 1575, note = "Armoured zombie (patrol)"),
    Rs575Npc(9165, B_IDS, id = 8863, bas = 1576, note = "Armoured zombie (patrol)"),
    *B_PINNED.map { (l, id) -> Rs575Loc(l, B_MAP, id = id) }.toTypedArray(),
    // Ghorrock's globe puzzle swaps locs, not varbits: each dungeon pedestal (61100-61109) for its radiant form with a
    // globe on it (61180-61189, Take-globe and Telegrab-globe), and the empty pipe for one holding a globe (61190-61192)
    *(0..9).map { Rs575Loc(47186 + it, B_MAP, id = 61180 + it, note = "Radiant pedestal (Ghorrock, with a globe)") }.toTypedArray(),
    Rs575Loc(47146, B_MAP, id = 61190, note = "Pipe with a globe (Ghorrock)"),
    Rs575Loc(47152, B_MAP, id = 61191, note = "Pipe with globe (Ghorrock)"),
    Rs575Loc(47153, B_MAP, id = 61192, note = "Pipe with globe (Ghorrock)"),
    // the ice demon's attacks, block and death: the seqs on its frameset that its BAS does not name
    Rs575Seq(2975, B_IDS, id = 11590, note = "Ice demon: magic attack"),
    Rs575Seq(2977, B_IDS, id = 11591, note = "Ice demon: ranged attack"),
    Rs575Seq(12556, B_IDS, id = 11592, note = "Ice demon: block"),
    Rs575Seq(2980, B_IDS, id = 11593, note = "Ice demon: death"),
    *B_OBJS.mapIndexed { i, (o, name) -> Rs575Obj(o, B_IDS, id = 16353 + i, note = name) }.toTypedArray(),
    Rs575Region(11168, B_MAP, note = "Lamistard's tunnels, under the ritual plateau"),
    Rs575Region(11580, B_MAP, note = "Trollweiss east: terrain between the fort and Ghorrock"),
    Rs575Region(11681, B_MAP, note = "Ghorrock's dungeon (build 619's terrain and locs)"),
    Rs575Region(13212, B_MAP, note = "Zemouregal's inner base (575's terrain, build 619's locs)"),
    Rs575Region(13468, B_MAP, note = "Zemouregal's base: the sewers and the killerwatt cage"),
    Rs575Region(12957, B_MAP, note = "Zemouregal's base: the cave walls north"),
    Rs575Region(13213, B_MAP, note = "Zemouregal's base: the cave walls north-east"),
)
