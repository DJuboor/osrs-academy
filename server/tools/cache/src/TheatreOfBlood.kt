package academy.cache

import io.netty.buffer.Unpooled
import java.nio.file.Path

/*
 * OSRS's Theatre of Blood: its six bosses and what they call, their rooms, the treasure vault and Ver Sinhaza, the town at
 * its door (map squares 530 has not). Models, animations and spotanims come from OSRS's cache
 * (server/tools/cache/osrs/<id>.dat and seq<id>/, read out of a RuneLite jagexcache), named as Jagex names them.
 * Ids: npcs 14473-14517, models 74000-74099 (the squares' from 74100, 200 each), seqs 12020-12189, framesets 3522-3599 and
 * 4442-4659, framebases 4600-4699, BAS 1620-1660, spotanims 2523-2525 and 2526-2585 (OSRS's id and 977), locs 65600-66899 and,
 * where a player clicks one or a fight places it, 45010-45059, sounds 10200-10300, obj 16678, spotanims 3780-3785.
 */

/** (our seq, OSRS's, its framebase, its frame group), as read from OSRS's cache. */
private data class TobSeq(val id: Int, val osrs: Int, val base: Int, val group: Int)

private val TOB_SEQS = listOf(
    TobSeq(12020, 8090, 1812, 2156), // the Maiden: idle
    TobSeq(12021, 8091, 1812, 2154), // her blood attack
    TobSeq(12022, 8092, 1812, 2153), // her special, the tornado
    TobSeq(12023, 8093, 1812, 2155), // her death, first part
    TobSeq(12024, 8094, 1812, 2157), // and second
    TobSeq(12025, 8095, 1821, 2175), // a Nylocas Matomenos: walk
    TobSeq(12026, 8096, 1821, 2176), // stand
    TobSeq(12027, 8097, 1821, 2174), // death
    TobSeq(12028, 8098, 1821, 2174), // healing her
    TobSeq(12029, 8101, 1814, 2161), // a blood spawn: walk
    TobSeq(12030, 8102, 1814, 2159), // stand
    TobSeq(12031, 8103, 1814, 2160), // death
    TobSeq(12032, 8100, 1818, 5315), // the tornado on its way
    TobSeq(12033, 8099, 1816, 5317), // blood lying on the floor
    TobSeq(12034, 1969, 835, 7574), // blood thrown
    TobSeq(12035, 7929, 1764, 7143), // the room's own scenery
    // the other rooms', by Jagex's own names
    TobSeq(12036, 7987, 1799, 2103), // top_spider_magic_walk
    TobSeq(12037, 7988, 1799, 2099), // top_spider_magic_idle
    TobSeq(12038, 7989, 1799, 5295), // top_spider_magic_attack
    TobSeq(12039, 7990, 1799, 2102), // top_spider_magic_meleeattack
    TobSeq(12040, 7991, 1799, 2100), // top_spider_magic_death
    TobSeq(12041, 7992, 1799, 2101), // top_spider_magic_death_detonate
    TobSeq(12042, 7993, 1801, 2111), // top_spider_ranged_idle
    TobSeq(12043, 7997, 1801, 2115), // top_spider_ranged_walk
    TobSeq(12044, 7998, 1801, 5293), // top_spider_ranged_death
    TobSeq(12045, 7999, 1801, 5291), // top_spider_ranged_attack
    TobSeq(12046, 8000, 1801, 5294), // top_spider_ranged_death_detonate
    TobSeq(12047, 8001, 1801, 5292), // top_spider_ranged_meleeattack
    TobSeq(12048, 8002, 1800, 2105), // top_spider_melee_idle
    TobSeq(12049, 8003, 1800, 5287), // top_spider_melee_walk
    TobSeq(12050, 8004, 1800, 2109), // top_spider_melee_attack
    TobSeq(12051, 8005, 1800, 5290), // top_spider_melee_death
    TobSeq(12052, 8006, 1800, 5288), // top_spider_melee_death_detonate
    TobSeq(12053, 8075, 1800, 5289), // top_spider_melee_spawn
    TobSeq(12054, 8073, 1832, 10272), // nylocas_pillar_precollapse
    TobSeq(12055, 8074, 1832, 10272), // nylocas_pillar_collapse
    TobSeq(12056, 8058, 1811, 2148), // xarpus_idle
    TobSeq(12057, 8059, 1811, 2149), // xarpus_attack_ranged
    TobSeq(12058, 8060, 1811, 5322), // xarpus_absorb
    TobSeq(12059, 8061, 1811, 2146), // xarpus_fly_up
    TobSeq(12060, 8062, 1811, 2150), // xarpus_death_a
    TobSeq(12061, 8063, 1811, 2151), // xarpus_death_b
    TobSeq(12062, 8064, 1820, 5313), // xarpus_exhumed_start
    TobSeq(12063, 8065, 1820, 5313), // xarpus_exhumed_loop
    TobSeq(12064, 8066, 1820, 5314), // xarpus_exhumed_end
    TobSeq(12065, 8067, 1816, 2168), // xarpus_acid_splat_start
    TobSeq(12066, 8068, 1816, 2168), // xarpus_acid_splat_loop
    TobSeq(12067, 8069, 1816, 2167), // xarpus_acid_splat_end
    TobSeq(12068, 8076, 1798, 2097), // spider_tank_idle
    TobSeq(12069, 8077, 1798, 2098), // spider_tank_walk
    TobSeq(12070, 8078, 1798, 2096), // spider_tank_death
    TobSeq(12071, 8079, 1798, 2096), // spider_tank_spawn
    TobSeq(12072, 8080, 1823, 5323), // bloat_ready
    TobSeq(12073, 8081, 1823, 5324), // bloat_walk
    TobSeq(12074, 8082, 1823, 5325), // bloat_sleep
    TobSeq(12075, 8083, 1815, 2163), // bloat_flies_large
    TobSeq(12076, 8084, 1815, 2162), // bloat_flies_small
    TobSeq(12077, 8085, 1823, 5326), // bloat_death
    TobSeq(12078, 8088, 1828, 10282), // bloat_falling_flesh
    TobSeq(12079, 8089, 905, 7580), // bloat_stunned_short
    TobSeq(12080, 8052, 1802, 10276), // verzik_pillar_collapse
    TobSeq(12081, 8053, 1807, 10275), // verzik_throne_transform_initial
    TobSeq(12082, 8104, 1802, 10277), // verzik_pillar_fade
    TobSeq(12083, 8107, 1796, 2093), // verzik_phase1_idle
    TobSeq(12084, 8108, 1807, 10275), // verzik_throne_transform
    TobSeq(12085, 8109, 1796, 2134), // verzik_phase1_attack_magic
    TobSeq(12086, 8110, 1796, 2133), // verzik_phase1_defend
    TobSeq(12087, 8111, 1796, 5307), // verzik_phase1_death
    TobSeq(12088, 8112, 1808, 5301), // verzik_phase2_spawn
    TobSeq(12089, 8113, 1808, 2129), // verzik_phase2_idle
    TobSeq(12090, 8114, 1808, 5300), // verzik_phase2_attack_magic
    TobSeq(12091, 8116, 1808, 2127), // verzik_phase2_attack_melee
    TobSeq(12092, 8117, 1808, 2128), // verzik_phase2_heal
    TobSeq(12093, 8118, 1808, 2124), // verzik_phase2_death
    TobSeq(12094, 8119, 1810, 2141), // verzik_phase3_spawn
    TobSeq(12095, 8120, 1810, 2137), // verzik_phase3_idle
    TobSeq(12096, 8121, 1810, 2138), // verzik_phase3_walk
    TobSeq(12097, 8123, 1810, 2135), // verzik_phase3_attack_melee
    TobSeq(12098, 8124, 1810, 2140), // verzik_phase3_attack_magic
    TobSeq(12099, 8125, 1810, 2142), // verzik_phase3_attack_ranged
    TobSeq(12100, 8126, 1810, 5302), // verzik_phase3_attack_powerblast
    TobSeq(12101, 8127, 1810, 5303), // verzik_phase3_attack_webspin
    TobSeq(12102, 8128, 1810, 2139), // verzik_phase3_death_a
    TobSeq(12103, 8129, 1809, 5304), // verzik_phase3_death_b
    TobSeq(12104, 8136, 1822, 2177), // sotetseg_walk
    TobSeq(12105, 8137, 1822, 5299), // sotetseg_idle
    TobSeq(12106, 8138, 1822, 5298), // sotetseg_attack_melee
    TobSeq(12107, 8139, 1822, 5297), // sotetseg_attack_ranged
    TobSeq(12108, 8140, 1822, 5296), // sotetseg_death
    TobSeq(12109, 3354, 552, 12373), // book_spin
    TobSeq(12110, 8133, 1816, 5318), // verzik_blood_projectile
    TobSeq(12111, 465, 763, 8514), // watersplash
    TobSeq(12112, 4730, 1102, 10245), // myq3_vampire_teleport_projectile_anim
    TobSeq(12113, 1102, 607, 8578), // druidicspirit_druidsshield_spotanim
    TobSeq(12114, 653, 863, 7611), // failedspell
    TobSeq(12115, 7571, 1689, 7273), // zuk_proj
    TobSeq(12116, 8132, 1740, 2122), // verzik_lightning_impact
    TobSeq(12117, 8131, 1813, 5319), // verzik_ranged_vile
    TobSeq(12118, 8115, 808, 10000), // verzik_phase2_lightning_spot
    TobSeq(12119, 5660, 1302, 9714), // lotr_tarn_mutant_proj_spot
    TobSeq(12120, 7883, 1781, 7114), // ds2_galvek_water_launched
    TobSeq(12121, 5835, 1353, 10182), // tol_homonculus_magic_spotanim
    TobSeq(12122, 8134, 1816, 2164), // verzik_blood_impact
    TobSeq(12123, 7680, 1728, 9649), // fossil_spot_lavabeast_bomb
    TobSeq(12124, 660, 901, 7697), // strike_impact
    TobSeq(12125, 664, 831, 7613), // blast_impact
    TobSeq(12126, 8130, 1817, 2169), // verzik_webspin
    TobSeq(12127, 5358, 68, 4665), // qip_watchtower_ogre_spell_travel
    TobSeq(12128, 8144, 1819, 5320), // sotetseg_shared_projectile
    TobSeq(12129, 7616, 1689, 7272), // inferno_splitter_proj
    TobSeq(12130, 8106, 1824, 10273), // throne_room_arrow_float
    TobSeq(12131, 8143, 1831, 10278), // sotetseg_tile_glow
    TobSeq(12132, 8086, 1827, 10281), // bloat_chamber_idle
    TobSeq(12133, 8087, 1826, 10283), // bloat_swinging_chain
    TobSeq(12134, 8105, 1825, 10274), // treasure_room_teleport_crystal
    TobSeq(12135, 8141, 1829, 10279), // sotetseg_wall_float
    TobSeq(12136, 8142, 1830, 10280), // sotetseg_shadow_portal
)

