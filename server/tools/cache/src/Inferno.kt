package academy.cache

/*
 * OSRS's Inferno and TzKal-Zuk (content.minigame.inferno, whose ids mirror these) and Mor Ul Rek, the TzHaar's inner city
 * round it (content.area.morulrek). Map squares in OsrsMap.kt (9043 the arena, 9807 and 10063 the city's south, 9808 and
 * 10064 merged with the TzHaar city 530 has there). Models, animations and spotanims come from OSRS's cache
 * (server/tools/cache/osrs/<id>.dat and seq<id>/, read out of a RuneLite jagexcache); Yt-HurKot keeps 530's own.
 * Ids: npcs 9000-9025, objs 16600-16601, models 71000-72099 (the squares' from 71000, the rest from 72000), seqs
 * 11900-11968, framesets 3450-3521, framebases 3280-3301, BAS 1610-1619, spotanims 2500-2522, locs 63400-63599 and 61900-61999, textures
 * 680-689 and sprite groups 4000-4009.
 */

/**
 * The infernal cape's lava (OSRS texture 59: sprite 318, black rock with glowing cracks), which no 530 texture draws: 530's
 * fire cape lava (40, sprite 485) is the orange mottle OSRS's 40 is. Drawn as 40 is, so it scrolls as the fire cape's does
 * (OSRS scrolls 59 at half 40's speed; 530's slowest scroll is 40's). Its average colour is OSRS's.
 */
val INFERNO_TEXTURES = listOf(NewTexture(680, osrsSprite = 318, sprite = 4000, like = 40, likeSprite = 485, colour = 0x0f23))

/** OSRS seqs 7559-7616 (every Inferno animation) at 11900 + (id - 7559), so content can name them by OSRS's id. */
fun infernoSeq(osrs: Int): Int = if (osrs in 7559..7616) 11900 + osrs - 7559 else when (osrs) {
    2863 -> 11958; 2867 -> 11959; 2868 -> 11960; 2864 -> 11967; 2866 -> 11968; else -> error("no Inferno seq for OSRS $osrs")
}

/** Each OSRS framebase the seqs use (1686-1700, 19), and each frame group (7262-7323, 4779-4783), at its own 530 id. */
private fun base(osrs: Int) = if (osrs == 19) 3295 else 3280 + osrs - 1686
private fun frameset(osrs: Int) = when (osrs) { 4783 -> 3512; 4780 -> 3513; 4781 -> 3514; 4779 -> 3521; else -> 3450 + osrs - 7262 }

/** (seq, OSRS framebase, OSRS frame group), as read from OSRS's cache. */
private val INFERNO_SEQ_LIST = listOf(
    Triple(7559, 1698, 7321), Triple(7560, 1696, 7317), Triple(7561, 1700, 7323), // the north wall's two collapses; a rocky support's
    Triple(7562, 1691, 7295), Triple(7563, 1691, 7294), Triple(7564, 1691, 7297), Triple(7565, 1691, 7298), Triple(7566, 1691, 7296), // TzKal-Zuk: death, rise, stand, block, attack
    Triple(7567, 1697, 7319), Triple(7568, 1697, 7318), Triple(7569, 1697, 7320), // the Ancestral Glyph: hover, hit, death
    Triple(7570, 1699, 7322), // the arena's way out
    Triple(7571, 1689, 7273), Triple(7616, 1689, 7272), Triple(7614, 1694, 7269), Triple(7615, 1694, 7270), // projectiles' spins
    Triple(7572, 1688, 7287), Triple(7573, 1688, 7283), Triple(7574, 1688, 7285), Triple(7575, 1688, 7286), Triple(7576, 1688, 7284), // Jal-Nib
    Triple(7577, 1695, 7302), Triple(7578, 1695, 7301), Triple(7579, 1695, 7300), Triple(7580, 1695, 7299), // Jal-MejRah
    Triple(7581, 1687, 7316), Triple(7582, 1687, 7315), Triple(7583, 1687, 7314), Triple(7584, 1687, 7312), Triple(7585, 1687, 7310),
    Triple(7586, 1687, 7313), Triple(7587, 1687, 7311), // Jal-Ak and its splits: magic, melee, ranged, death, block, stand, walk
    Triple(7588, 1692, 7276), Triple(7589, 1692, 7280), Triple(7590, 1692, 7278), Triple(7591, 1692, 7275), Triple(7592, 1692, 7279),
    Triple(7593, 1692, 7281), Triple(7594, 1692, 7277), // JalTok-Jad: walk, stand, melee, block, magic, ranged, death
    Triple(7595, 1690, 7303), Triple(7596, 1690, 7309), Triple(7597, 1690, 7305), Triple(7598, 1690, 7307), Triple(7599, 1690, 7306),
    Triple(7600, 1690, 7308), Triple(7601, 1690, 7304), // Jal-ImKot: stand, walk, attack, block, death, burrow, surface
    Triple(7602, 1693, 7292), Triple(7603, 1693, 7288), Triple(7604, 1693, 7291), Triple(7605, 1693, 7289), Triple(7606, 1693, 7290),
    Triple(7607, 1693, 7293), // Jal-Xil: stand, walk, melee, ranged, death, block
    Triple(7608, 1686, 7264), Triple(7609, 1686, 7267), Triple(7610, 1686, 7262), Triple(7611, 1686, 7263), Triple(7612, 1686, 7265),
    Triple(7613, 1686, 7266), // Jal-Zek: walk, stand, magic, resurrect, melee, death
    Triple(2863, 19, 4783), Triple(2867, 19, 4780), Triple(2868, 19, 4781), // Jal-MejJak (OSRS's 2007 TzHaar rig): walk, stand, cast
    Triple(2864, 19, 4779), Triple(2866, 19, 4779), // and its rise out of the lava and its death
)

