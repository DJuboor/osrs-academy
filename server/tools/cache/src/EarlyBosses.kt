package academy.cache

import io.netty.buffer.Unpooled
import java.nio.file.Path

/*
 * Six OSRS bosses (content.boss.early, whose ids mirror these): Obor in the Edgeville Dungeon, Bryophyta in the Varrock
 * Sewers, Brutus in Lumbridge's cow field, and the Wilderness's Crazy archaeologist, Chaos Fanatic and Scorpia. Every
 * model, animation, effect, sound, song and lair is OSRS's own (cache 2807, exported to osrs/); whatever 530 already has
 * byte for byte (the giants' and scorpions' animations, most of the sounds and most of the lairs' scenery) is 530's.
 * Ids: npcs 9120-9132, objs 16720-16751, models 164000-164099 and the lairs' 165000-165399, seqs 14720-14747 (frame groups
 * 4701-4728, framebases 4291-4318), render animations 2088-2097, spotanims 3723-3728, locs 59604-59639 and the lairs'
 * 59640-59759, sounds 6765 (a unique's), 10180-10184 and 11203-11286, songs 859 and 893, instruments 800-1047, samples 2000-2084.
 */

val EARLY_MODELS = listOf(
    NewModel(164000, 45), NewModel(164001, 82), NewModel(164002, 176), NewModel(164003, 185), NewModel(164004, 203),
    NewModel(164005, 222), NewModel(164006, 247), NewModel(164007, 250), NewModel(164008, 556), NewModel(164009, 2372),
    NewModel(164010, 2397), NewModel(164011, 2504), NewModel(164012, 3707), NewModel(164013, 6212), NewModel(164014, 6232),
    NewModel(164015, 6364), NewModel(164016, 8796), NewModel(164017, 8798), NewModel(164018, 8799), NewModel(164019, 8800),
    NewModel(164020, 9354), NewModel(164021, 9622), NewModel(164022, 10981), NewModel(164023, 11979), NewModel(164024, 11987),
    NewModel(164025, 14307), NewModel(164026, 17434), NewModel(164027, 17446), NewModel(164028, 17460), NewModel(164029, 17463),
    NewModel(164030, 17467), NewModel(164031, 24612), NewModel(164032, 26619), NewModel(164033, 27139), NewModel(164034, 28256),
    NewModel(164035, 28285), NewModel(164036, 28293), NewModel(164037, 28316), NewModel(164038, 28346), NewModel(164039, 28515),
    NewModel(164040, 28603), NewModel(164041, 28607), NewModel(164042, 28608), NewModel(164043, 28612), NewModel(164044, 28613),
    NewModel(164045, 29024), NewModel(164046, 29029), NewModel(164047, 29185), NewModel(164048, 29193), NewModel(164049, 32312),
    NewModel(164050, 32313), NewModel(164051, 35820), NewModel(164052, 35821), NewModel(164053, 36305), NewModel(164054, 39611),
    NewModel(164055, 39626), NewModel(164056, 56308), NewModel(164057, 60086), NewModel(164058, 60090), NewModel(164059, 60091),
    NewModel(164060, 60093), NewModel(164061, 60099), NewModel(164062, 60101), NewModel(164063, 60102), NewModel(164064, 60103),
    NewModel(164065, 60104), NewModel(164066, 60106), NewModel(164067, 60107), NewModel(164068, 60113), NewModel(164069, 60118),
    NewModel(164070, 60119), NewModel(164071, 60111), NewModel(164072, 59402), NewModel(164073, 5805),
)

/** What is held turns about the right hand, whose label on OSRS's player is 27, by 530's own. */
private val HAND = mapOf(46 to listOf(196, 200, 27))