/** OSRS seq [osrs] as this cache has it. */
fun tobSeq(osrs: Int): Int = TOB_SEQS.first { it.osrs == osrs }.id

private val TOB_GROUPS = TOB_SEQS.map { it.group }.distinct()
private val TOB_BASES = TOB_SEQS.map { it.base }.distinct()
/** The frame groups' ids: two runs nothing else has. */
private val TOB_FRAMESETS = (3522..3599) + (4442..4659)

val TOB_ANIMS = TOB_SEQS.map { OsrsAnim(it.id, osrs = it.osrs, frameset = TOB_FRAMESETS[TOB_GROUPS.indexOf(it.group)], base = 4600 + TOB_BASES.indexOf(it.base)) }

val TOB_MODELS = mapOf(
    74000 to 35385, 74001 to 35388, 74002 to 35387, 74003 to 35386, 74004 to 35384, 74005 to 35389, // the Maiden: whole, at 70%, 50% and 30%, dying, dead
    74006 to 35402, 74007 to 35392, // a Nylocas Matomenos, a blood spawn
    74008 to 35398, 74009 to 6379, 74010 to 35395, // the tornado, blood thrown, blood on the floor
    // the other rooms' creatures and effects
    74011 to 35383, 74012 to 35382, 74013 to 35183, 74014 to 35184, 74015 to 35182, 74016 to 35404, 74017 to 35179, 74018 to 35378,
    74019 to 35381, 74020 to 35379, 74021 to 35229, 74022 to 35230, 74023 to 32999, 74024 to 35190, 74025 to 35181, 74026 to 35403,
    74027 to 21832, 74028 to 35401, 74029 to 35732, 74030 to 35394, 74031 to 2223, 74032 to 18029, 74033 to 3569, 74034 to 35185,
    74035 to 35393, 74036 to 35578, 74037 to 35577, 74038 to 35576, 74039 to 35579, 74040 to 3473, 74041 to 3070, 74042 to 3080,
    74043 to 33007, 74044 to 35343, 74045 to 35342, 74046 to 35391, 74047 to 35390, 74048 to 35345, 74049 to 21384, 74050 to 35019,
    74051 to 22769, 74052 to 35399, 74053 to 35405, 74054 to 3082, 74055 to 3088, 74056 to 35397, 74057 to 20390, 74058 to 35400,
    74059 to 35344, 74060 to 33009,
    74061 to 35747, 74062 to 35375, 74063 to 35346, // the Dawnbringer: inventory, worn, its cast
).map { (id, osrs) -> NewModel(id, osrs) }