/**
 * The ported squares' loc animations ([OsrsMap.kt]'s Inferno squares; OsrsMap names a placed loc's seq through
 * NEW_ANIMS): Mor Ul Rek's lava (2598-2600, 2641), its fires (493) and the forge's glow (8859), each on its own base.
 */
private val INFERNO_LOC_SEQS = listOf(493, 2598, 2599, 2600, 2641, 8859)

val INFERNO_ANIMS = INFERNO_SEQ_LIST.map { (osrs, b, g) -> OsrsAnim(infernoSeq(osrs), osrs = osrs, frameset = frameset(g), base = base(b)) } +
    INFERNO_LOC_SEQS.mapIndexed { i, osrs -> OsrsAnim(11961 + i, osrs = osrs, frameset = 3515 + i, base = 3296 + i) }

/** OSRS model ids by the 530 model they become (the map squares' are OsrsMap.kt's, from 71000). */
private val OSRS_MODELS = mapOf(
    72000 to 33005, 72001 to 33018, 72002 to 33001, 72003 to 33002, 72004 to 33004, 72005 to 33003, // Nib, MejRah, Ak and its three splits
    72006 to 33010, 72007 to 33014, 72008 to 33000, 72009 to 33012, 72010 to 33011, // ImKot, Xil, Zek, Jad, Zuk
    72011 to 33036, 72012 to 33099, 72013 to 32999, 72014 to 33136, // the Ancestral Glyph, Jal-MejJak, a rocky support's, Jal-Nib-Rek's chathead
    72020 to 33006, 72021 to 33007, 72022 to 33013, 72023 to 33015, 72024 to 33016, 72025 to 33008, 72026 to 33009, 72027 to 33017, // projectiles
    72040 to 33039, 72041 to 33035, 72042 to 33044, 72043 to 33043, 72044 to 33042, 72045 to 33045, // what falls: the prison's east and west walls, a rocky support as it wears
    72050 to 3116, 72051 to 9341, 72052 to 9334, 72053 to 9337, 72054 to 9338, 72055 to 9339, 72056 to 9342, 72057 to 14760, 72058 to 14759, // the TzHaar's effects
    72030 to 33144, 72031 to 33103, 72032 to 33111, // the infernal cape: inventory, worn male, worn female
)

val INFERNO_MODELS = OSRS_MODELS.map { (id, osrs) -> NewModel(id, osrs) }