/** Their sounds are kept ([OsrsAnim.sounds]): Brutus's steps, snorts and blows come with his frames. */
val EARLY_ANIMS = listOf(
    OsrsAnim(14720, osrs = 4658, frameset = 4701, base = 4291), // moss giant attack (530's own is another)
    OsrsAnim(14721, osrs = 4659, frameset = 4702, base = 4292), // moss giant death
    OsrsAnim(14722, osrs = 7183, frameset = 4703, base = 4293), // Obor's stamp
    OsrsAnim(14723, osrs = 7173, frameset = 4704, base = 4294), // Bryophyta's spell
    OsrsAnim(14724, osrs = 7210, frameset = 4705, base = 4295, labels = HAND, sounds = mapOf(5959 to 10181, 5975 to 10180)), // a player thrown down
    OsrsAnim(14725, osrs = 7212, frameset = 4706, base = 4296, labels = HAND), // a player under falling rocks
    OsrsAnim(14726, osrs = 13778, frameset = 4707, base = 4297, sounds = emptyMap(), moves = true), // Brutus charges
    OsrsAnim(14727, osrs = 13780, frameset = 4708, base = 4298, sounds = emptyMap()), // out of breath
    OsrsAnim(14728, osrs = 13781, frameset = 4709, base = 4299), // ready
    OsrsAnim(14729, osrs = 13782, frameset = 4710, base = 4300), // walk
    OsrsAnim(14730, osrs = 13783, frameset = 4711, base = 4301, sounds = emptyMap()), // attack
    OsrsAnim(14731, osrs = 13784, frameset = 4712, base = 4302, sounds = emptyMap()), // death
    OsrsAnim(14732, osrs = 13785, frameset = 4713, base = 4303, sounds = emptyMap()), // stomp
    OsrsAnim(14733, osrs = 13787, frameset = 4714, base = 4304), // defend
    OsrsAnim(14734, osrs = 13788, frameset = 4715, base = 4305, sounds = emptyMap()), // leaves
    OsrsAnim(14735, osrs = 13789, frameset = 4716, base = 4306, sounds = emptyMap()), // leaves, charging
    OsrsAnim(14736, osrs = 13790, frameset = 4717, base = 4307), // comes in
    OsrsAnim(14737, osrs = 13808, frameset = 4718, base = 4308), // the stomp's tiles
    OsrsAnim(14738, osrs = 13809, frameset = 4719, base = 4309), // the stomp's own tile
    OsrsAnim(14739, osrs = 3354, frameset = 4720, base = 4310), // the archaeologist's spinning book
    OsrsAnim(14740, osrs = 5852, frameset = 4721, base = 4311), // Beef ready
    OsrsAnim(14741, osrs = 5856, frameset = 4722, base = 4312), // Beef walk
    OsrsAnim(14742, osrs = 13811, frameset = 4723, base = 4313, labels = HAND, sounds = emptyMap()), // a player leaves in a splash of milk
    OsrsAnim(14743, osrs = 13812, frameset = 4724, base = 4314), // the splash
    OsrsAnim(14744, osrs = 2418, frameset = 4725, base = 4315, labels = HAND), // a fedora tipped
    OsrsAnim(14745, osrs = 13801, frameset = 4726, base = 4316), // Beef sniffs the air
    OsrsAnim(14746, osrs = 13803, frameset = 4727, base = 4317), // Beef in the whirlwind
    OsrsAnim(14747, osrs = 13802, frameset = 4728, base = 4318), // the whirlwind
)

val EARLY_BAS = listOf(
    NewBas(2088, stand = 4650, walk = 4649), // obor
    NewBas(2089, stand = 4656, walk = 4654), // bryo
    NewBas(2090, stand = 3259, walk = 3261), // grow
    NewBas(2091, stand = 14728, walk = 14729), // brutus
    NewBas(2092, stand = 3846, walk = 819), // arch
    NewBas(2093, stand = 2770, walk = 2769), // fanatic
    NewBas(2094, stand = 6252, walk = 6262), // scorpia
    NewBas(2095, stand = 6258, walk = 6257), // offspring
    NewBas(2096, stand = 14740, walk = 14741), // beef
    NewBas(2097, stand = 3144, walk = 3145), // the chaos elemental, small
)

val EARLY_SPOTS = listOf(
    NewSpot(3723, model = 164025, anim = 14739, recolour = mapOf(3243 to 35619)), // the archaeologist's book (OSRS spot 1259)
    NewSpot(3724, model = 164025, anim = 14739, recolour = mapOf(3243 to 5062)), // a book of his rain of knowledge (OSRS spot 1260)
    NewSpot(3725, model = 164070, anim = 14737), // Brutus's stomp on a tile (OSRS spot 3588)
    NewSpot(3726, model = 164070, anim = 14738), // Brutus's stomp under him (OSRS spot 3589)
    NewSpot(3727, model = 164071, anim = 14743), // the cowbell amulet's splash of milk (OSRS spot 3603)
    NewSpot(3728, model = 164072, anim = 14747), // the whirlwind round Beef (OSRS spot 3587)
)