/** What the raid lends. */
val TOB_OBJS = listOf(
    NewObj(16678, from = 1403, name = "Dawnbringer", options = listOf(null, "Wield", null, null, "Drop"), wearable = true, value = 1, // 22516
        osrs = OsrsLook(74061, 74062, 74062, zoom = 1490, xan = 153, yan = 1159, zan = 0, xoff = 3, yoff = -8)),
    NewObj(16679, from = 4049, name = "Bandages", options = listOf("Heal", null, null, null, "Destroy")), // 25730, whose model is 2009's
)

/** Their render animations: stand and walk (OSRS's NPC opcodes 13 and 14). */
val TOB_BAS = listOf(
    NewBas(1620, stand = tobSeq(8090), walk = tobSeq(8090)), // the Maiden, who never leaves her place
    NewBas(1621, stand = tobSeq(8096), walk = tobSeq(8095)), // a Nylocas Matomenos
    NewBas(1622, stand = tobSeq(8102), walk = tobSeq(8101)), // a blood spawn
    NewBas(1623, stand = tobSeq(8080), walk = tobSeq(8081)), // the Pestilent Bloat
    NewBas(1624, stand = tobSeq(8002), walk = tobSeq(8003)), // a Nylocas Ischyros
    NewBas(1625, stand = tobSeq(7993), walk = tobSeq(7997)), // a Nylocas Toxobolos
    NewBas(1626, stand = tobSeq(7988), walk = tobSeq(7987)), // a Nylocas Hagios
    NewBas(1627, stand = tobSeq(8060), walk = tobSeq(8060)), // Xarpus as he feeds
    NewBas(1628, stand = tobSeq(8058), walk = tobSeq(8058)), // on the wing
    NewBas(1629, stand = tobSeq(8063), walk = tobSeq(8063)), // dead
    NewBas(1630, stand = tobSeq(8137), walk = tobSeq(8136)), // Sotetseg
    NewBas(1631, stand = tobSeq(8100), walk = tobSeq(8100)), // his maze's tornado, and Verzik's
    NewBas(1632, stand = tobSeq(8107), walk = tobSeq(8107)), // Verzik on her throne
    NewBas(1633, stand = tobSeq(8112), walk = tobSeq(8112)), // rising from it
    NewBas(1634, stand = tobSeq(8113), walk = tobSeq(8113)), // in the air
    NewBas(1635, stand = tobSeq(8120), walk = tobSeq(8121)), // as a spider
    NewBas(1636, stand = tobSeq(8129), walk = tobSeq(8129)), // as the bat she dies as
    NewBas(1637, stand = tobSeq(8076), walk = tobSeq(8077)), // a Nylocas Athanatos
)

