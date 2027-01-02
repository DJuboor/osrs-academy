package academy.cache

/**
 * A change to the right-click options of some locs (scenery): picked by id, or by name (case-insensitive) across
 * every loc. [options] renames an option by its current text (case-insensitive) or, mapped to null, empties its
 * slot; the slot stays where it was, so the first non-null option is still the left-click default.
 */
data class LocEdit(
    val ids: List<Int> = emptyList(),
    val name: String? = null,
    val options: Map<String, String?> = emptyMap(),
    /** Sets option slots (0-4) directly, as [ObjEdit]'s: for an option where the loc has none. */
    val slots: Map<Int, String?> = emptyMap(),
)

/** Puts [option] in the first empty right-click slot of some NPCs (picked by id), unless they already have it; with [remove], takes it out. */
data class NpcEdit(val ids: List<Int>, val option: String, val remove: Boolean = false)

/**
 * A new obj (item) at [id], which must be past the cache's last obj: it looks like obj [from] (model, zoom, colours)
 * and has [name] and inventory [options] (slots 1-5; null leaves a slot empty). Server-side behaviour, examine text
 * and tradeability come from the server's code, not the cache. [wearable] copies [from]'s worn models too; [params]
 * as [ObjEdit]'s. [stockMarket] flags it for the client's Grand Exchange search (opcode 65), which finds only flagged
 * objs; the server's tradeable item needs it to show there. [members] (opcode 16) makes it members-only, as every new
 * obj so far is; false leaves it free-to-play.
 */
data class NewObj(val id: Int, val from: Int, val name: String, val options: List<String?>, val wearable: Boolean = false, val params: Map<Int, Any> = emptyMap(),
    /** OSRS's look in place of [from]'s: its models (from [NEW_MODELS]) and view, and [value] its price. */
    val osrs: OsrsLook? = null, val value: Int? = null,
    /** Colours replaced (opcode 40, find to replace), on its inventory and worn models alike. */
    val recolour: Map<Int, Int> = emptyMap(),
    val stockMarket: Boolean = false, val members: Boolean = true,
    /** Stackable (opcode 11), with these objs as its looks for a stack of 2, 3, 4 and 5 (opcodes 100-103), as 530's bolts. */
    val stack: List<Int> = emptyList(),
    /** Stackable (opcode 11) with no stack looks of its own, as a rune or a coin is. */
    val stackable: Boolean = false,
    /** Its options on the ground (slots 0-4; 2 is Take unless given). */
    val ground: Map<Int, String> = emptyMap())

/**
 * An obj's look as OSRS's definition has it: inventory and worn models (-1 for none), the icon's zoom, rotation and offsets.
 * [maleShift] and [femaleShift] move the worn models (opcodes 125 and 126: x, y down, z), for OSRS's are made for OSRS's
 * player, whose hands are elsewhere: a weapon in OSRS's right hand is in the 530 man's moved by [OSRS_WEAPON_MAN] and in the
 * 530 woman's by [OSRS_WEAPON_WOMAN] (the rune pickaxe, dragon scimitar and rune crossbow, which both games have), and
 * a defender by the rune defender's 15 down on the man, whose hand is 11 lower than the woman's.
 */
data class OsrsLook(val model: Int, val male: Int, val female: Int, val zoom: Int, val xan: Int, val yan: Int, val zan: Int, val xoff: Int, val yoff: Int,
    val maleShift: Triple<Int, Int, Int>? = null,
    /** The female worn models', where one model is worn by both as 530's weapons and shields are: the man's and [WOMAN_WEAPON] or [WOMAN_SHIELD]. */
    val femaleShift: Triple<Int, Int, Int>? = null,
    /** The head's models in dialogue (opcodes 90 and 91), -1 for none: headgear without them leaves a player who wears it faceless there. */
    val maleHead: Int = -1, val femaleHead: Int = maleHead)

/** What takes an OSRS weapon from OSRS's hand to the 530 man's, and to the 530 woman's. */
val OSRS_WEAPON_MAN = Triple(-2, 13, 0)
val OSRS_WEAPON_WOMAN = Triple(1, 2, 6)

/** Where Jagex's worn models sit past the man's on the 530 woman, whose one model is the man's: in the right hand and in the left. */
val WOMAN_WEAPON = Triple(3, -11, 6)
val WOMAN_SHIELD = Triple(-3, -11, 6)

/**
 * A model from OSRS's cache (server/tools/cache/osrs/<[osrs]>.dat, archive 7 of an OSRS cache) put in the 530 cache at
 * [id], past its last model, re-encoded by [OsrsModel]; [labels] renumbers its vertex labels. Or, with [file], a model
 * already in 530's format (server/tools/cache/models/<[file]>), put in as it is.
 */
data class NewModel(val id: Int, val osrs: Int? = null, val labels: Map<Int, Int> = emptyMap(), val file: String? = null)

/**
 * A skillcape as OSRS mounts it on the POH cape hanger (content.skill.construction.CapeHanger): its OSRS loc's model (one per skill, the
 * emblem's) and recolours, untrimmed and trimmed ([trimmed]). Its mounted locs are 42056 + 2 x index and the next
 * (POH_LOCS); its model 45888 + index (NEW_MODELS).
 */
data class MountedSkillcape(val name: String, val osrsModel: Int, val recolour: Map<Int, Int>, val trimmed: Map<Int, Int>)

/** OSRS's colours of a mounted skillcape's six faces (its locs 29180-29225): the trim's three, untrimmed or trimmed, then the body's three. */
private fun skillcape(name: String, model: Int, body: IntArray, trim: IntArray, gold: IntArray, goldBody: IntArray = body) = MountedSkillcape(name, model,
    listOf(57280, 54183, 54503, 960, 22464, 43968).zip((trim + body).toList()).toMap(),
    listOf(57280, 54183, 54503, 960, 22464, 43968).zip((gold + goldBody).toList()).toMap())

/** Every 530 skillcape but Summoning's (OSRS has no Summoning, so no mounted look), in 530's skill order. */
val MOUNTED_SKILLCAPES = listOf(
    skillcape("Attack", 32197, intArrayOf(796, 920, 908), intArrayOf(796, 920, 912), intArrayOf(9152, 7104, 7104)),
    skillcape("Defence", 32189, intArrayOf(41426, 41416, 41408), intArrayOf(41426, 41408, 41527), intArrayOf(10460, 10473, 10473)),
    skillcape("Strength", 32196, intArrayOf(27544, 27544, 26516), intArrayOf(27544, 26516, 26516), intArrayOf(935, 931, 924)),
    skillcape("Hitpoints", 32177, intArrayOf(8305, 8297, 8289), intArrayOf(43076, 43092, 43092), intArrayOf(941, 792, 792)),
    skillcape("Ranging", 32190, intArrayOf(15004, 15128, 15252), intArrayOf(15004, 15128, 15252), intArrayOf(3755, 3998, 3998)),
    skillcape("Prayer", 32184, intArrayOf(127, 123, 119), intArrayOf(127, 123, 111), intArrayOf(9143, 9168, 9139)),
    skillcape("Magic", 32195, intArrayOf(6348, 6340, 6331), intArrayOf(6348, 6340, 6331), intArrayOf(43569, 43685, 43804)),
    skillcape("Cooking", 32174, intArrayOf(51738, 51862, 51986), intArrayOf(51738, 51986, 51084), intArrayOf(920, 929, 920)),
    skillcape("Woodcutting", 32201, intArrayOf(6579, 6699, 6819), intArrayOf(6579, 6819, 6938), intArrayOf(25114, 24088, 25486)),
    skillcape("Fletching", 32175, intArrayOf(33304, 33676, 33672), intArrayOf(33304, 33672, 33668), intArrayOf(6067, 9152, 6067)),
    skillcape("Fishing", 32198, intArrayOf(38222, 38214, 38205), intArrayOf(38119, 38486, 38325), intArrayOf(6067, 9152, 6067)),
    skillcape("Firemaking", 32172, intArrayOf(5056, 4027, 4023), intArrayOf(5056, 4027, 4023), intArrayOf(6067, 9152, 6067)),
    skillcape("Crafting", 32186, intArrayOf(4397, 4517, 4636), intArrayOf(4397, 4636, 4884), intArrayOf(6067, 9152, 6067)),
    skillcape("Smithing", 32182, intArrayOf(10392, 10512, 10512), intArrayOf(10392, 10512, 10512), intArrayOf(6067, 9152, 6067), intArrayOf(5318, 5309, 10512)),
    skillcape("Mining", 32185, intArrayOf(10401, 10392, 10512), intArrayOf(10401, 10512, 10508), intArrayOf(36296, 36279, 36399)),
    skillcape("Herblore", 32200, intArrayOf(22422, 22420, 22416), intArrayOf(22422, 22416, 22412), intArrayOf(9145, 9156, 9147)),
    skillcape("Agility", 32176, intArrayOf(43431, 43550, 43674), intArrayOf(43431, 43550, 43674), intArrayOf(677, 801, 920)),
    skillcape("Thieving", 32180, intArrayOf(58661, 58785, 58904), intArrayOf(58661, 58661, 59152), intArrayOf(16, 0, 0)),
    skillcape("Slayer", 32183, intArrayOf(12, 8, 8), intArrayOf(12, 0, 0), intArrayOf(912, 920, 908)),
    skillcape("Farming", 32179, intArrayOf(21916, 22036, 22412), intArrayOf(21916, 22412, 22036), intArrayOf(14775, 14792, 14775)),
    skillcape("Runecrafting", 32192, intArrayOf(10332, 10324, 10316), intArrayOf(10332, 10316, 10308), intArrayOf(9152, 6067, 6067)),
    skillcape("Hunter", 32173, intArrayOf(8487, 8478, 8598), intArrayOf(8487, 8367, 8367), intArrayOf(5268, 6020, 6020)),
    skillcape("Construction", 32193, intArrayOf(6344, 6336, 6327), intArrayOf(6344, 6327, 6323), intArrayOf(6061, 5945, 6061)),
)

/**
 * OSRS's dragon and avernic defenders (content.item.Defenders). OSRS's dragon worn models hang off label 161 as 530's rune
 * defender's does; the avernic's use OSRS's newer 28, so they're moved to 161 (and the inventory models have none).
 */
val NEW_MODELS = listOf(
    NewModel(45472, 10422),                     // dragon defender, inventory
    NewModel(45473, 10420),                     // dragon defender, worn (male)
    NewModel(45474, 10421),                     // dragon defender, worn (female)
    NewModel(45475, 35745),                     // avernic defender, inventory
    NewModel(45476, 35376, mapOf(28 to 161)),   // avernic defender, worn (male)
    NewModel(45477, 35377, mapOf(28 to 161)),   // avernic defender, worn (female)
    NewModel(45478, 28315),                     // dragon pickaxe, inventory (content.item.DragonPickaxe)
    NewModel(45479, 28288),                     // dragon pickaxe, worn, both (label 50 as 530's rune pickaxe's)
    // the heads of these in dialogue (OsrsLook's maleHead and femaleHead)
    // the max and Adventurer's hoods in dialogue: OSRS's hoods round the skillcape hoods' faces (models 39617 and 39037), as OSRS's own
    // heads have a small face built in and the jaws here are made for the larger one
    NewModel(45480, file = "max_hood_head_man.dat"), // max hood, dialogue head (male)
    NewModel(45481, file = "max_hood_head_woman.dat"), // max hood, dialogue head (female)
    NewModel(45482, file = "fire_max_hood_head_man.dat"), // fire max hood, dialogue head (male)
    NewModel(45483, file = "fire_max_hood_head_woman.dat"), // fire max hood, dialogue head (female)
    NewModel(45484, 49461),                     // Torva full helm, dialogue head, both
    NewModel(45485, 47651),                     // Virtus mask, dialogue head (male)
    NewModel(45486, 47652),                     // Virtus mask, dialogue head (female)
    NewModel(45487, 28847),                     // Saradomin halo, dialogue head (male)
    NewModel(45488, 28835),                     // Saradomin halo, dialogue head (female)
    NewModel(45489, 28845),                     // Zamorak halo, dialogue head (male)
    NewModel(45490, 28834),                     // Zamorak halo, dialogue head (female)
    NewModel(45491, 28846),                     // Guthix halo, dialogue head (male)
    NewModel(45492, 28836),                     // Guthix halo, dialogue head (female)
    NewModel(45493, file = "adventurers_hood_1_head_man.dat"), // Adventurer's hood (t1), dialogue head (male)
    NewModel(45494, file = "adventurers_hood_1_head_woman.dat"), // Adventurer's hood (t1), dialogue head (female)
    NewModel(45495, file = "adventurers_hood_2_head_man.dat"), // Adventurer's hood (t2), dialogue head (male)
    NewModel(45496, file = "adventurers_hood_2_head_woman.dat"), // Adventurer's hood (t2), dialogue head (female)
    NewModel(45497, file = "adventurers_hood_3_head_man.dat"), // Adventurer's hood (t3), dialogue head (male)
    NewModel(45498, file = "adventurers_hood_3_head_woman.dat"), // Adventurer's hood (t3), dialogue head (female)
    // OSRS's Max cape and hood and its Fire max cape and hood (content.skill.skillcapes.MaxCape)
    NewModel(45690, 29630),                     // max cape, inventory
    NewModel(45691, 29616),                     // max cape, worn (male)
    NewModel(45692, 29624),                     // max cape, worn (female)
    NewModel(45693, 29629),                     // max hood, inventory
    NewModel(45694, 29614),                     // max hood, worn (male)
    NewModel(45695, 29623),                     // max hood, worn (female)
    NewModel(45696, 32816),                     // fire max hood, inventory
    NewModel(45697, 32808),                     // fire max hood, worn (male)
    NewModel(45698, 32810),                     // fire max hood, worn (female)
    NewModel(45700, 36120),                     // bonecrusher necklace, inventory (content.system, the bonecrusher's necklace tier)
    NewModel(45701, 36326),                     // bonecrusher necklace, worn, both
    NewModel(45710, 32815),                     // fire max cape, inventory (textured: OSRS's lava, OsrsModel.TEXTURES)
    NewModel(45711, 32820),                     // fire max cape, worn (male)
    NewModel(45712, 32821),                     // fire max cape, worn (female)
    NewModel(46100, 32298),                     // imbued heart, inventory (content.skill.slayer.SuperiorItems)
    // the Skilling master's cape (content.skill.SkillingItems): the Woodcutting cape's models (19064, 18955, 18991) with the
    // tree swapped for a crossed pickaxe and hatchet, and its retexture (359 to 256, which OsrsLook drops) built in; its
    // colours are SKILLING_CAPE's
    NewModel(45713, file = "skilling_cape_inventory.dat"),
    NewModel(45714, file = "skilling_cape_male.dat"),
    NewModel(45715, file = "skilling_cape_female.dat"),
    // OSRS's portal nexus in its three tiers (NEW_LOCS, content.skill.construction.PortalNexus), rigged to OSRS's framebase 199 (NEW_ANIMS)
    NewModel(45720, 36050),                     // marble portal nexus
    NewModel(45721, 36053),                     // gilded portal nexus
    NewModel(45722, 36052),                     // crystalline portal nexus (alpha crystal)
    // OSRS's POH garden and study pieces (NEW_LOCS, content.skill.construction): the pools rigged to OSRS's framebase 1651, the altars to 1652
    // and the fairy ring to 2112 (NEW_ANIMS); the spirit trees' leaves are texture 8, the same in both (OsrsModel.TEXTURES)
    NewModel(45740, 32096),                     // pool of Restoration
    NewModel(45741, 32115),                     // pool of Revitalisation
    NewModel(45742, 32112),                     // pool of Rejuvenation
    NewModel(45743, 32108),                     // fancy pool of Rejuvenation
    NewModel(45744, 32101),                     // ornate pool of Rejuvenation
    NewModel(45745, 32107),                     // spirit tree
    NewModel(45746, 32109),                     // fairy ring
    NewModel(45747, 32111),                     // spirit tree & fairy ring
    NewModel(45748, 32170),                     // ancient altar
    NewModel(45749, 32165),                     // lunar altar
    NewModel(45750, 32160),                     // altar of the occult
    NewModel(45751, 36043),                     // mounted digsite pendant (a wall decoration, shape 4)
    NewModel(45752, 36040),                     // mounted digsite pendant's build-menu icon
    // OSRS's superior garden (ROOM_CHUNKS, content.skill.construction.SuperiorGarden): its spaces, then its pieces, then bench icons
    NewModel(45920, 32114),                     // pool space
    NewModel(45921, 32104),                     // teleport space
    NewModel(45922, 32093),                     // topiary space
    NewModel(45923, 32105),                     // seating space
    NewModel(45924, 32088),                     // topiary bush
    NewModel(45925, 34164),                     // obelisk
    NewModel(45926, 32094),                     // teak garden bench
    NewModel(45927, 32102),                     // gnome bench
    NewModel(45928, 32091),                     // marble decorative bench (obsidian: recoloured, OBSIDIAN)
    NewModel(45929, 32113),                     // teak garden bench's icon
    NewModel(45930, 32110),                     // gnome bench's icon
    NewModel(45931, 32097),                     // marble and obsidian benches' icon
    // OSRS's achievement gallery (ROOM_CHUNKS, content.skill.construction.AchievementGallery): its spaces, then its pieces
    NewModel(45932, 32171),                     // altar space
    NewModel(45933, 32151),                     // jewellery box space
    NewModel(45934, 32168),                     // boss lair space
    NewModel(45935, 32199),                     // display space
    NewModel(45936, 32157),                     // quest list space
    NewModel(45937, 18552),                     // amulet space (a wall decoration, shape 4)
    NewModel(45938, 32152),                     // boss lair display
    NewModel(45939, 32153),                     // mounted coins
    NewModel(45940, 32164),                     // quest list
    NewModel(50300, 32155),                     // adventure log space
    NewModel(50301, 32161),                     // mahogany adventure log
    NewModel(50302, 32159),                     // gilded adventure log
    NewModel(50303, 32148),                     // marble adventure log
    // OSRS's menagerie, indoors (ROOM_CHUNKS, content.skill.construction.Menagerie): its spaces, the six pet houses, the three feeders
    NewModel(45941, 28942),                     // pet house space
    NewModel(45942, 28956),                     // pet feeder space
    NewModel(45943, 28948),                     // oak house
    NewModel(45944, 28947),                     // teak house
    NewModel(45945, 28946),                     // mahogany house
    NewModel(45946, 28943),                     // consecrated house
    NewModel(45947, 28945),                     // desecrated house
    NewModel(45948, 28944),                     // nature house
    NewModel(45949, 28957),                     // oak feeder
    NewModel(45950, 28955),                     // teak feeder
    NewModel(45951, 28958),                     // mahogany feeder
    // OSRS's later house styles (STYLE_LOCS): 530's style pieces (walls, window, decorative windows) with their faces
    // recoloured or retextured per side, one file per model, 12 ids a style from 50100 in POH_STYLES' order
    *POH_STYLE_MODELS.flatMap { (style, ids) -> ids.map { NewModel(it, file = "poh_${style}_$it.dat") } }.toTypedArray(),
    // the superior garden's benches and seating spaces as OSRS has them, two tiles long: each OSRS bench's two halves (locs
    // 29270-29277, 29136-29139) as one model (server/tools/cache/models, built from OSRS's models 32094/32095, 32102/32099,
    // 32091/32089 and 32105/32090)
    NewModel(50000, file = "garden_bench_teak.dat"),
    NewModel(50001, file = "garden_bench_gnome.dat"),
    NewModel(50002, file = "garden_bench_marble.dat"),
    NewModel(50003, file = "garden_seating_space.dat"),
    // OSRS's menagerie's pet list and scratching posts (content.skill.construction.Menagerie): their spaces (locs 26867, 26857), then the pieces
    // (OSRS's models 28954, 28950, 28951 and 28949), whose textures 530 lacks, each textured face in its texture's average colour
    NewModel(50004, 28953),                     // pet list space
    NewModel(50005, 28952),                     // scratching post space
    NewModel(50006, file = "pet_list.dat"),
    NewModel(50007, file = "scratching_post_oak.dat"),
    NewModel(50008, file = "scratching_post_teak.dat"),
    NewModel(50009, file = "scratching_post_mahogany.dat"),
    // OSRS's POH furniture (POH_LOCS, content.skill.construction): the jewellery boxes, the cape hanger and its mounted capes, the servant's money bag
    NewModel(45880, 32156),                     // basic jewellery box
    NewModel(45881, 32149),                     // fancy jewellery box
    NewModel(45882, 32158),                     // ornate jewellery box
    NewModel(45883, 32194),                     // cape hanger
    NewModel(45884, 32822),                     // servant's money bag
    NewModel(45885, 32188),                     // mounted max cape
    NewModel(45886, 32814),                     // mounted fire max cape (textured: OSRS's lava)
    NewModel(45887, 32187),                     // mounted quest point cape
    *MOUNTED_SKILLCAPES.mapIndexed { i, cape -> NewModel(45888 + i, cape.osrsModel) }.toTypedArray(), // mounted skillcapes, 45888-45910
    // the dark tile left in a hall's rug where its stairs go down to the dungeon (POH_LOCS, content.skill.construction.StairRug): one flat
    // black tile just above the floor, faced both ways
    NewModel(50400, file = "poh_stair_hole.dat"),
    // Nex and the Ancient Prison (content.boss.nex): OSRS models; the four mages and the Zarosian spirits are player-kit pieces
    NewModel(51000, 49456), // torva full helm, inventory
    NewModel(51001, 49446), // torva full helm, worn (male)
    NewModel(51002, 49452), // torva full helm, worn (female)
    NewModel(51003, 49458), // torva platebody, inventory
    NewModel(51004, 49450), // torva platebody, worn (male)
    NewModel(51005, 49454), // torva platebody, worn (female)
    NewModel(51006, 49459), // torva platelegs, inventory
    NewModel(51007, 49448), // torva platelegs, worn (male)
    NewModel(51008, 49453), // torva platelegs, worn (female)
    NewModel(51009, 47656), // virtus mask, inventory
    NewModel(51010, 47642), // virtus mask, worn (male)
    NewModel(51011, 47647), // virtus mask, worn (female)
    NewModel(51012, 47655), // virtus robe top, inventory
    NewModel(51013, 47645), // virtus robe top, worn (male)
    NewModel(51014, 47649), // virtus robe top, worn (female)
    NewModel(51015, 47653), // virtus robe bottom, inventory
    NewModel(51016, 47643), // virtus robe bottom, worn (male)
    NewModel(51017, 47648), // virtus robe bottom, worn (female)
    NewModel(51018, 43246), // zaryte crossbow, inventory
    NewModel(51019, 43172), // zaryte crossbow, worn (male)
    NewModel(51020, 43174), // zaryte crossbow, worn (female)
    NewModel(51021, 43237), // zaryte vambraces, inventory
    NewModel(51022, 43123), // zaryte vambraces, worn (male)
    NewModel(51023, 43159), // zaryte vambraces, worn (female)
    NewModel(51024, 43234), // ancient hilt
    NewModel(51025, 43226), // ancient godsword, inventory
    NewModel(51026, 43177), // ancient godsword, worn (male)
    NewModel(51027, 43176), // ancient godsword, worn (female)
    NewModel(51028, 43200), // frozen key
    NewModel(51029, 43199), // frozen key piece (Armadyl)
    NewModel(51030, 43201), // frozen key piece (Bandos)
    NewModel(51031, 43202), // frozen key piece (Zamorak)
    NewModel(51032, 43203), // frozen key piece (Saradomin)
    NewModel(51033, 43225), // nexling, inventory
    NewModel(51034, 43209), // Nex (and the nexling, scaled)
    NewModel(51035, 43144),
    NewModel(51036, 43136),
    NewModel(51037, 43133),
    NewModel(51038, 43112),
    NewModel(51039, 43125),
    NewModel(51040, 43150),
    NewModel(51041, 43168),
    NewModel(51042, 43164),
    NewModel(51043, 43160),
    NewModel(51044, 43155),
    NewModel(51045, 43158),
    NewModel(51046, 43169),
    NewModel(51047, 43115),
    NewModel(51048, 43154),
    NewModel(51049, 43152), // Ashuelot Reis
    NewModel(51050, 43221), // Ashuelot Reis's chat head
    NewModel(51051, 49449),
    NewModel(51052, 43173),
    NewModel(51053, 47190),
    NewModel(51054, 49447),
    NewModel(51055, 49451),
    NewModel(51056, 43124),
    NewModel(51057, 43117),
    NewModel(51058, 43142),
    NewModel(51059, 43126),
    NewModel(51060, 43132),
    NewModel(51061, 43149),
    NewModel(51062, 43121),
    NewModel(51063, 43171),
    NewModel(51064, 43146),
    NewModel(51065, 43138),
    NewModel(51066, 43129),
    NewModel(51067, 43116),
    NewModel(51068, 43127),
    NewModel(51069, 43217), // blood reaver
    NewModel(51070, 43216), // soul split projectile
    NewModel(51071, 43215), // deflect leech projectile
    NewModel(51072, 43214), // deflect leech impact
    NewModel(51073, 43213), // wrath (mushroom cloud)
    NewModel(51074, 43111), // blood siphon
    NewModel(51075, 43211), // turmoil
    NewModel(51076, 43210), // Nex summoning her mages
    NewModel(51077, 35031), // shadow shot
    // OSRS's Castle Wars halos (content.minigame.castlewars: Lanthus's ticket shop), inventory then worn male and female, each god in turn;
    // 52700 on: the OSRS map ports hold 52000-52699 (OsrsMap)
    NewModel(52700, 28844), NewModel(52701, 27630), NewModel(52702, 28833), // Saradomin halo
    NewModel(52703, 28838), NewModel(52704, 27643), NewModel(52705, 28832), // Zamorak halo
    NewModel(52706, 28837), NewModel(52707, 27642), NewModel(52708, 28831), // Guthix halo
    NewModel(164074, 39031), NewModel(164075, 39033), NewModel(164076, 39028), // the scroll boxes, easy to hard
) + ZULRAH_MODELS + QUESTING_MODELS + NewModel(52850, 46615) + TIER90_MODELS + KING_MODELS + SIX_MODELS + FX_MODELS + KORASI_MODELS + INFERNO_MODELS + EARLY_MODELS + TOB_MODELS // Zulrah (Zulrah.kt), the Questing Reward Shop's and the speedy home teleport's (below), the tier-90 rewards' (Tier90.kt), the Kalphite King's (KalphiteKing.kt) , Rise of the Six's (RiseOfTheSix.kt) and their 2013 attack effects' (Effects2013.kt), Korasi's sword's (Korasi634.kt), the Inferno's (Inferno.kt)