val EARLY_NPCS = listOf(
    NewNpc(9120, from = 117, name = "Obor", level = 106, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null), resize = 175 to 175,
        look = NpcLook(listOf(164029, 164027, 164026, 164030, 164028), size = 2, bas = 2088)), // OSRS npc 7416
    NewNpc(9121, from = 112, name = "Bryophyta", level = 128, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null), resize = 128 to 128,
        look = NpcLook(listOf(164042, 164028), size = 3, bas = 2089)), // OSRS npc 8195
    NewNpc(9122, from = 117, name = "Growthling", level = 37, scale = 100, recolour = mapOf(6600 to 7607, 7473 to 7603, 7469 to 7599, 7461 to 7723), options = listOf(null, "Attack", null, null, null), resize = 80 to 50,
        look = NpcLook(listOf(164023), heads = listOf(164024), size = 1, bas = 2090)), // OSRS npc 8194
    NewNpc(9123, from = 81, name = "Brutus", level = 30, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null), resize = 170 to 170,
        look = NpcLook(listOf(164068), size = 3, bas = 2091)), // OSRS npc 15626
    NewNpc(9124, from = 81, name = "Bull", level = 0, scale = 100, recolour = emptyMap(), options = listOf(null, null, null, null, null), resize = 170 to 170,
        look = NpcLook(listOf(164068), size = 3, bas = 2091)), // OSRS npc 15626
    NewNpc(9125, from = 1, name = "Crazy archaeologist", level = 204, scale = 100, recolour = mapOf(43072 to 12, 3131 to 10388, 3127 to 10514, 3123 to 10638, 25238 to 10388, 5018 to 35619), options = listOf(null, "Attack", null, null, null), resize = 140 to 140,
        look = NpcLook(listOf(164015, 164004, 164007, 164039, 164012, 164033, 164002, 164035, 164003, 164008), heads = listOf(164000, 164013, 164001), size = 1, bas = 2092)), // OSRS npc 6618
    NewNpc(9126, from = 1, name = "Chaos Fanatic", level = 202, scale = 100, recolour = mapOf(6798 to 10349, 8741 to 10349, 25238 to 10349, 9096 to 54164, 7281 to 10324), options = listOf(null, "Attack", null, null, null), resize = 128 to 128,
        look = NpcLook(listOf(164022, 164006, 164021, 164032, 164002, 164038, 164003, 164014), size = 1, bas = 2093)), // OSRS npc 6619
    NewNpc(9127, from = 107, name = "Scorpia", level = 225, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null), resize = 210 to 210,
        look = NpcLook(listOf(164036), size = 5, bas = 2094)), // OSRS npc 6615
    NewNpc(9128, from = 107, name = "Scorpia's offspring", level = 15, scale = 100, recolour = mapOf(142 to 28, 4525 to 16, 4636 to 16, 4884 to 16, 4645 to 16), options = listOf(null, "Attack", null, null, null), resize = 104 to 104,
        look = NpcLook(listOf(164031), size = 1, bas = 2095)), // OSRS npc 6616
    NewNpc(9129, from = 107, name = "Scorpia's guardian", level = 47, scale = 100, recolour = mapOf(142 to 54437, 4525 to 16, 4636 to 54430, 4884 to 54550, 4645 to 54317), options = listOf(null, "Attack", null, null, null), resize = 160 to 160,
        look = NpcLook(listOf(164031), size = 1, bas = 2095)), // OSRS npc 6617
    NewNpc(9130, from = 1, name = "Scorpia's offspring", level = 0, scale = 100, recolour = mapOf(142 to 28, 4525 to 16, 4636 to 16, 4884 to 16, 4645 to 16), options = listOf("Talk-to", null, "Pick-up", null, null), resize = 280 to 280,
        look = NpcLook(listOf(164048), heads = listOf(164047), size = 1, bas = 2095)), // OSRS npc 5547
    NewNpc(9131, from = 1, name = "Beef", level = 0, scale = 100, recolour = emptyMap(), options = listOf("Talk-to", null, "Interact", "Pick-up", null), resize = 64 to 64,
        look = NpcLook(listOf(164069), heads = listOf(164061), size = 1, bas = 2096)), // OSRS npc 15631
    NewNpc(9132, from = 1, name = "Chaos Elemental Jr.", level = 0, scale = 100, recolour = emptyMap(), options = listOf("Talk-to", null, "Pick-up", null, null), resize = 128 to 128,
        look = NpcLook(listOf(164034), heads = listOf(164073), size = 1, bas = 2097)), // OSRS npc 2055
)

