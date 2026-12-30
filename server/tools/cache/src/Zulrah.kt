package academy.cache

/*
 * OSRS's Zulrah (content.boss.zulrah, whose ids mirror these): the boss's three forms, its snakelings, Zul-Andra's two
 * priestesses, the sacrificial boat and the toxic cloud, its projectiles, the drops and what they make. Models and
 * animations come from OSRS's cache (server/tools/cache/osrs/<id>.dat and seq<id>/, read out of a RuneLite jagexcache);
 * the boat (5280), the cloud (4086) and the mutagens' vial (2705) are the same models in 530's cache and are used as they are.
 * Ids: npcs 8720-8727, objs 15700-15726, models 51200-51271, seqs 11300-11321, framesets 2830-2846, framebases 2530-2539,
 * spotanims 2040-2047, locs 44700-44702 and 44704.
 */

/** OSRS model ids by the 530 model they become. */
private val OSRS_MODELS = mapOf(
    51200 to 14408, 51201 to 14409, 51202 to 14407, // Zulrah: serpentine (green), magma (red), tanzanite (blue)
    51203 to 10415, 51204 to 10413, // snakeling, pet snakeling
    51205 to 38852, 51206 to 38854, // Priestess Zul-Gwenwynig and her chathead
    51260 to 56119, 51261 to 56177, 51262 to 56164, 51263 to 56186, 51264 to 16965, // High Priestess Zul-Harcinqa and her chathead
    51210 to 19212, 51211 to 19228, 51217 to 19227, 51224 to 19218, // scales, tanzanite fang, magic fang, serpentine visage
    51212 to 19221, 51213 to 14405, 51214 to 42618, // toxic blowpipe (empty): inventory, worn male, worn female
    51215 to 19219, 51216 to 14403, // toxic blowpipe: inventory, worn
    51218 to 19223, 51219 to 14400, 51220 to 39556, // trident of the swamp
    51221 to 19226, 51222 to 14401, 51223 to 39551, // uncharged toxic trident
    51225 to 19222, 51226 to 54261, 51227 to 54243, // serpentine helm (uncharged)
    51228 to 19220, 51229 to 54269, 51230 to 54248, // serpentine helm
    51231 to 28441, 51232 to 14406, // jar of swamp, Zul-andra teleport
    51233 to 29216, 51234 to 54277, 51235 to 54247, // tanzanite helm (uncharged)
    51236 to 29213, 51237 to 54273, 51238 to 54254, // tanzanite helm
    51239 to 29217, 51240 to 54271, 51241 to 54244, // magma helm (uncharged)
    51242 to 29205, 51243 to 54274, 51244 to 54253, // magma helm
    51265 to 19215, 51266 to 19216, 51267 to 29195, 51268 to 29199, 51269 to 29196, 51270 to 29200, // the charged helms' heads in dialogue: serpentine, tanzanite, magma, male and female
    51250 to 20390, 51251 to 11221, 51252 to 26593, // Zulrah's projectile orb, cloud orb, magic blast
    51253 to 20823, 51254 to 20824, 51255 to 20825, // the swamp trident's cast, impact and projectile
    51271 to 29421, // the toxic blowpipe's special's projectile
)

val ZULRAH_MODELS = OSRS_MODELS.map { (id, osrs) -> NewModel(id, osrs) }