/**
 * A new seq (animation) at [id], past the cache's last: seq [from] with the obj it puts in the player's hands (its
 * opcodes 7 and 6, which lead [from]'s definition) set to [hands]. 530's mining animations each hold their pickaxe.
 */
data class NewSeq(val id: Int, val from: Int, val hands: Int)

val NEW_SEQS = listOf(
    NewSeq(11155, from = 624, hands = 14680), // the rune pickaxe's mining swing holding the dragon pickaxe (content.item.DragonPickaxe)
)

/**
 * An OSRS animation put in the 530 cache whole: OSRS seq [osrs] (server/tools/cache/osrs/seq<[osrs]>/seq.dat) at seq
 * [seq], its frames (<file>.dat, one OSRS frame group) as frame group [frameset] of archive 0, and their framebase
 * (base.dat) at [base] of archive 1, each past the cache's last. OSRS's classic frames and framebases are 530's but
 * for two things: a 530 framebase also holds a shadow flag and a part mask per transform (none and all here), and
 * 530 reads a rotation's high byte as extra precision OSRS never had, so rotations keep only their low byte
 * (Anim). OSRS's skeletal (animaya) seqs have no 530 form and stop the tool. [halfTurns] are rotation transforms
 * whose bones look the same turned half a turn: each frame's angle there is taken as whichever of it and it plus a half
 * turn is nearer the frame before's (adding the transform to frames that leave it at 0), so 530's tweening, which
 * turns the short way from one frame to the next, never swings them back round (Anim.unwrap).
 */
data class OsrsAnim(val seq: Int, val osrs: Int, val frameset: Int, val base: Int, val halfTurns: Set<Int> = emptySet(),
    /** Framebase transforms given other labels (Anim.base): an origin on a label of OSRS's rig that 530's lacks. */
    val labels: Map<Int, List<Int>> = emptyMap(),
    /** Its files' folder under tools/cache/osrs, when not seq[osrs] (RuneScape 2013's, rs2013/, written in OSRS's layout). */
    val dir: String? = null,
    /** Keep its frames' sounds (OSRS's opcode 14) as 530's (13), each at its own id or the one given here; null drops them. */
    val sounds: Map<Int, Int>? = null,
    /** Played while walking or running (Anim.seq): a charge OSRS glides by exact move, which 530's npcs haven't. */
    val moves: Boolean = false)

/**
 * RuneScape 2013's seqs [ids] (OpenRS2's cache 465, build 788), on one framebase of theirs, as seqs [first] on, frame
 * groups 3000 + [first] - 11400 on and framebase [base]: written to rs2013/seq<id>/ in OSRS's layout, their framebase cut
 * to what 530 holds (transform types 6 and up, which 530 hasn't, dropped; transforms none of the seqs moves dropped, so
 * it fits 255; bone labels over 255 dropped), their rotations in OSRS's 256 a turn (2013's are 8192) and their
 * translations a quarter (2013's units, as its models').
 */
fun rs2013Anims(first: Int, base: Int, ids: List<Int>) =
    ids.mapIndexed { i, id -> OsrsAnim(first + i, osrs = id, frameset = 3000 + first - 11400 + i, base = base, dir = "../rs2013/seq$id") }

val NEW_ANIMS = listOf(
    // the portal nexus's swirl: 40 frames on OSRS framebase 199; transform 1 turns the inner ring (64 vertices, the same
    // a half turn round) forward to a half turn and back, written as 0..120 then 0 and 252..144 (-4..-112)
    OsrsAnim(11156, osrs = 367, frameset = 2724, base = 2435, halfTurns = setOf(1)),
    OsrsAnim(11160, osrs = 7304, frameset = 2740, base = 2450), // the rejuvenation pools' water: 6 frames on OSRS framebase 1651
    OsrsAnim(11161, osrs = 7302, frameset = 2741, base = 2451), // the lunar altar's glow: 16 frames on OSRS framebase 1652
    OsrsAnim(11162, osrs = 7303, frameset = 2742, base = 2452), // the altar of the occult's: 16 frames on OSRS framebase 1652
    OsrsAnim(11163, osrs = 9845, frameset = 2743, base = 2453), // the POH fairy ring's: 16 frames on OSRS framebase 2112
    // the dragon pickaxe's special, Rock Knocker, on OSRS's player framebase 0; what is held turns about the right hand, whose label there is 27, by 530's own (its framebase 0's)
    OsrsAnim(11159, osrs = 7138, frameset = 2725, base = 2436, labels = mapOf(46 to listOf(196, 200, 27))),
    // a butterfly or impling grabbed with bare hands (content.skill.hunter.BNetPulse): OSRS's hunting_impling_catch, on the same framebase
    OsrsAnim(11164, osrs = 7171, frameset = 2744, base = 2454, labels = mapOf(46 to listOf(196, 200, 27))),
    // Nex, her blood reavers and her spot animations (content.boss.nex.NexIds mirrors these seq ids): OSRS seq, frames, framebase
    OsrsAnim(11200, osrs = 9177, frameset = 2800, base = 2500), // Nex ready
    OsrsAnim(11201, osrs = 9175, frameset = 2801, base = 2501), // Nex run
    OsrsAnim(11202, osrs = 9178, frameset = 2802, base = 2502), // Nex dash (no escape)
    OsrsAnim(11203, osrs = 9179, frameset = 2803, base = 2503), // Nex turmoil
    OsrsAnim(11204, osrs = 9180, frameset = 2804, base = 2504), // Nex attack
    OsrsAnim(11205, osrs = 9182, frameset = 2805, base = 2505), // Nex blast away (containment)
    OsrsAnim(11206, osrs = 9183, frameset = 2806, base = 2506), // Nex blood siphon
    OsrsAnim(11207, osrs = 9184, frameset = 2807, base = 2507), // Nex death
    OsrsAnim(11208, osrs = 9185, frameset = 2808, base = 2508), // Nex defend
    OsrsAnim(11209, osrs = 9186, frameset = 2809, base = 2509), // Nex smash (shadow smash, ice prison)
    OsrsAnim(11210, osrs = 9187, frameset = 2810, base = 2510), // Nex spin out
    OsrsAnim(11211, osrs = 9188, frameset = 2811, base = 2511), // Nex alternate cast
    OsrsAnim(11212, osrs = 9189, frameset = 2812, base = 2512), // Nex cast
    OsrsAnim(11213, osrs = 9191, frameset = 2813, base = 2513), // turmoil spot
    OsrsAnim(11214, osrs = 9192, frameset = 2814, base = 2514), // blood reaver death
    OsrsAnim(11215, osrs = 9193, frameset = 2815, base = 2515), // blood reaver walk
    OsrsAnim(11216, osrs = 9194, frameset = 2816, base = 2516), // blood reaver attack
    OsrsAnim(11217, osrs = 9195, frameset = 2817, base = 2517), // blood reaver ready
    OsrsAnim(11218, osrs = 9196, frameset = 2818, base = 2518), // blood reaver defend
    OsrsAnim(11219, osrs = 9197, frameset = 2819, base = 2519), // soul split projectile
    OsrsAnim(11220, osrs = 9198, frameset = 2820, base = 2520), // leech projectile
    OsrsAnim(11221, osrs = 9199, frameset = 2821, base = 2521), // leech impact
    OsrsAnim(11222, osrs = 9200, frameset = 2822, base = 2522), // wrath cloud rising
    OsrsAnim(11223, osrs = 9201, frameset = 2823, base = 2523), // wrath cloud
    OsrsAnim(11224, osrs = 9202, frameset = 2824, base = 2524), // Nex summon
    OsrsAnim(11225, osrs = 8991, frameset = 2825, base = 2525), // blood siphon spot
    OsrsAnim(11226, osrs = 7615, frameset = 2826, base = 2526), // shadow shot
    OsrsAnim(11227, osrs = 9176, frameset = 2827, base = 2527), // nexling run
) + ZULRAH_ANIMS + OSRS_LOC_ANIMS + SPEEDY_ANIMS + TIER90_ANIMS + KING_ANIMS + FX_ANIMS + INFERNO_ANIMS + EARLY_ANIMS + TOB_ANIMS // Zulrah (Zulrah.kt), the OSRS map ports' locs (OsrsMap.kt), the tier-90 rewards' (Tier90.kt), the Kalphite King's (KalphiteKing.kt), the two bosses' 2013 attack effects (Effects2013.kt)

/**
 * A new loc (scenery) at [id], past the cache's last: loc [from]'s definition (its sound, flags and the like) with
 * [name], right-click [options] (slots 0-4; null leaves a slot empty), and its own look: [models] (opcode 5, from
 * [NEW_MODELS] or 530's), [size] by [sizeY] tiles (square unless given), [recolour] (opcode 40, find to replace),
 * animation [anim] and [scale] (128 is full size). The server drives it by its id, as any loc.
 */
data class NewLoc(val id: Int, val from: Int, val name: String, val options: List<String?>, val models: List<Int>, val size: Int = 1,
    val anim: Int? = null, val scale: Int = 128,
    /** The models' shape (opcode 1) for a loc drawn as other than a centrepiece (10), e.g. 4 for a wall decoration. */
    val shape: Int? = null,
    val sizeY: Int = size, val recolour: Map<Int, Int> = emptyMap(),
    /** OSRS's lighting for it, ambient (opcode 29) and contrast (39), where its OSRS loc sets them: lit flat, a wall piece facing out of the light reads. */
    val light: Pair<Int, Int>? = null,
    /** Keep [from]'s whole definition, look and colours included, and only set its animation to [anim]; [name], [options] and [models] must be [from]'s. */
    val keepLook: Boolean = false,
    /** Keep [from]'s whole definition (name and options too; [name], [options] and [models] are unused) but swap its models by this map and, when [recolour] is given, its recolours for those. */
    val restyle: Map<Int, Int>? = null,
    /** Keep [from]'s whole definition, look and name included ([name] must be [from]'s, [models] are unused), with [options] in place of its options. */
    val reoption: Boolean = false,
    /** Clickable whatever [from] says (drops its opcode 19, so the options make it interactive). */
    val interactive: Boolean = false,
    /** Reached from any side whatever [from] says (drops its opcode 69, the sides it can't be used from). */
    val anySide: Boolean = false)

/**
 * OSRS's portal nexus (content.skill.construction.PortalNexus, ids mirrored there): OSRS's locs 33408-33410, their models, size, scale
 * (96) and swirl (seq 367) on the greater teleport focus's definition (its portal hum, sound 3139, is OSRS's too).
 */
private fun nexusOptions(upgrade: Boolean) = listOf("Teleport", "Teleport Menu", "Configuration", if (upgrade) "Upgrade" else null, "Remove")
val NEW_LOCS = listOf(
    NewLoc(45056, from = 17600, name = "Boarded-up drain", options = listOf("Squeeze-through", null, null, null, null), models = listOf(17615), shape = 0), // Ver Sinhaza's, a Meiyerditch door's boards
    NewLoc(GE_CLERKS_DESK, from = GE_DESK, name = "Desk", options = listOf("Exchange", "Collect", "History", "Sets", null), models = emptyList(), reoption = true),
    NewLoc(42005, from = 13641, name = "Portal Nexus", options = nexusOptions(true), models = listOf(45720), size = 2, anim = 11156, scale = 96),
    NewLoc(42006, from = 13641, name = "Portal Nexus", options = nexusOptions(true), models = listOf(45721), size = 2, anim = 11156, scale = 96),
    NewLoc(42007, from = 13641, name = "Portal Nexus", options = nexusOptions(false), models = listOf(45722), size = 2, anim = 11156, scale = 96),
    // OSRS's superior garden pools (content.skill.construction.RejuvenationPool): locs 29237-29241, each but the last upgrading to the next,
    // on the posh fountain's definition
    NewLoc(42020, from = 13480, name = "Pool of Restoration", options = POOL_OPTIONS, models = listOf(45740), size = 2, anim = 11160),
    NewLoc(42021, from = 13480, name = "Pool of Revitalisation", options = POOL_OPTIONS, models = listOf(45741), size = 2, anim = 11160),
    NewLoc(42022, from = 13480, name = "Pool of Rejuvenation", options = POOL_OPTIONS, models = listOf(45742), size = 2, anim = 11160),
    NewLoc(42023, from = 13480, name = "Fancy pool of Rejuvenation", options = POOL_OPTIONS, models = listOf(45743), size = 2, anim = 11160),
    NewLoc(42024, from = 13480, name = "Ornate pool of Rejuvenation", options = listOf("Drink", null, null, null, "Remove"), models = listOf(45744), size = 2, anim = 11160),
    // its teleport space's (content.skill.construction.GardenTeleports): locs 29227, 29228 and 29422, on the small fountain's definition
    NewLoc(42025, from = 13478, name = "Spirit Tree", options = listOf("Travel", null, null, null, "Remove"), models = listOf(45745), size = 2),
    NewLoc(42026, from = 13478, name = "Fairy ring", options = listOf("Zanaris", "Configure", "Last-destination", null, "Remove"), models = listOf(45746), size = 2, anim = 11163),
    NewLoc(42027, from = 13478, name = "Spiritual Fairy Tree", options = listOf("Tree", "Ring-Zanaris", "Ring-configure", "Last-destination", "Remove"), models = listOf(45747), size = 2),
    // the achievement gallery's altars (content.skill.construction.SpellbookAltars): locs 29147, 29148 and 31858, on the gilded altar's definition
    NewLoc(42028, from = 13197, name = "Ancient Altar", options = ALTAR_OPTIONS, models = listOf(45748), size = 2),
    NewLoc(42029, from = 13197, name = "Lunar Altar", options = ALTAR_OPTIONS, models = listOf(45749), size = 2, anim = 11161),
    NewLoc(42030, from = 13197, name = "Altar of the Occult", options = listOf("Venerate", "Standard", "Ancient", "Lunar", "Remove"), models = listOf(45750), size = 2, anim = 11162),
    // the POH chapel's Zarosian altar (content.skill.construction.ZarosianAltar): the gilded altar's 2 by 2 definition and
    // lighting with 575's Altar of Zaros turned 45 degrees and recoloured, its flames burning as the temple's do (Curses575.kt's
    // ZAROS_FLAT_MODELS, the temple's seq 11633), at 120 so its posts reach just past the space's corners; 575's
    // own 3 by 3 definition stood over the player and trapped him
    NewLoc(59201, from = 13197, name = "Zarosian altar", options = listOf(null, "Pray", "Venerate", null, "Remove"), models = listOf(64402, 64403), size = 2, anim = 11633, scale = 120),
    // the nexus room's amulet space's (content.skill.construction.MountedDigsitePendant): loc 33416, on the mounted glory's definition
    NewLoc(42031, from = 13523, name = "Digsite Pendant", options = listOf("Digsite", null, null, null, "Remove"), models = listOf(45751), shape = 4, light = 25 to 25),
    // OSRS's superior garden (ROOM_CHUNKS, content.skill.construction.SuperiorGarden): its spaces (locs 29122, 29120, 29121, 29136; both
    // seats share one) on the formal garden centrepiece space's definition, then its pieces (29230, 31554, 29270-29276)
    NewLoc(42230, from = 15368, name = "Pool space", options = SPACE, models = listOf(45920), size = 2),
    NewLoc(42231, from = 15368, name = "Teleport space", options = SPACE, models = listOf(45921), size = 2),
    NewLoc(42232, from = 15368, name = "Topiary space", options = SPACE, models = listOf(45922), size = 2, scale = 96),
    NewLoc(42233, from = 15368, name = "Seating space", options = SPACE, models = listOf(50003), size = 2, sizeY = 1),
    NewLoc(42234, from = 13478, name = "Topiary bush", options = REMOVE, models = listOf(45924), size = 2, scale = 96),
    NewLoc(42235, from = 13478, name = "Obelisk", options = listOf("Activate", "Teleport to destination", "Set destination", null, "Remove"), models = listOf(45925), size = 2),
    // the benches are sat on from the garden: the dining bench is reached only from behind (its opcode 69), which for
    // a bench facing in along the fence is outside the room
    NewLoc(42236, from = 13300, name = "Teak bench", options = BENCH, models = listOf(50000), size = 2, sizeY = 1, anySide = true),
    NewLoc(42237, from = 13300, name = "Gnome bench", options = BENCH, models = listOf(50001), size = 2, sizeY = 1, anySide = true),
    NewLoc(42238, from = 13300, name = "Marble bench", options = BENCH, models = listOf(50002), size = 2, sizeY = 1, anySide = true),
    NewLoc(42239, from = 13300, name = "Obsidian bench", options = BENCH, models = listOf(50002), size = 2, sizeY = 1, recolour = OBSIDIAN, anySide = true),
    // OSRS's achievement gallery (ROOM_CHUNKS, content.skill.construction.AchievementGallery): its spaces (locs 29140, 29142-29145 and the
    // nexus room's amulet space 33352) on the study's crystal ball space's definition, then its pieces (29157, 29165, 29226)
    NewLoc(42240, from = 15422, name = "Altar space", options = SPACE, models = listOf(45932), size = 2),
    NewLoc(42241, from = 15422, name = "Jewellery box space", options = SPACE, models = listOf(45933)),
    NewLoc(42242, from = 15422, name = "Boss lair space", options = SPACE, models = listOf(45934), size = 3, scale = 112),
    NewLoc(42243, from = 15422, name = "Display space", options = SPACE, models = listOf(45935), size = 2),
    NewLoc(42244, from = 15422, name = "Quest list space", options = SPACE, models = listOf(45936)),
    NewLoc(42245, from = 15394, name = "Amulet space", options = SPACE, models = listOf(45937), shape = 4),
    NewLoc(42246, from = 13659, name = "Boss lair display", options = listOf("Jars", null, null, null, "Remove"), models = listOf(45938), size = 3, scale = 112),
    NewLoc(42247, from = 13659, name = "Mounted Coins", options = listOf("Admire", null, null, null, "Remove"), models = listOf(45939), size = 2),
    NewLoc(42248, from = 13659, name = "Quest List", options = listOf("Read", null, null, null, "Remove"), models = listOf(45940), light = 20 to 5),
    // its adventure log space (OSRS's loc 29141) and adventure logs (29151-29153)
    NewLoc(44100, from = 15422, name = "Adventure log space", options = SPACE, models = listOf(50300), size = 2),
    NewLoc(44101, from = 13659, name = "Mahogany Adventure Log", options = listOf("Read", null, null, null, "Remove"), models = listOf(50301), size = 2),
    NewLoc(44102, from = 13659, name = "Gilded Adventure Log", options = listOf("Read", null, null, null, "Remove"), models = listOf(50302), size = 2),
    NewLoc(44103, from = 13659, name = "Marble Adventure Log", options = listOf("Read", "Collection log", null, null, "Remove"), models = listOf(50303), size = 2),
    // OSRS's menagerie (ROOM_CHUNKS, content.skill.construction.Menagerie): its pet house and feeder spaces (locs 26296, 26869), the pet
    // houses (26297-26299 and the rest of the line) and feeders
    NewLoc(42249, from = 15422, name = "Pet house space", options = SPACE, models = listOf(45941), size = 2),
    NewLoc(42250, from = 15422, name = "Pet feeder space", options = SPACE, models = listOf(45942), size = 2),
    NewLoc(42251, from = 13659, name = "Oak house", options = PET_HOUSE, models = listOf(45943), size = 2),
    NewLoc(42252, from = 13659, name = "Teak house", options = PET_HOUSE, models = listOf(45944), size = 2),
    NewLoc(42253, from = 13659, name = "Mahogany house", options = PET_HOUSE, models = listOf(45945), size = 2),
    NewLoc(42254, from = 13659, name = "Consecrated house", options = PET_HOUSE, models = listOf(45946), size = 2),
    NewLoc(42255, from = 13659, name = "Desecrated house", options = PET_HOUSE, models = listOf(45947), size = 2),
    NewLoc(42256, from = 13659, name = "Nature house", options = listOf("View", "Store", null, null, "Remove"), models = listOf(45948), size = 2),
    NewLoc(42257, from = 13659, name = "Oak feeder", options = REMOVE, models = listOf(45949), size = 2),
    NewLoc(42258, from = 13659, name = "Teak feeder", options = REMOVE, models = listOf(45950), size = 2),
    NewLoc(42259, from = 13659, name = "Mahogany feeder", options = REMOVE, models = listOf(45951), size = 2),
    // the menagerie's pet list and scratching post spaces (locs 26867, 26857), the pet list (26868) and the posts (26858-26860)
    NewLoc(44000, from = 15422, name = "Pet list space", options = SPACE, models = listOf(50004)),
    NewLoc(44001, from = 15422, name = "Scratching post space", options = SPACE, models = listOf(50005)),
    NewLoc(44002, from = 13659, name = "Pet list", options = listOf("Read", null, null, null, "Remove"), models = listOf(50006)),
    NewLoc(44003, from = 13659, name = "Oak scratching post", options = REMOVE, models = listOf(50007)),
    NewLoc(44004, from = 13659, name = "Teak scratching post", options = REMOVE, models = listOf(50008)),
    NewLoc(44005, from = 13659, name = "Mahogany scratching post", options = REMOVE, models = listOf(50009), scale = 96),
    // Stealing Creation's team force fields (content.minigame.stealingcreation.StealingCreationLayout): the coloured
    // fields with Pass-through, blue 39495/39497 and red 39499/39501, given the shimmer (seq 7382) the cache's
    // uncoloured fields on the same models play
    NewLoc(42210, from = 39495, name = "Force field", options = SC_FIELD_OPTIONS, models = listOf(43026), anim = 7382, keepLook = true),
    NewLoc(42211, from = 39497, name = "Force field", options = SC_FIELD_OPTIONS, models = listOf(43028), anim = 7382, keepLook = true),
    NewLoc(42212, from = 39499, name = "Force field", options = SC_FIELD_OPTIONS, models = listOf(43026), anim = 7382, keepLook = true),
    NewLoc(42213, from = 39501, name = "Force field", options = SC_FIELD_OPTIONS, models = listOf(43028), anim = 7382, keepLook = true),
    // Stealing Creation's fog bank (content.minigame.stealingcreation.StealingCreationLayout.FOG_LOC): the template's cloud
    // (39601: no name, no option, not clickable) named Fog with Enter, as 2009's
    NewLoc(44200, from = 39601, name = "Fog", options = listOf("Enter", null, null, null, null), models = listOf(43033), size = 4, anim = 10599, interactive = true),
) + ZULRAH_LOCS + KING_LOCS + SIX_LOCS + EARLY_LOCS // Zulrah (Zulrah.kt), the Kalphite King (KalphiteKing.kt), Rise of the Six (RiseOfTheSix.kt)
private val PET_HOUSE get() = listOf("View", "Store", null, "Upgrade", "Remove")
private val SPACE get() = listOf<String?>(null, null, null, null, "Build")
private val BENCH get() = listOf<String?>("Sit-on", null, null, null, "Remove")
private val REMOVE get() = listOf<String?>(null, null, null, null, "Remove")
/** OSRS's obsidian bench: its marble bench recoloured (locs 29276-29277, obj 20652). */
private val OBSIDIAN get() = mapOf(127 to 0, 107 to 972)
private val SC_FIELD_OPTIONS get() = listOf("Pass-through", null, null, null, null)
private val POOL_OPTIONS get() = listOf("Drink", null, null, "Upgrade", "Remove") // getters: NEW_LOCS above reads them first
private val ALTAR_OPTIONS get() = listOf("Venerate", null, null, "Upgrade", "Remove")