val EARLY_OBJS = listOf(
    NewObj(16720, from = 314, name = "Giant key", options = listOf(null, null, null, null, "Drop"), value = 1, stackable = true, members = false, recolour = mapOf(8128 to 7087),
        osrs = OsrsLook(164009, -1, -1, zoom = 770, xan = 526, yan = 20, zan = 0, xoff = -3, yoff = 3)), // OSRS obj 20754
    NewObj(16721, from = 1319, name = "Hill giant club", options = listOf(null, "Wield", null, null, "Drop"), value = 60000, wearable = true, stockMarket = true, members = false,
        osrs = OsrsLook(164050, 164049, 164049, zoom = 1130, xan = 396, yan = 952, zan = 0, xoff = 3, yoff = -4, maleShift = OSRS_WEAPON_MAN, femaleShift = OSRS_WEAPON_WOMAN)), // OSRS obj 20756
    NewObj(16722, from = 314, name = "Mossy key", options = listOf(null, null, null, null, "Drop"), value = 1, stackable = true, members = false,
        osrs = OsrsLook(164043, -1, -1, zoom = 840, xan = 788, yan = 473, zan = 0, xoff = -1, yoff = 0)), // OSRS obj 22374
    NewObj(16723, from = 6571, name = "Bryophyta's essence", options = listOf(null, null, null, null, "Drop"), value = 7000, stockMarket = true, members = false,
        osrs = OsrsLook(164045, -1, -1, zoom = 1864, xan = 392, yan = 2047, zan = 0, xoff = 3, yoff = 13)), // OSRS obj 22372
    NewObj(16724, from = 1391, name = "Bryophyta's staff (uncharged)", options = listOf(null, "Wield", "Check", null, "Drop"), value = 65000, wearable = true, params = mapOf(451 to "Check"), stockMarket = true, members = false,
        osrs = OsrsLook(164046, 164040, 164054, zoom = 1808, xan = 1315, yan = 452, zan = 0, xoff = 1, yoff = -18, maleShift = OSRS_WEAPON_MAN, femaleShift = STAFF_WOMAN)), // OSRS obj 22368
    NewObj(16725, from = 1391, name = "Bryophyta's staff", options = listOf(null, "Wield", "Check", "Uncharge", "Drop"), value = 65000, wearable = true, params = mapOf(451 to "Check"), members = false,
        osrs = OsrsLook(164044, 164041, 164055, zoom = 1808, xan = 1315, yan = 452, zan = 0, xoff = 1, yoff = -18, maleShift = OSRS_WEAPON_MAN, femaleShift = STAFF_WOMAN)), // OSRS obj 22370
    NewObj(16726, from = 6571, name = "Odium shard 1", options = listOf(null, null, null, null, "Drop"), value = 31000, stockMarket = true, recolour = mapOf(908 to 15252),
        osrs = OsrsLook(164037, -1, -1, zoom = 1000, xan = 1100, yan = 1469, zan = 459, xoff = -10, yoff = 13)), // OSRS obj 11928
    NewObj(16727, from = 6571, name = "Odium shard 2", options = listOf(null, null, null, null, "Drop"), value = 31000, stockMarket = true, recolour = mapOf(908 to 15252),
        osrs = OsrsLook(164037, -1, -1, zoom = 1000, xan = 1100, yan = 1469, zan = 1401, xoff = -16, yoff = -11)), // OSRS obj 11929
    NewObj(16728, from = 6571, name = "Odium shard 3", options = listOf(null, null, null, null, "Drop"), value = 31000, stockMarket = true, recolour = mapOf(908 to 15252),
        osrs = OsrsLook(164037, -1, -1, zoom = 1000, xan = 0, yan = 504, zan = 1643, xoff = 11, yoff = -18)), // OSRS obj 11930
    NewObj(16729, from = 6571, name = "Malediction shard 1", options = listOf(null, null, null, null, "Drop"), value = 31000, stockMarket = true, recolour = mapOf(908 to 43928),
        osrs = OsrsLook(164037, -1, -1, zoom = 1000, xan = 1100, yan = 1469, zan = 459, xoff = -10, yoff = 13)), // OSRS obj 11931
    NewObj(16730, from = 6571, name = "Malediction shard 2", options = listOf(null, null, null, null, "Drop"), value = 31000, stockMarket = true, recolour = mapOf(908 to 43928),
        osrs = OsrsLook(164037, -1, -1, zoom = 1000, xan = 1100, yan = 1469, zan = 1401, xoff = -16, yoff = -11)), // OSRS obj 11932
    NewObj(16731, from = 6571, name = "Malediction shard 3", options = listOf(null, null, null, null, "Drop"), value = 31000, stockMarket = true, recolour = mapOf(908 to 43928),
        osrs = OsrsLook(164037, -1, -1, zoom = 1000, xan = 0, yan = 504, zan = 1643, xoff = 11, yoff = -18)), // OSRS obj 11933
    NewObj(16732, from = 1201, name = "Malediction ward", options = listOf(null, "Wield", null, null, "Drop"), value = 45000, wearable = true, stockMarket = true, recolour = mapOf(908 to 43928),
        osrs = OsrsLook(164020, 164051, 164051, zoom = 1200, xan = 568, yan = 1836, zan = 0, xoff = 0, yoff = 3, maleShift = SHIELD_MAN, femaleShift = SHIELD_WOMAN)), // OSRS obj 11924
    NewObj(16733, from = 1201, name = "Odium ward", options = listOf(null, "Wield", null, null, "Drop"), value = 45000, wearable = true, stockMarket = true, recolour = mapOf(908 to 15252),
        osrs = OsrsLook(164020, 164052, 164052, zoom = 1200, xan = 568, yan = 1836, zan = 0, xoff = 0, yoff = 3, maleShift = SHIELD_MAN, femaleShift = SHIELD_WOMAN)), // OSRS obj 11926
    NewObj(16734, from = 1038, name = "Fedora", options = listOf(null, "Wear", null, null, "Drop"), value = 300, wearable = true, params = mapOf(451 to "Tip"), stockMarket = true,
        osrs = OsrsLook(164016, 164015, 164017, zoom = 1284, xan = 108, yan = 1535, zan = 0, xoff = -1, yoff = 0, maleHead = 164018, femaleHead = 164019)), // OSRS obj 11990
    NewObj(16735, from = 6571, name = "Scorpia's offspring", options = listOf(null, null, null, null, "Drop"), value = 1, recolour = mapOf(142 to 28, 4525 to 16, 4636 to 16, 4884 to 16, 4645 to 16),
        osrs = OsrsLook(164048, -1, -1, zoom = 1347, xan = 189, yan = 121, zan = 0, xoff = 12, yoff = -100)), // OSRS obj 13181
    NewObj(16736, from = 6571, name = "Beef", options = listOf(null, null, null, null, "Drop"), value = 1,
        osrs = OsrsLook(164069, -1, -1, zoom = 3520, xan = 93, yan = 171, zan = 0, xoff = 4, yoff = -10)), // OSRS obj 33124
    NewObj(16737, from = 1201, name = "Mooleta", options = listOf(null, "Wield", null, null, "Drop"), value = 1, wearable = true, members = false, recolour = mapOf(28 to 37, 74 to 61),
        osrs = OsrsLook(164060, 164064, 164065, zoom = 822, xan = 539, yan = 1246, zan = 2047, xoff = 3, yoff = -1, maleShift = SHIELD_MAN, femaleShift = DEFENDER_WOMAN)), // OSRS obj 33101
    NewObj(16738, from = 4121, name = "Cow slippers", options = listOf(null, "Wear", "Swap", null, "Drop"), value = 1000, wearable = true, params = mapOf(451 to "Swap"), stockMarket = true,
        osrs = OsrsLook(164058, 164062, 164066, zoom = 822, xan = 222, yan = 229, zan = 0, xoff = 0, yoff = -37)), // OSRS obj 33093
    NewObj(16739, from = 4121, name = "Cow slippers", options = listOf(null, "Wear", "Swap", null, "Drop"), value = 1000, wearable = true, params = mapOf(451 to "Swap"), recolour = mapOf(8070 to 4510, 7690 to 4515, 7566 to 4391, 7442 to 4267, 5202 to 4267),
        osrs = OsrsLook(164058, 164062, 164066, zoom = 822, xan = 222, yan = 229, zan = 0, xoff = 0, yoff = -37)), // OSRS obj 33096
    NewObj(16740, from = 4121, name = "Cow slippers", options = listOf(null, "Wear", "Swap", null, "Drop"), value = 1000, wearable = true, params = mapOf(451 to "Swap"), recolour = mapOf(8070 to 3470, 7690 to 3346, 7566 to 3350, 7442 to 3226, 5202 to 3226, 5194 to 3350, 5206 to 3226),
        osrs = OsrsLook(164058, 164062, 164066, zoom = 822, xan = 222, yan = 229, zan = 0, xoff = 0, yoff = -37)), // OSRS obj 33097
    NewObj(16741, from = 4121, name = "Cow slippers", options = listOf(null, "Wear", "Swap", null, "Drop"), value = 1000, wearable = true, params = mapOf(451 to "Swap"), recolour = mapOf(8070 to 4641, 7690 to 4517, 7566 to 4521, 7442 to 4397, 5202 to 6461, 5194 to 4521, 5206 to 6474, 5198 to 6474, 5190 to 6461),
        osrs = OsrsLook(164058, 164062, 164066, zoom = 822, xan = 222, yan = 229, zan = 0, xoff = 0, yoff = -37)), // OSRS obj 33098
    NewObj(16742, from = 1925, name = "Bottomless milk bucket (empty)", options = listOf(null, null, "Fill", "Check", "Drop"), value = 15000, recolour = mapOf(7054 to 5404, 49 to 18, 57 to 24, 6695 to 7599, 6938 to 6569, 6930 to 6430),
        osrs = OsrsLook(164010, -1, -1, zoom = 1020, xan = 204, yan = 1660, zan = 0, xoff = 0, yoff = -18)), // OSRS obj 33091
    NewObj(16743, from = 1927, name = "Bottomless milk bucket", options = listOf(null, null, "Fill", "Check", "Empty"), value = 15000, recolour = mapOf(39834 to 57, 49 to 18, 57 to 24, 6695 to 7599, 6938 to 6569, 6930 to 6430),
        osrs = OsrsLook(164011, -1, -1, zoom = 1020, xan = 204, yan = 1660, zan = 0, xoff = 0, yoff = -18)), // OSRS obj 33089
    NewObj(16744, from = 1725, name = "Cowbell amulet", options = listOf(null, "Wear", "Ring", "Charge", "Drop"), value = 350, wearable = true, params = mapOf(451 to "Ring"), members = false,
        osrs = OsrsLook(164059, 164063, 164067, zoom = 526, xan = 465, yan = 229, zan = 0, xoff = 2, yoff = 3)), // OSRS obj 33103
    NewObj(16745, from = 1725, name = "Cowbell amulet", options = listOf("Teleport", "Wear", "Ring", "Check", "Uncharge"), value = 351, wearable = true, params = mapOf(451 to "Ring", 452 to "Teleport", 453 to "Check"), members = false,
        osrs = OsrsLook(164059, 164063, 164067, zoom = 526, xan = 465, yan = 229, zan = 0, xoff = 2, yoff = 3)), // OSRS obj 33104
    NewObj(16746, from = 2132, name = "Raw t-bone steak", options = listOf(null, null, null, null, "Drop"), value = 10, stockMarket = true, members = false,
        osrs = OsrsLook(164057, -1, -1, zoom = 862, xan = 346, yan = 134, zan = 0, xoff = 2, yoff = 18)), // OSRS obj 33106
    NewObj(16747, from = 2142, name = "Cooked t-bone steak", options = listOf("Eat", null, null, null, "Drop"), value = 10, stockMarket = true, members = false, recolour = mapOf(681 to 3740, 460 to 3753, 208 to 3633, 187 to 3627, 670 to 3734, 309 to 3747),
        osrs = OsrsLook(164057, -1, -1, zoom = 862, xan = 346, yan = 134, zan = 0, xoff = 2, yoff = 18)), // OSRS obj 33109
    NewObj(16748, from = 2146, name = "Burnt t-bone steak", options = listOf(null, null, null, null, "Drop"), value = 10, members = false, recolour = mapOf(681 to 142, 460 to 3226, 208 to 3235, 187 to 158, 670 to 138, 309 to 152),
        osrs = OsrsLook(164057, -1, -1, zoom = 862, xan = 346, yan = 134, zan = 0, xoff = 2, yoff = 18)), // OSRS obj 33112
    NewObj(16749, from = 526, name = "Bull bones", options = listOf(null, null, null, null, "Drop"), value = 1, members = false, ground = mapOf(2 to "Bury"),
        osrs = OsrsLook(164005, -1, -1, zoom = 1616, xan = 159, yan = 84, zan = 0, xoff = -2, yoff = -16)), // OSRS obj 33115
    NewObj(16750, from = 532, name = "Giant bones", options = listOf(null, null, null, null, "Drop"), value = 1, ground = mapOf(2 to "Bury", 3 to "Take"),
        osrs = OsrsLook(164056, -1, -1, zoom = 1616, xan = 159, yan = 84, zan = 0, xoff = -2, yoff = -16)), // OSRS obj 30898
    NewObj(16751, from = 6571, name = "Pet chaos elemental", options = listOf(null, null, null, null, "Drop"), value = 1,
        osrs = OsrsLook(164034, -1, -1, zoom = 1284, xan = 0, yan = 175, zan = 1939, xoff = -66, yoff = 75)), // OSRS obj 11995
)