private val TOB_ATTACK = listOf(null, "Attack", null, null, null)
private val TOB_NONE = listOf<String?>(null, null, null, null, null)

private fun maiden(id: Int, model: Int, options: List<String?> = TOB_ATTACK) =
    NewNpc(id, from = 2745, name = "The Maiden of Sugadinti", level = 940, scale = 100, recolour = emptyMap(), options = options,
        look = NpcLook(listOf(model), size = 6, bas = 1620))

val TOB_NPCS = listOf(
    maiden(14473, 74000), maiden(14474, 74001), maiden(14475, 74002), maiden(14476, 74003), // whole, 70%, 50%, 30%
    maiden(14477, 74004, TOB_NONE), maiden(14478, 74005, TOB_NONE), // dying, dead
    NewNpc(14479, from = 2745, name = "Nylocas Matomenos", level = 115, scale = 100, options = TOB_ATTACK,
        recolour = mapOf(960 to 8088, 33728 to 9098, 22443 to 8076, 11200 to 10159, 56256 to 7700, 50099 to 7106),
        look = NpcLook(listOf(74006), size = 2, bas = 1621)),
    NewNpc(14480, from = 2745, name = "Blood spawn", level = 55, scale = 100, recolour = emptyMap(), options = TOB_ATTACK,
        look = NpcLook(listOf(74007), size = 1, bas = 1622)),
    tob(14481, "Pestilent Bloat", 870, 74016, size = 5, bas = 1623, scale = 104), // OSRS's 8359
    // the Nylocas: a small and a big one of each style (8342-8347), and their king in each (8354-8357), the first as he lands
    tob(14482, "Nylocas Ischyros", 162, 74013, size = 1, bas = 1624, scale = 34),
    tob(14483, "Nylocas Toxobolos", 162, 74014, size = 1, bas = 1625, scale = 34),
    tob(14484, "Nylocas Hagios", 162, 74015, size = 1, bas = 1626, scale = 34),
    tob(14485, "Nylocas Ischyros", 260, 74013, size = 2, bas = 1624, scale = 63),
    tob(14486, "Nylocas Toxobolos", 260, 74014, size = 2, bas = 1625, scale = 63),
    tob(14487, "Nylocas Hagios", 260, 74015, size = 2, bas = 1626, scale = 63),
    tob(14488, "Nylocas Vasilias", 800, 74013, size = 4, bas = 1624, scale = 133, options = TOB_NONE),
    tob(14489, "Nylocas Vasilias", 800, 74013, size = 4, bas = 1624, scale = 133),
    tob(14490, "Nylocas Vasilias", 800, 74015, size = 4, bas = 1626, scale = 133),
    tob(14491, "Nylocas Vasilias", 800, 74014, size = 4, bas = 1625, scale = 133),
    // Xarpus feeding, on the wing and dead (8339-8341)
    tob(14492, "Xarpus", 960, 74011, size = 3, bas = 1627, scale = 50, options = TOB_NONE),
    tob(14493, "Xarpus", 960, 74011, size = 5, bas = 1628, scale = 50),
    tob(14494, "Xarpus", 960, 74012, size = 5, bas = 1629, scale = 50, options = TOB_NONE),
    // Sotetseg while his maze holds one, and to fight, and the maze's tornado (8387-8389)
    tob(14495, "Sotetseg", 995, 74026, size = 5, bas = 1630, options = TOB_NONE),
    tob(14496, "Sotetseg", 995, 74026, size = 5, bas = 1630),
    tob(14497, "Shadow tornado", 0, 74008, size = 3, bas = 1631, scale = 110, options = TOB_NONE, recolour = mapOf(0 to 929), turn = 0),
    // Verzik before the fight, in each of its phases and between them, and the bat she dies as (8369-8375)
    tob(14498, "Verzik Vitur", 1040, 74017, size = 5, bas = 1632, options = listOf("Talk-to", null, null, null, null), turn = 0),
    tob(14499, "Verzik Vitur", 1040, 74017, size = 5, bas = 1632, turn = 0),
    tob(14500, "Verzik Vitur", 1040, 74018, size = 5, bas = 1633, options = TOB_NONE),
    tob(14501, "Verzik Vitur", 1265, 74018, size = 3, bas = 1634),
    tob(14502, "Verzik Vitur", 1265, 74019, size = 7, bas = 1635, options = TOB_NONE),
    tob(14503, "Verzik Vitur", 1520, 74019, size = 7, bas = 1635),
    tob(14504, "Verzik Vitur", 1520, 74020, size = 3, bas = 1636, options = TOB_NONE),
    tob(14505, "Web", 0, 74027, size = 1, bas = null, scale = 40), // drawn by its loc (8376)
    tob(14506, "Supporting Pillar", 0, 74023, size = 3, bas = null, scale = 1, options = TOB_NONE), // likewise (8379)
    tob(14507, "Collapsing Pillar", 0, 74021, size = 5, bas = null, options = TOB_NONE), // 8377
    tob(14508, "Collapsing Pillar", 0, 74022, size = 5, bas = null, options = TOB_NONE), // its rubble (8378)
    tob(14509, "Nylocas Ischyros", 162, 74013, size = 2, bas = 1624, scale = 55), // Verzik's own (8381-8383)
    tob(14510, "Nylocas Toxobolos", 162, 74014, size = 2, bas = 1625, scale = 55),
    tob(14511, "Nylocas Hagios", 162, 74015, size = 2, bas = 1626, scale = 55),
    tob(14512, "Nylocas Athanatos", 350, 74025, size = 3, bas = 1637, scale = 125), // 8384
    tob(14513, "Nylocas Matomenos", 115, 74006, size = 2, bas = 1621, // Verzik's (8385)
        recolour = mapOf(960 to 8088, 33728 to 9098, 22443 to 8076, 11200 to 10159, 56256 to 7700, 50099 to 7106)),
    tob(14514, "Tornado", 0, 74008, size = 1, bas = 1631, options = TOB_NONE, recolour = mapOf(0 to 46036), turn = 0), // 8386
    tob(14515, "Support", 0, 74027, size = 3, bas = null, scale = 1, options = TOB_NONE), // what the Nylocas gnaw at, drawn by its loc (8358)
    tob(14516, "Verzik's throne", 0, 74024, size = 3, bas = null, options = TOB_NONE), // 8380
)