/** OSRS seqs: Zulrah's on framebase 184 (one 530 base, 2530), the snakeling's on 186 (2531), the spotanims' and the blowpipe's. */
val ZULRAH_ANIMS = listOf(
    OsrsAnim(11300, osrs = 5068, frameset = 2830, base = 2530), // Zulrah: the long spit (clouds and snakelings)
    OsrsAnim(11301, osrs = 5069, frameset = 2830, base = 2530), // Zulrah: ranged and magic attack
    OsrsAnim(11302, osrs = 5070, frameset = 2831, base = 2530), // Zulrah: stand
    OsrsAnim(11303, osrs = 5071, frameset = 2832, base = 2530), // Zulrah: first rise from the swamp
    OsrsAnim(11304, osrs = 5072, frameset = 2832, base = 2530), // Zulrah: dive
    OsrsAnim(11305, osrs = 5073, frameset = 2832, base = 2530), // Zulrah: surface
    OsrsAnim(11306, osrs = 5804, frameset = 2833, base = 2530), // Zulrah: death
    OsrsAnim(11307, osrs = 5806, frameset = 2834, base = 2530), // Zulrah: tail whip, left
    OsrsAnim(11308, osrs = 5807, frameset = 2834, base = 2530), // Zulrah: tail whip, right
    OsrsAnim(11309, osrs = 5808, frameset = 2835, base = 2530), // Zulrah: stand (hunched)
    OsrsAnim(11310, osrs = 1721, frameset = 2836, base = 2531), // snakeling: stand
    OsrsAnim(11311, osrs = 1742, frameset = 2837, base = 2531), // snakeling: attack
    OsrsAnim(11312, osrs = 2405, frameset = 2838, base = 2531), // snakeling: slither
    OsrsAnim(11313, osrs = 5358, frameset = 2839, base = 2532), // Zulrah's orbs' spin
    OsrsAnim(11314, osrs = 3151, frameset = 2839, base = 2532), // the cloud orb's
    OsrsAnim(11315, osrs = 6648, frameset = 2840, base = 2533), // Zulrah's magic blast
    OsrsAnim(11316, osrs = 5460, frameset = 2841, base = 2534), // the swamp trident's cast
    OsrsAnim(11317, osrs = 5461, frameset = 2842, base = 2535), // its impact
    OsrsAnim(11318, osrs = 5462, frameset = 2843, base = 2536), // its projectile
    OsrsAnim(11319, osrs = 5061, frameset = 2844, base = 2537), // the toxic blowpipe's shot (OSRS's player framebase 0)
    OsrsAnim(11320, osrs = 1261, frameset = 2845, base = 2538), // the toxic cloud's swirl
    OsrsAnim(11321, osrs = 876, frameset = 2846, base = 2539), // the toxic blowpipe's special's projectile
)

val ZULRAH_NPCS = listOf(
    // from the King Black Dragon (size 5, Attack): OSRS's look over it
    NewNpc(8720, from = 50, name = "Zulrah", level = 725, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null),
        look = NpcLook(listOf(51200), size = 5, bas = 1503)),
    NewNpc(8721, from = 50, name = "Zulrah", level = 725, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null),
        look = NpcLook(listOf(51201), size = 5, bas = 1503)),
    NewNpc(8722, from = 50, name = "Zulrah", level = 725, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null),
        look = NpcLook(listOf(51202), size = 5, bas = 1503)),
    NewNpc(8723, from = 50, name = "Snakeling", level = 90, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null),
        look = NpcLook(listOf(51203), size = 1, bas = 1504)),
    NewNpc(8724, from = 50, name = "Snakeling", level = 90, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null),
        look = NpcLook(listOf(51203), size = 1, bas = 1504)),
    // the pet: a kitten's definition (a follower) with OSRS's pet snakeling
    NewNpc(8725, from = 761, name = "Snakeling", level = 0, scale = 100, recolour = emptyMap(), options = listOf("Talk-to", null, "Pick-up", null, null),
        look = NpcLook(listOf(51204), size = 1, bas = 1504)),
    // Hans's definition (a human who talks) with the priestesses' OSRS looks; human stand and walk are the same seqs in both games
    NewNpc(8726, from = 0, name = "Priestess Zul-Gwenwynig", level = 0, scale = 100, recolour = emptyMap(), options = listOf("Talk-to", null, "Collect", null, null),
        look = NpcLook(listOf(51205), heads = listOf(51206), size = 1, bas = 1505)),
    NewNpc(8727, from = 0, name = "High Priestess Zul-Harcinqa", level = 0, scale = 100,
        recolour = mapOf(937 to 30602, 22426 to 30602, 127 to 916), options = listOf("Talk-to", null, null, null, null),
        look = NpcLook(listOf(51260, 51261, 51262, 51263), heads = listOf(51264), size = 1, bas = 1505)),
)