/** Those with a noted form ([NOTED]): the club, the essence, her staff, the shards and wards, the fedora, the slippers and the steaks. */
val EARLY_NOTED = listOf(16721, 16723, 16724, 16726, 16727, 16728, 16729, 16730, 16731, 16732, 16733, 16734, 16738, 16746, 16747, 16748)

/** What takes an OSRS shield from OSRS's hand to the 530 man's and woman's (one model worn by both), a defender's own female model to hers, and Bryophyta's staffs' own female models. */
private val SHIELD_MAN get() = Triple(0, 15, 0)
private val SHIELD_WOMAN get() = Triple(-3, 4, 6)
private val DEFENDER_WOMAN get() = Triple(2, -1, 4)
private val STAFF_WOMAN get() = Triple(-2, -2, 8)

/**
 * Scenery 530 has whole already, byte for byte or to look at, which the lairs keep as its own (OSRS's ids are 530's):
 * rocks, bones, webs, crates, walls, torches and the sewers' own.
 */
private val SAME = listOf(319, 320, 321, 325, 326, 724, 1417, 1423, 1424, 1434, 16449, 1248, 3896, 3897, 16267, 16268, 16285, 16286, 16288, 16290, 17736, 19112, 19114,
    19115, 19824, 19825, 19826, 22350, 25098, 324, 335, 336, 337, 1489, 1490, 197, 198, 1659, 19829, 5582).associateWith { it }