private fun tob(id: Int, name: String, level: Int, model: Int, size: Int, bas: Int?, scale: Int = 100, options: List<String?> = TOB_ATTACK,
    recolour: Map<Int, Int> = emptyMap(), turn: Int? = null) =
    NewNpc(id, from = 2745, name = name, level = level, scale = scale, recolour = recolour, options = options, look = NpcLook(listOf(model), size = size, bas = bas, turn = turn))

val TOB_SPOTS = listOf(
    NewSpot(2523, model = 74008, anim = tobSeq(8100)), // the tornado (OSRS's 1577)
    NewSpot(2524, model = 74009, anim = tobSeq(1969)), // blood thrown (1578)
    NewSpot(2525, model = 74010, anim = tobSeq(8099)), // blood on the floor (1579)
    // the other rooms': OSRS's id and 977 more
    NewSpot(2526, model = 74028, anim = tobSeq(8066)), // xarpus_exhumed_end
    NewSpot(2527, model = 74029, anim = tobSeq(3354)), // xarpus_exhumed_energyorb
    NewSpot(2528, model = 74030, anim = tobSeq(8069)), // xarpus_acidpool_end_0
    NewSpot(2529, model = 74030, anim = tobSeq(8069), turn = 90), // xarpus_acidpool_end_1
    NewSpot(2530, model = 74030, anim = tobSeq(8069), turn = 180), // xarpus_acidpool_end_2
    NewSpot(2531, model = 74030, anim = tobSeq(8069), turn = 270), // xarpus_acidpool_end_3
    NewSpot(2532, model = 74030, anim = tobSeq(8133), scaleX = 150, scaleY = 150), // xarpus_acidspit
    NewSpot(2533, model = 74031, anim = tobSeq(465), scaleX = 72, scaleY = 72, recolour = mapOf(43237 to 14259)), // xarpus_acidsplash
    NewSpot(2534, model = 74032, anim = tobSeq(4730), scaleX = 32, scaleY = 32, recolour = mapOf(37099 to 43125)), // xarpus_guano
    NewSpot(2535, model = 74033, anim = tobSeq(1102), scaleX = 144, scaleY = 72, recolour = mapOf(16320 to 8668, 22426 to 7634)), // nylocas_shielded
    NewSpot(2536, model = 74034, anim = -1, scaleX = 43, scaleY = 43, ambient = 5), // nylocas_rangedprojectile_size1
    NewSpot(2537, model = 74034, anim = -1, scaleX = 80, scaleY = 80, ambient = 5), // nylocas_rangedprojectile_sizemid
    NewSpot(2538, model = 74034, anim = -1, ambient = 5), // nylocas_rangedprojectile_size2
    NewSpot(2539, model = 74013, anim = tobSeq(8005), scaleX = 43, scaleY = 43), // nylocas_death_melee_standard
    NewSpot(2540, model = 74014, anim = tobSeq(7998), scaleX = 43, scaleY = 43), // nylocas_death_ranged_standard
    NewSpot(2541, model = 74015, anim = tobSeq(7991), scaleX = 43, scaleY = 43), // nylocas_death_magic_standard
    NewSpot(2542, model = 74013, anim = tobSeq(8006), scaleX = 43, scaleY = 43), // nylocas_death_melee_detonate
    NewSpot(2543, model = 74014, anim = tobSeq(8000), scaleX = 43, scaleY = 43), // nylocas_death_ranged_detonate
    NewSpot(2544, model = 74015, anim = tobSeq(7992), scaleX = 43, scaleY = 43), // nylocas_death_magic_detonate
    NewSpot(2545, model = 74035, anim = tobSeq(8083)), // bloat_flies_large
    NewSpot(2546, model = 74035, anim = tobSeq(8084)), // bloat_flies_small
    NewSpot(2547, model = 74036, anim = tobSeq(8088)), // bloat_falling_flesh1
    NewSpot(2548, model = 74037, anim = tobSeq(8088)), // bloat_falling_flesh2
    NewSpot(2549, model = 74038, anim = tobSeq(8088)), // bloat_falling_flesh3
    NewSpot(2550, model = 74039, anim = tobSeq(8088)), // bloat_falling_flesh4
    NewSpot(2551, model = 74040, anim = -1, ambient = 60, contrast = 60, recolour = mapOf(21190 to 7126)), // wild_cave_bow_arrow_travel
    NewSpot(2552, model = 74041, anim = tobSeq(8089), ambient = 40, contrast = 40), // bloat_stunned
    NewSpot(2553, model = 74042, anim = tobSeq(653), ambient = 50, contrast = 50, recolour = mapOf(61 to 929)), // bloat_blood_splat
    NewSpot(2557, model = 74043, anim = tobSeq(7571), scaleX = 90, scaleY = 90, ambient = 60, recolour = mapOf(916 to 33612, 968 to 33474, 960 to 34025, 557 to 33457)), // verzik_phase1_projectile
    NewSpot(2558, model = 74044, anim = tobSeq(8132)), // verzik_phase1_impact
    NewSpot(2559, model = 74045, anim = tobSeq(8132), scaleX = 520, scaleY = 520), // verzik_phase1_impactpillar
    NewSpot(2560, model = 74046, anim = -1), // verzik_phase2_ranged
    NewSpot(2561, model = 74047, anim = tobSeq(8131)), // verzik_ranged_impact
    NewSpot(2562, model = 74048, anim = tobSeq(8115), scaleX = 100, scaleY = 100, ambient = 60, recolour = mapOf(5239 to 33752, 43117 to 33752, 6257 to 33752, 10462 to 33752, 10836 to 33752)), // verzik_phase2_lightning
    NewSpot(2563, model = 74049, anim = tobSeq(5660), recolour = mapOf(935 to 50101, 576 to 50089)), // verzik_phase2_spawn_armouredtank_proj
    NewSpot(2564, model = 74050, anim = tobSeq(7883), ambient = 30, recolour = mapOf(33003 to 50130, 32883 to 50112, 36382 to 50101, 36754 to 50089, 37774 to 50081)), // verzik_phase2_bloodglobule
    NewSpot(2565, model = 74050, anim = tobSeq(7883), scaleX = 160, scaleY = 160, ambient = 30, recolour = mapOf(33003 to 22457, 32883 to 22187, 36382 to 22053, 36754 to 22036, 37774 to 21146)), // verzik_phase2_poisonglobule
    NewSpot(2566, model = 74051, anim = tobSeq(5835), recolour = mapOf(34386 to 50089, 34390 to 50112, 34382 to 50101)), // verzik_phase2_spawning
    NewSpot(2567, model = 74033, anim = tobSeq(1102), scaleX = 420, scaleY = 210, recolour = mapOf(16320 to 20416, 22426 to 19379)), // verzik_phase2_poisonaura
    NewSpot(2568, model = 74010, anim = tobSeq(8133)), // verzik_phase2_bloodproj
    NewSpot(2569, model = 74010, anim = tobSeq(8134)), // verzik_phase2_bloodimpact
    NewSpot(2570, model = 74052, anim = -1, contrast = 44), // verzik_phase3_rangeproj
    NewSpot(2571, model = 74043, anim = tobSeq(7571), scaleX = 90, scaleY = 90, ambient = 60, recolour = mapOf(916 to 33612, 968 to 33474, 960 to 34025, 557 to 33457)), // verzik_phase3_mageproj
    NewSpot(2572, model = 74051, anim = tobSeq(5835), recolour = mapOf(34390 to 11197, 34386 to 11191, 34382 to 11183)), // verzik_powerblast_safezone
    NewSpot(2573, model = 74043, anim = tobSeq(7571), scaleX = 90, scaleY = 90, ambient = 60, recolour = mapOf(916 to 20149, 968 to 20139, 960 to 21413, 557 to 20376)), // verzik_powerblast_projanim_down
    NewSpot(2574, model = 74033, anim = tobSeq(1102), recolour = mapOf(22426 to 11191, 16320 to 11197)), // verzik_powerblast_protection
    NewSpot(2575, model = 74053, anim = tobSeq(7680), recolour = mapOf(11224 to 20149)), // verzik_acidbomb_projanim
    NewSpot(2576, model = 74054, anim = tobSeq(660), ambient = 30, contrast = 30, recolour = mapOf(926 to 20149, 947 to 20254)), // verzik_acidbomb_small_impact
    NewSpot(2577, model = 74055, anim = tobSeq(664), ambient = 40, contrast = 40, recolour = mapOf(960 to 20149, 6080 to 20254)), // verzik_acidbomb_impact
    NewSpot(2578, model = 74056, anim = tobSeq(8130)), // verzik_p3_web_proj
    NewSpot(2579, model = 74008, anim = tobSeq(8100), ambient = 50, contrast = 50, recolour = mapOf(0 to 46036)), // verzik_p3_creeper_spot
    NewSpot(2580, model = 74057, anim = tobSeq(5358), ambient = 20, recolour = mapOf(22476 to 854, 25511 to 788)), // sotetseg_zap
    NewSpot(2581, model = 74058, anim = tobSeq(8144), scaleX = 100, scaleY = 100), // sotetseg_sharedattack
    NewSpot(2582, model = 74059, anim = tobSeq(8132)), // sotetseg_sharedattack_impact
    NewSpot(2583, model = 74060, anim = tobSeq(7616), scaleX = 256, scaleY = 256, ambient = 60, recolour = mapOf(36800 to 957, 36781 to 792, 43951 to 910)), // sotetseg_maging
    NewSpot(2584, model = 74060, anim = tobSeq(7616), scaleX = 256, scaleY = 256, ambient = 60, recolour = mapOf(36800 to 4, 36781 to 33, 43951 to 41)), // sotetseg_ranging
    NewSpot(2585, model = 74008, anim = tobSeq(8100), ambient = 100, contrast = 100, recolour = mapOf(0 to 5243)), // sotetseg_drain
    // the Dawnbringer's cast, projectile and impact, and Pulsate's (1543-1548), by the swamp trident's animations (Zulrah.kt)
    NewSpot(3780, model = 74063, anim = 11316),
    NewSpot(3781, model = 51255, anim = 11318, recolour = mapOf(43270 to 51484, 43038 to 9152)),
    NewSpot(3782, model = 51254, anim = 11317, recolour = mapOf(43051 to 9152, 43038 to 9152, 4 to 51484)),
    NewSpot(3783, model = 74063, anim = 11316, recolour = mapOf(9152 to 10363)),
    NewSpot(3784, model = 51255, anim = 11318, recolour = mapOf(43270 to 51484, 43038 to 10363)),
    NewSpot(3785, model = 51254, anim = 11317, recolour = mapOf(43051 to 10363, 43038 to 10363, 4 to 51484)),
)