private fun look(model: Int, male: Int, female: Int, zoom: Int, xan: Int, yan: Int, zan: Int = 0, xoff: Int = 0, yoff: Int = 0) =
    OsrsLook(model, male, female, zoom, xan, yan, zan, xoff, yoff)

private val HELM_UNCHARGED = listOf(null, null, null, "Dismantle", "Drop")
private val HELM_CHARGED = listOf(null, "Wear", "Check", null, "Uncharge")

/** Mirrors content.boss.zulrah.ZulrahItems. */
val ZULRAH_OBJS = listOf(
    NewObj(15700, from = 314, name = "Zulrah's scales", options = listOf(null, null, null, null, "Drop"), stockMarket = true, value = 20, stackable = true,
        osrs = look(51210, -1, -1, zoom = 1370, xan = 212, yan = 148, xoff = 7)),
    NewObj(15701, from = 6571, name = "Tanzanite fang", options = listOf(null, null, null, "Dismantle", "Drop"), stockMarket = true, value = 110000,
        osrs = look(51211, -1, -1, zoom = 1411, xan = 202, yan = 1939, zan = 1818, xoff = -4, yoff = -8)),
    NewObj(15702, from = 861, name = "Toxic blowpipe (empty)", options = listOf(null, null, null, "Dismantle", "Drop"), wearable = true, stockMarket = true, value = 120000,
        osrs = look(51212, 51213, 51214, zoom = 1158, xan = 768, yan = 189, xoff = -7, yoff = 4)
            .copy(maleShift = OSRS_WEAPON_MAN, femaleShift = Triple(-2, -5, 6))),
    NewObj(15703, from = 861, name = "Toxic blowpipe", options = listOf(null, "Wield", "Check", "Unload", "Uncharge"), wearable = true, value = 120000,
        osrs = look(51215, 51216, 51216, zoom = 1158, xan = 768, yan = 189, xoff = -7, yoff = 4)
            .copy(maleShift = OSRS_WEAPON_MAN, femaleShift = OSRS_WEAPON_WOMAN)),
    NewObj(15704, from = 6571, name = "Magic fang", options = listOf(null, null, null, "Dismantle", "Drop"), stockMarket = true, value = 102000,
        osrs = look(51217, -1, -1, zoom = 1095, xan = 579, yan = 1832, xoff = 7)),
    NewObj(15705, from = 1403, name = "Trident of the swamp", options = listOf(null, "Wield", "Check", "Uncharge", "Drop"), wearable = true, value = 78500,
        osrs = look(51218, 51219, 51220, zoom = 2421, xan = 1549, yan = 1818, zan = 377, yoff = 9)
            .copy(maleShift = OSRS_WEAPON_MAN, femaleShift = OSRS_WEAPON_WOMAN)),
    NewObj(15706, from = 1403, name = "Uncharged toxic trident", options = listOf(null, "Wield", "Check", "Dismantle", "Drop"), wearable = true, stockMarket = true, value = 78000,
        osrs = look(51221, 51222, 51223, zoom = 2421, xan = 1549, yan = 1818, zan = 377, yoff = 9)
            .copy(maleShift = OSRS_WEAPON_MAN, femaleShift = OSRS_WEAPON_WOMAN)),
    NewObj(15707, from = 6571, name = "Serpentine visage", options = listOf(null, null, null, "Dismantle", "Drop"), stockMarket = true, value = 105000,
        osrs = look(51224, -1, -1, zoom = 716, xan = 498, yan = 0, zan = 1656, xoff = -18, yoff = 7)),
    NewObj(15708, from = 1163, name = "Serpentine helm (uncharged)", options = HELM_UNCHARGED, wearable = true, stockMarket = true, value = 110000,
        osrs = look(51225, 51226, 51227, zoom = 700, xan = 0, yan = 1724, xoff = -1, yoff = -1)),
    NewObj(15709, from = 1163, name = "Serpentine helm", options = HELM_CHARGED, wearable = true, value = 110000,
        osrs = look(51228, 51229, 51230, zoom = 700, xan = 215, yan = 1724, yoff = -17).copy(maleHead = 51265, femaleHead = 51266)),
    // anti-venom and anti-venom+: each dose from the antidote++ of that dose, in OSRS's colours
    NewObj(15710, from = 5952, name = "Anti-venom(4)", options = listOf("Drink", null, null, "Empty", "Drop"), stockMarket = true, value = 440, recolour = mapOf(61 to 26772)),
    NewObj(15711, from = 5954, name = "Anti-venom(3)", options = listOf("Drink", null, null, "Empty", "Drop"), stockMarket = true, value = 330, recolour = mapOf(61 to 26772)),
    NewObj(15712, from = 5956, name = "Anti-venom(2)", options = listOf("Drink", null, null, "Empty", "Drop"), stockMarket = true, value = 220, recolour = mapOf(61 to 26772)),
    NewObj(15713, from = 5958, name = "Anti-venom(1)", options = listOf("Drink", null, null, "Empty", "Drop"), stockMarket = true, value = 110, recolour = mapOf(61 to 26772)),
    NewObj(15714, from = 5952, name = "Anti-venom+(4)", options = listOf("Drink", null, null, "Empty", "Drop"), stockMarket = true, value = 444, recolour = mapOf(61 to 61594)),
    NewObj(15715, from = 5954, name = "Anti-venom+(3)", options = listOf("Drink", null, null, "Empty", "Drop"), stockMarket = true, value = 333, recolour = mapOf(61 to 61594)),
    NewObj(15716, from = 5956, name = "Anti-venom+(2)", options = listOf("Drink", null, null, "Empty", "Drop"), stockMarket = true, value = 222, recolour = mapOf(61 to 61594)),
    NewObj(15717, from = 5958, name = "Anti-venom+(1)", options = listOf("Drink", null, null, "Empty", "Drop"), stockMarket = true, value = 111, recolour = mapOf(61 to 61594)),
    NewObj(15718, from = 6571, name = "Jar of swamp", options = listOf("Open", null, null, null, "Drop"), stockMarket = true, value = 1, recolour = mapOf(10401 to 24460),
        osrs = look(51231, -1, -1, zoom = 590, xan = 280, yan = 1756, xoff = 10, yoff = 60)),
    NewObj(15719, from = 6571, name = "Pet snakeling", options = listOf(null, null, null, null, "Drop"), value = 1,
        osrs = look(51204, -1, -1, zoom = 4000, xan = 0, yan = 67, yoff = -89)),
    NewObj(15720, from = 314, name = "Zul-andra teleport", options = listOf("Teleport", null, null, null, "Drop"), stockMarket = true, value = 10, stackable = true,
        osrs = look(51232, -1, -1, zoom = 842, xan = 566, yan = 0, xoff = 1)),
    NewObj(15721, from = 6571, name = "Tanzanite mutagen", options = listOf(null, null, null, null, "Drop"), value = 9500, recolour = mapOf(61 to 29656),
        osrs = look(2705, -1, -1, zoom = 905, xan = 189, yan = 215)),
    NewObj(15722, from = 6571, name = "Magma mutagen", options = listOf(null, null, null, null, "Drop"), value = 9500, recolour = mapOf(61 to 3008),
        osrs = look(2705, -1, -1, zoom = 905, xan = 189, yan = 215)),
    NewObj(15723, from = 1163, name = "Tanzanite helm (uncharged)", options = listOf(null, null, null, "Restore", "Drop"), wearable = true, value = 110400,
        osrs = look(51233, 51234, 51235, zoom = 700, xan = 0, yan = 1724, xoff = -1, yoff = -1)),
    NewObj(15724, from = 1163, name = "Tanzanite helm", options = listOf(null, "Wear", "Check", "Restore", "Uncharge"), wearable = true, value = 110400,
        osrs = look(51236, 51237, 51238, zoom = 700, xan = 215, yan = 1724, yoff = -17).copy(maleHead = 51267, femaleHead = 51268)),
    NewObj(15725, from = 1163, name = "Magma helm (uncharged)", options = listOf(null, null, null, "Restore", "Drop"), wearable = true, value = 110400,
        osrs = look(51239, 51240, 51241, zoom = 700, xan = 0, yan = 1724, xoff = -1, yoff = -1)),
    NewObj(15726, from = 1163, name = "Magma helm", options = listOf(null, "Wear", "Check", "Restore", "Uncharge"), wearable = true, value = 110400,
        osrs = look(51242, 51243, 51244, zoom = 700, xan = 215, yan = 1724, yoff = -17).copy(maleHead = 51269, femaleHead = 51270)),
)