/** A POH piece's build-menu icon from OSRS's obj for it: its model at OSRS's view. */
private fun pohIcon(model: Int, zoom: Int, xan: Int = 0, yan: Int = 0, xoff: Int = 0, yoff: Int = 0) =
    OsrsLook(model, -1, -1, zoom = zoom, xan = xan, yan = yan, zan = 0, xoff = xoff, yoff = yoff)
private val NO_OPTIONS get() = listOf<String?>(null, null, null, null, null)

/** The nexus's build-menu icons, OSRS's objs 22705-22707: the nexus model at OSRS's view. */
private fun nexusIcon(model: Int) = OsrsLook(model, -1, -1, zoom = 9033, xan = 93, yan = 1859, zan = 0, xoff = 0, yoff = -60)

private val MAX_CAPE_LOOK = OsrsLook(45690, 45691, 45692, zoom = 2232, xan = 687, yan = 27, zan = 0, xoff = 0, yoff = -5)
private val MAX_HOOD_LOOK = OsrsLook(45693, 45694, 45695, zoom = 720, xan = 21, yan = 18, zan = 0, xoff = 0, yoff = 0, maleHead = 45480, femaleHead = 45481)
private val FIRE_MAX_CAPE_LOOK = OsrsLook(45710, 45711, 45712, zoom = 2232, xan = 687, yan = 27, zan = 0, xoff = 0, yoff = -5)
private val FIRE_MAX_HOOD_LOOK = OsrsLook(45696, 45697, 45698, zoom = 720, xan = 21, yan = 18, zan = 0, xoff = 0, yoff = 0, maleHead = 45482, femaleHead = 45483)

/** The OSRS Max cape's and hood's reds (hue 0, the gold and white trim kept). */
private val MAX_REDS = listOf(522, 668, 673, 675, 685, 784, 815, 902, 914, 945, 972)

/** The Max cape's colours (content.skill.skillcapes.MaxCape.COLOURS): each red as [hue] at its own saturation and lightness, or grey at half its lightness. */
private fun maxColour(hue: Int?): Map<Int, Int> = MAX_REDS.associateWith { c -> if (hue == null) (c and 127) / 2 else hue shl 10 or (c and 1023) }

/** Rainbow: each red a hue of its own, red through violet, at its own saturation and lightness. */
private val MAX_RAINBOW: Map<Int, Int> = MAX_REDS.withIndex().associate { (i, c) -> c to ((i * 56 / (MAX_REDS.size - 1)) shl 10 or (c and 1023)) }

/** The Max cape's colours and their recolours; Red is OSRS's own. */
private val MAX_COLOURS = linkedMapOf("Red" to emptyMap(), "Blue" to maxColour(43), "Green" to maxColour(22), "Black" to maxColour(null), "Rainbow" to MAX_RAINBOW)

/**
 * The Max cape's options, worn and in the backpack alike (content.skill.skillcapes.MaxCape.options): every teleport in one
 * sub-menu, each under its category's header ("Teleport>category>place", rt4.AcademySubmenu; a header takes no option),
 * then the features, the Fire max cape's Remove fire cape ([fire]), and [recolours]. The academy client lists up to 32 per item (rt4.AcademyItemOps).
 */
fun maxCape(vararg recolours: String, fire: Boolean = false) = arrayOf(
    *submenu("Teleport", *submenu("Home & POH", "Home", "Rimmington", "Taverley", "Pollnivneach", "Rellekka", "Brimhaven", "Yanille"),
        *submenu("Guilds", "Warriors' Guild", "Fishing Guild", "Crafting Guild", "Mining Guild"),
        *submenu("Skilling areas", "Otto's Grotto", "Catherby patches", "Carnivorous chinchompas"), *submenu("Misc", "Wizards' Tower")),
    *submenu("Spellbook", "Standard", "Ancient", "Lunar"), "Ring of Life", *submenu("Scrolls", "Fill", "Check"),
    "Invigorate", "Remove heart", // an imbued heart fused in it, listed only then (content.skill.slayer.SuperiorItems)
    *(if (fire) arrayOf("Remove fire cape") else emptyArray()),
    *submenu("Recolour", *recolours),
)

private fun maxParams(recolours: Collection<String>, fire: Boolean = false) = maxCape(*recolours.toTypedArray(), fire = fire).let { worn(*it) + more(*it) }

/**
 * The Max hood's and skillcape hoods' options, a slayer helmet's once one is fitted in it (content.skill.skillcapes.MaxHood), as the Slayer helmet (ring)'s; worn places listed flat, Remove helmet worn too.
 * Param 9508 is the bit of varp 3428 the world sets while a hood holds a helmet: the academy client lists none of them before (rt4.AcademyItemOps).
 */
private val MAX_HOOD_PARAMS: Map<Int, Any> get() = worn("Check", "Get new task", *wornHelmetTeleports(), "Remove helmet") +
    more("Check", *helmetTeleports(), "Get new task", "Remove helmet", "Remove gem") + mapOf(9508 to 8)

/** The Max cape and hood in [colour] at [cape] and [cape] + 1. */
private fun maxCapeObjs(cape: Int, colour: String) = listOf(
    NewObj(cape, from = 9769, name = "Max cape", options = listOf("Wear", null, null, null, "Drop"), wearable = true,
        osrs = MAX_CAPE_LOOK, recolour = MAX_COLOURS.getValue(colour), params = maxParams(MAX_COLOURS.keys - colour)),
    NewObj(cape + 1, from = 9770, name = "Max hood", options = listOf(null, "Wear", null, null, "Drop"), wearable = true,
        osrs = MAX_HOOD_LOOK, recolour = MAX_COLOURS.getValue(colour), params = MAX_HOOD_PARAMS),
)

/**
 * The Fire max cape's and hood's recolour to [colour]: their reds as the Max cape's in that colour, and their black
 * body (0 and 16) as the Max cape's body (784 and 815) in it, those two first so no face is recoloured twice. The lava
 * faces (colour 127, textured) and the gold trim keep their colours, so the lava still flows. Red is OSRS's own.
 */
private fun fireColour(colour: String): Map<Int, Int> = if (colour == "Red") emptyMap() else
    MAX_COLOURS.getValue(colour).let { m -> linkedMapOf(0 to m.getValue(784), 16 to m.getValue(815)) + m }

/** The Fire max cape and hood in [colour] at [cape] and [cape] + 1 (content.skill.skillcapes.MaxCape.FIRE_COLOURS). */
private fun fireMaxCapeObjs(cape: Int, colour: String) = listOf(
    NewObj(cape, from = 6570, name = "Fire max cape", options = listOf("Wear", null, null, null, "Drop"), wearable = true,
        osrs = FIRE_MAX_CAPE_LOOK, recolour = fireColour(colour), params = maxParams(MAX_COLOURS.keys - colour, fire = true)),
    NewObj(cape + 1, from = 9770, name = "Fire max hood", options = listOf(null, "Wear", null, null, "Drop"), wearable = true,
        osrs = FIRE_MAX_HOOD_LOOK, recolour = fireColour(colour), params = MAX_HOOD_PARAMS),
)

/** Mirrors BankBoothListener.BANK_BOOTHS; BankBoothOptionsTest fails if the two drift apart. */
val BANK_BOOTHS = listOf(
    2213, 2214, 3045, 5276, 6084, 10517, 11338, 11402, 11758, 12798, 12799, 14367, 14368, 16700, 18491, 19230,
    20325, 20326, 20327, 20328, 22819, 24914, 25808, 26972, 29085, 30015, 30016, 34205, 34752, 35647, 36786, 37474,
)

/** The Grand Exchange desk (GrandExchangePlugin). */
const val GE_DESK = 28089

/**
 * The desk before the exchange clerks (GrandExchangePlugin.CLERKS_DESK): the 2009
 * desk, whose left click was the clerks' Use, made Bank all round for the bankers' sides (EDITS); before the clerks, on
 * the counter's north and south runs, it is this copy, whose left click is Exchange. The bankers' west and east runs
 * and the four inner diagonals stay [GE_DESK].
 */
const val GE_CLERKS_DESK = 44703

/** Mirrors content.travel.FairyRingLastDestination.RINGS; MagicTravelTest fails if the two drift apart. */
val FAIRY_RINGS = listOf(
    12095, 14058, 14061, 14064, 14067, 14070, 14073, 14076, 14079, 14082, 14085, 14088, 14091, 14094, 14097, 14100,
    14103, 14106, 14109, 14112, 14115, 14118, 14121, 14124, 14127, 14130, 14133, 14136, 14139, 14142, 14145, 14148,
    14151, 14154, 14157, 14160, 16181, 16184, 23047, 27325, 37727, 12128,
)

/** Mirrors SmithingPlugin.ANVILS; ProductionTest fails if the two drift apart. */
val ANVILS = listOf(2782, 2783, 4306, 6150, 22725, 26822, 37622)

/**
 * The farming patches' weedy states (their multilocs' child locs for states 0-2): 530 gives them no Rake, so a rake on
 * the toolbelt had nothing to click. Mirrors content.item.ToolbeltListeners.WEEDY_PATCHES.
 */
val WEEDY_PATCHES = listOf(7558, 7559, 7560, 7574, 7575, 7576, 7744, 7745, 7746, 7773, 7774, 7775, 7841, 7842, 7843, 7844,
    7845, 7846, 8048, 8049, 8050, 8133, 8134, 8135, 8136, 8137, 8138, 8208, 8209, 8210, 8312, 8313, 8314, 8340, 8341, 8342,
    8393, 8394, 8395, 8574, 8575, 8576, 8577, 8578, 8579, 18819, 18820, 18821)

/** The patches' empty, weeded states (state 3). Mirrors content.skill.slayer.SeedBoxPlanting.EMPTY_PATCHES. */
val EMPTY_PATCHES = listOf(7557, 7573, 7743, 7772, 7840, 8047, 8132, 8207, 8311, 8339, 8392, 8573, 18818)

/** The house portals of Rimmington, Taverley, Pollnivneach, Rellekka, Brimhaven and Yanille (HouseLocation), and the house's own. */
val HOUSE_PORTALS = listOf(15477, 15478, 15479, 15480, 15481, 15482)
const val HOUSE_EXIT_PORTAL = 13405

val EDITS = listOf(
    // One "Open" in Use's slot; Use-quickly emptied; Collect (the GE collection box) stays.
    LocEdit(ids = BANK_BOOTHS, options = mapOf("Use" to "Open", "Use-quickly" to null)),
    // The Grand Exchange desk: Bank in Use's slot (the left click), Exchange beside it, as OSRS's GE.
    LocEdit(ids = listOf(GE_DESK), options = mapOf("Use" to "Bank")),
    // The Duel Arena's scoreboards: Rated duel beside View, the Ladder's kit builder for a bracket (content.minigame.duel.RatedDuel)
    LocEdit(ids = listOf(3192), slots = mapOf(1 to "Rated duel")),
    // The King Black Dragon's lever (Lava Maze dungeon): OSRS's Private beside Pull, a private instance (content.boss.instances)
    LocEdit(ids = listOf(1816), slots = mapOf(1 to "Private")),
    // Fairy rings: OSRS's Last-destination beside Use (content.travel.FairyRingLastDestination.RINGS; the client shows the code)
    LocEdit(ids = FAIRY_RINGS, slots = mapOf(1 to "Last-destination")),
    // and OSRS's Configure, the dials at the ring itself; Zanaris' main ring's Use is its dials already (FairyRingPlugin)
    LocEdit(ids = FAIRY_RINGS - 12128, slots = mapOf(2 to "Configure")),
    // Anvils: OSRS's Smith, the left click, opening the anvil for the best bar carried (SmithingPlugin)
    LocEdit(ids = ANVILS, slots = mapOf(0 to "Smith")),
    // Farming patches: Rake on the weedy states (the left click, as OSRS's), for a rake carried or on the toolbelt
    LocEdit(ids = WEEDY_PATCHES, slots = mapOf(0 to "Rake")),
    // Plant on the empty states, from the Grand seed box (content.skill.slayer.SeedBoxPlanting); the client hides it below that tier
    LocEdit(ids = EMPTY_PATCHES, slots = mapOf(0 to "Plant")),
    // Every town's house portal: OSRS's Home, Build mode and Friend's house after Enter (content PortalOptionPlugin)
    LocEdit(ids = HOUSE_PORTALS, slots = mapOf(1 to "Home", 2 to "Build mode", 3 to "Friend's house")),
    // The house's own portal: Build mode beside Enter and Lock, switching building mode on or off (content.skill.construction.HouseOptions)
    LocEdit(ids = listOf(HOUSE_EXIT_PORTAL), slots = mapOf(2 to "Build mode")),
    // The portal chamber's portals and empty frames: Direct, the focus's Direct-portal for that portal (content.skill.construction.DirectPortal.PORTALS)
    LocEdit(ids = (13615..13638).toList(), slots = mapOf(1 to "Direct")),
    // Castle Wars' bandage tables (Saradomin's, Zamorak's): Take-1, Take-4, Take-8, Take-X and Take-All (CastleWarsListeners)
    LocEdit(ids = listOf(36579, 36586), slots = mapOf(0 to "Take-1", 1 to "Take-4", 2 to "Take-8", 3 to "Take-X", 4 to "Take-All")),
    // Stealing Creation's deposit table: Deposit-all as before, and Deposit-clay, Deposit-tools (the lower ones),
    // Deposit-all-but-kit and Deposit-item (one kind) (content.minigame.stealingcreation.StealingCreationListeners)
    LocEdit(ids = listOf(39533), slots = mapOf(1 to "Deposit-clay", 2 to "Deposit-tools", 3 to "Deposit-all-but-kit", 4 to "Deposit-item")),
    // and its take tables (clay, barrier ... food): Take-1, Take-5, Take-X and Take-All beside each table's own Take-<kind>,
    // counted in single runes and arrows
    LocEdit(ids = (39534..39544).toList(), slots = mapOf(1 to "Take-1", 2 to "Take-5", 3 to "Take-X", 4 to "Take-All")),
    // the frozen door into the Ancient Prison (content.boss.nex.FrozenDoor): 530 has the door with no option
    LocEdit(ids = listOf(26380, 26381), slots = mapOf(0 to "Open")),
)

/**
 * Some locs made to look like loc [from]: its models, size, lighting and colours ([LOOK]) in place of theirs. Their
 * name, options and everything else stay, so the server treats them as before.
 */
data class LocLook(val ids: List<Int>, val from: Int)

/**
 * The older ore rocks everywhere, as west of Yanille: every rock MiningNode mines that uses the 2008 rocks' models
 * (3184, 3183, 3195) looks like the older rock of its ore, 3184 and 3195 as the first (model 1390), 3183 as the second
 * (1391), and their depleted rocks like the older empty rock of the same model (450, 452). Tutorial Island's copper and
 * tin (3042, 3043) too, which deplete to 11552.
 */
val LOC_LOOKS = listOf(
    // copper
    LocLook(listOf(3042, 9708, 9710, 11936, 11938, 11960, 11962, 14906, 18991, 18993, 19006, 19008, 21284, 21286, 29230, 29232, 31080, 31082, 37637, 37645, 37647, 37686, 37688), from = 2090),
    LocLook(listOf(9709, 11937, 11961, 14907, 18992, 19007, 21285, 29231, 31081, 37646, 37687), from = 2091),
    // tin
    LocLook(listOf(3043, 11933, 11935, 11957, 11959, 14902, 18994, 18996, 19024, 19026, 21293, 21295, 29227, 29229, 31077, 31079, 37638, 37642, 37644, 37685), from = 2094),
    LocLook(listOf(11934, 11958, 14903, 18995, 19025, 21294, 29228, 31078, 37643), from = 2095),
    // iron
    LocLook(listOf(6943, 9717, 9719, 11954, 11956, 14856, 14858, 14900, 14913, 19000, 19002, 21281, 21283, 29221, 29223, 31071, 31073, 32441, 32443, 32451, 37307, 37309), from = 2092),
    LocLook(listOf(6944, 9718, 11955, 14857, 14901, 14914, 19001, 21282, 29222, 31072, 32442, 32452, 37308), from = 2093),
    // coal
    LocLook(listOf(10948, 11930, 11932, 11963, 11965, 14850, 14852, 15246, 15248, 18997, 18999, 21287, 21289, 23563, 23565, 29215, 29217, 31068, 31070, 31167, 31169, 32426, 32428, 32449, 37697, 37699), from = 2096),
    LocLook(listOf(11931, 11964, 14851, 15247, 18998, 21288, 23564, 29216, 31069, 31168, 32427, 32450, 37698), from = 2097),
    // gold
    LocLook(listOf(2609, 2611, 9720, 9722, 11183, 11185, 11951, 11953, 15576, 15578, 17001, 17003, 21290, 21292, 31065, 31067, 32432, 32434, 37310, 37312, 37471, 37473), from = 2098),
    LocLook(listOf(2610, 9721, 11184, 11952, 15577, 17002, 21291, 31066, 32433, 37311, 37472), from = 2099),
    // silver
    LocLook(listOf(6945, 9714, 9716, 11186, 11188, 11948, 11950, 15579, 15581, 16998, 17000, 17007, 17009, 17385, 17387, 29224, 29226, 31074, 31076, 32444, 32446, 37304, 37306, 37670), from = 2100),
    LocLook(listOf(6946, 9715, 11187, 11949, 15580, 16999, 17008, 17386, 29225, 31075, 32445, 37305), from = 2101),
    // mithril
    LocLook(listOf(11942, 11944, 11945, 11947, 14853, 14855, 19012, 19014, 21278, 21280, 25368, 25370, 29236, 29238, 31086, 31088, 31170, 31172, 32438, 32440, 37692, 37694), from = 2102),
    LocLook(listOf(11943, 11946, 14854, 19013, 21279, 25369, 29237, 31087, 31171, 32439, 37693), from = 2103),
    // adamantite
    LocLook(listOf(11939, 11941, 14862, 14864, 19018, 19020, 21275, 21277, 29233, 29235, 31083, 31085, 31173, 31175, 32435, 32437, 37468, 37470, 37689, 37691), from = 2104),
    LocLook(listOf(11940, 14863, 19019, 21276, 29234, 31084, 31174, 32436, 37469, 37690), from = 2105),
    // runite
    LocLook(listOf(14859, 14861, 33078, 37208, 37465, 37467, 37696), from = 2106),
    LocLook(listOf(14860, 33079, 37466, 37695), from = 2107),
    // clay
    LocLook(listOf(9711, 9713, 11189, 11191, 14904, 15503, 15505, 31062, 31064, 32429, 32431), from = 2108),
    LocLook(listOf(9712, 10949, 11190, 14905, 15504, 31063, 32430), from = 2109),
    // depleted
    LocLook(listOf(10585, 10587, 10944, 11552, 11554, 11555, 11557, 14832, 14834, 14894, 14915, 15249, 15251, 18954, 19003, 19005, 19017, 19021, 21296, 21298, 25371, 25373, 29218, 29220, 31061, 32447, 33400, 33402, 37639, 37650), from = 450),
    LocLook(listOf(10586, 10945, 11553, 11556, 14833, 14895, 14916, 15250, 19004, 19016, 21297, 25372, 29219, 32448, 33401, 37649), from = 452),
)

/**
 * Locs taken out of the map (archive 5, Map.kt): those of [ids] on [plane] within world tiles [x] by [y], one region's.
 * A region's map stays encrypted with its key from server/data/configs/xteas.json.
 */
data class LocRemoval(val plane: Int, val x: IntRange, val y: IntRange, val ids: Set<Int>)

val LOC_REMOVALS = listOf(
    // Yanille, east of the bank and just inside the north wall: a thatched hut on planes 2 and 3 with no storey under
    // it. 530's SD client drew only the player's plane, so it never showed; since the client draws every level
    // (SceneGraph.allLevelsAreVisible) its roof and fences floated over the jail yard, half hidden by roof removal.
    LocRemoval(2, 2611..2618, 3100..3107, setOf(849, 994, 1870)),
    LocRemoval(3, 2611..2618, 3100..3107, setOf(31750)),
    // the Grand Exchange counter's runs before the clerks (map plane 1, the bridge-flagged ground floor): GE_CLERKS_DESK in their place
    LocRemoval(1, 3163..3166, 3487..3487, setOf(GE_DESK)),
    LocRemoval(1, 3163..3166, 3492..3492, setOf(GE_DESK)),
) + ZULRAH_LOC_REMOVALS + RS2013_LOC_REMOVALS + COURT_LOC_REMOVALS + EARLY_LOC_REMOVALS // Zulrah (Zulrah.kt), 2013's pieces (Rs2013Map.kt), 634's courtroom (Drops2011.kt)

/** Locs put into the map (archive 5, Map.kt): [id] at world tile [x], [y] on [plane], [type] and [rotation] as a map packs them. */
data class LocAddition(val id: Int, val plane: Int, val x: Int, val y: Int, val type: Int = 10, val rotation: Int = 0)

val LOC_ADDITIONS = listOf(
    // the Clan Wars Challenge Hall's bank chest (Castle Wars' loc) with its back to the hall's west wall, and the bank's
    // map icon (a ground decoration, as every bank's) beside it, so the minimap shows it
    LocAddition(4483, 0, 3265, 3678, 10, 3),
    LocAddition(2738, 0, 3266, 3678, 22, 0),
    // the Stealing Creation camp's bank chest (object_overrides.json) gets the bank's minimap icon: the client draws map
    // functions only from map locs of shape 22, so the bank's marker (loc 2738, map function 5) goes beside the chest;
    // on the chest's own tile the server's override found the marker there and left the deposit box in place
    // (each of these shape-22 markers goes on the world map's own icon layer too: WorldMap.kt)
    LocAddition(2738, 0, 3139, 3628, type = 22),
    // the Skilling master's icon (MapIcon.kt) beside him in Falador Park
    LocAddition(SKILLING_ICON_LOC, 0, 2995, 3368, type = 22),
    // the Grand Exchange desk before the clerks, as 530 placed GE_DESK there: the corners (shape 1) and the straight runs (shape 0)
    LocAddition(GE_CLERKS_DESK, 1, 3163, 3487, type = 1, rotation = 1),
    LocAddition(GE_CLERKS_DESK, 1, 3164, 3487, type = 0, rotation = 1),
    LocAddition(GE_CLERKS_DESK, 1, 3165, 3487, type = 0, rotation = 1),
    LocAddition(GE_CLERKS_DESK, 1, 3166, 3487, type = 1, rotation = 0),
    LocAddition(GE_CLERKS_DESK, 1, 3163, 3492, type = 1, rotation = 2),
    LocAddition(GE_CLERKS_DESK, 1, 3164, 3492, type = 0, rotation = 3),
    LocAddition(GE_CLERKS_DESK, 1, 3165, 3492, type = 0, rotation = 3),
    LocAddition(GE_CLERKS_DESK, 1, 3166, 3492, type = 1, rotation = 3),
) + (KING_LOC_ADDITIONS + SIX_LOC_ADDITIONS).filter { it.id !in RS2013_REPLACED } + RS2013_LOC_ADDITIONS + COURT_LOC_ADDITIONS + EARLY_LOC_ADDITIONS // the Kalphite King (KalphiteKing.kt), Rise of the Six (RiseOfTheSix.kt), less what 2013's pieces replace, and those (Rs2013Map.kt); 634's courtroom (Drops2011.kt)