/** Their render animations: stand and walk (OSRS's NPC opcodes 13 and 14). */
val INFERNO_BAS = listOf(
    NewBas(1610, stand = infernoSeq(7573), walk = infernoSeq(7572)), // Jal-Nib
    NewBas(1611, stand = infernoSeq(7577), walk = infernoSeq(7577)), // Jal-MejRah
    NewBas(1612, stand = infernoSeq(7586), walk = infernoSeq(7587)), // Jal-Ak and its splits
    NewBas(1613, stand = infernoSeq(7595), walk = infernoSeq(7596)), // Jal-ImKot
    NewBas(1614, stand = infernoSeq(7602), walk = infernoSeq(7603)), // Jal-Xil
    NewBas(1615, stand = infernoSeq(7609), walk = infernoSeq(7608)), // Jal-Zek
    NewBas(1616, stand = infernoSeq(7589), walk = infernoSeq(7588)), // JalTok-Jad
    NewBas(1617, stand = infernoSeq(7564), walk = infernoSeq(7564)), // TzKal-Zuk
    NewBas(1618, stand = infernoSeq(7567), walk = infernoSeq(7567)), // the Ancestral Glyph, and a rocky support
    NewBas(1619, stand = infernoSeq(2867), walk = infernoSeq(2863)), // Jal-MejJak
)

private val ATTACK = listOf(null, "Attack", null, null, null)
private val NONE = listOf<String?>(null, null, null, null, null)

private fun jal(id: Int, name: String, level: Int, model: Int, size: Int, bas: Int, options: List<String?> = ATTACK, scale: Int = 100, turn: Int? = null) =
    NewNpc(id, from = 2745, name = name, level = level, scale = scale, recolour = emptyMap(), options = options, look = NpcLook(listOf(model), size = size, bas = bas, turn = turn))

/** Mirrors content.minigame.inferno.Inferno's ids; the Zuk fight's own Xil, Zek, Jad and healers are OSRS's 7702-7705. */
val INFERNO_NPCS = listOf(
    jal(9000, "Jal-Nib", 32, 72000, 1, 1610),
    jal(9001, "Jal-MejRah", 85, 72001, 2, 1611),
    jal(9002, "Jal-Ak", 165, 72002, 3, 1612),
    jal(9003, "Jal-AkRek-Mej", 70, 72003, 1, 1612),
    jal(9004, "Jal-AkRek-Xil", 70, 72004, 1, 1612),
    jal(9005, "Jal-AkRek-Ket", 70, 72005, 1, 1612),
    jal(9006, "Jal-ImKot", 240, 72006, 4, 1613),
    jal(9007, "Jal-Xil", 370, 72007, 3, 1614),
    jal(9008, "Jal-Zek", 490, 72008, 4, 1615),
    jal(9009, "JalTok-Jad", 900, 72009, 5, 1616, scale = 86), // OSRS resizes him to 110/128
    // Yt-HurKot: 530's own (2746: its models and stance), in OSRS's darker red
    NewNpc(9010, from = 2746, name = "Yt-HurKot", level = 141, scale = 100, recolour = mapOf(908 to 148), options = ATTACK),
    jal(9011, "Jal-Xil", 370, 72007, 3, 1614),
    jal(9012, "Jal-Zek", 490, 72008, 4, 1615),
    jal(9013, "JalTok-Jad", 900, 72009, 5, 1616, scale = 86),
    NewNpc(9014, from = 2746, name = "Yt-HurKot", level = 141, scale = 100, recolour = mapOf(908 to 148), options = ATTACK),
    jal(9015, "TzKal-Zuk", 1400, 72010, 7, 1617),
    jal(9016, "<col=00ffff>Ancestral Glyph</col>", 0, 72011, 3, 1618, NONE, turn = 0), // OSRS's 7707 never turns: it faces the player's side as it slides
    jal(9017, "Jal-MejJak", 250, 72012, 1, 1619),
    jal(9018, "<col=00ffff>Rocky support</col>", 0, 72013, 3, 1618, NONE, scale = 1), // OSRS squashes it to 1/128 wide: the loc is what shows
    // Mor Ul Rek's people: 530's TzHaar (TzHaar-Ket 2610, TzHaar-Hur-Tel 2620, TzHaar-Mej 2591) by their OSRS names
    NewNpc(9020, from = 2610, name = "TzHaar-Ket-Keh", level = 149, scale = 100, recolour = emptyMap(), options = listOf("Talk-to", null, "Exchange", null, null)),
    NewNpc(9021, from = 2620, name = "TzHaar-Hur-Rin", level = 74, scale = 100, recolour = emptyMap(), options = listOf("Talk-to", null, "Trade", null, null)),
    NewNpc(9022, from = 2620, name = "TzHaar-Hur-Zal", level = 74, scale = 100, recolour = emptyMap(), options = listOf("Talk-to", null, "Trade", null, null)),
    NewNpc(9023, from = 2610, name = "TzHaar-Ket-Yil", level = 149, scale = 100, recolour = emptyMap(), options = listOf("Talk-to", null, "Bank", null, null)),
    NewNpc(9024, from = 2591, name = "TzHaar-Mej-Dir", level = 103, scale = 100, recolour = emptyMap(), options = listOf("Talk-to", null, null, null, null)),
    NewNpc(9025, from = 2591, name = "TzHaar-Mej-Bal", level = 103, scale = 100, recolour = emptyMap(), options = listOf("Talk-to", null, null, null, null)),
    // the pet: a kitten's definition (a follower) with OSRS's Jal-Nib-Rek
    NewNpc(9019, from = 761, name = "Jal-Nib-Rek", level = 0, scale = 100, recolour = emptyMap(), options = listOf("Talk-to", null, "Pick-up", null, null),
        look = NpcLook(listOf(72000), heads = listOf(72014), size = 1, bas = 1610)),
)