/** What OSRS put in the water and the graveyard there for later content (Sailing's cursed water): left out. */
private val SAILING = ((60383..60389) + 61215).associateWith { -1 }

val TOB_REGIONS = listOf(
    // the Maiden's room and east of it the hall the raid begins in: 2009 has a square of its own where OSRS has the hall, so the two stand on empty ones
    // the barrier across each room's way in and the passage out of it are clicked, and a click's packet holds an id in 16 bits
    OsrsRegion(13894, from = 12613, firstLoc = 65600, firstModel = 74100, environment = 14231, extra = setOf(32755), ids = mapOf(32755 to 45010, 33113 to 45011)), // the Barrows crypts'
    OsrsRegion(14150, from = 12869, firstLoc = 67050, firstModel = 76100, environment = 14231, bare = 58..63), // OSRS's has LOBBY written there in floor tiles
    // the Bloat's, the Nylocas', Sotetseg's and his maze, Xarpus's, Verzik's, the vault: 2009 has squares of its own where OSRS
    // has Sotetseg's, Verzik's and the vault, so those three stand on empty ones
    OsrsRegion(13125, firstLoc = 65700, firstModel = 74300, maxLocs = 150, environment = 14231),
    OsrsRegion(13122, firstLoc = 65850, firstModel = 74500, maxLocs = 150, environment = 14231, extra = setOf(32863, 32864), ids = mapOf(32862 to 45012, 32863 to 45013, 32864 to 45014)), // a support whole, falling, fallen
    OsrsRegion(13380, from = 13123, firstLoc = 66000, firstModel = 74700, maxLocs = 150, environment = 14231, extra = setOf(33033, 33035, 33036), ids = mapOf(33033 to 45015, 33034 to 45055, 33035 to 45016, 33036 to 45017)), // his maze's tiles
    OsrsRegion(13379, firstLoc = 66150, firstModel = 74900, maxLocs = 150, environment = 14231, ids = mapOf(33037 to 45018)), // its way out
    OsrsRegion(12612, firstLoc = 66300, firstModel = 75100, maxLocs = 150, environment = 14231, extra = setOf(32743, 32744), ids = mapOf(32743 to 45019, 32744 to 45020, 32741 to 45021, 32751 to 45022)), // an exhumed, acid, the skeleton, Verzik's door
    OsrsRegion(13382, from = 12611, locs = mapOf(32736 to -1), firstLoc = 66450, firstModel = 75300, maxLocs = 150, environment = 14231, extra = setOf(32686, 32687, 32734, 32737, 32738),
        ids = mapOf(32686 to 45023, 32687 to 45024, 32734 to 45025, 32737 to 45026, 32738 to 45027)), // her throne (none on the map: she sits on it till she leaves it, and then the fight puts it there), a pillar, a web, the throne moving, the way to the vault
    OsrsRegion(13384, from = 12867, firstLoc = 66600, firstModel = 75500, maxLocs = 150, environment = 14231, extra = setOf(32990, 32991, 32992, 32993, 32994, 32758, 32759),
        ids = mapOf(32990 to 45028, 32991 to 45029, 32992 to 45030, 32993 to 45031, 32994 to 45032, 32995 to 45033, 32996 to 45034, 33016 to 45035, 32758 to 45036, 32759 to 45037, 33011 to 45038, 33014 to 45039,
            33000 to 45040, 33001 to 45041, 33002 to 45042, 33003 to 45043)), // the monumental chests, stairs, crystal, supplies, tables, bookshelves
    // the shore between Meiyerditch and Ver Sinhaza, open sea in 2009, and Ver Sinhaza; their fog Meiyerditch's
    // (the boat of Darkness of Hallowvale moored below the castle, and boards in the walls that shut the castle's drain in OSRS)
    OsrsRegion(14641, firstLoc = 66900, firstModel = 75900, maxLocs = 150, environment = 14386, locs = SAILING, add = listOf(MapLoc(17955, 0, 11, 37, 10, 0))),
    OsrsRegion(14642, firstLoc = 66750, firstModel = 75700, maxLocs = 150, environment = 14386, locs = SAILING,
        add = listOf(11, 15).flatMap { y -> listOf(14, 15).map { x -> MapLoc(45056, 0, x, y, 0, 3) } },
        ids = mapOf(32653 to 45044, 32655 to 45045, 32656 to 45046, 32665 to 45047, 32666 to 45048, 32987 to 45049, 32554 to 45050, 32555 to 45051, 42523 to 45052, 32548 to 45053, 38092 to 45054)),
    // what is seen past it, without the lantern, stove and water barrel whose flames and water aren't ported: Slepe's fields to the north and the sea to the east
    OsrsRegion(14643, firstLoc = 67150, firstModel = 76300, maxLocs = 150, environment = 14386, locs = SAILING + mapOf(8703 to -1, 11468 to -1, 32631 to -1), view = true),
    OsrsRegion(14897, firstLoc = 67300, firstModel = 76500, environment = 14386, locs = SAILING, view = true),
    OsrsRegion(14898, firstLoc = 67400, firstModel = 76700, environment = 14386, locs = SAILING, view = true),
)