val NPC_EDITS = listOf(
    // the Tool Leprechauns (content.skill.farming.TL_IDS): the base cache gives them a Rewards option they don't have
    NpcEdit(ids = listOf(3021, 8000, 4965, 2861), option = "Rewards", remove = true),
    // every Slayer master (content.skill.slayer.Master): OSRS's Assignment, the dialogue's "I need another
    // assignment." straight away (content.skill.slayer.SlayerItems); their Rewards stays
    NpcEdit(ids = listOf(8273, 8274, 1597, 1598, 7780, 8275), option = "Assignment"),
)

/**
 * The way some people stand and walk (opcode 127, a BAS), by NPC id: 530 keeps it on the shell that shows them (8271, 8276
 * and 8460, 7710), and placed by themselves, as the spawns have them, they had none and slid about in one pose. The shells
 * can't be placed instead: 8271 and 7710 hide their man at stages the quests need him.
 */
val NPC_STANCES = mapOf(
    400 to 4,    // Radimus Erkle
    669 to 108,  // Hazelmere: the gnomes' own
    7672 to 721, // Flaygian Screwte
)

/** [NPC_EDITS] for the npcs the 575 and 601 ports add, applied as the port writes them: the Smuggler's Bind (2013's Bound items setup, content.minigame.dungeoneering.BindSetup). */
val PORTED_NPC_EDITS get() = listOf(NpcEdit(ids = listOf(11515), option = "Bind"))

/**
 * A new NPC at [id], which must be past the cache's last NPC: NPC [from]'s definition (models, animations, size, options)
 * with [name], combat [level], [scale] percent of [from]'s size, and [recolour] (opcode 40, find to replace) in place of
 * [from]'s own recolours. The server drives it as [from].
 */
data class NewNpc(val id: Int, val from: Int, val name: String, val level: Int, val scale: Int, val recolour: Map<Int, Int>,
    /** Its options (slots 1-5, null empty) in place of [from]'s. */
    val options: List<String?>? = null,
    /** Its own models, size and animations ([NpcLook]); [scale] is then a percent of full size, not of [from]'s. */
    val look: NpcLook? = null,
    /** Its width and height (opcodes 97 and 98, 128 is full size) in place of [scale]. */
    val resize: Pair<Int, Int>? = null)

/**
 * OSRS's superior slayer monsters (content.skill.slayer.Superiors, whose ids and levels these mirror): each base monster 25-40%
 * bigger and in one hue, its own recolours carried over (the recolours cover every colour of its models).
 */
val NEW_NPCS = listOf(
    NewNpc(8591, from = 1648, name = "Crushing hand", level = 46, scale = 130, recolour = mapOf(675 to 21785, 2138 to 21791, 2254 to 21800, 2258 to 21806, 7378 to 21822, 8398 to 21818)),
    NewNpc(8592, from = 1600, name = "Chasm crawler", level = 68, scale = 130, recolour = mapOf(18 to 51598, 4527 to 51622, 4674 to 51765, 5392 to 51597, 8642 to 51637, 9544 to 51642, 9552 to 51648, 10301 to 51633, 10314 to 51643, 10322 to 51650, 10330 to 51656, 10382 to 51595, 16425 to 51617, 17459 to 51625, 17583 to 51622, 21646 to 51595)),
    NewNpc(8593, from = 1612, name = "Screaming banshee", level = 70, scale = 125, recolour = mapOf(0 to 61954, 107 to 62059, 10508 to 61964, 16532 to 61972, 16536 to 61976, 16652 to 61964, 16656 to 61968, 17505 to 62049, 26772 to 61972, 36114 to 61970, 38036 to 61972, 38160 to 61968, 40210 to 61970, 49193 to 61993, 54315 to 61995, 54323 to 62003, 63428 to 62404)),
    NewNpc(8594, from = 1631, name = "Giant rockslug", level = 86, scale = 140, recolour = mapOf(297 to 37283, 309 to 37293, 317 to 37300, 2349 to 37286, 2357 to 37293, 2365 to 37300, 2374 to 37308, 4442 to 37324, 6829 to 37267, 10409 to 37283, 10417 to 37290, 17222 to 37692, 17333 to 37805, 24757 to 37293, 24873 to 37283, 24877 to 37286, 24881 to 37290, 28058 to 37270, 54461 to 37300)),
    NewNpc(8595, from = 1620, name = "Cockathrice", level = 89, scale = 130, recolour = mapOf(0 to 2690, 272 to 2702, 1690 to 2711, 1938 to 2960, 2328 to 2710, 2452 to 2706, 5268 to 2706, 5941 to 2864, 7265 to 2775, 7401 to 2782, 7446 to 2708, 7485 to 2743, 7498 to 2755, 8410 to 2769, 8501 to 2736, 8534 to 2765, 8650 to 2755, 8654 to 2758, 8658 to 2762, 8790 to 2765, 13733 to 2721, 14490 to 2711, 14494 to 2715, 21776 to 2702, 21799 to 2723, 22156 to 2699, 59660 to 2699)),
    NewNpc(8596, from = 1633, name = "Flaming pyrelord", level = 97, scale = 135, recolour = mapOf(964 to 41924, 1988 to 41924, 3012 to 41924, 4019 to 41907, 4036 to 41924, 4913 to 41777, 5037 to 41901, 5060 to 41924, 6084 to 41924, 7991 to 41783, 39861 to 41909)),
    NewNpc(8597, from = 1616, name = "Monstrous basilisk", level = 135, scale = 135, recolour = mapOf(2588 to 49686, 2593 to 49690, 2712 to 49811, 2960 to 50061, 7331 to 49692, 10421 to 49706, 10520 to 49683, 10529 to 49690, 10533 to 49694, 10541 to 49700, 10768 to 49677, 15293 to 50097, 16307 to 50089, 28054 to 49682, 38119 to 49746)),
    NewNpc(8598, from = 1643, name = "Malevolent mage", level = 168, scale = 125, recolour = mapOf(0 to 23042, 148 to 23056, 169 to 23073, 555 to 23074, 668 to 23190, 673 to 23194, 4382 to 23064, 4387 to 23068, 4416 to 23091, 5223 to 23122, 5231 to 23129, 6435 to 23068, 6466 to 23093, 6472 to 23098, 6674 to 23054, 7616 to 23091, 7735 to 23084, 7739 to 23087, 10378 to 23048, 38792 to 23430, 61594 to 23061, 61718 to 23058)),
    NewNpc(8599, from = 1618, name = "Insatiable bloodveld", level = 202, scale = 135, recolour = mapOf(427 to 51742, 431 to 51745, 458 to 51764, 462 to 51767, 464 to 51768, 472 to 51774, 547 to 51736, 2954 to 52103, 4411 to 51753, 4416 to 51757, 4420 to 51760, 7452 to 51732, 8481 to 51735)),
    NewNpc(8600, from = 1637, name = "Vitreous jelly", level = 206, scale = 135, recolour = mapOf(0 to 34178, 20 to 34202, 57 to 34250, 61 to 34255, 555 to 34360, 5173 to 34245, 6439 to 34227, 6558 to 34215, 6806 to 34461, 7236 to 34264, 12727 to 34248, 12740 to 34264, 12752 to 34280, 23838 to 34215, 23847 to 34227, 23958 to 34205)),
    NewNpc(8601, from = 1622, name = "Spiked turoth", level = 133, scale = 130, recolour = mapOf(194 to 3630, 1366 to 3644, 2392 to 3646, 8394 to 3636, 8398 to 3639, 38119 to 3656)),
    NewNpc(8602, from = 4353, name = "Cave abomination", level = 206, scale = 130, recolour = mapOf(0 to 47618, 920 to 48019, 7952 to 47885, 9556 to 47683, 10258 to 47630, 10277 to 47646, 10378 to 47624, 10394 to 47637)),
    NewNpc(8603, from = 1604, name = "Abhorrent spectre", level = 253, scale = 130, recolour = mapOf(8 to 647, 16 to 654, 3365 to 657, 3369 to 670, 3377 to 661, 3489 to 653, 10279 to 673, 12717 to 678, 12837 to 671, 12841 to 675, 12956 to 664, 12961 to 668, 13080 to 788, 13204 to 913, 38119 to 728)),
    NewNpc(8604, from = 1624, name = "Choke devil", level = 264, scale = 140, recolour = mapOf(16 to 45321, 61 to 45346, 4688 to 45612, 4692 to 45614, 4822 to 45743, 4824 to 45744, 5580 to 45482, 5582 to 45483, 5848 to 45744, 6872 to 45744, 7896 to 45744)),
    NewNpc(8605, from = 1608, name = "King kurask", level = 295, scale = 135, recolour = mapOf(0 to 18946, 662 to 19087, 7442 to 18957, 7690 to 18951, 10283 to 18974, 10287 to 18977, 10291 to 18980, 10295 to 18982, 10299 to 18985, 10304 to 18989, 10411 to 18974, 10415 to 18977, 10518 to 18959, 10531 to 18968, 14490 to 18962, 14494 to 18965, 14499 to 18968, 14503 to 18971, 14610 to 18957, 38119 to 19016)),
    NewNpc(8606, from = 1610, name = "Marble gargoyle", level = 349, scale = 125, recolour = mapOf(0 to 2, 18 to 40, 20 to 44, 22 to 48, 26 to 57, 30 to 66, 35 to 77, 39 to 86, 47 to 103, 55 to 121, 937 to 90, 20287 to 126)),
    NewNpc(8607, from = 1613, name = "Nechryarch", level = 300, scale = 130, recolour = mapOf(179 to 64159, 183 to 64161, 187 to 64163, 192 to 64166, 410 to 64144, 5202 to 64177, 5206 to 64180, 5219 to 64187, 10262 to 64141, 41246 to 64146, 41366 to 64141)),
    NewNpc(8608, from = 1615, name = "Greater abyssal demon", level = 342, scale = 130, recolour = mapOf(0 to 53762, 16 to 53770, 20 to 53772, 920 to 54158, 4015 to 53770, 4025 to 54178, 7580 to 53777)),
    NewNpc(8609, from = 2783, name = "Night beast", level = 374, scale = 125, recolour = mapOf(0 to 43394, 268 to 43399, 898 to 43906, 4502 to 43404, 4750 to 43656, 5388 to 43399, 5640 to 43524, 7403 to 43451, 8363 to 43416, 9135 to 43930, 38119 to 43449)),
    // The Cyclops warlords (content.item.Warlords): the guild's cyclopes half again as big, every colour of their models in
    // dark iron (a blue-grey at 55% of its lightness); the server has their own configs, not the cyclopes'
    NewNpc(8610, from = 4291, name = "Cyclops warlord", level = 200, scale = 150, recolour = mapOf(0 to 36994, 49 to 37019, 53 to 37021, 57 to 37023, 156 to 37007, 4502 to 37004, 4541 to 37026, 4556 to 37034, 4762 to 37006, 5437 to 37026, 5446 to 37030, 5541 to 37012, 5578 to 37033, 5582 to 37035, 5586 to 37037, 6430 to 37008, 6435 to 37011, 6554 to 37006, 6689 to 37010, 7355 to 37024, 7475 to 37020, 8478 to 37008, 10638 to 37000, 32873 to 37050, 33298 to 37002)),
    NewNpc(8611, from = 4292, name = "Cyclops warlord", level = 200, scale = 150, recolour = mapOf(0 to 36994, 41 to 37015, 45 to 37017, 49 to 37019, 57 to 37023, 61 to 37026, 70 to 37030, 78 to 37035, 82 to 37037, 156 to 37007, 4502 to 37004, 4515 to 37011, 4541 to 37026, 4556 to 37034, 4638 to 37008, 4643 to 37011, 4762 to 37006, 4886 to 37004, 5404 to 37007, 5437 to 37026, 5446 to 37030, 5541 to 37012, 5578 to 37033, 5582 to 37035, 5586 to 37037, 6430 to 37008, 6550 to 37004, 6798 to 37000, 32873 to 37050, 33298 to 37002)),
    NewNpc(8612, from = 4291, name = "Cyclops warlord", level = 200, scale = 150, recolour = mapOf(0 to 36994, 49 to 37019, 53 to 37021, 57 to 37023, 156 to 37007, 4502 to 37004, 4541 to 37026, 4556 to 37034, 4762 to 37006, 5437 to 37026, 5446 to 37030, 5541 to 37012, 5578 to 37033, 5582 to 37035, 5586 to 37037, 6430 to 37008, 6435 to 37011, 6554 to 37006, 6689 to 37010, 7355 to 37024, 7475 to 37020, 8478 to 37008, 10638 to 37000, 32873 to 37050, 33298 to 37002)),
    // the Skilling master (content.skill.SkillingMaster): Lumberjack Leif in earthy green with a gold accent, a Slayer master's options
    NewNpc(8613, from = 1395, name = "Skilling master", level = 0, scale = 100,
        recolour = mapOf(25238 to 2343, 43072 to 17840, 8741 to 9015, 4550 to 2524, 6798 to 7731, 6587 to 17832),
        options = listOf("Talk-to", "Assignment", "Rewards", null, null)),
    // Tutorial Island's Skippy (content.area.tutisland.SkippyNPC): 2796's look without Mudskipper Point's Sober-up
    NewNpc(8614, from = 2796, name = "Skippy", level = 0, scale = 100, recolour = emptyMap(), options = listOf("Talk-to", "Skip Tutorial", null, null, null)),
    // Nex, her four mages, Ashuelot Reis, the Ancient Prison's followers, the nexling and the messenger (content.boss.nex.NexIds mirrors these)
    NewNpc(8700, from = 6260, name = "Nex", level = 1001, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null), look = NpcLook(listOf(51034), heads = listOf(), size = 3, bas = 1500)),
    NewNpc(8701, from = 1, name = "Fumus", level = 285, scale = 100, recolour = mapOf(49329 to 70, 47258 to 37, 12 to 20, 4506 to 24, 5268 to 37, 16 to 24), options = listOf(null, "Attack", null, null, null), look = NpcLook(listOf(51035, 51036, 51037, 51038, 51039, 51040), heads = listOf(), size = 1)),
    NewNpc(8702, from = 1, name = "Umbra", level = 285, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null), look = NpcLook(listOf(51041, 51042, 51043, 51044, 51045, 51046), heads = listOf(), size = 1)),
    NewNpc(8703, from = 1, name = "Cruor", level = 285, scale = 100, recolour = mapOf(49329 to 559, 47258 to 1944, 12 to 272, 4506 to 1936, 5268 to 532, 16 to 278), options = listOf(null, "Attack", null, null, null), look = NpcLook(listOf(51035, 51036, 51037, 51047, 51039, 51040), heads = listOf(), size = 1)),
    NewNpc(8704, from = 1, name = "Glacies", level = 285, scale = 100, recolour = mapOf(49329 to 37966, 47258 to 38044, 12 to 36238, 4506 to 38160, 5268 to 32937, 16 to 36118), options = listOf(null, "Attack", null, null, null), look = NpcLook(listOf(51041, 51042, 51043, 51048, 51045, 51046), heads = listOf(), size = 1)),
    NewNpc(8705, from = 1, name = "Ashuelot Reis", level = 0, scale = 100, recolour = emptyMap(), options = listOf("Talk-to", null, "Bank", "Collect", null), look = NpcLook(listOf(51049), heads = listOf(51050), size = 1)),
    NewNpc(8706, from = 1, name = "Spiritual warrior", level = 158, scale = 100, recolour = mapOf(43072 to 5400, 4550 to 5404), options = listOf(null, "Attack", null, null, null), look = NpcLook(listOf(51051, 51052, 51053, 51054, 51055, 51056, 51052), heads = listOf(), size = 1)),
    NewNpc(8707, from = 1, name = "Spiritual ranger", level = 158, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null), look = NpcLook(listOf(51057, 51058, 51059, 51060, 51061, 51062, 51063), heads = listOf(), size = 1)),
    NewNpc(8708, from = 1, name = "Spiritual mage", level = 182, scale = 100, recolour = mapOf(5018 to 48666, 61 to 11177, 10351 to 43208, 11177 to 6478, 55180 to 48666, 28 to 6435), options = listOf(null, "Attack", null, null, null), look = NpcLook(listOf(51064, 51065, 51066, 51067, 51068, 51061, 6232, 556), heads = listOf(), size = 1)), // its staff and hood are 530's own 6232 and 556
    NewNpc(8709, from = 6260, name = "Blood reaver", level = 174, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null), look = NpcLook(listOf(51069), heads = listOf(), size = 2, bas = 1501)),
    NewNpc(8710, from = 6260, name = "Blood reaver", level = 161, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null), look = NpcLook(listOf(51069), heads = listOf(), size = 2, bas = 1501)), // Nex's blood siphon's
    NewNpc(8711, from = 6260, name = "Nexling", level = 0, scale = 37, recolour = emptyMap(), options = listOf("Talk-to", null, "Pick-up", null, null), look = NpcLook(listOf(51034), heads = listOf(51033), size = 1, bas = 1502)), // OSRS draws Nex at 48/128
    NewNpc(8712, from = 1, name = "Messenger", level = 0, scale = 100, recolour = emptyMap(), options = listOf<String?>(null, null, null, null, null)), // a man, as OSRS's messenger is
    // wave 62's second Ket-Zek, where TzTok-Jad lands (content.area.tzhaar.TzhaarFightCavesPlugin.PALE_KET_ZEK): OSRS draws it
    // off-coloured as the tell; every colour of its model (34137) 22 lighter of 127, hue and saturation kept, no target a source
    NewNpc(8728, from = 2743, name = "Ket-Zek", level = 360, scale = 100, recolour = mapOf(0 to 22, 906 to 928, 911 to 933, 916 to 938, 921 to 943, 926 to 948, 931 to 953, 936 to 958, 956 to 978, 5064 to 5086, 6088 to 6110, 6098 to 6120, 58767 to 58789, 58772 to 58794)),
    // Eliza, who runs the Questing Reward Shop in Varrock Square on the main world and Questing (content.minigame.questing.QuestingShop), as OSRS's
    NewNpc(8729, from = 4, name = "Eliza", level = 0, scale = 100, recolour = emptyMap(), options = listOf("Talk-to", "Trade", null, null, null)),
) + ZULRAH_NPCS + KING_NPCS + SIX_NPCS + INFERNO_NPCS + EARLY_NPCS + TOB_NPCS // Zulrah (Zulrah.kt), the Kalphite King (KalphiteKing.kt), Rise of the Six (RiseOfTheSix.kt)

/**
 * The Skilling master's cape: its own models (45713-45715) in earth brown with leaf-green trim, the crossed tools' heads
 * gold (9016 and 9004 in the models), their handles gold-brown wood (6820) and their outline dark brown (2). Every
 * colour is its own and none is another's replacement, so the list can't recolour a face twice.
 */
private val SKILLING_CAPE: Map<Int, Int> =
    listOf(0, 6579, 6699, 8598, 54503).associateWith { 5538 } + mapOf(28 to 5531, 49 to 5531) +
        listOf(6819, 24088, 54183, 57280).associateWith { 21162 } + listOf(37, 25114, 25238).associateWith { 21153 } +
        mapOf(9016 to 10054, 9004 to 9010, 6820 to 7982, 2 to 5512)

/** The Skilling master's cape's look: the Woodcutting cape's icon view (zoom, angles, offsets) on its own models. */
private val SKILLING_CAPE_LOOK = OsrsLook(45713, 45714, 45715, zoom = 2128, xan = 504, yan = 0, zan = 0, xoff = 0, yoff = 1)

/**
 * The new objs with a noted form, as the exchange, the bank and a shop hand over a stack of them: the note of the nth is obj
 * [FIRST_NOTE] + n, so a new one goes on the end. Broken gear has none.
 */
val NOTED = listOf(14680, 14713, 14714, 14715, 14716) + // dragon pickaxe, overloads
    listOf(15701, 15702, 15704, 15706, 15707, 15708) + (15710..15718) + // Zulrah's drops and what they make, the anti-venoms
    (16006..16015) + (16300..16311) + listOf(16314, 16316, 16329) + // Nex's, the level 90 gear, staff of light
    EARLY_NOTED
const val FIRST_NOTE = 15727