/** OSRS's spotanims 1375-1382 at 2500-2507, and the arena's falls. */
val INFERNO_SPOTS = listOf(
    NewSpot(2500, model = 72020, anim = infernoSeq(7571), ambient = 30), // TzKal-Zuk's blast (1375)
    NewSpot(2501, model = 72021, anim = infernoSeq(7571), scaleX = 90, scaleY = 90, ambient = 60), // Jal-Zek's fireball (1376)
    NewSpot(2502, model = 72022, anim = -1, scaleX = 90, scaleY = 90, ambient = 30), // Jal-Xil's spines (1377)
    NewSpot(2503, model = 72023, anim = infernoSeq(7615), ambient = 60), // Jal-Ak's ranged (1378)
    NewSpot(2504, model = 72024, anim = infernoSeq(7614), ambient = 60), // Jal-AkRek-Xil's (1379)
    NewSpot(2505, model = 72025, anim = infernoSeq(7616), ambient = 60), // Jal-Ak's magic (1380)
    NewSpot(2506, model = 72026, anim = infernoSeq(7616), ambient = 60), // Jal-AkRek-Mej's (1381)
    NewSpot(2507, model = 72027, anim = infernoSeq(7614), ambient = 60), // Jal-MejRah's (1382)
    // the arena's falling rock as spotanims, which the replay viewer draws the tick it falls (OSRS and the game animate the
    // loc): the prison's east and west walls, then a rocky support's four looks
    NewSpot(2508, model = 72040, anim = infernoSeq(7559)), NewSpot(2509, model = 72041, anim = infernoSeq(7560)),
    NewSpot(2510, model = 72042, anim = infernoSeq(7561)), NewSpot(2511, model = 72043, anim = infernoSeq(7561)),
    NewSpot(2512, model = 72044, anim = infernoSeq(7561)), NewSpot(2513, model = 72045, anim = infernoSeq(7561)),
    // the TzHaar's effects in OSRS's plain colours, on 530's own animations: 530's models of them wear its HD textures
    NewSpot(2514, model = 72050, anim = 693, ambient = 60, contrast = 60), // a fireball bursting on whom it hurts (157)
    NewSpot(2515, model = 72051, anim = 2640, scaleX = 200, scaleY = 200, ambient = 60, contrast = 60), // a Yt-HurKot's heal on its Jad (444)
    NewSpot(2516, model = 72052, anim = 2658, ambient = 60, contrast = 60), // a Jad's fire as he spits it (447)
    NewSpot(2517, model = 72053, anim = 2659, ambient = 60, contrast = 60), // its first part (448)
    NewSpot(2518, model = 72054, anim = 2659, ambient = 60, contrast = 60), // its second (449)
    NewSpot(2519, model = 72055, anim = 2659, ambient = 60, contrast = 60), // its third (450)
    NewSpot(2520, model = 72056, anim = 2660, ambient = 60, contrast = 60), // a Jad's rock falling on his target (451)
    NewSpot(2521, model = 72057, anim = 3941), // a Jal-MejJak's lava where it lands (659)
    NewSpot(2522, model = 72058, anim = 3942), // on its way (660)
)