/** Ver Sinhaza's squares, which the world map lacks ([editWorldMapSquares]). */
val VER_SINHAZA_SQUARES = listOf(14641, 14642)
/** The squares round them that are only looked at. */
val VER_SINHAZA_VIEW = listOf(14643, 14897, 14898)

/** The overlay of Verzik's carpet, OSRS's 102: none of 530's is near its purple but one that is seen through. Past 601's (Rs601Textures.OVERLAYS). */
const val TOB_CARPET = 220
/** The overlay under the tiles of Sotetseg's maze, OSRS's 93: 530's own 93 is a brown stone. */
const val TOB_MAZE_FLOOR = 221
/** The overlays that are OSRS's own, whole, and what each is there. */
val TOB_FLOORS = mapOf(TOB_CARPET to 102, TOB_MAZE_FLOOR to 93)
/** OSRS's overlays of the sea round Ver Sinhaza, by depth. */
val TOB_SEA = setOf(504, 507, 510, 513, 516)
/** Ver Sinhaza's south gatehouse, in 14642: nobody can be inside OSRS's, so its roof never lifts there. The way in from the boat goes through it. */
val TOB_GATEHOUSE_X = 8..21
val TOB_GATEHOUSE_Y = 0..14

/**
 * OSRS's sounds for them (osrs/tob/synth), from 10200 in this order: where 530 has the id at all it is another sound. The
 * Maiden's blood attack, her tornado's two, her death's three, a Nylocas Matomenos's death's three, the tornado as it
 * sets off (three at once) and as it arrives (three).
 */