/** Mirrors content.skill.slayer.RewardItems and content.system.CollectorItems; SlayerRewardsTest and CollectorsTest fail if they drift apart. */
val NEW_OBJS = listOf(
    NewObj(16670, from = 7960, name = "Air rune pack", options = listOf("Open", "Open-all", null, null, "Drop"), value = 1700),
    NewObj(16671, from = 7960, name = "Water rune pack", options = listOf("Open", "Open-all", null, null, "Drop"), value = 1700),
    NewObj(16672, from = 7960, name = "Earth rune pack", options = listOf("Open", "Open-all", null, null, "Drop"), value = 1700),
    NewObj(16673, from = 7960, name = "Fire rune pack", options = listOf("Open", "Open-all", null, null, "Drop"), value = 1700),
    NewObj(16674, from = 7960, name = "Mind rune pack", options = listOf("Open", "Open-all", null, null, "Drop"), value = 1700),
    NewObj(16675, from = 7960, name = "Chaos rune pack", options = listOf("Open", "Open-all", null, null, "Drop"), value = 14000),
    NewObj(16676, from = 7960, name = "Vial of water pack", options = listOf("Open", "Open-all", null, null, "Drop"), value = 1000),
    NewObj(16677, from = 7960, name = "Eye of newt pack", options = listOf("Open", "Open-all", null, null, "Drop"), value = 500),
    NewObj(14659, from = 5509, name = "Rune pouch", options = listOf("Open", "Empty", "Configure", null, "Drop")), // a small essence pouch
    NewObj(14660, from = 5514, name = "Enhanced rune pouch", options = listOf("Open", "Empty", "Configure", null, "Drop")), // a giant essence pouch
    NewObj(14661, from = 7960, name = "Seed box", options = listOf("Fill", "Empty", "Check", null, "Drop")), // Etceteria's empty box
    NewObj(14662, from = 5418, name = "Herb sack", options = listOf("Fill", "Empty", "Check", null, "Drop")), // an empty sack
    // OSRS's Max cape and hood (content.skill.skillcapes.MaxCape), in OSRS's red
    *maxCapeObjs(14663, "Red").toTypedArray(),
    // content.system (CollectorItems): OSRS's coal and gem bags in one, the bonecrusher, RS's charming imp, OSRS's looting bag
    NewObj(14665, from = 10521, name = "Mining bag", options = listOf("Fill", "Check", "Empty", null, "Drop")), // a collection bag
    NewObj(14666, from = 7918, name = "Bonecrusher", options = listOf("Check", "Activity", "Wear", null, "Drop"), // a bonesack; Wear for its necklace tier
        osrs = OsrsLook(45700, 45701, 45701, zoom = 656, xan = 258, yan = 141, zan = 27, xoff = 1, yoff = -5)), // OSRS's bonecrusher necklace's look
    NewObj(14667, from = 10027, name = "Charm collector", options = listOf("Check", "Empty", null, null, "Drop")), // an imp-in-a-box
    NewObj(14668, from = 10831, name = "Looting bag", options = listOf("Open", "Check", "Deposit", null, "Destroy")), // an empty tax bag
    // A ring of slaying set into a slayer helmet (content.skill.slayer.SlayerHelmetRing): the helmet's look, its Check and Get new task, the ring's places
    NewObj(14669, from = 13263, name = "Slayer helmet (ring)", options = listOf(null, "Wear", "Check", "Disassemble", "Drop"), wearable = true,
        params = worn("Check", "Get new task", *wornHelmetTeleports()) + more(*helmetTeleports(), "Get new task", "Remove gem")),
    // OSRS's dragon and avernic defenders (content.item.Defenders): OSRS's models, view and price
    NewObj(14670, from = 8850, name = "Dragon defender", options = listOf(null, "Wield", null, null, "Drop"), wearable = true, value = 68007,
        osrs = OsrsLook(45472, 45473, 45474, zoom = 589, xan = 498, yan = 256, zan = 2047, xoff = 8, yoff = 8, maleShift = Triple(0, 15, 0), femaleShift = Triple(2, -2, 6))),
    NewObj(14671, from = 8850, name = "Avernic defender", options = listOf(null, "Wield", null, null, "Drop"), wearable = true, value = 2500000,
        osrs = OsrsLook(45475, 45476, 45477, zoom = 717, xan = 498, yan = 256, zan = 2047, xoff = 8, yoff = 8, maleShift = Triple(0, 15, 0), femaleShift = Triple(0, 0, 4))),
    // the looting bag open (content.system.CollectorItems), as OSRS's open bag
    NewObj(14672, from = 10831, name = "Looting bag", options = listOf("Close", "Check", "Deposit", null, "Destroy")), // the looting bag open, as OSRS's open bag
    // OSRS's prayer scrolls (content.skill.prayer.ScrollPrayers): Rigor's and Augury's, from Reggie for Fist of Guthix tokens; a plain scroll's look
    NewObj(14940, from = 9721, name = "Dexterous prayer scroll", options = listOf("Read", null, null, null, "Drop")),
    NewObj(14941, from = 9721, name = "Arcane prayer scroll", options = listOf("Read", null, null, null, "Drop")),
    // OSRS's dragon pickaxe (content.item.DragonPickaxe): OSRS's models, view and price
    NewObj(14680, from = 1275, name = "Dragon pickaxe", options = listOf(null, "Wield", null, null, "Drop"), wearable = true, value = 97950, stockMarket = true,
        osrs = OsrsLook(45478, 45479, 45479, zoom = 1070, xan = 224, yan = 1056, zan = 0, xoff = -2, yoff = -19, maleShift = OSRS_WEAPON_MAN, femaleShift = OSRS_WEAPON_WOMAN)),
    // A fire cape used on the Max cape (content.skill.skillcapes.MaxCape): OSRS's Fire max cape and hood
    *fireMaxCapeObjs(14690, "Red").toTypedArray(),
    // the Max cape recoloured (content.skill.skillcapes.MaxCape.COLOURS)
    *maxCapeObjs(14692, "Blue").toTypedArray(),
    *maxCapeObjs(14694, "Green").toTypedArray(),
    *maxCapeObjs(14696, "Black").toTypedArray(),
    *maxCapeObjs(14698, "Rainbow").toTypedArray(),
    // the superior slayer monsters' own drop (content.skill.slayer.SuperiorItems): OSRS's imbued heart, with OSRS's model and view,
    // and eternal gem, an enchanted gem in teal
    NewObj(14700, from = 744, name = "Imbued heart", options = listOf("Invigorate", null, null, null, "Drop"),
        osrs = OsrsLook(46100, -1, -1, zoom = 1168, xan = 96, yan = 1690, zan = 0, xoff = 1, yoff = -1)),
    NewObj(14701, from = 4155, name = "Eternal gem", options = listOf("Activate", "Check", "Get new task", "Teleport", "Drop"),
        recolour = mapOf(931 to 33699, 918 to 33686, 478 to 33246)),
    // the Skilling master's cosmetics (content.skill.SkillingItems): the skillcape shape with its own crossed-tools emblem
    // (SKILLING_CAPE_LOOK) in earth brown with leaf-green trim (SKILLING_CAPE); the (t) has gold edges and ties.
    // Both take the Skilling master's satchel (content.skill.Satchel): its options, listed only while it is set (param 9508, rt4.AcademyItemOps)
    NewObj(14702, from = 9807, name = "Skilling master's cape", options = listOf(null, "Wear", null, null, "Drop"), wearable = true,
        osrs = SKILLING_CAPE_LOOK, recolour = SKILLING_CAPE, params = SATCHEL_CAPE_PARAMS),
    NewObj(14703, from = 9807, name = "Skilling master's cape (t)", options = listOf(null, "Wear", null, null, "Drop"), wearable = true,
        osrs = SKILLING_CAPE_LOOK, recolour = SKILLING_CAPE + mapOf(57280 to 9015, 37 to 9005, 25114 to 9015, 25238 to 9015), params = SATCHEL_CAPE_PARAMS),
    // the Gatherer's outfit (content.skill.GatherersOutfit): the lumberjack outfit in olive, forest green and brown
    NewObj(14704, from = 10941, name = "Gatherer's hat", options = listOf(null, "Wear", null, null, "Drop"), wearable = true,
        recolour = mapOf(10258 to 12690, 10262 to 12694, 10378 to 12682, 10382 to 12686)),
    NewObj(14705, from = 10939, name = "Gatherer's top", options = listOf(null, "Wear", null, null, "Drop"), wearable = true,
        recolour = mapOf(803 to 24099, 922 to 24090, 8741 to 24099, 8860 to 24090)),
    NewObj(14706, from = 10940, name = "Gatherer's legs", options = listOf(null, "Wear", null, null, "Drop"), wearable = true,
        recolour = mapOf(10262 to 14614, 10266 to 14618, 10270 to 14622)),
    NewObj(14707, from = 10933, name = "Gatherer's boots", options = listOf(null, "Wear", null, null, "Drop"), wearable = true,
        recolour = mapOf(4626 to 5524, 8101 to 5536)),
    // the Skilling master's satchel (content.skill.Satchel): a plain satchel in moss green, a brown strap and a gold buckle
    NewObj(14708, from = 10877, name = "Skilling master's satchel", options = listOf("Check", "Wear", "Get new task", null, "Drop"), wearable = true,
        recolour = mapOf(40161 to 17840, 39137 to 17832, 37093 to 5536, 38003 to 9015), params = worn("Check", "Get new task")),
    // the Skilling master's gem (content.skill.SkillingGem): the enchanted gem in lime, clear of an emerald, with its options
    NewObj(14710, from = 4155, name = "Gatherer's gem", options = listOf("Activate", "Check", "Get new task", null, "Drop"),
        recolour = mapOf(931 to 16306, 918 to 16293, 478 to 15838)),
    // the gatherer's ring (content.skill.SkillingRing), (8) to (1): the ring of slaying with the gatherer's gem's lime in it; the
    // harvest gem, Rich pickings' drop, in autumn orange; and the eternal ring it makes, its gem the same
    *(8 downTo 1).map { n -> NewObj(14733 - n, from = 13281, name = "Gatherer's ring($n)", options = listOf(null, "Wear", "Teleport", "Check", "Drop"), wearable = true,
        recolour = mapOf(48839 to 16306, 48867 to 16334), params = worn("Teleport", "Check", "Get new task") + more("Get new task")) }.toTypedArray(),
    NewObj(14733, from = 13281, name = "Gatherer's ring (eternal)", options = listOf(null, "Wear", "Teleport", "Check", "Drop"), wearable = true,
        recolour = mapOf(48839 to 4018, 48867 to 4046), params = worn("Teleport", "Check", "Get new task") + more("Get new task")),
    NewObj(14734, from = 4155, name = "Harvest gem", options = listOf(null, null, null, null, "Drop"),
        recolour = mapOf(931 to 4018, 918 to 4005, 478 to 3550)),
    // OSRS's eternal slayer ring (content.skill.slayer.SuperiorItems.ETERNAL_RING): a ring of slaying, its gem in the eternal gem's teal,
    // with the ring's options but Rub (its teleports use no charge, so each place is an option)
    NewObj(14709, from = 13281, name = "Slayer ring (eternal)", options = listOf(null, "Wear", "Check", "Get new task", "Drop"), wearable = true,
        recolour = mapOf(48839 to 33735, 48867 to 33763), params = worn("Check", "Get new task", *SLAYING_PLACES) + more(*slayingTeleports())),
    // OSRS's overload (content.skill.herblore.Overload): the super attack's vials, (4) to (1), the potion near-black with a hint of purple
    *listOf(2436, 145, 147, 149).mapIndexed { i, from -> NewObj(14713 + i, from = from, name = "Overload(${4 - i})",
        options = listOf("Drink", null, null, "Empty", "Drop"), recolour = mapOf(61 to 51470), stockMarket = true) }.toTypedArray(),
    // the Fire max cape recoloured (content.skill.skillcapes.MaxCape.FIRE_COLOURS)
    *fireMaxCapeObjs(14717, "Blue").toTypedArray(),
    *fireMaxCapeObjs(14719, "Green").toTypedArray(),
    *fireMaxCapeObjs(14721, "Black").toTypedArray(),
    *fireMaxCapeObjs(14723, "Rainbow").toTypedArray(),
    // the portal nexus's build-menu icons (content.skill.construction.PortalNexus), on the teleport focus's icon
    NewObj(14740, from = 8331, name = "Marble portal nexus", options = listOf(null, null, null, null, null), osrs = nexusIcon(45720)),
    NewObj(14741, from = 8331, name = "Gilded portal nexus", options = listOf(null, null, null, null, null), osrs = nexusIcon(45721)),
    NewObj(14742, from = 8331, name = "Crystalline portal nexus", options = listOf(null, null, null, null, null), osrs = nexusIcon(45722)),
    // the build-menu icons of OSRS's garden pools, teleports, altars and mounted digsite pendant (content.skill.construction), OSRS's objs
    // 20639-20643, 20635-20637, 20617, 20618, 20620 and 22709, on the posh fountain's icon
    NewObj(14760, from = 8195, name = "Restoration pool", options = NO_OPTIONS, osrs = pohIcon(45740, 3621, xan = 148, yoff = -32)),
    NewObj(14761, from = 8195, name = "Revitalisation pool", options = NO_OPTIONS, osrs = pohIcon(45741, 3621, xan = 148, yoff = -32)),
    NewObj(14762, from = 8195, name = "Rejuvenation pool", options = NO_OPTIONS, osrs = pohIcon(45742, 3621, xan = 148, yoff = -32)),
    NewObj(14763, from = 8195, name = "Fancy rejuvenation pool", options = NO_OPTIONS, osrs = pohIcon(45743, 3621, xan = 148, yoff = -32)),
    NewObj(14764, from = 8195, name = "Ornate rejuvenation pool", options = NO_OPTIONS, osrs = pohIcon(45744, 3621, xan = 148, yoff = -32)),
    NewObj(14765, from = 8195, name = "Spirit tree", options = NO_OPTIONS, osrs = pohIcon(45745, 4758, yoff = -8)),
    NewObj(14766, from = 8195, name = "Fairy ring", options = NO_OPTIONS, osrs = pohIcon(45746, 4442, xan = 269, yan = 78)),
    NewObj(14767, from = 8195, name = "Spirit tree & fairy ring", options = NO_OPTIONS, osrs = pohIcon(45747, 5263, xan = 148, yoff = -43)),
    NewObj(14768, from = 8195, name = "Ancient altar", options = NO_OPTIONS, osrs = pohIcon(45748, 3900, yoff = -9)),
    NewObj(14769, from = 8195, name = "Lunar altar", options = NO_OPTIONS, osrs = pohIcon(45749, 3900, yoff = -9)),
    NewObj(14770, from = 8195, name = "Occult altar", options = NO_OPTIONS, osrs = pohIcon(45750, 4500, xoff = 1, yoff = -8)),
    // the Zarosian altar's build-menu icon: loc 59201's altar (Curses575.kt's model 64402, without its flames)
    NewObj(16330, from = 8195, name = "Zarosian altar", options = NO_OPTIONS, osrs = pohIcon(64402, 7000, xan = 150, yoff = -8)),
    NewObj(14771, from = 8195, name = "Mounted digsite pendant", options = NO_OPTIONS, osrs = pohIcon(45752, 919, xan = 55, yan = 277, xoff = 39, yoff = 99)),
    // OSRS's POH furniture's build-menu icons (POH_LOCS), OSRS's objs 20626-20628, 20632 and 21213 at OSRS's view; the
    // money bag's is 530's own coin bag model in OSRS's colours
    NewObj(14840, from = 8052, name = "Basic jewellery box", options = listOf(null, null, null, null, null), osrs = OsrsLook(45880, -1, -1, zoom = 1450, xan = 0, yan = 1751, zan = 0, xoff = 4, yoff = 46)),
    NewObj(14841, from = 8052, name = "Fancy jewellery box", options = listOf(null, null, null, null, null), osrs = OsrsLook(45881, -1, -1, zoom = 1460, xan = 0, yan = 1751, zan = 0, xoff = 10, yoff = 45)),
    NewObj(14842, from = 8052, name = "Ornate jewellery box", options = listOf(null, null, null, null, null), osrs = OsrsLook(45882, -1, -1, zoom = 1650, xan = 0, yan = 1751, zan = 0, xoff = 12, yoff = 45)),
    NewObj(14843, from = 9836, name = "Cape hanger", options = listOf(null, null, null, null, null), osrs = OsrsLook(45883, -1, -1, zoom = 3558, xan = 40, yan = 162, zan = 0, xoff = 0, yoff = 0)),
    NewObj(14844, from = 8052, name = "Servant's money bag", options = listOf(null, null, null, null, null), osrs = OsrsLook(7507, -1, -1, zoom = 589, xan = 170, yan = 1992, zan = 0, xoff = 0, yoff = 0),
        recolour = mapOf(7223 to 8883, 6430 to 29865, 7467 to 29873, 6798 to 29980)),
    // the superior garden's pieces (content.skill.construction.SuperiorGarden), OSRS's objs 20638, 21788 and 20649-20652
    NewObj(14880, from = 8195, name = "Topiary bush", options = NO_OPTIONS, osrs = pohIcon(45924, 4884, xan = 81, yoff = -17)),
    NewObj(14881, from = 8195, name = "Obelisk", options = NO_OPTIONS, osrs = pohIcon(45925, 12000, yan = 277, yoff = -32)),
    NewObj(14882, from = 8195, name = "Teak garden bench", options = NO_OPTIONS, osrs = pohIcon(45929, 3620, xan = 162, yan = 1858)),
    NewObj(14883, from = 8195, name = "Gnome bench", options = NO_OPTIONS, osrs = pohIcon(45930, 3495, xan = 162, yan = 1858, yoff = 18)),
    NewObj(14884, from = 8195, name = "Marble decorative bench", options = NO_OPTIONS, osrs = pohIcon(45931, 4379, xan = 108, yan = 1845, yoff = -8)),
    NewObj(14885, from = 8195, name = "Obsidian decorative bench", options = NO_OPTIONS, osrs = pohIcon(45931, 4379, xan = 108, yan = 1845, yoff = -8),
        recolour = OBSIDIAN),
    // the achievement gallery's pieces (content.skill.construction.AchievementGallery), OSRS's objs 20629, 20631 and 20633
    NewObj(14886, from = 8195, name = "Boss lair display", options = NO_OPTIONS, osrs = pohIcon(45938, 7726, xan = 40, yan = 1603, xoff = 5)),
    NewObj(14887, from = 8195, name = "Mounted coins", options = NO_OPTIONS, osrs = pohIcon(45939, 3000)),
    NewObj(14888, from = 8195, name = "Quest list", options = NO_OPTIONS, osrs = pohIcon(45940, 2484, yan = 512, yoff = 25)),
    // its adventure logs, OSRS's objs 20623-20625
    NewObj(15660, from = 8195, name = "Mahogany adventure log", options = NO_OPTIONS, osrs = pohIcon(50301, 3432, xan = 108)),
    NewObj(15661, from = 8195, name = "Gilded adventure log", options = NO_OPTIONS, osrs = pohIcon(50302, 3432, xan = 108)),
    NewObj(15662, from = 8195, name = "Marble adventure log", options = NO_OPTIONS, osrs = pohIcon(50303, 3432, xan = 108, xoff = 4)),
    // the Omniring (content.item.Omniring): the four Dagannoth Kings' rings in one, the berserker ring with its blue stone turned purple
    NewObj(15663, from = 6737, name = "Omniring", options = listOf(null, "Wear", null, null, "Drop"), wearable = true,
        recolour = mapOf(43119 to 53487, 43325 to 53693, 43189 to 53557, 43080 to 53448, 43047 to 53415, 37962 to 53450, 43313 to 53681, 47417 to 53689, 43321 to 53689, 43200 to 53568, 41187 to 53603, 42209 to 53601, 40167 to 53607, 43127 to 53495, 43239 to 53607, 43241 to 53609)),
    // OSRS's Trollheim teleport tablet (TeleTabsListener, content.travel.Trollheim): the Watchtower tablet with its glow in snow white
    NewObj(15664, from = 8012, name = "Trollheim teleport", options = listOf("Break", null, null, null, "Drop"), recolour = mapOf(43992 to 43244),
        value = 500, stockMarket = true, stackable = true),
    // the Ultra pouch (content.skill.runecrafting.UltraPouch): the giant pouch's look, its browns turned the Abyss's purple
    NewObj(15680, from = 5514, name = "Ultra pouch", options = listOf("Fill", "Empty", "Check", "Empty (noted)", "Drop"),
        recolour = mapOf(7223 to 49847, 6430 to 49822, 7467 to 49835, 6798 to 49806)),
    // the menagerie's pet houses and feeders (content.skill.construction.Menagerie), OSRS's objs 12704-12709 and 12722-12724
    NewObj(14889, from = 8195, name = "Oak house", options = NO_OPTIONS, osrs = pohIcon(45943, 4316, xan = 66, yan = 180, xoff = 22, yoff = -21)),
    NewObj(14890, from = 8195, name = "Teak house", options = NO_OPTIONS, osrs = pohIcon(45944, 5389, xan = 66, yan = 180, xoff = 13, yoff = -1)),
    NewObj(14891, from = 8195, name = "Mahogany house", options = NO_OPTIONS, osrs = pohIcon(45945, 4632, xan = 66, yan = 1872, yoff = -3)),
    NewObj(14892, from = 8195, name = "Consecrated house", options = NO_OPTIONS, osrs = pohIcon(45946, 5642, xan = 66, yan = 180, yoff = -20)),
    NewObj(14893, from = 8195, name = "Desecrated house", options = NO_OPTIONS, osrs = pohIcon(45947, 6463, xan = 148, yoff = -30)),
    NewObj(14894, from = 8195, name = "Nature house", options = NO_OPTIONS, osrs = pohIcon(45948, 5263, xan = 66, yan = 180, xoff = 12, yoff = -17)),
    NewObj(14895, from = 8195, name = "Oak feeder", options = NO_OPTIONS, osrs = pohIcon(45949, 3179, xan = 105, yan = 255, xoff = -9, yoff = -13)),
    NewObj(14896, from = 8195, name = "Teak feeder", options = NO_OPTIONS, osrs = pohIcon(45950, 3200, xan = 67, yan = 255, xoff = -14, yoff = -9)),
    NewObj(14897, from = 8195, name = "Mahogany feeder", options = NO_OPTIONS, osrs = pohIcon(45951, 4884, xan = 13, yan = 54, xoff = 42)),
    // OSRS's house style blueprints (content.skill.construction.HouseStyles), on the ancient blueprints' look; Hosidius's priced in trading sticks
    NewObj(15630, from = 14651, name = "Hosidius blueprints", options = listOf(null, null, null, null, "Drop"), value = 2000),
    NewObj(15631, from = 14651, name = "Annihilation blueprints", options = listOf(null, null, null, null, "Drop")),
    // the menagerie's pet list and scratching posts (content.skill.construction.Menagerie), OSRS's objs 12721 and 12715-12717
    NewObj(15600, from = 8195, name = "Pet list", options = NO_OPTIONS, osrs = pohIcon(50006, 2484, xan = 78, yan = 552, yoff = 1)),
    NewObj(15601, from = 8195, name = "Oak scratching post", options = NO_OPTIONS, osrs = pohIcon(50007, 2611, xan = 81, yan = 249, yoff = -4)),
    NewObj(15602, from = 8195, name = "Teak scratching post", options = NO_OPTIONS, osrs = pohIcon(50008, 4253, xan = 148, yan = 1872, xoff = -12, yoff = -12)),
    NewObj(15603, from = 8195, name = "Mahogany scratching post", options = NO_OPTIONS, osrs = pohIcon(50009, 3179, xan = 81, yan = 1818, xoff = -4, yoff = 1)),
    // Nex and The Frozen Door (content.boss.nex.NexIds mirrors these): OSRS looks, values and options; tradeables flagged for the GE
    NewObj(16000, from = 1590, name = "Frozen key", options = listOf(null, null, null, null, "Destroy"), osrs = OsrsLook(51028, -1, -1, zoom = 822, xan = 226, yan = 173, zan = 0, xoff = -1, yoff = -4), value = 20000),
    NewObj(16001, from = 1590, name = "Frozen key piece (Armadyl)", options = listOf("Assemble", null, null, null, "Destroy"), osrs = OsrsLook(51029, -1, -1, zoom = 724, xan = 597, yan = 228, zan = 0, xoff = 3, yoff = 3), value = 5000),
    NewObj(16002, from = 1590, name = "Frozen key piece (Bandos)", options = listOf("Assemble", null, null, null, "Destroy"), osrs = OsrsLook(51030, -1, -1, zoom = 461, xan = 798, yan = 132, zan = 0, xoff = 1, yoff = 1), value = 5000),
    NewObj(16003, from = 1590, name = "Frozen key piece (Zamorak)", options = listOf("Assemble", null, null, null, "Destroy"), osrs = OsrsLook(51031, -1, -1, zoom = 465, xan = 480, yan = 156, zan = 0, xoff = 0, yoff = 1), value = 5000),
    NewObj(16004, from = 1590, name = "Frozen key piece (Saradomin)", options = listOf("Assemble", null, null, null, "Destroy"), osrs = OsrsLook(51032, -1, -1, zoom = 493, xan = 501, yan = 183, zan = 0, xoff = 0, yoff = 1), value = 5000),
    NewObj(16005, from = 4204, name = "Important letter", options = listOf("Read", null, null, null, "Destroy")),
    NewObj(16006, from = 1163, name = "Torva full helm", options = listOf("Wear", null, null, null, "Drop"), wearable = true, osrs = OsrsLook(51000, 51001, 51002, zoom = 740, xan = 34, yan = 2047, zan = 0, xoff = 0, yoff = -2, maleHead = 45484), value = 200000, stockMarket = true),
    NewObj(16007, from = 11724, name = "Torva platebody", options = listOf("Wear", null, null, null, "Drop"), wearable = true, osrs = OsrsLook(51003, 51004, 51005, zoom = 1480, xan = 518, yan = 0, zan = 0, xoff = -1, yoff = -1), value = 600000, stockMarket = true),
    NewObj(16008, from = 11726, name = "Torva platelegs", options = listOf("Wear", null, null, null, "Drop"), wearable = true, osrs = OsrsLook(51006, 51007, 51008, zoom = 1720, xan = 435, yan = 0, zan = 0, xoff = -1, yoff = 8), value = 400000, stockMarket = true),
    NewObj(16009, from = 4708, name = "Virtus mask", options = listOf("Wear", null, null, null, "Drop"), wearable = true, osrs = OsrsLook(51009, 51010, 51011, zoom = 987, xan = 2047, yan = 2020, zan = 0, xoff = 0, yoff = 0, maleHead = 45485, femaleHead = 45486), value = 200000, stockMarket = true),
    NewObj(16010, from = 4712, name = "Virtus robe top", options = listOf("Wear", null, null, null, "Drop"), wearable = true, osrs = OsrsLook(51012, 51013, 51014, zoom = 1414, xan = 518, yan = 0, zan = 0, xoff = 0, yoff = -6), value = 600000, stockMarket = true),
    NewObj(16011, from = 4714, name = "Virtus robe bottom", options = listOf("Wear", null, null, null, "Drop"), wearable = true, osrs = OsrsLook(51015, 51016, 51017, zoom = 1842, xan = 435, yan = 0, zan = 0, xoff = 2, yoff = -11), value = 400000, stockMarket = true),
    NewObj(16012, from = 9185, name = "Zaryte crossbow", options = listOf("Wield", null, null, null, "Drop"), wearable = true, osrs = OsrsLook(51018, 51019, 51020, zoom = 1184, xan = 240, yan = 110, zan = 0, xoff = -5, yoff = -53, maleShift = OSRS_WEAPON_MAN, femaleShift = OSRS_WEAPON_WOMAN), recolour = mapOf(5409 to 115, 5404 to 107, 6449 to 10167, 7390 to 10171), value = 990000, stockMarket = true),
    NewObj(16013, from = 2491, name = "Zaryte vambraces", options = listOf("Wear", null, null, null, "Drop"), wearable = true, osrs = OsrsLook(51021, 51022, 51023, zoom = 740, xan = 196, yan = 1784, zan = 0, xoff = 7, yoff = -33), recolour = mapOf(22156 to 54682, 912 to 55207, 22408 to 55207), value = 200000, stockMarket = true),
    NewObj(16014, from = 11702, name = "Ancient hilt", options = listOf(null, null, null, null, "Drop"), osrs = OsrsLook(51024, -1, -1, zoom = 789, xan = 498, yan = 263, zan = 0, xoff = -3, yoff = 0), value = 500000, stockMarket = true),
    NewObj(16015, from = 11694, name = "Ancient godsword", options = listOf("Wield", "Dismantle", null, null, "Drop"), wearable = true, osrs = OsrsLook(51025, 51026, 51027, zoom = 1957, xan = 498, yan = 484, zan = 0, xoff = -1, yoff = -1, maleShift = OSRS_WEAPON_MAN, femaleShift = OSRS_WEAPON_WOMAN), value = 1250000, stockMarket = true),
    NewObj(16016, from = 7771, name = "Nexling", options = listOf(null, null, null, null, "Drop"), osrs = OsrsLook(51033, -1, -1, zoom = 2697, xan = 0, yan = 0, zan = 0, xoff = -3, yoff = -33), value = 1),
    // OSRS's Castle Wars halos, 75 tickets each at Lanthus (data/configs/shops.json); worn on the head, untradeable as OSRS's
    NewObj(16017, from = 1038, name = "Saradomin halo", options = listOf(null, "Wear", null, null, "Drop"), wearable = true, osrs = OsrsLook(52700, 52701, 52702, zoom = 550, xan = 228, yan = 141, zan = 0, xoff = 3, yoff = 0, maleHead = 45487, femaleHead = 45488), recolour = mapOf(32704 to 41936), value = 150000),
    NewObj(16018, from = 1038, name = "Zamorak halo", options = listOf(null, "Wear", null, null, "Drop"), wearable = true, osrs = OsrsLook(52703, 52704, 52705, zoom = 528, xan = 327, yan = 213, zan = 0, xoff = 3, yoff = 12, maleHead = 45489, femaleHead = 45490), value = 150000),
    NewObj(16019, from = 1038, name = "Guthix halo", options = listOf(null, "Wear", null, null, "Drop"), wearable = true, osrs = OsrsLook(52706, 52707, 52708, zoom = 528, xan = 294, yan = 123, zan = 0, xoff = 0, yoff = 20, maleHead = 45491, femaleHead = 45492), value = 150000),
    // OSRS's scroll boxes (content.clue.ScrollBoxes): its objs 24362, 24363 and 24364
    *arrayOf("easy", "medium", "hard").mapIndexed { i, level ->
        NewObj(16752 + i, from = 314, name = "Scroll box ($level)", options = listOf("Open", null, null, null, "Drop"), value = 50, stackable = true,
            osrs = OsrsLook(164074 + i, -1, -1, zoom = 770, xan = 236, yan = 1697, zan = 0, xoff = 1, yoff = -6))
    }.toTypedArray(),
) + ZULRAH_OBJS + DRAGON_BOLT_OBJS + QUESTING_OBJS + TIER90_OBJS + KORASI_OBJS + INFERNO_OBJS + EARLY_OBJS + TOB_OBJS // Zulrah (Zulrah.kt), dragon bolts and the Questing Reward Shop's (below), the tier-90 rewards (Tier90.kt), Korasi's sword (Korasi634.kt), the Inferno's (Inferno.kt)