/**
 * The lairs at OSRS's own tiles, where 530 has only rock: Obor's under Edgeville, past the hill giants; Bryophyta's east of
 * the moss giants in the Varrock Sewers, with the corridor behind her gate; and Scorpia's cave under the Scorpion Pit. The
 * ids the content names come first; the gates, open chests, Brutus's sign and scoreboard and the chaos rift, which those
 * squares don't place, are ported beside them. Last of the ports, so that no other port takes its scenery from [SAME].
 * Their upper planes, the tops of the walls and the leaves over them, lie only outside the floors, so they hide nothing.
 */
val EARLY_REGIONS = listOf(
    OsrsRegion(12441, firstLoc = 59640, firstModel = 165000, maxLocs = 40, locs = SAME, rects = listOf(3072..3106 to 9792..9819),
        extra = setOf(29486, 29487, 56381), ids = mapOf(29486 to 59604, 29487 to 59605, 29488 to 59606, 29489 to 59607, 29491 to 59608, 56380 to 59609, 56381 to 59610), sounds = true),
    OsrsRegion(12955, firstLoc = 59680, firstModel = 165200, maxLocs = 40, locs = SAME, environment = 12698, rects = listOf(3200..3238 to 9920..9951),
        extra = setOf(32534, 56379, 60767, 60769), ids = mapOf(32534 to 59611, 32535 to 59612, 32536 to 59613, 56378 to 59614, 56379 to 59615, 60769 to 59620, 60767 to 59621), sounds = true),
    OsrsRegion(12961, firstLoc = 59720, firstModel = 165400, maxLocs = 40, locs = SAME, environment = 12193,
        extra = setOf(26765), ids = mapOf(26763 to 59616, 26765 to 59618), sounds = true),
    OsrsRegion(12698, firstLoc = 59760, firstModel = 165600, maxLocs = 1, locs = SAME, rects = listOf(3172..3176 to 9902..9907)),
)