val TOB_SYNTHS = listOf(4002, 3293, 3234, 3955, 3942, 3958, 3980, 3289, 3984, 10073, 10075, 10077, 10066, 10069, 10070,
    // the other rooms', as their animations name them
    4006, 3982, 4010, 3294, 3967, 3550, 3978, 3232, 3943, 3953, 3966, 3993, 3932, 4011, 3992, 3546, 3541, 3975, 3964, 3290,
    3962, 3548, 4014, 3549, 3931, 3998, 3976, 3935, 3545, 3969, 3543, 3986, 3960, 3934, 3235, 3961, 3987, 3997, 3968, 4013,
    3542, 3950, 3933, 3979, 4003, 3974, 3957, 3936, 4004, 3990, 3991, 4000, 3973, 3948, 4012, 3972, 4017, 3540,
    // and those no animation names: the Bloat's, the Maiden's, a support's, Sotetseg's, Xarpus's and Verzik's
    3945, 3954, 4016, 3971, 3965, 3981, 3547, 3999, 3291, 3539, 3996, 4015, 3994, 3947, 3963, 3985, 4001, 3233, 4019, 3286, 3230, 3956, 3995, 4005,
    4007, 3952, 3231, 3944,
).withIndex().associate { (i, osrs) -> 10200 + i to osrs }

fun editTobSynths(root: Path, dryRun: Boolean) {
    val dir = root.toAbsolutePath().parent.parent.resolve("tools/cache/osrs/tob/synth")
    openCache(root).use { cache ->
        for ((id, osrs) in TOB_SYNTHS) {
            val bytes = Pieces.read(dir.resolve("$osrs.dat"))
            val have = if (cache.exists(SYNTHS, id, 0)) cache.read(SYNTHS, id, 0).bytes() else null
            if (have != null) { check(have.contentEquals(bytes)) { "sound $id is taken" }; continue }
            if (!dryRun) cache.write(SYNTHS, id, 0, Unpooled.wrappedBuffer(bytes))
        }
        println("archive $SYNTHS: the Theatre of Blood's sounds, ${TOB_SYNTHS.size}")
    }
}