val ZULRAH_LOCS = listOf(
    // Mort Myre's swamp boaty's definition with OSRS's sacrificial boat (530 model 5280 is the same rowing boat), 3 by 3
    NewLoc(44700, from = 6970, name = "Sacrificial boat", options = listOf("Board", "Quick-Board", null, null, null), models = listOf(5280), size = 3),
    // a swamp gas's definition (walk-through) with OSRS's toxic cloud: model 4086 in green, swirling, 3 by 3 at 160%
    NewLoc(44701, from = 26578, name = "null", options = listOf(null, null, null, null, null), models = listOf(4086), size = 3, anim = 11320, scale = 160,
        recolour = mapOf(10543 to 31636)),
    // the bank deposit box's definition as Zul-Andra's chest (530 model 1249 is the same chest), used from any side: the box's one
    // side is the hut's wall here
    NewLoc(44702, from = 9398, name = "Chest", options = listOf("Deposit", null, null, null, null), models = listOf(1249), anySide = true),
    // the scroll a dead Zulrah leaves beside the player: the item's own look, walked over like a swamp gas
    NewLoc(44704, from = 26578, name = "Zul-andra teleport", options = listOf("Teleport", null, null, null, null), models = listOf(51232), interactive = true),
)

/** OSRS's spotanims 1044-1047 (Zulrah), 665, 1040, 1042 (the swamp trident) and 1043 (the toxic blowpipe's special) at 2040-2047. */
val ZULRAH_SPOTS = listOf(
    NewSpot(2040, model = 51250, anim = 11313, ambient = 20, recolour = mapOf(22476 to 30608, 25511 to 30236)), // Zulrah's ranged orb
    NewSpot(2041, model = 51251, anim = 11314, ambient = 30, recolour = mapOf(22476 to 30608, 25511 to 30236)), // the toxic cloud orb
    NewSpot(2042, model = 51252, anim = 11315, ambient = 60, scaleX = 96, scaleY = 96, recolour = mapOf(5060 to 4025, 11185 to 6067, 11200 to 7097)), // magic
    NewSpot(2043, model = 51250, anim = 11313, ambient = 20, recolour = mapOf(22476 to 127, 25511 to 10355)), // the snakeling orb (white)
    NewSpot(2044, model = 51253, anim = 11316, recolour = mapOf(43270 to 33558, 43038 to 33438)), // the swamp trident's cast
    NewSpot(2045, model = 51255, anim = 11318, recolour = mapOf(43270 to 33558, 43038 to 33438)), // its projectile
    NewSpot(2046, model = 51254, anim = 11317, recolour = mapOf(43051 to 33558, 43038 to 33438, 4 to 29985)), // its impact
    NewSpot(2047, model = 51271, anim = 11321), // Toxic Siphon's projectile
)

/**
 * The boat and chest once put on Tirannwn's south shore (2151,3115 and 2158,3122) as a stand-in for the village, taken
 * out again: Zul-Andra is OSRS's own map now (OsrsMap.kt's 8751), with them on OSRS's tiles.
 */
val ZULRAH_LOC_REMOVALS = listOf(
    LocRemoval(0, 2151..2158, 3115..3122, setOf(44700, 44702)),
    // the three trees OSRS took out where the coast path south of Port Tyras starts (OsrsMap.kt's OSRS_WALKABLE)
    LocRemoval(0, 2157..2157, 3118..3118, setOf(3886)),
    LocRemoval(0, 2159..2163, 3119..3119, setOf(3886)),
)

/** Zulrah's render animations ([NewBas]): its stand and swim, the snakeling's, and the human stand and walk its NPCs use. */
val ZULRAH_BAS = listOf(
    NewBas(1503, stand = 11302, walk = 11302),
    NewBas(1504, stand = 11310, walk = 11312),
    NewBas(1505, stand = 808, walk = 819),
)