private val ENTER get() = listOf("Enter", null, null, null, null)
private val LEAVE get() = listOf("Leave", "Quick-escape", null, null, null)
private val RELEASE get() = listOf("Release", null, null, null, null)

/** The Scorpion Pit's three cave mouths, 530's own (721, which has no name), and the bull pen's gates, the cow field's own. */
val EARLY_LOCS = listOf(
    NewLoc(59617, from = 721, name = "Cavern", options = ENTER, models = listOf(40867), size = 4, sizeY = 2, interactive = true,
        recolour = mapOf(7481 to 80, 7485 to 74, 8514 to 57, 8617 to 41, 8856 to 24)),
    NewLoc(59622, from = 15514, name = "Gate", options = RELEASE, models = emptyList(), reoption = true),
    NewLoc(59623, from = 15516, name = "Gate", options = RELEASE, models = emptyList(), reoption = true),
    // in a private copy of the field: the way out's gate, and the pen's with nothing left to release
    NewLoc(59625, from = 15514, name = "Gate", options = LEAVE, models = emptyList(), reoption = true),
    NewLoc(59626, from = 15516, name = "Gate", options = LEAVE, models = emptyList(), reoption = true),
    NewLoc(59627, from = 15514, name = "Gate", options = List(5) { null }, models = emptyList(), reoption = true),
    NewLoc(59628, from = 15516, name = "Gate", options = List(5) { null }, models = emptyList(), reoption = true),
    // the Blighted Volcano's lava where OSRS's shards are forged into the two wards: 530's own lava there, named
    NewLoc(59624, from = 32306, name = "Volcanic Forge", options = List(5) { null }, models = listOf(37531), interactive = true),
)

private fun gone(x: Int, y: Int, vararg ids: Int) = LocRemoval(0, x..x, y..y, ids.toSet())
private const val FENCE = 23848 // OSRS's 980

val EARLY_LOC_REMOVALS = listOf(
    gone(3094, 9832, 31045), gone(3094, 9833, 31045), // the wall Obor's gate stands in
    gone(3174, 9901, 32812), // the wall Bryophyta's gate stands in
    gone(3366, 3937, 32306), gone(3367, 3937, 32306), // the lava that is the Volcanic Forge
    gone(3231, 3936, 721), gone(3231, 3951, 721), gone(3241, 3949, 721), // the Scorpion Pit's cave mouths
) + EARLY_PEN_REMOVALS

/** The cow field's fences where the pen now stands. */
private val EARLY_PEN_REMOVALS get() = listOf(3261 to 3299, 3261 to 3300, 3262 to 3299, 3263 to 3299, 3264 to 3297, 3264 to 3298, 3265 to 3297, 3265 to 3298, 3266 to 3295, 3266 to 3296, 3266 to 3297,
    3266 to 3298, 3266 to 3299, 3266 to 3300, 3266 to 3302, 3266 to 3308, 3267 to 3297, 3267 to 3302, 3267 to 3303, 3267 to 3304, 3267 to 3305, 3267 to 3306, 3267 to 3307, 3267 to 3308)
    .map { (x, y) -> gone(x, y, FENCE) } + gone(3264, 3299, 980, FENCE) + gone(3259, 3297, 301)

private fun fence(type: Int, rotation: Int, x: Int, vararg y: Int) = y.map { LocAddition(FENCE, 0, x, it, type, rotation) }