private fun look(model: Int, male: Int, female: Int, zoom: Int, xan: Int, yan: Int, zan: Int = 0, xoff: Int = 0, yoff: Int = 0) =
    OsrsLook(model, male, female, zoom, xan, yan, zan, xoff, yoff)

/** Mirrors content.minigame.inferno.Inferno's INFERNAL_CAPE and PET_ITEM. */
val INFERNO_OBJS = listOf(
    NewObj(16600, from = 6570, name = "Infernal cape", options = listOf(null, "Wear", null, null, "Drop"), wearable = true, value = 80000,
        osrs = look(72030, 72031, 72032, zoom = 2086, xan = 567, yan = 2031, xoff = -4)),
    NewObj(16601, from = 6571, name = "Jal-nib-rek", options = listOf(null, null, null, null, "Drop"), value = 1,
        osrs = look(72000, -1, -1, zoom = 1726, xan = 2047, yan = 162, zan = 337, xoff = 21, yoff = -9)),
)

/**
 * The Inferno (content.minigame.inferno) and Mor Ul Rek (content.area.morulrek), where OSRS has them under the volcano:
 * 9043 the arena (a template copied per player), 9807 and 10063 the city's south (empty in 530), whole; 9808 and 10064,
 * where 530's TzHaar city is, merged. 9808 takes OSRS's tiles and locs in its south-east (the lava pool 530 has there,
 * OSRS's way through to the inner city at 2474,5137 and the Inferno's mouth at 2493,5124) and along its south edge (the
 * wall and its hot vent door at 2436,5120); 10064 OSRS's whole width below y 5163, where 530 has only rock, the rest
 * (TokTz-Ket-Dill's wing to the north, whose rock line at y 5163 becomes Mor Ul Rek's north wall) kept. The OSRS doors
 * of 10064's east side (2494,5174 and 2495,5157) are 9808's and are left out with its north. The locs the content
 * names: the rocky supports (spawned per run, 63400-63403), the prison's east and west walls (63408, 63409), falling (63404,
 * 63405) and fallen (63406, 63407), the arena's exit (63410) and dormant glyph (63411), the
 * Inferno's mouth (63412), the hot vent door (63413), the bank chest and deposit box (63414, 63415). The rest from 63420
 * and 61900, each square its own run of them ([OsrsRegion.maxLocs]): 63000-63399 are Soul Wars'.
 */
val INFERNO_REGIONS = listOf(
    OsrsRegion(9043, firstLoc = 63420, maxLocs = 80, firstModel = 71000, environment = 9551, extra = setOf(30284, 30285, 30286, 30287, 30343, 30344, 30345, 30346),
        ids = mapOf(30284 to 63400, 30285 to 63401, 30286 to 63402, 30287 to 63403, 30283 to 63410, 30338 to 63411,
            30343 to 63404, 30344 to 63405, 30345 to 63406, 30346 to 63407, 30336 to 63408, 30337 to 63409),
        square = (30284..30287).associateWith { 3 }), // the Fight Cave's
    OsrsRegion(9807, firstLoc = 63500, maxLocs = 50, firstModel = 71200, environment = 9808, ids = mapOf(30266 to 63413)),
    OsrsRegion(10063, firstLoc = 61900, maxLocs = 50, firstModel = 71400, environment = 9808),
    OsrsRegion(9808, firstLoc = 63550, maxLocs = 50, firstModel = 71600, ids = mapOf(30352 to 63412), shows = mapOf(30352 to 30282), // the mouth as its Jump-in default
        rects = listOf(2466..2495 to 5120..5141, 2432..2465 to 5120..5123)),
    OsrsRegion(10064, firstLoc = 61950, maxLocs = 50, firstModel = 71800, ids = mapOf(30267 to 63414, 30268 to 63415), rects = listOf(2496..2559 to 5120..5162)),
)