/**
 * The Questing Reward Shop's rewards (content.minigame.questing.QuestingShop and QuestingItems mirror the ids), objs 16200-16222:
 * OSRS's adventurer's outfits t1-t3 (hood, top, trousers, boots; t3 also the vambraces and cape), giant stopwatch, speedy
 * teleport scroll and the five speedrun trophies, each with OSRS's models (models 52800 on, QUESTING_OSRS), view and recolours;
 * the vambraces are 530's leather vambraces' models (OSRS's are the same old models) in OSRS's recolour; and the Questing cape
 * and hood, the quest point cape's and hood's models with every colour turned teal ([teal]), so the cape's emote moves it as
 * the quest point cape's. Getters, as NEW_OBJS above reads them first.
 */
private val QUESTING_OSRS get() = listOf(
    46573, 46528, 46538, 46571, 46533, 46545, 46572, 46530, 46540, 46578, 46536, 46546, // t1 hood, top, trousers, boots (inventory, male, female)
    46577, 46529, 46537, 46574, 46534, 46543, 46575, 46532, 46541, // t2 hood, top, trousers (its boots are t1's, recoloured)
    46569, 46449, 46539, 46570, 46535, 46544, 46576, 46531, 46542, // t3 hood, top, trousers
    46620, 46604, 46610, // adventurer's cape
    46568, 46548, 46557, 46551, // giant stopwatch, speedy teleport scroll (inventory, worn)
    46559, 46552, 46553, 46558, 46549, 46555, 46561, 46554, 46560, 46550, 47606, 47605, // trophies bronze to diamond
)
/**
 * OSRS's speedy home teleport, which the Questing Reward Shop's speedy teleport scroll (16215) unlocks
 * (content.minigame.questing.QuestingItems mirrors the ids): the player's seq and its spot's (OSRS 9819 and 9826, spot
 * 2268 at 2109), and the arrival's (9829 and 9830, spot 2271 at 2110), on the spot's model (OSRS 46615 at 52850).
 */
private val SPEEDY_ANIMS get() = listOf(
    OsrsAnim(11348, osrs = 9819, frameset = 2868, base = 2558), // the player, 540 client cycles (about 18 ticks)
    OsrsAnim(11349, osrs = 9826, frameset = 2869, base = 2559), // its spot
    OsrsAnim(11350, osrs = 9829, frameset = 2870, base = 2560), // the arrival
    OsrsAnim(11351, osrs = 9830, frameset = 2871, base = 2561), // its spot
)
val QUESTING_MODELS: List<NewModel> get() = QUESTING_OSRS.mapIndexed { i, osrs -> NewModel(52800 + i, osrs) }

/** A colour in teal (hue 31 of 64), saturated at least to 3 of 7, its lightness kept: the Questing cape's colours. */
private fun teal(c: Int) = (31 shl 10) or (maxOf((c shr 7) and 7, 3) shl 7) or (c and 127)

/** The quest point cape's own recolour (obj 9813's opcode 40), then each colour its model shows in teal. */
private val QP_RECOLOUR get() = mapOf(57280 to 43096, 54183 to 43113, 54503 to 43109, 960 to 43113, 22464 to 43096, 43968 to 43096)
private val QUESTING_CAPE: Map<Int, Int> get() = QP_RECOLOUR.mapValues { teal(it.value) } +
    listOf(43096, 43113, 43109, 43336, 43809, 36292, 36300, 37340, 37848, 10471, 10718).associateWith(::teal)
private val QUESTING_HOOD: Map<Int, Int> get() = QP_RECOLOUR.filterKeys { it in setOf(960, 22464, 43968) }.mapValues { teal(it.value) }

private fun questingLook(first: Int, zoom: Int, xan: Int, yan: Int, xoff: Int, yoff: Int, worn: Boolean = true, female: Boolean = true) =
    OsrsLook(first, if (worn) first + 1 else -1, if (!worn) -1 else if (female) first + 2 else first + 1, zoom = zoom, xan = xan, yan = yan, zan = 0, xoff = xoff, yoff = yoff)

val QUESTING_OBJS: List<NewObj> get() {
    val wear = listOf(null, "Wear", null, null, "Drop")
    val wield = listOf(null, "Wield", null, null, "Drop")
    val boots = listOf(emptyMap(), mapOf(3491 to 37945, 3486 to 37933, 3604 to 37925), mapOf(3491 to 7754, 3486 to 7735, 3604 to 7723))
    val tiers = listOf(52800, 52812, 52821).flatMapIndexed { t, m ->
        val top = m + 3
        val trousers = top + 3
        listOf(
            NewObj(16200 + 4 * t, from = 9814, name = "Adventurer's hood (t${t + 1})", options = wear, wearable = true, osrs = questingLook(m, 822, 150, 108, 2, -8).copy(maleHead = 45493 + 2 * t, femaleHead = 45494 + 2 * t)),
            NewObj(16201 + 4 * t, from = 544, name = "Adventurer's top (t${t + 1})", options = wear, wearable = true, osrs = questingLook(top, 1254, 500, 0, 3, -6)),
            NewObj(16202 + 4 * t, from = 1095, name = "Adventurer's trousers (t${t + 1})", options = wear, wearable = true, osrs = questingLook(trousers, 1556, 572, 0, 0, -3)),
            NewObj(16203 + 4 * t, from = 3105, name = "Adventurer's boots (t${t + 1})", options = wear, wearable = true, osrs = questingLook(52809, 757, 152, 160, 1, -5), recolour = boots[t]),
        )
    }
    return tiers + listOf(
        NewObj(16212, from = 1063, name = "Adventurer's vambraces", options = wear, wearable = true,
            osrs = OsrsLook(2656, 176, 353, zoom = 740, xan = 196, yan = 1784, zan = 0, xoff = 7, yoff = -33), recolour = mapOf(43072 to 3484, 8472 to 3484, 8720 to 3484)),
        NewObj(16213, from = 9813, name = "Adventurer's cape", options = wear, wearable = true, osrs = questingLook(52830, 1884, 391, 963, 3, 6),
            recolour = mapOf(7700 to 33203, 11200 to 28, 926 to 33203)),
        NewObj(16214, from = 1419, name = "Giant stopwatch", options = wield, wearable = true, osrs = questingLook(52833, 1677, 378, 54, 2, 0, female = false)),
        NewObj(16215, from = 9721, name = "Speedy teleport scroll", options = listOf("Read", null, null, null, "Drop"), osrs = questingLook(52835, 1020, 349, 980, 0, 3, worn = false)),
        NewObj(16216, from = 9813, name = "Questing cape", options = wear, wearable = true, recolour = QUESTING_CAPE),
        NewObj(16217, from = 9814, name = "Questing hood", options = wear, wearable = true, recolour = QUESTING_HOOD),
        NewObj(16218, from = 4566, name = "Bronze speedrun trophy", options = wield, wearable = true, osrs = questingLook(52837, 1050, 168, 279, 0, 0)),
        NewObj(16219, from = 4566, name = "Silver speedrun trophy", options = wield, wearable = true, osrs = questingLook(52840, 1360, 69, 186, 0, 0)),
        NewObj(16220, from = 4566, name = "Gold speedrun trophy", options = wield, wearable = true, osrs = questingLook(52843, 1600, 69, 120, 0, 0, female = false)),
        NewObj(16221, from = 4566, name = "Platinum speedrun trophy", options = wield, wearable = true, osrs = questingLook(52845, 1616, 96, 162, 0, 0, female = false)),
        NewObj(16222, from = 4566, name = "Diamond speedrun trophy", options = wield, wearable = true, osrs = questingLook(52847, 1616, 96, 162, 0, 0, female = false)),
    )
}

/**
 * OSRS's dragon bolts (content.item.DragonBolts mirrors the ids): the unfinished bolts (OSRS's obj 21930), the bolts
 * (21905), and each gem's tipped bolts (21955-21973) and enchanted ones (21932-21950), at 16020-16041 in that order. As
 * OSRS's, they are 530's own bolt models (the unfinished, plain and tipped runite bolts' 16867, 16862 and 16856) with
 * OSRS's recolours; each has its four stack looks (2-5) at 16042-16129, four a bolt in the same order, made from the
 * runite bolts' own. Values are this world's: the bolts at the runite bolts' times OSRS's 425/300, the unfinished at
 * OSRS's 141/425 of that, a tipped or enchanted one at the bolts' plus what its tip adds to this world's gem bolts.
 * Getters, as NEW_OBJS above reads them first.
 */
private val DRAGON get() = mapOf(17971 to 1825, 5537 to 1825, 5532 to 670, 5656 to 1692, 5652 to 1814)
private fun dragonTipped(gem: Int, enchanted: Boolean) = if (enchanted) mapOf(5537 to 689, 5532 to 1833, 5652 to 681, 5656 to 557, 10465 to gem)
    else mapOf(5537 to 1825, 5532 to 1820, 5652 to 1692, 5656 to 1566, 10465 to gem)
/** Each gem: its name, the tip's OSRS colour, and the tipped and enchanted values. */
private val DRAGON_GEMS get() = listOf(
    Triple("Opal", 10465, 790 to 798), Triple("Jade", 17988, 799 to 800), Triple("Pearl", 41191, 805 to 816),
    Triple("Topaz", 63411, 791 to 793), Triple("Sapphire", 42964, 794 to 808), Triple("Emerald", 21460, 866 to 895),
    Triple("Ruby", 931, 901 to 936), Triple("Diamond", 127, 1026 to 1156), Triple("Dragonstone", 50752, 4814 to 4814),
    Triple("Onyx", 12, 8874 to 9084),
)
val DRAGON_BOLT_OBJS: List<NewObj> get() {
    val wield = listOf(null, "Wield", null, null, "Drop")
    // name, options, the 530 bolt it looks like and that bolt's stack looks, recolour, value
    data class Bolt(val name: String, val options: List<String?>, val from: Int, val stacks: List<Int>, val recolour: Map<Int, Int>, val value: Int)
    val tippedStacks = listOf(9367, 9368, 9369, 9370) // 530's dragonstone bolts'
    val bolts = listOf(
        Bolt("Dragon bolts (unf)", listOf(null, null, null, null, "Drop"), 9381, listOf(9407, 9408, 9409, 9410), DRAGON, 262),
        Bolt("Dragon bolts", wield, 9144, listOf(9166, 9167, 9168, 9169), DRAGON, 789),
    ) + DRAGON_GEMS.map { (gem, colour, v) -> Bolt("$gem dragon bolts", wield, 9341, tippedStacks, dragonTipped(colour, false), v.first) } +
        DRAGON_GEMS.map { (gem, colour, v) -> Bolt("$gem dragon bolts (e)", wield, 9341, tippedStacks, dragonTipped(colour, true), v.second) }
    return bolts.flatMapIndexed { i, b ->
        val stacks = (0 until 4).map { 16042 + 4 * i + it }
        listOf(NewObj(16020 + i, from = b.from, name = b.name, options = b.options, recolour = b.recolour, value = b.value, stockMarket = true, stack = stacks)) +
            stacks.mapIndexed { k, id -> NewObj(id, from = b.stacks[k], name = b.name, options = listOf(null, null, null, null, null), recolour = b.recolour) }
    }
}

/**
 * The Skilling master's cape's options while the satchel is set in it (content.skill.Satchel), worn and in the backpack;
 * param 9508 is the bit of varp 3428 the academy client waits for before it lists any of them (rt4.AcademyItemOps).
 */
private val SATCHEL_CAPE_PARAMS: Map<Int, Any> get() = worn("Check", "Get new task", "Remove satchel") + more("Check", "Get new task", "Remove satchel") + mapOf(9508 to 4)

/**
 * A change to the inventory options of some objs (items), by slot (0-4; 1 is Wear on equipment, 4 Drop): [options]
 * maps a slot to its new text, or to null to empty it. Slots not named keep what they had. [params] are set
 * (opcode 249), the obj's other params kept, and one mapped to null is removed: the academy client lists [worn] and [more]
 * params as right-click options. [stockMarket] flags the obj for the Grand Exchange search (opcode 65).
 * [femaleShift] moves the woman's worn models (opcode 126: x, y down, z).
 */
data class ObjEdit(val ids: List<Int>, val options: Map<Int, String?> = emptyMap(), val params: Map<Int, Any?> = emptyMap(), val name: String? = null,
    val stockMarket: Boolean = false, val femaleShift: Triple<Int, Int, Int>? = null)

private val KINSHIP_WORN = arrayOf("Open party interface", "Teleport to Daemonheim", "Customise", "Quick-switch")

/** Edits to objs the 575 and 601 ports add, applied as the port writes them: the full slayer helmets (Strykewyrms601) take the slayer helmets' options below. */
val PORTED_OBJ_EDITS get() = listOf(
    ObjEdit(listOf(16552, 16553), mapOf(2 to "Check"), NO_OPS + worn("Check", "Get new task", "Task master") + more("Get new task", MASTER_TELEPORT, "Remove gem")),
    ObjEdit(listOf(16554), params = NO_OPS + worn("Check", "Get new task", "Task master") + more("Check", "Get new task", MASTER_TELEPORT, "Remove gem")),
    // 601's ring of kinship takes 634's Customise for 601's Open journal (KinshipClasses); worn, the ring and its class
    // rings list 634's worn options, each run by its backpack listener (KinshipListeners)
    ObjEdit(listOf(17107), mapOf(3 to "Customise"), worn(*KINSHIP_WORN)),
    ObjEdit((20316..20327).toList(), params = worn(*KINSHIP_WORN)),
)

/** The clue scroll objs of each level, as the server's clues have them (content.clue; tests.TreasureTrailTest keeps the two alike). */
val EASY_CLUES = listOf(2679, 2680, 2682, 2684, 2685, 2689, 2690, 2691, 2695, 2696, 2697, 2698, 2702, 2703, 2707, 2708, 2709, 2711, 2716, 2719, 2722,
    2725, 2729, 2731, 2733, 2735, 2737, 2745, 2785, 2786, 2788, 2790, 2792, 2847, 3528, 3530, 3532, 3575, 3577, 3590, 3592, 3594, 3598, 3599, 3602,
    3610, 3617, 3618, 7236, 7238, 7241, 7258, 7260, 7262, 7264, 7266, 7268, 7270, 7272, 7274, 7276, 7278, 7280, 7282, 7284, 7286, 7288, 7290, 7292,
    7294, 7296, 7298, 7307, 7309)
val MEDIUM_CLUES = listOf(2677, 2678, 2686, 2687, 2688, 2692, 2693, 2694, 2699, 2700, 2704, 2705, 2712, 2723, 2727, 2739, 2743, 2747, 2776, 2778,
    2780, 2793, 2794, 2796, 2801, 2803, 2805, 2807, 2809, 2811, 2813, 2815, 2817, 2819, 2821, 2823, 2825, 2827, 2829, 2831, 2833, 2837, 2839, 2841,
    2849, 2851, 2853, 2855, 2857, 2858, 3490, 3491, 3492, 3493, 3494, 3495, 3496, 3497, 3499, 3500, 3542, 3546, 3550, 3552, 3554, 3560, 3562, 3564,
    3566, 3570, 3574, 3580, 3584, 3588, 3596, 3601, 3604, 3605, 3607, 3609, 7300, 7303, 7304, 7311, 7313, 7315, 7317, 10180, 10182, 10184, 13050,
    13051, 13053, 13055, 13056, 13058, 13060, 13061, 13063, 13065, 13067, 13068, 13070, 13071, 13072, 13074, 13075, 13076, 13078, 13079)
val HARD_CLUES = listOf(2683, 2701, 2706, 2710, 2713, 2741, 2773, 2774, 2782, 2783, 2797, 2799, 2835, 2843, 2845, 2856, 3498, 3501, 3502, 3503, 3504,
    3505, 3506, 3507, 3508, 3509, 3510, 3512, 3513, 3514, 3515, 3516, 3518, 3520, 3522, 3524, 3525, 3536, 3538, 3540, 3544, 3548, 3556, 3558, 3568,
    3572, 3573, 3579, 3582, 3586, 3611, 3612, 3613, 3616, 7243, 7245, 7247, 7248, 7250, 7251, 7253, 7255, 10188, 10190, 10192, 10194, 10196, 10198,
    10200, 10202, 10204, 10206, 10208, 10210, 10212, 10214, 10216, 13036, 13038, 13040, 13041, 13042, 13044, 13046, 13048, 13049)

/** Treasure Trails by OSRS's names, which say the level, and its Check steps on the scrolls. */
private val CLUE_EDITS get() = listOf("easy" to EASY_CLUES, "medium" to MEDIUM_CLUES, "hard" to HARD_CLUES).map { (level, ids) ->
    ObjEdit(ids, mapOf(1 to "Check steps"), name = "Clue scroll ($level)")
} + listOf(
    ObjEdit(listOf(2714), name = "Reward casket (easy)"),
    ObjEdit(listOf(2717), name = "Reward casket (medium)"),
    ObjEdit(listOf(2720), name = "Reward casket (hard)"),
    ObjEdit(listOf(2842, 2844, 2846, 2850, 2852, 2854, 7275, 7277, 7279, 7281, 7283, 7285), name = "Challenge scroll (medium)"),
    ObjEdit(listOf(7269, 7271, 7273), name = "Challenge scroll (hard)"),
    ObjEdit(listOf(2800, 3565, 3571), name = "Puzzle box (hard)"),
    ObjEdit(listOf(2832, 2834, 2836, 2838, 2840, 3606, 3608, 7297, 7299, 7302, 13073), name = "Key (medium)"), // the key clues' keys
)

val OBJ_EDITS = listOf(
    ObjEdit(listOf(9813), mapOf(2 to "Teleport")), // Quest point cape: Legends' Guild (OSRS's hood has none)
    ObjEdit(listOf(1694, 1696, 1698, 1700), mapOf(2 to "Bind")), // the gem amulets bind in Daemonheim, as 601's (b) copies of them say (dungeoneering Binds)
    // Logs: Light first, always, as OSRS's (FiremakingListener's logs less jogre bones, whose first is Bury; ToolbeltTest mirrors them)
    ObjEdit(listOf(1511, 1521, 1513, 1515, 1517, 1519, 2862, 3438, 3440, 3442, 3444, 3446, 3448, 6211, 6213, 6332, 6333, 7404, 7405, 7406, 8934, 9067, 10328, 10329, 10808, 10810, 10812, 11035, 12581, 12583), mapOf(0 to "Light")),
    // 530's dragonstone-tipped runite bolts and their tips by OSRS's names, which leave "Dragon bolts" to OSRS's dragon bolts (DRAGON_BOLT_OBJS)
    ObjEdit(listOf(9341), name = "Dragonstone bolts"),
    ObjEdit(listOf(9244), name = "Dragonstone bolts (e)"),
    ObjEdit(listOf(9193), name = "Dragonstone bolt tips"),
    // items the server lists on the Grand Exchange (a guide and a buy limit) that 530's cache left out of its search:
    // the firelighters, the heraldic and trimmed adamant, the soul tiara and others (tests.MarketAuditTest)
    ObjEdit(listOf(740, 5551, 7329, 7330, 7331, 8936, 8938, 10326, 10327, 10496, 10666, 10669, 10672, 10675, 10678, 10697, 10698,
        10709, 10710, 10711, 10712, 10713), stockMarket = true),
    // held out of the woman's hand in 530's cache, put in it by Jagex later: the empty Pharaoh's sceptre (as the charged ones; by
    // November 2011), the rune javelin(p++) (6 mistyped 66; as every other javelin) and Morrigan's corrupt javelins (by December 2010)
    ObjEdit(listOf(9050), femaleShift = WOMAN_WEAPON),
    ObjEdit(listOf(5653), femaleShift = Triple(3, -19, 6)),
    ObjEdit(listOf(13953, 13954, 13955, 13956), femaleShift = Triple(3, -22, 6)),
) + CLUE_EDITS