/** The bull pen of Lumbridge's cow field (February 2026's map): its fence round Brutus, the gates, hay, trough, warning sign and scoreboard. */
val EARLY_LOC_ADDITIONS = listOf(
    LocAddition(1424, 0, 3094, 9832, 0, 2), LocAddition(1423, 0, 3094, 9833, 0, 2),
    LocAddition(59605, 0, 3095, 9832, 0, 0), LocAddition(59604, 0, 3095, 9833, 0, 0),
    LocAddition(198, 0, 3095, 9831, 4, 0), LocAddition(198, 0, 3095, 9834, 4, 0),
    LocAddition(59624, 0, 3366, 3937, 10, 3), LocAddition(59624, 0, 3367, 3937, 10, 3),
    LocAddition(59611, 0, 3174, 9901, 0, 3),
    LocAddition(59617, 0, 3231, 3936, 10, 2), LocAddition(59617, 0, 3231, 3951, 10, 0), LocAddition(59617, 0, 3241, 3949, 10, 0),
    LocAddition(59618, 0, 2974, 3847), LocAddition(59618, 0, 2976, 3842), LocAddition(59618, 0, 2986, 3845), // the Chaos Fanatic's rifts
    LocAddition(300, 0, 3264, 3300), LocAddition(301, 0, 3267, 3297, 10, 3), LocAddition(5574, 0, 3259, 3299, 10, 3), LocAddition(304, 0, 3257, 3299, 10, 3),
    LocAddition(59620, 0, 3260, 3294, 11, 2), LocAddition(59621, 0, 3258, 3298, 10, 1),
    LocAddition(59622, 0, 3262, 3294, 0, 1), LocAddition(59623, 0, 3263, 3294, 0, 1),
) + fence(1, 1, 3259, 3295) + fence(9, 1, 3259, 3296) + fence(0, 0, 3259, 3297, 3298, 3299) + fence(1, 1, 3260, 3294) + fence(9, 1, 3260, 3295) +
    fence(0, 1, 3261, 3294) + fence(0, 3, 3261, 3300) + fence(9, 2, 3262, 3300) + fence(1, 2, 3262, 3301) + fence(9, 2, 3263, 3301) + fence(1, 2, 3263, 3302) +
    fence(0, 1, 3264, 3294) + fence(0, 1, 3265, 3294) + fence(0, 3, 3264, 3302) + fence(0, 3, 3265, 3302) + fence(9, 0, 3266, 3295) + fence(9, 3, 3266, 3301) +
    fence(0, 2, 3266, *(3302..3308).toList().toIntArray()) + fence(1, 0, 3267, 3295) + fence(9, 0, 3267, 3296) + fence(9, 3, 3267, 3300) + fence(1, 3, 3267, 3301) +
    fence(1, 0, 3268, 3296) + fence(0, 0, 3268, 3297, 3298, 3299) + fence(1, 3, 3268, 3300)

/** OSRS's sounds osrs/synth, at their own ids, but for the four a player's body makes and the milk bucket's (530 has others there): 10180-10184. */
fun editEarlySounds(root: Path, dryRun: Boolean) = editSynths(root, dryRun, "tools/cache/osrs/synth", "the early bosses' sounds")

/**
 * Brutus's and Scorpia's songs (OSRS's 859, and its 423 as 893) with OSRS's own ten instruments for them, at 768 + their
 * ids, and those's samples: the vorbis packets re-coded, value for value, in 530's codebooks. 530 has the instruments'
 * longer 2009 recordings under the same ids, which would make the songs sound otherwise.
 */
fun editEarlyMusic(root: Path, dryRun: Boolean) {
    val music = root.toAbsolutePath().parent.parent.resolve("tools/cache/osrs/music")
    openCache(root).use { cache ->
        for ((dir, archive) in listOf("song" to DgMusic634.SONGS, "patch" to DgMusic634.PATCHES, "sample" to DgMusic634.SAMPLES)) {
            val files = Pieces.ids(music.resolve(dir))
            var n = 0
            for (f in files) {
                val bytes = Pieces.read(music.resolve("$dir/$f.dat"))
                if (cache.exists(archive, f, 0)) { check(cache.read(archive, f, 0).bytes().contentEquals(bytes)) { "archive $archive: $f is taken" }; continue }
                if (!dryRun) cache.write(archive, f, 0, Unpooled.wrappedBuffer(bytes))
                n++
            }
            println("archive $archive: the early bosses' ${dir}s, ${files.size} (${if (n == 0) "unchanged" else "$n written"})")
        }
    }
}

/** The skill guides' rows of what the early bosses drop: what is worn, by the level it asks (content.boss.early), and the steak cooked. */
val EARLY_GUIDE_ROWS: List<GuideRow> = listOf(
    GuideRow(982, 10, 40, 16721, "Hill giant club", "Hill giant clubs"),
    GuideRow(982, 10, 30, 16725, "Bryophyta's staff", "Bryophyta's staff", note = " (with 30 Magic)"),
    GuideRow(996, 5, 30, 16725, "Bryophyta's staff", "Bryophyta's staff", note = " (with 30 Attack)"),
    GuideRow(978, 11, 1, 16738, "Cow slippers", "cow slippers"),
    GuideRow(978, 11, 1, 16737, "Mooleta", "the mooleta"),
    GuideRow(978, 11, 60, 16732, "Members: Malediction ward", "malediction wards"),
    GuideRow(978, 11, 60, 16733, "Members: Odium ward", "odium wards"),
    GuideRow(1018, 0, 13, 16747, "T-bone steak", "t-bone steaks", lead = "You can now cook ", tail = "."),
)