/** Children of one sub-menu: the academy client groups options named "group>child" under "group" (rt4.AcademySubmenu). */
fun submenu(group: String, vararg children: String) = children.map { "$group>$it" }.toTypedArray()

/** The ring of slaying's places (content.item.JewelleryOptions), in a Teleport sub-menu in the backpack. */
fun slayingTeleports() = submenu("Teleport", *SLAYING_PLACES)

/** The ring of slaying's places, each its own worn option as OSRS's worn jewellery's. */
val SLAYING_PLACES get() = arrayOf("Sumona", "Slayer Tower", "Fremennik Dungeon", "Tarn's Lair") // a getter: NEW_OBJS above reads it first

/**
 * Every slayer helmet's and helmet hood's teleport to the master who gave the current task (content.skill.slayer.SuperiorItems.helmetTeleport),
 * for everyone; an eternal gem set in it takes the cooldown away.
 */
const val MASTER_TELEPORT = "Teleport>Task master"

/** A ringed helmet's or hood's teleports: the ring's, Sumona's slot Task master. */
fun helmetTeleports() = arrayOf(MASTER_TELEPORT, *slayingTeleports().drop(1).toTypedArray())

/** The same worn: each place its own option, no sub-menu. */
fun wornHelmetTeleports() = helmetTeleports().map { it.substringAfter('>') }.toTypedArray()

/** OSRS's worn options (params 451-458, its OC_ITEM_OP1..8, then 9460-9475): the academy client lists them on the equipment tab (rt4.AcademyItemOps). */
fun worn(vararg options: String) = options.withIndex().associate { (i, o) -> (if (i < 8) 451 + i else if (i < 24) 9460 + i - 8 else 9492 + i - 24) to o as Any }

/** The academy's options past an obj's five in the backpack (params 9451-9458, then 9476-9491). */
fun more(vararg options: String) = options.withIndex().associate { (i, o) -> (if (i < 8) 9451 + i else if (i < 24) 9476 + i - 8 else 9500 + i - 24) to o as Any }

/** Removes every backpack option of the academy's (params 9451-9458). */
private fun noMore() = (9451..9458).associateWith { null }

/**
 * The worn option, one of the obj's [worn], that runs its Operate handler (param 449, content.item.ItemOps): the academy client
 * lists no item's Operate (rt4.AcademyItemOps), so an obj that does something worn names it, as OSRS's worn options do.
 */
private fun operate(option: String): Map<Int, Any> = mapOf(449 to option)

/** Worn [options], [operateAs] the one of them that runs the obj's Operate handler (none where each has its own listener). */
private fun wornOps(ids: List<Int>, vararg options: String, operateAs: String? = null) =
    ObjEdit(ids, params = worn(*options) + (operateAs?.let(::operate) ?: emptyMap()))

/**
 * Charged jewellery's teleports (content.item.JewelleryOptions): worn as OSRS's worn options; in the backpack only Rub's
 * dialogue, Rub moved up from slot 3 to read Wear, Rub, Use, as OSRS's; worn, no Operate.
 */
private fun teleports(ids: List<Int>, vararg places: String) = ObjEdit(ids, mapOf(2 to "Rub", 3 to null), worn(*places) + noMore())

private fun charges(first: Int, n: Int, step: Int = 2) = List(n) { first + it * step }

/**
 * A skillcape's options, on the cape and its trimmed version (content.skill.skillcapes.SkillcapeFunctions.options and wornMenu),
 * as the Max cape's: the same worn and in the backpack, Boost first worn, none in the obj's own slots, no Operate.
 */
private fun skillcape(id: Int, vararg options: String, boost: Boolean = true) = ObjEdit(listOf(id, id + 1), mapOf(2 to null, 3 to null),
    NO_OPS + worn(*((if (boost) listOf("Boost") else emptyList()) + options).toTypedArray()) + more(*options))

/** Every option param, worn and in the backpack, removed: an edit that lists fewer options than before leaves none of the old behind. */
private val NO_OPS: Map<Int, Any?> get() = Array(32) { "" }.let { (worn(*it) + more(*it)).mapValues { null } }

/** Mirrors content.item.JewelleryOptions, content.skill.slayer.SlayerItems and content.skill.skillcapes (MaxCape, SkillcapeFunctions); ItemOptionsTest fails if they drift apart. */
val ITEM_OPTION_EDITS = listOf(
    teleports(charges(1712, 4, -2), "Edgeville", "Karamja", "Draynor Village", "Al Kharid"),           // glory (4)-(1)
    teleports(charges(10354, 4), "Edgeville", "Karamja", "Draynor Village", "Al Kharid"),              // glory (t4)-(t1)
    teleports(charges(2552, 8), "Duel Arena", "Castle Wars", "Fist of Guthix"),                        // ring of duelling (8)-(1)
    teleports(charges(3853, 8), "Burthorpe", "Barbarian Outpost", "Corporeal Beast", "Clan Wars", "Wilderness Volcano", "Stealing Creation"), // games necklace
    teleports(charges(11118, 4), "Warriors' Guild", "Champions' Guild", "Monastery", "Ranging Guild"),  // combat bracelet (4)-(1)
    teleports(charges(11105, 4), "Fishing Guild", "Mining Guild", "Crafting Guild", "Cooking Guild"),  // skills necklace (4)-(1)
    teleports(charges(11194, 5, -1), "Digsite"),                                                       // digsite pendant (5)-(1)
    // ring of slaying (8)-(1): Check as OSRS's worn, then its teleports; in the backpack OSRS's Wear, Rub, Teleport, Check
    // (Rub moved up from slot 3)
    ObjEdit(charges(13281, 8, 1), mapOf(2 to "Rub", 3 to null), worn("Check", "Get new task", *SLAYING_PLACES) + more(*slayingTeleports(), "Check", "Get new task")),
    // the enchanted gem: OSRS's Activate and Check (no slayer partner or log here), and the academy's Get new task
    ObjEdit(listOf(4155), mapOf(1 to "Check", 2 to "Get new task")),
    // the slayer helmets: OSRS's Check, and Get new task; worn, both as OSRS's worn options. The charged helmet keeps
    // 530's Commune and Uncharge in its slots (the world handles neither yet), so both of ours go under them. Each has
    // Task master (worn; Teleport > Task master in the backpack), and Remove gem, listed only while an eternal gem is set (content.skill.slayer.SuperiorItems).
    ObjEdit(listOf(13263, 14636), mapOf(2 to "Check"), NO_OPS + worn("Check", "Get new task", "Task master") + more("Get new task", MASTER_TELEPORT, "Remove gem")),
    ObjEdit(listOf(14637), params = NO_OPS + worn("Check", "Get new task", "Task master") + more("Check", "Get new task", MASTER_TELEPORT, "Remove gem")),
    // the skillcapes: two or more teleports in a Teleport sub-menu, one its own option named for the place, each feature its own option; the hoods take a slayer helmet (below)
    skillcape(9747, "Cyclopes", "Effect"),                                                         // Attack
    skillcape(9750, "Warriors' Guild", "Effect"),                                                  // Strength
    skillcape(9753, "Ring of Life", "Search", "Effect"),                                           // Defence: the effect on/off, an anti-dragon shield
    skillcape(9768, "Effect"),                                                                     // Hitpoints
    skillcape(9756, "Grapple", "Effect"),                                                          // Ranged: mithril grapple and crossbow
    skillcape(9759, "Restore", "Effect"),                                                          // Prayer: once a day
    skillcape(9762, "Spellbook", "Check", *submenu("Teleport", "Mage Training Arena", "Wizards' Tower")), // Magic
    skillcape(9801, "Cooking Guild"),                                                    // Cooking
    skillcape(9807, "Effect"),                                                                     // Woodcutting
    skillcape(9783, "Seers' Village"),                                                   // Fletching: keeps a feather, tip or bowstring 10% of the time
    skillcape(9798, *submenu("Teleport", "Fishing Guild", "Otto's Grotto"), "Effect"),             // Fishing
    skillcape(9804, "Effect"),                                                                     // Firemaking
    skillcape(9780, "Crafting Guild"),                                                   // Crafting
    skillcape(9795, "Effect"),                                                                     // Smithing
    skillcape(9792, "Mining Guild", "Effect"),                                                     // Mining
    skillcape(9774, "Effect"),                                                                     // Herblore: keeps the secondary 10% of the time
    skillcape(9771, *submenu("Teleport", "Gnome Course", "Brimhaven Arena"), "Effect", boost = false), // Agility: no Boost, as OSRS's
    skillcape(9777, *submenu("Teleport", "Ardougne Market", "Rogues' Den")),             // Thieving
    skillcape(9786, "Check", "Get new task", *slayingTeleports(), "Effect"),                       // Slayer: the gem's and ring of slaying's
    skillcape(9810, "Catherby patches"),                                                 // Farming
    skillcape(9765, *submenu("Teleport", "Mage of Zamorak", "Wizards' Tower")),          // Runecraft
    skillcape(9948, "Carnivorous chinchompas"),                                          // Hunter
    skillcape(9789, *submenu("Teleport", "Home", "Rimmington", "Taverley", "Pollnivneach", "Rellekka", "Brimhaven", "Yanille")), // Construction
    skillcape(12169, *submenu("Scrolls", "Fill", "Check"), "Renew", "Effect"),                     // Summoning: scroll store; Renew once a day
    ObjEdit(listOf(9813), params = worn("Teleport")), // Quest point cape: Legends' Guild, worn as OSRS's
    // every other worn obj with an Operate handler (ItemOptionsTest.OPERATED mirrors these): what it does, named
    wornOps(listOf(11283), "Activate", "Inspect", operateAs = "Activate"),                 // dragonfire shield: its fire breath, then its charges
    wornOps(listOf(11284), "Inspect"),                                                     // dragonfire shield, uncharged
    wornOps(listOf(10498, 10499), "Toggle", operateAs = "Toggle"),                         // Ava's attractor and accumulator: collecting on or off
    wornOps(listOf(13615, 13616, 13620, 13621, 13625, 13626), "Goggles", operateAs = "Goggles"), // runecrafter hats: goggles up or down
    wornOps(listOf(9044, 9046, 9048), "Teleport"),                                         // Pharaoh's sceptre, charged
    wornOps(listOf(14652), "Teleport", operateAs = "Teleport"),                            // ring of the star sprite: to the star
    wornOps(listOf(11074), "Check", operateAs = "Check"),                                  // bracelet of clay: its uses left
    wornOps(listOf(2568), "Check", operateAs = "Check"),                                   // ring of forging: its charges left
    wornOps(listOf(12645), "Emote", operateAs = "Emote"),                                  // chocatrice cape
    wornOps(listOf(10507), "Emote", operateAs = "Emote"),                                  // reindeer hat: its glowing nose
    wornOps(listOf(12844), "Fly"),                                                         // toy kite
    wornOps(listOf(4566), "Dance"),                                                        // rubber chicken
    wornOps(listOf(2963), "Cast Bloom"),                                                   // silver sickle (b)
    wornOps(listOf(14577, 14578, 14579), "Prayer-restore", "Emote", operateAs = "Emote"),  // Falador shields 1-3
    wornOps(listOf(14654, 14655, 14656), "Recolour", operateAs = "Recolour"),              // Staff of the Raven
    wornOps(listOf(13562), "Cabbage-port"),                                                // explorer's ring 3
    wornOps(listOf(11014), "Summon"),                                                      // beacon ring (What Lies Below)
    wornOps(listOf(14572, 14573), "Charge lyre", operateAs = "Charge lyre"),               // Fremennik sea boots 2 and 3 (content.diary.FremennikBoots)
    wornOps(listOf(11140), "Gem mine", operateAs = "Gem mine"),                            // Karamja gloves 3 (content.diary.KaramjaGloves)
    // every skillcape's hood (cape + 2, one for the cape and its trimmed one): the Max hood's slayer helmet options, its look kept (content.skill.skillcapes.MaxHood.HOODS)
    ObjEdit(listOf(9747, 9750, 9753, 9768, 9756, 9759, 9762, 9801, 9807, 9783, 9798, 9804, 9780, 9795, 9792, 9774, 9771, 9777, 9786, 9810, 9765, 9948, 9789, 12169).map { it + 2 },
        params = NO_OPS + MAX_HOOD_PARAMS),
)

/**
 * A tool's work as its material's left-click once the tool is on the toolbelt (content.item.ToolbeltListeners, whose
 * id lists these mirror; ToolbeltTest fails if they drift apart): the option in the academy's backpack params, and param
 * 9459 the toolbelt's varp bit the academy client waits for before it lists the option (rt4.AcademyItemOps).
 */
private fun toolOp(option: String, bit: Int, vararg ids: Int) = ObjEdit(ids.toList(), params = more(option) + mapOf(9459 to bit as Any))

val TOOL_OPS = listOf(
    toolOp("Craft", 0, 1741, 1743, 1745, 2505, 2507, 2509, 6289, 10820),           // leathers, snakeskin and cured yak-hide: the needle
    toolOp("Fletch", 1, 1511, 1521, 1519, 1517, 1515, 1513, 6333, 6332, 2862),    // logs: the knife
    toolOp("Cut", 1, 2114, 1963, 2102, 2120, 2108, 5982, 5980, 11328, 11330, 11332, 12134, 771, 7572, 2309, 2886, 3692), // fruit, leaping fish, quest items: the knife
    toolOp("Cut", 2, 1625, 1627, 1629, 1623, 1621, 1619, 1617, 1631, 6571),       // uncut gems: the chisel
    toolOp("Fletch", 2, 1609, 1611, 411, 413, 1613, 1607, 1605, 1603, 1601, 1615, 6573, 2859), // cut gems and pearls (bolt tips), wolf bones (arrowtips): the chisel
    toolOp("Craft", 2, 3211, 3345, 3347, 3349, 3351, 3353, 3355, 3357, 3359, 3361, 4703, 604), // limestone, snail shells, quest stone and bone: the chisel
    toolOp("Split", 2, 6981, 6983),                                               // granite: the chisel
    toolOp("Grind", 3, 237, 10109, 5075, 9735, 4698, 592, 3146, 313, 401, 530, 973, 11156, 1550, 243, 319, 1973, 249, 10844, 10845, 10846, 10847, 3209, 3213, 7573, 341, 7516, 7518, 9079, 4620, 3363), // the pestle and mortar
    toolOp("Blow", 4, 1775),                                                      // molten glass: the glassblowing pipe
    toolOp("Break", 5, 5974),                                                     // coconut: the hammer
    toolOp("Hammer", 5, 10488),                                                   // Animal Magnetism's selected iron: the hammer
    toolOp("Light", 6, 36, 38, 596, 4529, 4532, 4522, 4537, 4548, 4701, 9064, 7051, 3713), // candles, torch, lanterns, the Fremennik Trials' strange object: the tinderbox
)

/**
 * OSRS's POH furniture on the house's existing spaces (content.skill.construction, ids mirrored there), each on the marble cape rack's
 * plain definition, OSRS's models and options:
 *  - the jewellery boxes (OSRS's locs 37492, 37501, 37520) on the achievement gallery's jewellery box space (content.skill.construction.JewelleryBox);
 *  - the servant's money bag (OSRS's 28859), on the bedroom's corner (clock) space (content.skill.construction.Moneybag);
 *  - the cape hanger (OSRS's 29166) on the achievement gallery's display space, 2 by 2 as OSRS's, and the capes mounted
 *    on it (OSRS's 26714-29225 and 31979-31981 kin): the Max cape and Fire max cape in each of the academy's colours (their
 *    objs' recolours on OSRS's mounted models), the quest point cape and each skillcape, untrimmed then trimmed
 *    (content.skill.construction.CapeHanger).
 */
private val MOUNTED_OPTIONS = listOf("Admire", null, null, "Take", null)
private fun mounted(id: Int, name: String, model: Int, recolour: Map<Int, Int> = emptyMap()) =
    NewLoc(id, from = 18770, name = name, options = MOUNTED_OPTIONS, models = listOf(model), size = 2, recolour = recolour, light = 20 to 5)

val POH_LOCS = listOf(
    NewLoc(42040, from = 18770, name = "Basic Jewellery Box", options = listOf(null, "Teleport Menu", null, "Upgrade", "Remove"), models = listOf(45880)),
    NewLoc(42041, from = 18770, name = "Fancy Jewellery Box", options = listOf(null, "Teleport Menu", null, "Upgrade", "Remove"), models = listOf(45881)),
    NewLoc(42042, from = 18770, name = "Ornate Jewellery Box", options = listOf(null, "Teleport Menu", null, null, "Remove"), models = listOf(45882)),
    NewLoc(42043, from = 18770, name = "Servant's money bag", options = listOf("Use", null, null, null, "Remove"), models = listOf(45884)),
    NewLoc(42044, from = 18770, name = "Cape hanger", options = listOf(null, null, null, null, "Remove"), models = listOf(45883), size = 2),
    *MAX_COLOURS.keys.mapIndexed { i, colour -> mounted(42045 + i, "Mounted Max Cape", 45885, MAX_COLOURS.getValue(colour)) }.toTypedArray(),
    *MAX_COLOURS.keys.mapIndexed { i, colour -> mounted(42050 + i, "Mounted Fire Max Cape", 45886, fireColour(colour)) }.toTypedArray(),
    mounted(42055, "Mounted Quest Point Cape", 45887, mapOf(57280 to 43096, 54183 to 43113, 54503 to 43109, 960 to 43113, 22464 to 43096, 43968 to 43096)),
    *MOUNTED_SKILLCAPES.flatMapIndexed { i, cape -> listOf(
        mounted(42056 + 2 * i, "Mounted ${cape.name} Cape", 45888 + i, cape.recolour),
        mounted(42057 + 2 * i, "Mounted ${cape.name} Cape (t)", 45888 + i, cape.trimmed)) }.toTypedArray(),
    // the dark tile under a hall's stairs down to the dungeon, in place of the rug's middle (content.skill.construction.StairRug): a floor
    // decoration (shape 22) on the rug centre's definition, with no options
    NewLoc(44150, from = 13590, name = "null", options = listOf(null, null, null, null, null), models = listOf(50400), shape = 22),
)

/**
 * A comparison of an IF1 (530's own) interface component's CS1 condition set to [operand]: comparison [index] of
 * [iface]:[component]. The client draws the component "active" while every comparison holds; 530's lectern (400)
 * draws a tablet greyed, its lectern too low, that way.
 */
data class IfCompare(val iface: Int, val component: Int, val index: Int, val operand: Int)

val IF_COMPARES = listOf(
    IfCompare(400, 5, 0, 1), // Camelot teleport: greyed below the eagle lectern (varp 261 < 1), as OSRS's; 530's greyed it below the teak eagle
)

/**
 * Rows added to the skill guides (Script.kt): the Fletching guide's (clientscript 980) bolts (sub-menu 2) get OSRS's
 * dragon bolts and each gem's tipped dragon bolts at 84 (DRAGON_BOLT_OBJS, content.item.DragonBolts), after onyx at 73,
 * named as the guide names the tipped bolts before them. The tier-90 gear (content.item.tier90) goes where 530's guides
 * list the other members' weapons and armour, worded as the rows before it: the drygores and their off-hands in the
 * Attack guide's (982) other weapons (sub-menu 10), after Zuriel's staff at 78; the malevolent armour and the three
 * kiteshields in the Defence guide's (978) other armour (11), after Vesta's plateskirt at 78; the armour's smithing
 * (91, 92, 93: Tier90's recipes) in the Smithing guide's (1022) dragon and spirit-shield work (10), round the dragon
 * platebody's repair at 92. The Strength guide gets none: 2013's lists only weapons that ask for Strength, and they ask
 * for Attack.
 *
 * 2010's content gets 601's own rows (its scripts 998, 1018, 1002, 1016 and 988, worded as there): cavefish and rocktail
 * in Fishing's catches (1) and Cooking's fish (0); the extremes and super prayer, with OSRS's overload and anti-venoms
 * worded alike, in Herblore's potions (0), each with its ingredients under it; the Living Rock Caverns in Mining's ores
 * (0: 530's guide has no "other" sub-menu, where 601 puts them) and the dragon pickaxe in its pickaxes (1); the
 * strykewyrms in Slayer's monsters (1), their icons 601's (Strykewyrms601.kt), and the focus sight, hexcrest and full
 * slayer helmet in its equipment (0). OSRS's Zulrah items go beside their kind: the serpentine helm in Crafting's
 * armour (1), the toxic trident by its battlestaves (6), the toxic blowpipe in Fletching's bows (1). OSRS's eternal slayer ring goes in Crafting's
 * jewellery (5) after the ring of slaying, both at 75. The implings caught bare-handed go in Hunter's (3). The test
 * (tests.SkillGuideTest) holds every added item a skill's table makes or catches to its guide.
 */
val GUIDE_ROWS: List<GuideRow> get() = listOf(GuideRow(980, 2, 84, 16021, "Dragon bolt", "dragon bolts")) +
    DRAGON_GEMS.mapIndexed { i, (gem) -> (if (gem == "Topaz") "Red topaz" else gem).let { GuideRow(980, 2, 84, 16022 + i, "$it-tipped dragon bolt", "${it.lowercase()}-tipped dragon bolts") } } +
    TIER90_ATTACK.map { (id, name) -> GuideRow(982, 10, 90, id, "Members: $name", name) } +
    TIER90_DEFENCE.map { (id, name) -> GuideRow(978, 11, 90, id, "Members: $name", name) } +
    TIER90_SMITHING.map { (level, id, name, made) -> GuideRow(1022, 10, level, id, name, made, lead = "Members can now make ", tail = " from malevolent energy and reinforcing plates.") } +
    listOf(
        GuideRow(DG_GUIDE_ROWS, 2, 120, 17423, "Bind five items", "five items"),
        GuideRow(DG_GUIDE_ROWS, 0, 95, 17107, "Hard mode", "hard mode", lead = "You can now lead a party into ", tail = " at complexity 6, once you have done the Elite Daemonheim Tasks."), // 2013's (HardMode.kt), the ring of kinship // 2013's fifth bind (Rs601.kt's DG_GUIDE_BIND_LEVELS), a primal platebody (b)
        GuideRow(998, 1, 85, 16525, "Members: Cavefish - Cave bait fishing", "cavefish", lead = "Members can now catch ", tail = " with a fishing rod."),
        GuideRow(998, 1, 90, 16528, "Members: Rocktail - Living minerals cave bait fishing", "rocktails", lead = "Members can now catch ", tail = " with a fishing rod."),
        GuideRow(1018, 0, 88, 16526, "Members: Cavefish", "cavefish", lead = "Members can now cook ", tail = "."),
        GuideRow(1018, 0, 93, 16529, "Members: Rocktail", "rocktails", lead = "Members can now cook ", tail = "."),
    ) + listOf(
        Triple(87, 15711, "Anti-venom") to "Antidote++ & Zulrah's scales",
        Triple(88, 16501, "Extreme attack") to "Super attack potion & avantoe",
        Triple(89, 16505, "Extreme strength") to "Super strength potion & dwarf weed",
        Triple(90, 16509, "Extreme defence") to "Super defence potion & lantadyme",
        Triple(91, 16513, "Extreme magic") to "Magic potion & ground mud runes",
        Triple(92, 16517, "Extreme ranging") to "Ranging potion & 5 grenwall spikes",
        Triple(94, 16521, "Super prayer restore") to "Prayer restore potion & wyvern bonemeal",
        Triple(94, 15715, "Anti-venom+") to "Anti-venom & torstol",
        Triple(96, 14714, "Overload") to "Torstol potion (unf), super attack, super strength, super defence, ranging & magic potions",
    ).map { (row, note) -> GuideRow(1002, 0, row.first, row.second, row.third, (if (row.third.startsWith("Super prayer")) "super prayer" else row.third.lowercase()) + " potions",
        lead = "You can now make ", tail = ".", note = note) } + listOf(
        GuideRow(1016, 0, 73, 16524, "Members: Living minerals - Living rock remains", "living rock remains", lead = "Members now have the Mining level required to mine ", tail = "."),
        GuideRow(1016, 0, 77, 453, "Members: Concentrated coal deposits", "concentrated coal deposits", lead = "Members now have the Mining level required to mine ", tail = "."),
        GuideRow(1016, 0, 80, 444, "Members: Concentrated gold deposits", "concentrated gold deposits", lead = "Members now have the Mining level required to mine ", tail = "."),
        GuideRow(1016, 1, 61, 14680, "Members: Dragon pickaxe", "dragon pickaxes", lead = "Members can now use ", tail = "."),
        GuideRow(988, 1, 73, 16588, "Jungle strykewyrm", "jungle strykewyrms", lead = "You can now slay ", tail = "."),
        GuideRow(988, 1, 77, 16587, "Desert strykewyrm", "desert strykewyrms", lead = "You can now slay ", tail = "."),
        GuideRow(988, 1, 93, 16589, "Ice strykewyrm", "ice strykewyrms", lead = "You can now slay ", tail = "."),
        GuideRow(988, 0, 1, 16551, "Members: Focus sight", "focus sights", lead = "Members can now wear ", tail = ".", note = " (with 20 Ranged and 10 Defence)"),
        GuideRow(988, 0, 1, 16550, "Members: Hexcrest", "hexcrests", lead = "Members can now wear ", tail = ".", note = " (with 20 Magic and 10 Defence)"),
        GuideRow(988, 0, 1, 16552, "Members: Full Slayer helmet", "full slayer helmets", lead = "Members can now wear ",
            tail = " (after Smoking Kills and with level 10 Defence).", note = " (after Smoking Kills, with 10 Defence)"), // our helmet asks what the slayer helmet does
        GuideRow(1000, 1, 52, 15708, "Members: Serpentine helm", "serpentine helms", lead = "Members can now make ", tail = " from a serpentine visage."),
        GuideRow(1000, 6, 59, 15706, "Members: Toxic trident", "toxic tridents", lead = "Members can now make ", tail = " from a magic fang and a mystic water staff."),
        GuideRow(980, 1, 78, 15702, "Members: Toxic blowpipe", "toxic blowpipes", lead = "Members can now make ", tail = " from a tanzanite fang."),
        GuideRow(1000, 5, 75, 14709, "Members: Slayer ring (eternal)", "eternal slayer rings", lead = "Members can now make ", tail = " from an eternal gem and a gold bar."),
        GuideRow(1000, 5, 75, 14725, "Members: Gatherer's ring", "gatherer's rings", lead = "Members can now make ", tail = " from a gatherer's gem and a gold bar."),
        GuideRow(1000, 5, 75, 14733, "Members: Gatherer's ring (eternal)", "eternal gatherer's rings", lead = "Members can now make ", tail = " from a harvest gem and a gold bar."),
    ) +
    BARE_HANDED_IMPLINGS.map { (level, jar, name) -> GuideRow(1006, 3, level, jar, "$name impling (bare-handed)", "${name.lowercase()} implings", lead = "You can now catch ", tail = " with your bare hands.") } +
    GuideRow(1006, 3, 86, 13337, "Pirate impling (bare-handed)", "pirate implings", lead = "You can now catch ", tail = " with your bare hands (after Rocking Out).", note = " (after Rocking Out)") +
    POLYPORE_GUIDE_ROWS + C12_GUIDE_ROWS + EARLY_GUIDE_ROWS

/** The implings in the Hunter guide's (1006) butterflies and implings (sub-menu 3) again, 10 levels on: caught with bare hands, as in OSRS (content.skill.hunter.ImplingNode). */
private val BARE_HANDED_IMPLINGS = listOf(Triple(27, 11238, "Baby"), Triple(32, 11240, "Young"), Triple(38, 11242, "Gourmet"), Triple(46, 11244, "Earth"),
    Triple(52, 11246, "Essence"), Triple(60, 11248, "Eclectic"), Triple(68, 11250, "Nature"), Triple(75, 11252, "Magpie"), Triple(84, 11254, "Ninja"), Triple(93, 11256, "Dragon"))

private val TIER90_ATTACK = listOf(16300 to "Drygore rapier", 16301 to "Drygore longsword", 16302 to "Drygore mace",
    16303 to "Off-hand drygore rapier", 16304 to "Off-hand drygore longsword", 16305 to "Off-hand drygore mace")
private val TIER90_DEFENCE = listOf(16309 to "Malevolent helm", 16310 to "Malevolent cuirass", 16311 to "Malevolent greaves",
    16306 to "Malevolent kiteshield", 16307 to "Merciless kiteshield", 16308 to "Vengeful kiteshield")
private data class Smithed(val level: Int, val id: Int, val name: String, val made: String)
private val TIER90_SMITHING = listOf(Smithed(91, 16309, "Malevolent helm", "malevolent helms"), Smithed(92, 16311, "Malevolent greaves", "malevolent greaves"),
    Smithed(93, 16310, "Malevolent cuirass", "malevolent cuirasses"))

/**
 * OSRS's superior garden, achievement gallery and (outdoor) menagerie as POH room templates
 * (content.skill.construction.RoomProperties' SUPERIOR_GARDEN, ACHIEVEMENT_GALLERY and MENAGERIE): the formal
 * garden's chunk (2, 1), the study's (4, 5) and the garden's (0, 1) copied to the free chunks (4, 1), (7, 2) and (5, 0)
 * of every house style's template region, their own spaces in place of the old room's, each where OSRS's template (its
 * chunks (5, 0) and (7, 0)) has it. The superior garden is laid on the garden's grass, and keeps the formal garden's
 * fence and the hedges clear of its pieces (OSRS has none; the north-east corner is its theme space's).
 */
val ROOM_CHUNKS = listOf(
    RoomChunk(listOf(7503, 7759), from = 2 to 1, to = 4 to 1, drop = setOf(15368, 15373, 15374, 15375, 15376), add = listOf(
        ChunkLoc(42230, 6, 0),                  // pool space, south-east
        ChunkLoc(42231, 3, 3, rotation = 2),    // teleport space, the middle
        ChunkLoc(42232, 0, 6),                  // topiary space, north-west
        ChunkLoc(42233, 0, 1, rotation = 3),    // seating, south-west along the west fence, facing in
        ChunkLoc(42233, 1, 0, rotation = 2),    // seating, south-west along the south fence, facing in
    ), clear = setOf(0 to 0, 1 to 0, 2 to 0, 0 to 1, 0 to 2, 6 to 0, 7 to 0, 7 to 1, 0 to 6, 0 to 7, 1 to 7), ground = 0 to 1),
    // OSRS's gallery chunk as it stands (its region 7535, chunk 1, 0): its spaces where OSRS has them, doors north and
    // south only, the west and east sides plain wall for the pieces along them. The amulet space, the nexus room's in
    // OSRS, hangs on the south wall clear of the pieces
    RoomChunk(listOf(7503, 7759), from = 4 to 5, to = 7 to 2, drop = setOf(15420, 15421, 15422, 15423, 15424, 15425), add = listOf(
        ChunkLoc(44100, 0, 0, rotation = 3),    // adventure log space, 2x2, south-west corner
        ChunkLoc(42244, 0, 3, rotation = 0),    // quest list space, on the west wall
        ChunkLoc(42242, 0, 5, rotation = 3),    // boss lair space, 3x3, north-west corner
        ChunkLoc(42241, 6, 1, rotation = 1),    // jewellery box space, by the east wall
        ChunkLoc(42240, 6, 3, rotation = 1),    // altar space, 2x2, on the east wall
        ChunkLoc(42243, 6, 6, rotation = 1),    // display space, 2x2, north-east corner
        ChunkLoc(42245, 6, 0, type = 5, rotation = 3), // amulet space, on the south wall
        ChunkLoc(15314, 3, 7, type = 0, rotation = 1), // the north door, OSRS's
        ChunkLoc(15313, 4, 7, type = 0, rotation = 1),
    ), walls = (2..5).associate { (0 to it) to (0 to 1) } + (2..5).associate { (7 to it) to (7 to 1) }),
    RoomChunk(listOf(7503, 7759), from = 0 to 1, to = 5 to 0, drop = (15361..15367).toSet(), add = listOf(
        ChunkLoc(42249, 4, 4),                  // pet house space
        ChunkLoc(42250, 0, 6),                  // pet feeder space
        ChunkLoc(44000, 7, 1, rotation = 2),    // pet list space
        ChunkLoc(44001, 6, 7),                  // scratching post space
    )),
)

/**
 * The skill hall's rune case space (and so its rune display cases) turned a quarter, the case's length along the west
 * wall rather than out from it: the skill hall's chunk (1, 6) and its upstairs (3, 6), tile 0, 6, in both template regions.
 */
val LOC_TURNS = listOf(1 to 6, 3 to 6).map { LocTurn(listOf(7503, 7759), it, 0, 6, 15386, rotation = 1) }

/**
 * The room creation menu (interface 402) with a row each for the superior garden, the achievement gallery and the
 * menagerie under the treasure room's: its name, price, picture and button moved down one, two and three rows (61 each),
 * and the list's layer (79) scrolling that much further. ConstructionInterface maps buttons 193, 197 and 201 to the rooms.
 */
val IF_COPIES = listOf(
    IfCopy(402, from = 158, to = 190, dy = 61, text = "Superior garden: Lvl 65"),
    IfCopy(402, from = 159, to = 191, dy = 61, text = "75000 coins"),
    IfCopy(402, from = 94, to = 192, dy = 1310 - 881),  // the formal garden's picture
    IfCopy(402, from = 180, to = 193, dy = 61),
    IfCopy(402, from = 158, to = 194, dy = 122, text = "Achievement gallery: Lvl 80"),
    IfCopy(402, from = 159, to = 195, dy = 122, text = "200000 coins"),
    IfCopy(402, from = 90, to = 196, dy = 1371 - 647),  // the study's picture
    IfCopy(402, from = 180, to = 197, dy = 122),
    IfCopy(402, from = 158, to = 198, dy = 183, text = "Menagerie: Lvl 37"),
    IfCopy(402, from = 159, to = 199, dy = 183, text = "30000 coins"),
    IfCopy(402, from = 80, to = 200, dy = 1432 - 102),  // the garden's picture
    IfCopy(402, from = 180, to = 201, dy = 183),
)
val IF_SCROLLS = listOf(IfScroll(402, 79, 1279 + 183))

/**
 * NPC Contact's window (429): the Skilling master, a picture and a name after its 53 components, in the place of Honest
 * Jimmy (10 and 38), whom the server always hides there. The server puts his head on 53 (content.interfaces.NPCContactInterface).
 */
val CONTACT_COPIES = listOf(
    If3Copy(429, from = 10, to = 53, texts = mapOf("Honest Jimmy" to "Skilling master")),
    If3Copy(429, from = 38, to = 54, texts = mapOf("Honest<br>Jimmy" to "Skilling<br>master", "Honest Jimmy" to "Skilling master")),
)

/**
 * Body type A and B, as OSRS words it, for male and female: the character design screen (771; 1566 is the script that titles
 * its tabs, 1585 and 1586 the facial hair's arrows) and the make-over mage's (205).
 */
val TEXT_EDITS = listOf(
    TextEdit(IFACES, 771, 16, "Select gender options", "Select body type options"),
    TextEdit(IFACES, 771, 16, "Gender options", "Body type options"),
    TextEdit(IFACES, 771, 49, "Select male gender", "Select body type A"),
    TextEdit(IFACES, 771, 51, "Male", "Type A"),
    TextEdit(IFACES, 771, 52, "Select female gender", "Select body type B"),
    TextEdit(IFACES, 771, 54, "Female", "Type B"),
    TextEdit(IFACES, 771, 55, "Please select your character gender.", "Please select your body type."),
    TextEdit(SCRIPTS, 1566, 0, "Gender", "Body type"),
    TextEdit(SCRIPTS, 1585, 0, "This cannot be changed on female characters.", "This cannot be changed on body type B."),
    TextEdit(SCRIPTS, 1586, 0, "This cannot be changed on female characters.", "This cannot be changed on body type B."),
    TextEdit(IFACES, 205, 101, "MALE", "TYPE A"),
    TextEdit(IFACES, 205, 101, "Select Male", "Select Type A"),
    TextEdit(IFACES, 205, 102, "Select skin colour and gender", "Select skin colour and body type"),
    TextEdit(IFACES, 205, 103, "FEMALE", "TYPE B"),
    TextEdit(IFACES, 205, 103, "Select Female", "Select Type B"),
    TextEdit(IFACES, 205, 113, "Select Male", "Select Type A"),
    TextEdit(IFACES, 205, 114, "Select Female", "Select Type B"),
)

/** The design screen's body type tab: the first body's own picture on it (1447), not the male and female signs (1444). */
val BODY_TAB = Triple(771, 17, 1444 to 1447)

/**
 * OSRS's later house styles (content.skill.construction.HousingStyle, ids mirrored there), each made from a 530
 * style: its template plane copied (STYLE_TEMPLATES) with its walls, window and ground swapped for these locs. A
 * piece keeps its 530 definition and swaps its models for copies recoloured per side of the wall (the room side,
 * the outside, the tops): from Fancy stone, Deathly mansion's grey stone outside and purple plaster in, Civitas's
 * white brick and white plaster; from Whitewashed stone, the Twisted theme's white walls with black posts and tops;
 * from Basic wood, Hosidius's cream stone outside and white plaster between dark posts in, Canifis's dark planks
 * outside and cream plaster in; from Fremennik wood, the Cosy cabin's honey logs; from Basic stone, the Wilderness
 * theme's grey stone. Ground tufts are 530's grass and dunes recoloured: Canifis's swamp green, Civitas's dry yellow,
 * the Cosy cabin's snow drifts.
 */
val POH_STYLE_MODELS get() = listOf("deathly" to 50100..50105, "twisted" to 50112..50120, "hosidius" to 50124..50129, "cosy" to 50136..50141,
    "canifis" to 50148..50153, "civitas" to 50160..50165, "wild" to 50172..50181)
private fun restyled(id: Int, from: Int, vararg models: Pair<Int, Int>) = NewLoc(id, from, "", emptyList(), emptyList(), restyle = mapOf(*models))
private fun regrown(id: Int, from: Int, recolour: Map<Int, Int>) = NewLoc(id, from, "", emptyList(), emptyList(), restyle = emptyMap(), recolour = recolour)
/** A wall's five window pieces as [from]'s (window, then shuttered, decorative and stained-glass) at [id].., their models at [model]... */
private fun windows(id: Int, model: Int, from: List<Pair<Int, Int>>) = from.mapIndexed { i, (loc, m) -> restyled(id + i, loc, m to model + i) }
private val FANCY_WINDOWS get() = listOf(13117 to 13295, 13262 to 13302, 13263 to 13297, 13264 to 13296)
private val BASIC_WOOD_WINDOWS get() = listOf(13099 to 13264, 13253 to 13271, 13254 to 13266, 13255 to 13265)
val STYLE_LOCS = listOf(
    restyled(44050, 13116, 13292 to 50100, 13293 to 50101),                                     // Deathly mansion
    *windows(44051, 50102, FANCY_WINDOWS).toTypedArray(),
    restyled(44056, 1415, 893 to 50112, 894 to 50113, 876 to 50114, 877 to 50115, 878 to 50116), // Twisted theme
    *windows(44057, 50117, listOf(13005 to 13229, 13235 to 13236, 13236 to 13231, 13237 to 13230)).toTypedArray(),
    restyled(44062, 13098, 13262 to 50124, 13263 to 50125),                                     // Hosidius house
    *windows(44063, 50126, BASIC_WOOD_WINDOWS).toTypedArray(),
    restyled(44068, 13111, 13240 to 50136, 13241 to 50137),                                     // Cosy cabin
    *windows(44069, 50138, listOf(13112 to 13242, 13244 to 13249, 13245 to 13244, 13246 to 13243)).toTypedArray(),
    regrown(44073, 3949, SNOW), regrown(44092, 3948, SNOW),
    restyled(44074, 13098, 13262 to 50148, 13263 to 50149),                                     // Canifis
    *windows(44075, 50150, BASIC_WOOD_WINDOWS).toTypedArray(),
    regrown(44079, 13410, mapOf(82 to 18838, 61 to 18842, 41 to 18840)),
    restyled(44080, 13116, 13292 to 50160, 13293 to 50161),                                     // Civitas
    *windows(44081, 50162, FANCY_WINDOWS).toTypedArray(),
    regrown(44085, 13410, mapOf(82 to 9770, 61 to 9776, 41 to 9772)),
    restyled(44086, 1902, 634 to 50172, 635 to 50173, 574 to 50174, 575 to 50175, 576 to 50176), // Wilderness theme
    restyled(44087, 13090, 14092 to 50177),
    *windows(44088, 50178, listOf(13091 to 12357, 13226 to 12364, 13227 to 12359, 13228 to 12358)).toTypedArray(),
)
private val SNOW get() = mapOf(4892 to 41206, 4899 to 41210, 5921 to 41208)

/** Basic stone's roof pieces, which the roofless Wilderness theme drops. */
private val BASIC_STONE_ROOF = (15453..15460).associateWith { -1 }

/**
 * The house styles' template planes (HousingStyle's regions and planes): region 9040's four planes and 9041's first
 * three, regions with no map before. Room floors and the ground outside are tile overlays (map values, a definition's
 * id + 1), swapped for the style's: grass 29, sand 25, Fremennik's dirt 81 and the floors 5, 113 and 122 become
 * wood 5, dark stone 134, grey stone 3, mossy 102, sand 144, snow 30, swamp 107, dry grass 76, grey ash 2 or black
 * ash 1 and 11.
 */
val STYLE_TEMPLATES = listOf(
    StyleTemplate(9040, 0, 7759, 1, mapOf(13116 to 44050), overlays = mapOf(113 to 5)),                                   // Deathly mansion
    StyleTemplate(9040, 1, 7503, 2, mapOf(1415 to 44056, 729 to -1, 728 to -1), overlays = mapOf(113 to 134, 25 to 1, 117 to 11)), // Twisted theme
    StyleTemplate(9040, 2, 7503, 0, mapOf(13098 to 44062), overlays = mapOf(122 to 5)),                                   // Hosidius house
    StyleTemplate(9040, 3, 7503, 3, mapOf(13111 to 44068, 3949 to 44073, 3948 to 44092), overlays = mapOf(122 to 5, 81 to 30)), // Cosy cabin
    StyleTemplate(9041, 0, 7503, 0, mapOf(13098 to 44074, 13410 to 44079), overlays = mapOf(122 to 102, 29 to 107)),      // Canifis
    StyleTemplate(9041, 1, 7759, 1, mapOf(13116 to 44080, 13410 to 44085), overlays = mapOf(113 to 144, 29 to 76)),       // Civitas
    StyleTemplate(9041, 2, 7503, 1, mapOf(1902 to 44086, 13090 to 44087, 13410 to -1) + BASIC_STONE_ROOF, overlays = mapOf(5 to 3, 29 to 2)), // Wilderness theme
) + (KING_TEMPLATES + SIX_TEMPLATES).filter { it.region !in RS2013_SQUARES } // the Kalphite King's hive and lair (KalphiteKing.kt), Rise of the Six's arena and tunnel (RiseOfTheSix.kt), where 2013's own square has not taken their place (Rs2013Map.kt)

/** New spot animations ([NewSpot], Spot.kt). */
/** New render animations ([NewBas], Spot.kt): Nex's (ready, run), the blood reavers' and the nexling's. */
val NEW_BAS = listOf(
    NewBas(1500, stand = 11200, walk = 11201),
    NewBas(1501, stand = 11217, walk = 11215),
    NewBas(1502, stand = 11200, walk = 11227),
) + ZULRAH_BAS + KING_BAS + SIX_BAS + INFERNO_BAS + EARLY_BAS + TOB_BAS + KORASI_BAS // Zulrah (Zulrah.kt), the Kalphite King (KalphiteKing.kt), Rise of the Six (RiseOfTheSix.kt)

val NEW_SPOTS = listOf(
    // Nex's spot animations that 530 has no form of (content.boss.nex.NexIds); her smoke, blood and ice spells use 530's Ancient Magicks graphics
    NewSpot(2100, model = 51077, anim = 11226, scaleX = 48, scaleY = 48, ambient = 10, contrast = 10, recolour = mapOf(65432 to 12)), // OSRS spot 1999, shadow shot
    NewSpot(2101, model = 51070, anim = 11219, ambient = 64), // OSRS spot 2009, soul split
    NewSpot(2102, model = 51071, anim = 11220, ambient = 64), // OSRS spot 2010, deflect leech projectile
    NewSpot(2103, model = 51072, anim = 11221, ambient = 64), // OSRS spot 2011, deflect leech impact
    NewSpot(2104, model = 51073, anim = 11222, ambient = 64), // OSRS spot 2012, wrath cloud rising
    NewSpot(2105, model = 51073, anim = 11223, scaleX = 256, scaleY = 256, ambient = 64), // OSRS spot 2013, wrath cloud
    NewSpot(2106, model = 51074, anim = 11225, ambient = 50), // OSRS spot 2015, blood siphon
    NewSpot(2107, model = 51075, anim = 11213), // OSRS spot 2016, turmoil
    NewSpot(2108, model = 51076, anim = 11224, ambient = 60, contrast = 60), // OSRS spot 2017, summon
    NewSpot(2109, model = 52850, anim = 11349), // OSRS spot 2268, the speedy home teleport's (SPEEDY_ANIMS)
    NewSpot(2110, model = 52850, anim = 11351), // OSRS spot 2271, its arrival
) + ZULRAH_SPOTS + TIER90_SPOTS + KING_SPOTS + SIX_SPOTS + FX_SPOTS + INFERNO_SPOTS + BLINK_SPOTS + KALGER_SPOTS + EARLY_SPOTS + TOB_SPOTS // Zulrah (Zulrah.kt), the staff of light's (Tier90.kt), the Kalphite King (KalphiteKing.kt), Rise of the Six (RiseOfTheSix.kt), their 2013 attack effects (Effects2013.kt), Blink's and Kal'Ger's (Rs601.kt)

/**
 * Varbits past 530's last (5825), applied by CacheEdit's editVarbits: archive 22, 1024 to a group, each bits
 * [low]..[high] of varp [varp]. Ranges: 5826-5857 Missing My Mummy and The Tale of the Muspah; 5858-5889 The Curse of
 * Arrav and The Temple at Senntisten (varps 3630-3649).
 */
data class NewVarbit(val id: Int, val varp: Int, val low: Int, val high: Int)

val NEW_VARBITS = listOf(
    NewVarbit(5826, 3610, 0, 6),  // The Tale of the Muspah's stage
    NewVarbit(5827, 3610, 7, 13), // Missing My Mummy's stage
    NewVarbit(5828, 3610, 14, 15), // the Muspah's statue under the desert sand (575's 6074)
    NewVarbit(5829, 3610, 16, 17), // the fallen log on the hunting area's coast (575's 6075)
    NewVarbit(5858, 3630, 0, 7),  // The Curse of Arrav's stage (content.quest.curseofarrav)
    NewVarbit(5859, 3630, 8, 15), // The Temple at Senntisten's stage (content.quest.templeatsenntisten)
    NewVarbit(5860, 3630, 16, 17), // Ghorrock's entrance pedestal and ice block (575's 6783)
    NewVarbit(5861, 3630, 18, 20), // Ghorrock's globe-holder (575's 6782)
    NewVarbit(5862, 3630, 21, 21), // the Frostenhorn on its table (575's 6805)
    NewVarbit(5863, 3630, 22, 23), // the vault's heart pedestal (575's 6289)
    NewVarbit(5864, 3630, 24, 24), // the Ghorrock dungeon's heat globe (575's 6815)
    NewVarbit(7756, 1179, 24, 24), // Dungeoneering's flashing icon on the skills tab, at 601's id (its script 970 reads it)
)
