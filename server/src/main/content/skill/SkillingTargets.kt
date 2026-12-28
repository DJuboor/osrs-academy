package content.skill

import content.area.livingrock.LivingRock
import content.data.Quests
import content.skill.thieving.Pickpockets
import content.skill.thieving.Stall
import core.game.node.Node
import core.game.node.entity.skill.Skills
import org.rs09.consts.Items

/**
 * How a skilling task's target is gathered: its skill, and the verb its task is named with. The skills' reward points
 * report a success as one of these and an id (SkillingTasks.gathered): the item gathered (ore, logs, fish, a crop, the
 * rune crafted), the creature caught or pickpocketed (its NPC id), or the stall stolen from (its scenery id).
 */
enum class Kind(val skill: Int, val verb: String) {
    MINE(Skills.MINING, "Mine"),
    CUT(Skills.WOODCUTTING, "Cut"),
    FISH(Skills.FISHING, "Catch"),
    HUNT(Skills.HUNTER, "Catch"),
    HARVEST(Skills.FARMING, "Harvest"),
    PICKPOCKET(Skills.THIEVING, "Pickpocket"),
    STALL(Skills.THIEVING, "Steal from"),
    CRAFT(Skills.RUNECRAFTING, "Craft"),
    // Broader horizons' (SkillingUnlock.BROADER_HORIZONS): a lap of a course (its Laps id), logs burned, food cooked
    // (the cooked item) and bars smelted or items smithed (the bar's id)
    LAP(Skills.AGILITY, "Run"),
    BURN(Skills.FIREMAKING, "Burn"),
    COOK(Skills.COOKING, "Cook"),
    SMITH(Skills.SMITHING, "Smelt or smith"),
    // more of them on a world with SKILLING_LIKE_SLAYER (LikeSlayer): a tree grown to its health check (its roots' id), a
    // pillar tagged in the Brimhaven arena (its Laps id), and potions mixed and things made and fletched (the product)
    GROW(Skills.FARMING, "Grow"),
    TAG(Skills.AGILITY, "Tag"),
    MIX(Skills.HERBLORE, "Mix"),
    MAKE(Skills.CRAFTING, "Make"),
    FLETCH(Skills.FLETCHING, "Fletch");

    companion object {
        /** Broader horizons' kinds, which Rich pickings and the satchel leave alone. */
        val HORIZONS = setOf(LAP, BURN, COOK, SMITH, TAG, MIX, MAKE, FLETCH)
    }
}

/**
 * The Skilling master's assignments: one resource each, at the level its skill needs, behind a quest where the
 * resource is ([quest]). [scale] shortens the count of a slow one (rare rocks and trees, Hunter, Farming's growth).
 * [nodes]: where only some of what gives the item counts, those (their scenery ids). The client's Skilling Slayer plugin
 * and saves know them by place and name: a new one goes at the end.
 */
enum class Target(val kind: Kind, val noun: String, val level: Int, val ids: IntArray, val quest: Quests? = null, val scale: Double = 1.0, val nodes: IntArray? = null) {
    COPPER_ORE(Kind.MINE, "copper ore", 1, intArrayOf(Items.COPPER_ORE_436)),
    TIN_ORE(Kind.MINE, "tin ore", 1, intArrayOf(Items.TIN_ORE_438)),
    IRON_ORE(Kind.MINE, "iron ore", 15, intArrayOf(Items.IRON_ORE_440)),
    SILVER_ORE(Kind.MINE, "silver ore", 20, intArrayOf(Items.SILVER_ORE_442)),
    PURE_ESSENCE(Kind.MINE, "pure essence", 30, intArrayOf(Items.PURE_ESSENCE_7936), Quests.RUNE_MYSTERIES),
    COAL(Kind.MINE, "coal", 30, intArrayOf(Items.COAL_453)),
    GOLD_ORE(Kind.MINE, "gold ore", 40, intArrayOf(Items.GOLD_ORE_444)),
    MITHRIL_ORE(Kind.MINE, "mithril ore", 55, intArrayOf(Items.MITHRIL_ORE_447), scale = 0.75),
    ADAMANTITE_ORE(Kind.MINE, "adamantite ore", 70, intArrayOf(Items.ADAMANTITE_ORE_449), scale = 0.5),
    RUNITE_ORE(Kind.MINE, "runite ore", 85, intArrayOf(Items.RUNITE_ORE_451), scale = 0.2),

    LOGS(Kind.CUT, "logs", 1, intArrayOf(Items.LOGS_1511)),
    OAK_LOGS(Kind.CUT, "oak logs", 15, intArrayOf(Items.OAK_LOGS_1521)),
    WILLOW_LOGS(Kind.CUT, "willow logs", 30, intArrayOf(Items.WILLOW_LOGS_1519)),
    TEAK_LOGS(Kind.CUT, "teak logs", 35, intArrayOf(Items.TEAK_LOGS_6333)),
    MAPLE_LOGS(Kind.CUT, "maple logs", 45, intArrayOf(Items.MAPLE_LOGS_1517)),
    MAHOGANY_LOGS(Kind.CUT, "mahogany logs", 50, intArrayOf(Items.MAHOGANY_LOGS_6332)),
    YEW_LOGS(Kind.CUT, "yew logs", 60, intArrayOf(Items.YEW_LOGS_1515), scale = 0.6),
    MAGIC_LOGS(Kind.CUT, "magic logs", 75, intArrayOf(Items.MAGIC_LOGS_1513), scale = 0.4),

    SHRIMPS(Kind.FISH, "raw shrimps", 1, intArrayOf(Items.RAW_SHRIMPS_317)),
    SARDINES(Kind.FISH, "raw sardines", 5, intArrayOf(Items.RAW_SARDINE_327)),
    HERRING(Kind.FISH, "raw herring", 10, intArrayOf(Items.RAW_HERRING_345)),
    ANCHOVIES(Kind.FISH, "raw anchovies", 15, intArrayOf(Items.RAW_ANCHOVIES_321)),
    TROUT(Kind.FISH, "raw trout", 20, intArrayOf(Items.RAW_TROUT_335)),
    PIKE(Kind.FISH, "raw pike", 25, intArrayOf(Items.RAW_PIKE_349)),
    SALMON(Kind.FISH, "raw salmon", 30, intArrayOf(Items.RAW_SALMON_331)),
    TUNA(Kind.FISH, "raw tuna", 35, intArrayOf(Items.RAW_TUNA_359)),
    LOBSTERS(Kind.FISH, "raw lobsters", 40, intArrayOf(Items.RAW_LOBSTER_377)),
    BASS(Kind.FISH, "raw bass", 46, intArrayOf(Items.RAW_BASS_363)),
    SWORDFISH(Kind.FISH, "raw swordfish", 50, intArrayOf(Items.RAW_SWORDFISH_371)),
    MONKFISH(Kind.FISH, "raw monkfish", 62, intArrayOf(Items.RAW_MONKFISH_7944), Quests.SWAN_SONG),
    SHARKS(Kind.FISH, "raw sharks", 76, intArrayOf(Items.RAW_SHARK_383), scale = 0.6),

    // Hunter: the creatures its traps catch (content.skill.hunter.Traps), by NPC id
    CRIMSON_SWIFTS(Kind.HUNT, "crimson swifts", 1, intArrayOf(5073), scale = 0.5),
    GOLDEN_WARBLERS(Kind.HUNT, "golden warblers", 5, intArrayOf(5075), scale = 0.5),
    COPPER_LONGTAILS(Kind.HUNT, "copper longtails", 9, intArrayOf(5076), scale = 0.5),
    CERULEAN_TWITCHES(Kind.HUNT, "cerulean twitches", 11, intArrayOf(5074), scale = 0.5),
    TROPICAL_WAGTAILS(Kind.HUNT, "tropical wagtails", 19, intArrayOf(5072), scale = 0.5),
    WILD_KEBBITS(Kind.HUNT, "wild kebbits", 23, intArrayOf(5089), scale = 0.5),
    FERRETS(Kind.HUNT, "ferrets", 27, intArrayOf(5081), scale = 0.5),
    SWAMP_LIZARDS(Kind.HUNT, "swamp lizards", 29, intArrayOf(5117), scale = 0.5),
    BARB_TAILED_KEBBITS(Kind.HUNT, "barb-tailed kebbits", 33, intArrayOf(5088), scale = 0.5),
    PRICKLY_KEBBITS(Kind.HUNT, "prickly kebbits", 37, intArrayOf(5086), scale = 0.5),
    ORANGE_SALAMANDERS(Kind.HUNT, "orange salamanders", 47, intArrayOf(5114), scale = 0.5),
    SABRE_TOOTHED_KEBBITS(Kind.HUNT, "sabre-toothed kebbits", 51, intArrayOf(5087), scale = 0.5),
    CHINCHOMPAS(Kind.HUNT, "chinchompas", 53, intArrayOf(5079), scale = 0.5),
    RED_SALAMANDERS(Kind.HUNT, "red salamanders", 59, intArrayOf(5115), scale = 0.5),
    RED_CHINCHOMPAS(Kind.HUNT, "carnivorous chinchompas", 63, intArrayOf(5080), scale = 0.5),
    BLACK_SALAMANDERS(Kind.HUNT, "black salamanders", 67, intArrayOf(5116), scale = 0.5),

    // Farming: what a patch is harvested for (CropHarvester)
    POTATOES(Kind.HARVEST, "potatoes", 1, intArrayOf(Items.POTATO_1942), scale = 0.25),
    ONIONS(Kind.HARVEST, "onions", 5, intArrayOf(Items.ONION_1957), scale = 0.25),
    CABBAGES(Kind.HARVEST, "cabbages", 7, intArrayOf(Items.CABBAGE_1965), scale = 0.25),
    GUAM(Kind.HARVEST, "grimy guam", 9, intArrayOf(Items.GRIMY_GUAM_199), scale = 0.1),
    TOMATOES(Kind.HARVEST, "tomatoes", 12, intArrayOf(Items.TOMATO_1982), scale = 0.25),
    MARRENTILL(Kind.HARVEST, "grimy marrentill", 14, intArrayOf(Items.GRIMY_MARRENTILL_201), scale = 0.1),
    TARROMIN(Kind.HARVEST, "grimy tarromin", 19, intArrayOf(Items.GRIMY_TARROMIN_203), scale = 0.1),
    SWEETCORN(Kind.HARVEST, "sweetcorn", 20, intArrayOf(Items.SWEETCORN_5986), scale = 0.25),
    HARRALANDER(Kind.HARVEST, "grimy harralander", 26, intArrayOf(Items.GRIMY_HARRALANDER_205), scale = 0.1),
    STRAWBERRIES(Kind.HARVEST, "strawberries", 31, intArrayOf(Items.STRAWBERRY_5504), scale = 0.25),
    RANARR(Kind.HARVEST, "grimy ranarr", 32, intArrayOf(Items.GRIMY_RANARR_207), scale = 0.1),
    TOADFLAX(Kind.HARVEST, "grimy toadflax", 38, intArrayOf(Items.GRIMY_TOADFLAX_3049), scale = 0.1),
    IRIT(Kind.HARVEST, "grimy irit", 44, intArrayOf(Items.GRIMY_IRIT_209), scale = 0.1),
    WATERMELONS(Kind.HARVEST, "watermelons", 47, intArrayOf(Items.WATERMELON_5982), scale = 0.25),
    AVANTOE(Kind.HARVEST, "grimy avantoe", 50, intArrayOf(Items.GRIMY_AVANTOE_211), scale = 0.1),
    KWUARM(Kind.HARVEST, "grimy kwuarm", 56, intArrayOf(Items.GRIMY_KWUARM_213), scale = 0.1),
    SNAPDRAGON(Kind.HARVEST, "grimy snapdragon", 62, intArrayOf(Items.GRIMY_SNAPDRAGON_3051), scale = 0.1),
    CADANTINE(Kind.HARVEST, "grimy cadantine", 67, intArrayOf(Items.GRIMY_CADANTINE_215), scale = 0.1),
    LANTADYME(Kind.HARVEST, "grimy lantadyme", 73, intArrayOf(Items.GRIMY_LANTADYME_2485), scale = 0.1),
    DWARF_WEED(Kind.HARVEST, "grimy dwarf weed", 79, intArrayOf(Items.GRIMY_DWARF_WEED_217), scale = 0.1),
    TORSTOL(Kind.HARVEST, "grimy torstol", 85, intArrayOf(Items.GRIMY_TORSTOL_219), scale = 0.1),

    // Thieving: pickpocketed NPCs (Pickpockets) and stalls (Stall), a success each
    MEN(Kind.PICKPOCKET, "men or women", 1, Pickpockets.MAN.ids),
    FARMERS(Kind.PICKPOCKET, "farmers", 10, Pickpockets.FARMER.ids),
    HAM_MEMBERS(Kind.PICKPOCKET, "H.A.M. members", 15, Pickpockets.FEMALE_HAM_MEMBER.ids + Pickpockets.MALE_HAM_MEMBER.ids),
    WARRIORS(Kind.PICKPOCKET, "warriors", 25, Pickpockets.WARRIOR.ids),
    ROGUES(Kind.PICKPOCKET, "rogues", 32, Pickpockets.ROGUE.ids),
    MASTER_FARMERS(Kind.PICKPOCKET, "master farmers", 38, Pickpockets.MASTER_FARMER.ids),
    GUARDS(Kind.PICKPOCKET, "guards", 40, Pickpockets.GUARD.ids),
    KNIGHTS(Kind.PICKPOCKET, "Knights of Ardougne", 55, Pickpockets.KNIGHT_OF_ADROUGNE.ids),
    WATCHMEN(Kind.PICKPOCKET, "Yanille watchmen", 65, Pickpockets.YANILLE_WATCHMAN.ids),
    PALADINS(Kind.PICKPOCKET, "paladins", 70, Pickpockets.PALADIN.ids),
    GNOMES(Kind.PICKPOCKET, "gnomes", 75, Pickpockets.GNOME.ids),
    HEROES(Kind.PICKPOCKET, "heroes", 80, Pickpockets.HERO.ids, scale = 0.6),
    BAKERS_STALLS(Kind.STALL, "baker's stalls", 5, Stall.BAKER_STALL.fullIDs.toIntArray()),
    TEA_STALLS(Kind.STALL, "tea stalls", 5, Stall.TEA_STALL.fullIDs.toIntArray()),
    SILK_STALLS(Kind.STALL, "silk stalls", 20, Stall.SILK_STALL.fullIDs.toIntArray()),
    FUR_STALLS(Kind.STALL, "fur stalls", 35, Stall.FUR_STALL.fullIDs.toIntArray()),
    FISH_STALLS(Kind.STALL, "fish stalls", 42, Stall.FISH_STALL.fullIDs.toIntArray()),
    SILVER_STALLS(Kind.STALL, "silver stalls", 50, Stall.SILVER_STALL.fullIDs.toIntArray()),
    SPICE_STALLS(Kind.STALL, "spice stalls", 65, Stall.SPICE_STALL.fullIDs.toIntArray(), scale = 0.6),
    GEM_STALLS(Kind.STALL, "gem stalls", 75, Stall.GEM_STALL.fullIDs.toIntArray(), scale = 0.6),

    // Runecrafting: runes crafted, counted per essence bound (RuneCraftPulse)
    AIR_RUNES(Kind.CRAFT, "air runes", 1, intArrayOf(Items.AIR_RUNE_556), Quests.RUNE_MYSTERIES, scale = 2.0),
    MIND_RUNES(Kind.CRAFT, "mind runes", 2, intArrayOf(Items.MIND_RUNE_558), Quests.RUNE_MYSTERIES, scale = 2.0),
    WATER_RUNES(Kind.CRAFT, "water runes", 5, intArrayOf(Items.WATER_RUNE_555), Quests.RUNE_MYSTERIES, scale = 2.0),
    EARTH_RUNES(Kind.CRAFT, "earth runes", 9, intArrayOf(Items.EARTH_RUNE_557), Quests.RUNE_MYSTERIES, scale = 2.0),
    FIRE_RUNES(Kind.CRAFT, "fire runes", 14, intArrayOf(Items.FIRE_RUNE_554), Quests.RUNE_MYSTERIES, scale = 2.0),
    BODY_RUNES(Kind.CRAFT, "body runes", 20, intArrayOf(Items.BODY_RUNE_559), Quests.RUNE_MYSTERIES, scale = 2.0),
    COSMIC_RUNES(Kind.CRAFT, "cosmic runes", 27, intArrayOf(Items.COSMIC_RUNE_564), Quests.LOST_CITY, scale = 2.0),
    CHAOS_RUNES(Kind.CRAFT, "chaos runes", 35, intArrayOf(Items.CHAOS_RUNE_562), Quests.RUNE_MYSTERIES, scale = 2.0),
    ASTRAL_RUNES(Kind.CRAFT, "astral runes", 40, intArrayOf(Items.ASTRAL_RUNE_9075), Quests.LUNAR_DIPLOMACY, scale = 2.0),
    NATURE_RUNES(Kind.CRAFT, "nature runes", 44, intArrayOf(Items.NATURE_RUNE_561), Quests.RUNE_MYSTERIES, scale = 2.0),
    LAW_RUNES(Kind.CRAFT, "law runes", 54, intArrayOf(Items.LAW_RUNE_563), Quests.RUNE_MYSTERIES, scale = 2.0),
    DEATH_RUNES(Kind.CRAFT, "death runes", 65, intArrayOf(Items.DEATH_RUNE_560), Quests.MOURNINGS_END_PART_II, scale = 1.5),

    // Agility: laps of a course, counted per lap (Laps)
    GNOME_LAPS(Kind.LAP, "the Gnome Stronghold course", 1, intArrayOf(Laps.GNOME), scale = 0.15),
    PYRAMID_LAPS(Kind.LAP, "the Agility Pyramid", 30, intArrayOf(Laps.PYRAMID), scale = 0.08),
    BARBARIAN_LAPS(Kind.LAP, "the Barbarian Outpost course", 35, intArrayOf(Laps.BARBARIAN), scale = 0.15),
    APE_ATOLL_LAPS(Kind.LAP, "the Ape Atoll course", 48, intArrayOf(Laps.APE_ATOLL), Quests.MONKEY_MADNESS, scale = 0.15),
    WILDERNESS_LAPS(Kind.LAP, "the Wilderness course", 52, intArrayOf(Laps.WILDERNESS), scale = 0.15),

    // Firemaking: logs burned (FireMakingPulse, BarbFirePulse)
    BURN_LOGS(Kind.BURN, "logs", 1, intArrayOf(Items.LOGS_1511)),
    BURN_OAK(Kind.BURN, "oak logs", 15, intArrayOf(Items.OAK_LOGS_1521)),
    BURN_WILLOW(Kind.BURN, "willow logs", 30, intArrayOf(Items.WILLOW_LOGS_1519)),
    BURN_TEAK(Kind.BURN, "teak logs", 35, intArrayOf(Items.TEAK_LOGS_6333)),
    BURN_MAPLE(Kind.BURN, "maple logs", 45, intArrayOf(Items.MAPLE_LOGS_1517)),
    BURN_MAHOGANY(Kind.BURN, "mahogany logs", 50, intArrayOf(Items.MAHOGANY_LOGS_6332)),
    BURN_YEW(Kind.BURN, "yew logs", 60, intArrayOf(Items.YEW_LOGS_1515), scale = 0.6),
    BURN_MAGIC(Kind.BURN, "magic logs", 75, intArrayOf(Items.MAGIC_LOGS_1513), scale = 0.4),

    // Cooking: food cooked, not burnt (StandardCookingPulse), by the cooked item
    COOK_SHRIMPS(Kind.COOK, "shrimps", 1, intArrayOf(Items.SHRIMPS_315)),
    COOK_SARDINES(Kind.COOK, "sardines", 1, intArrayOf(Items.SARDINE_325)),
    COOK_HERRING(Kind.COOK, "herring", 5, intArrayOf(Items.HERRING_347)),
    COOK_TROUT(Kind.COOK, "trout", 15, intArrayOf(Items.TROUT_333)),
    COOK_PIKE(Kind.COOK, "pike", 20, intArrayOf(Items.PIKE_351)),
    COOK_SALMON(Kind.COOK, "salmon", 25, intArrayOf(Items.SALMON_329)),
    COOK_TUNA(Kind.COOK, "tuna", 30, intArrayOf(Items.TUNA_361)),
    COOK_LOBSTERS(Kind.COOK, "lobsters", 40, intArrayOf(Items.LOBSTER_379)),
    COOK_BASS(Kind.COOK, "bass", 43, intArrayOf(Items.BASS_365)),
    COOK_SWORDFISH(Kind.COOK, "swordfish", 45, intArrayOf(Items.SWORDFISH_373)),
    COOK_MONKFISH(Kind.COOK, "monkfish", 62, intArrayOf(Items.MONKFISH_7946), Quests.SWAN_SONG),
    COOK_SHARKS(Kind.COOK, "sharks", 80, intArrayOf(Items.SHARK_385), scale = 0.6),

    // Smithing: bars smelted (SmeltingPulse) or items smithed (SmithingPulse), one each, by the bar
    BRONZE(Kind.SMITH, "bronze bars or items", 1, intArrayOf(Items.BRONZE_BAR_2349)),
    IRON(Kind.SMITH, "iron bars or items", 15, intArrayOf(Items.IRON_BAR_2351)),
    SILVER(Kind.SMITH, "silver bars", 20, intArrayOf(Items.SILVER_BAR_2355)),
    STEEL(Kind.SMITH, "steel bars or items", 30, intArrayOf(Items.STEEL_BAR_2353)),
    GOLD(Kind.SMITH, "gold bars", 40, intArrayOf(Items.GOLD_BAR_2357)),
    MITHRIL(Kind.SMITH, "mithril bars or items", 50, intArrayOf(Items.MITHRIL_BAR_2359), scale = 0.75),
    ADAMANT(Kind.SMITH, "adamant bars or items", 70, intArrayOf(Items.ADAMANTITE_BAR_2361), scale = 0.5),
    RUNE(Kind.SMITH, "rune bars or items", 85, intArrayOf(Items.RUNITE_BAR_2363), scale = 0.3),

    // Mining: what the rock gives; the Living Rock Caverns' own deposits by their scenery ids
    CLAY(Kind.MINE, "clay", 1, intArrayOf(434)),
    LIMESTONE(Kind.MINE, "limestone", 10, intArrayOf(3211)),
    SANDSTONE(Kind.MINE, "sandstone", 35, intArrayOf(6971, 6973, 6975, 6977)),
    GEM_ROCKS(Kind.MINE, "gems from gem rocks", 40, intArrayOf(1625, 1627, 1629, 1623, 1621, 1619, 1617), Quests.SHILO_VILLAGE),
    GRANITE(Kind.MINE, "granite", 45, intArrayOf(6979, 6981, 6983)),
    LIVING_ROCK_COAL(Kind.MINE, "concentrated coal", 77, intArrayOf(453), nodes = intArrayOf(LivingRock.COAL_DEPOSIT)),
    LIVING_ROCK_GOLD(Kind.MINE, "concentrated gold ore", 80, intArrayOf(444), nodes = intArrayOf(LivingRock.GOLD_DEPOSIT)),

    // Woodcutting
    ACHEY_LOGS(Kind.CUT, "achey tree logs", 1, intArrayOf(2862)),
    BARK(Kind.CUT, "bark from hollow trees", 45, intArrayOf(3239), Quests.PRIEST_IN_PERIL),
    ARCTIC_PINE_LOGS(Kind.CUT, "arctic pine logs", 54, intArrayOf(10810), Quests.THE_FREMENNIK_ISLES),
    EUCALYPTUS_LOGS(Kind.CUT, "eucalyptus logs", 58, intArrayOf(12581)),

    // Fishing
    CRAYFISH(Kind.FISH, "raw crayfish", 1, intArrayOf(13435)),
    KARAMBWANJI(Kind.FISH, "raw karambwanji", 5, intArrayOf(3150)),
    MACKEREL(Kind.FISH, "raw mackerel", 16, intArrayOf(353)),
    COD(Kind.FISH, "raw cod", 23, intArrayOf(341)),
    SLIMY_EELS(Kind.FISH, "slimy eels", 28, intArrayOf(3379)),
    RAINBOW_FISH(Kind.FISH, "raw rainbow fish", 38, intArrayOf(10138)),
    CAVE_EELS(Kind.FISH, "raw cave eels", 38, intArrayOf(5001)),
    LAVA_EELS(Kind.FISH, "raw lava eels", 53, intArrayOf(2148), Quests.HEROES_QUEST),
    KARAMBWAN(Kind.FISH, "raw karambwan", 65, intArrayOf(3142), Quests.TAI_BWO_WANNAI_TRIO),
    CAVEFISH(Kind.FISH, "raw cavefish", 85, intArrayOf(16525)),
    ROCKTAILS(Kind.FISH, "raw rocktail", 90, intArrayOf(16528)),

    // Hunter: butterflies and implings (BNetPulse), falconry, pitfalls (HunterPitfall) and the rabbit warren by the NPC, tracked kebbits (HunterTracking) by their fur
    POLAR_KEBBITS(Kind.HUNT, "polar kebbits", 1, intArrayOf(10117)),
    COMMON_KEBBITS(Kind.HUNT, "common kebbits", 3, intArrayOf(10121)),
    FELDIP_WEASELS(Kind.HUNT, "Feldip weasels", 7, intArrayOf(10119)),
    DESERT_DEVILS(Kind.HUNT, "desert devils", 13, intArrayOf(10123)),
    RUBY_HARVESTS(Kind.HUNT, "ruby harvests", 15, intArrayOf(5085)),
    BABY_IMPLINGS(Kind.HUNT, "baby implings", 17, intArrayOf(1028, 6055)),
    YOUNG_IMPLINGS(Kind.HUNT, "young implings", 22, intArrayOf(1029, 6056)),
    SAPPHIRE_GLACIALISES(Kind.HUNT, "sapphire glacialises", 25, intArrayOf(5084, 7499)),
    WHITE_RABBITS(Kind.HUNT, "white rabbits", 27, intArrayOf(1192), Quests.EAGLES_PEAK),
    GOURMET_IMPLINGS(Kind.HUNT, "gourmet implings", 28, intArrayOf(1030, 6057)),
    SPINED_LARUPIAS(Kind.HUNT, "spined larupias", 31, intArrayOf(5104)),
    SNOWY_KNIGHTS(Kind.HUNT, "snowy knights", 35, intArrayOf(5083, 7498)),
    EARTH_IMPLINGS(Kind.HUNT, "earth implings", 36, intArrayOf(1031, 6058)),
    HORNED_GRAAHKS(Kind.HUNT, "horned graahks", 41, intArrayOf(5105)),
    ESSENCE_IMPLINGS(Kind.HUNT, "essence implings", 42, intArrayOf(1032, 6059)),
    SPOTTED_KEBBITS(Kind.HUNT, "spotted kebbits", 43, intArrayOf(5098)),
    BLACK_WARLOCKS(Kind.HUNT, "black warlocks", 45, intArrayOf(5082)),
    RAZOR_BACKED_KEBBITS(Kind.HUNT, "razor-backed kebbits", 49, intArrayOf(10107)),
    ECLECTIC_IMPLINGS(Kind.HUNT, "eclectic implings", 50, intArrayOf(1033, 6060)),
    SABRE_TOOTHED_KYATTS(Kind.HUNT, "sabre-toothed kyatts", 55, intArrayOf(5103)),
    DARK_KEBBITS(Kind.HUNT, "dark kebbits", 57, intArrayOf(5099)),
    PAWYAS(Kind.HUNT, "pawyas", 66, intArrayOf(7012, 7014), Quests.REGICIDE),
    DASHING_KEBBITS(Kind.HUNT, "dashing kebbits", 69, intArrayOf(5100)),
    IMPS(Kind.HUNT, "imps in magic boxes", 71, intArrayOf(708, 709, 1531)),
    GRENWALLS(Kind.HUNT, "grenwalls", 77, intArrayOf(7010, 7011), Quests.REGICIDE),

    // Farming: hops, bushes, fruit trees, flowers and the odd patches (CropHarvester, FruitAndBerryPicker)
    BARLEY(Kind.HARVEST, "barley", 3, intArrayOf(6006)),
    HAMMERSTONE_HOPS(Kind.HARVEST, "Hammerstone hops", 4, intArrayOf(5994)),
    ASGARNIAN_HOPS(Kind.HARVEST, "Asgarnian hops", 8, intArrayOf(5996)),
    JUTE(Kind.HARVEST, "jute fibre", 13, intArrayOf(5931)),
    YANILLIAN_HOPS(Kind.HARVEST, "Yanillian hops", 16, intArrayOf(5998)),
    KRANDORIAN_HOPS(Kind.HARVEST, "Krandorian hops", 21, intArrayOf(6000)),
    WILDBLOOD_HOPS(Kind.HARVEST, "Wildblood hops", 28, intArrayOf(6002)),
    MARIGOLDS(Kind.HARVEST, "marigolds", 2, intArrayOf(6010)),
    ROSEMARY(Kind.HARVEST, "rosemary", 11, intArrayOf(6014)),
    NASTURTIUMS(Kind.HARVEST, "nasturtiums", 24, intArrayOf(6012)),
    WOAD_LEAVES(Kind.HARVEST, "woad leaves", 25, intArrayOf(1793)),
    LIMPWURT_ROOTS(Kind.HARVEST, "limpwurt roots", 26, intArrayOf(225)),
    REDBERRIES(Kind.HARVEST, "redberries", 10, intArrayOf(1951)),
    CADAVA_BERRIES(Kind.HARVEST, "cadava berries", 22, intArrayOf(753)),
    DWELLBERRIES(Kind.HARVEST, "dwellberries", 36, intArrayOf(2126)),
    JANGERBERRIES(Kind.HARVEST, "jangerberries", 48, intArrayOf(247)),
    WHITE_BERRIES(Kind.HARVEST, "white berries", 59, intArrayOf(239)),
    POISON_IVY_BERRIES(Kind.HARVEST, "poison ivy berries", 70, intArrayOf(6018)),
    COOKING_APPLES(Kind.HARVEST, "cooking apples", 27, intArrayOf(1955)),
    BANANAS(Kind.HARVEST, "bananas", 33, intArrayOf(1963)),
    ORANGES(Kind.HARVEST, "oranges", 39, intArrayOf(2108)),
    CURRY_LEAVES(Kind.HARVEST, "curry leaves", 42, intArrayOf(5970)),
    PINEAPPLES(Kind.HARVEST, "pineapples", 51, intArrayOf(2114)),
    PAPAYAS(Kind.HARVEST, "papayas", 57, intArrayOf(5972)),
    COCONUTS(Kind.HARVEST, "coconuts", 68, intArrayOf(5974)),
    SPIRIT_WEED(Kind.HARVEST, "grimy spirit weed", 36, intArrayOf(12174)),
    MUSHROOMS(Kind.HARVEST, "mushrooms", 53, intArrayOf(6004)),
    CACTUS_SPINES(Kind.HARVEST, "cactus spines", 55, intArrayOf(6016)),
    CALQUAT_FRUIT(Kind.HARVEST, "calquat fruit", 72, intArrayOf(5980)),
    MORCHELLAS(Kind.HARVEST, "morchella mushrooms", 74, intArrayOf(21702)),
    FELLSTALK(Kind.HARVEST, "grimy fellstalk", 91, intArrayOf(21706)),

    // Farming: a tree grown, counted when its health is checked (HealthChecker), by its roots
    GROW_OAKS(Kind.GROW, "oak trees", 15, intArrayOf(6043)),
    GROW_WILLOWS(Kind.GROW, "willow trees", 30, intArrayOf(6045)),
    GROW_MAPLES(Kind.GROW, "maple trees", 45, intArrayOf(6047)),
    GROW_YEWS(Kind.GROW, "yew trees", 60, intArrayOf(6049)),
    GROW_MAGICS(Kind.GROW, "magic trees", 75, intArrayOf(6051)),

    // Thieving
    CAVE_GOBLINS(Kind.PICKPOCKET, "cave goblins", 36, Pickpockets.CAVE_GOBLIN.ids, Quests.DEATH_TO_THE_DORGESHUUN),
    FREMENNIKS(Kind.PICKPOCKET, "Fremennik citizens", 45, Pickpockets.FREMENNIK_CITIZEN.ids, Quests.THE_FREMENNIK_TRIALS),
    BEARDED_BANDITS(Kind.PICKPOCKET, "bearded bandits", 45, Pickpockets.BEARDED_BANDIT.ids),
    DESERT_BANDITS(Kind.PICKPOCKET, "desert bandits", 53, Pickpockets.DESERT_BANDIT.ids),
    POLLNIVNIAN_BANDITS(Kind.PICKPOCKET, "Pollnivnian bandits", 55, Pickpockets.POLLNIVNIAN_BANDIT.ids),
    ELVES(Kind.PICKPOCKET, "elves", 85, Pickpockets.ELF.ids, Quests.MOURNINGS_END_PART_I),
    VEGETABLE_STALLS(Kind.STALL, "vegetable stalls", 2, Stall.VEGETABLE_STALL.fullIDs.toIntArray(), Quests.THE_FREMENNIK_TRIALS),
    WINE_STALLS(Kind.STALL, "wine stalls", 22, Stall.WINE_STALL.fullIDs.toIntArray()),
    SEED_STALLS(Kind.STALL, "seed stalls", 27, Stall.MARKET_SEED_STALL.fullIDs.toIntArray()),
    CROSSBOW_STALLS(Kind.STALL, "crossbow stalls", 49, Stall.CROSSBOW_STALL.fullIDs.toIntArray()),

    // Runecrafting: combination runes, counted per rune bound
    MIST_RUNES(Kind.CRAFT, "mist runes", 6, intArrayOf(4695), Quests.RUNE_MYSTERIES),
    DUST_RUNES(Kind.CRAFT, "dust runes", 10, intArrayOf(4696), Quests.RUNE_MYSTERIES),
    MUD_RUNES(Kind.CRAFT, "mud runes", 13, intArrayOf(4698), Quests.RUNE_MYSTERIES),
    SMOKE_RUNES(Kind.CRAFT, "smoke runes", 15, intArrayOf(4697), Quests.RUNE_MYSTERIES),
    STEAM_RUNES(Kind.CRAFT, "steam runes", 19, intArrayOf(4694), Quests.RUNE_MYSTERIES),
    LAVA_RUNES(Kind.CRAFT, "lava runes", 23, intArrayOf(4699), Quests.RUNE_MYSTERIES),
    BLOOD_RUNES(Kind.CRAFT, "blood runes", 77, intArrayOf(565), Quests.LEGACY_OF_SEERGAZE),

    // Agility: the Brimhaven arena's pillars, and two more courses (Laps)
    ARENA_PILLARS(Kind.TAG, "pillars in the Brimhaven Agility Arena", 20, intArrayOf(Laps.ARENA)),
    WEREWOLF_LAPS(Kind.LAP, "the Werewolf course", 60, intArrayOf(Laps.WEREWOLF), Quests.CREATURE_OF_FENKENSTRAIN),
    DORGESH_KAAN_LAPS(Kind.LAP, "the Dorgesh-Kaan course", 70, intArrayOf(Laps.DORGESH_KAAN), Quests.DEATH_TO_THE_DORGESHUUN),

    // Firemaking
    BURN_ACHEY(Kind.BURN, "achey tree logs", 1, intArrayOf(2862)),
    BURN_ARCTIC_PINE(Kind.BURN, "arctic pine logs", 42, intArrayOf(10810)),
    BURN_EUCALYPTUS(Kind.BURN, "eucalyptus logs", 58, intArrayOf(12581)),

    // Cooking
    COOK_MEAT(Kind.COOK, "meat", 1, intArrayOf(2142)),
    COOK_CHICKEN(Kind.COOK, "chicken", 1, intArrayOf(2140)),
    BAKE_BREAD(Kind.COOK, "bread", 1, intArrayOf(2309)),
    COOK_MACKEREL(Kind.COOK, "mackerel", 10, intArrayOf(355)),
    COOK_COD(Kind.COOK, "cod", 18, intArrayOf(339)),
    BAKE_MEAT_PIES(Kind.COOK, "meat pies", 20, intArrayOf(2327)),
    COOK_STEW(Kind.COOK, "stew", 25, intArrayOf(2003)),
    BAKE_APPLE_PIES(Kind.COOK, "apple pies", 30, intArrayOf(2323)),
    COOK_KARAMBWAN(Kind.COOK, "karambwan", 30, intArrayOf(3144), Quests.TAI_BWO_WANNAI_TRIO),
    BAKE_PIZZAS(Kind.COOK, "plain pizzas", 35, intArrayOf(2289)),
    BAKE_CAKES(Kind.COOK, "cakes", 40, intArrayOf(1891)),
    BAKE_FISH_PIES(Kind.COOK, "fish pies", 47, intArrayOf(7188)),
    COOK_CURRIES(Kind.COOK, "curries", 60, intArrayOf(2011)),
    BAKE_ADMIRAL_PIES(Kind.COOK, "admiral pies", 70, intArrayOf(7198)),
    BAKE_WILD_PIES(Kind.COOK, "wild pies", 85, intArrayOf(7208)),
    COOK_CAVEFISH(Kind.COOK, "cavefish", 88, intArrayOf(16526)),
    COOK_ROCKTAILS(Kind.COOK, "rocktail", 93, intArrayOf(16529)),
    BAKE_SUMMER_PIES(Kind.COOK, "summer pies", 95, intArrayOf(7218)),

    // Smithing: by the item made
    BRONZE_PLATEBODIES(Kind.SMITH, "bronze platebodies", 18, intArrayOf(1117)),
    IRON_PLATEBODIES(Kind.SMITH, "iron platebodies", 33, intArrayOf(1115)),
    CANNONBALLS(Kind.SMITH, "cannonballs", 35, intArrayOf(2), Quests.DWARF_CANNON),
    STEEL_PLATEBODIES(Kind.SMITH, "steel platebodies", 48, intArrayOf(1119)),
    MITHRIL_SCIMITARS(Kind.SMITH, "mithril scimitars", 55, intArrayOf(1329)),
    MITHRIL_PLATEBODIES(Kind.SMITH, "mithril platebodies", 68, intArrayOf(1121)),
    ADAMANT_SCIMITARS(Kind.SMITH, "adamant scimitars", 75, intArrayOf(1331)),
    ADAMANT_PLATEBODIES(Kind.SMITH, "adamant platebodies", 88, intArrayOf(1123)),
    RUNE_SCIMITARS(Kind.SMITH, "rune scimitars", 90, intArrayOf(1333)),

    // Herblore (HerblorePulse): by the potion, three doses or four
    ATTACK_POTIONS(Kind.MIX, "attack potions", 3, intArrayOf(121, 2428), Quests.DRUIDIC_RITUAL),
    ANTIPOISONS(Kind.MIX, "antipoisons", 5, intArrayOf(175, 2446), Quests.DRUIDIC_RITUAL),
    STRENGTH_POTIONS(Kind.MIX, "strength potions", 12, intArrayOf(115, 113), Quests.DRUIDIC_RITUAL),
    RESTORE_POTIONS(Kind.MIX, "restore potions", 22, intArrayOf(127, 2430), Quests.DRUIDIC_RITUAL),
    ENERGY_POTIONS(Kind.MIX, "energy potions", 26, intArrayOf(3010, 3008), Quests.DRUIDIC_RITUAL),
    DEFENCE_POTIONS(Kind.MIX, "defence potions", 30, intArrayOf(133, 2432), Quests.DRUIDIC_RITUAL),
    AGILITY_POTIONS(Kind.MIX, "agility potions", 34, intArrayOf(3034, 3032), Quests.DRUIDIC_RITUAL),
    COMBAT_POTIONS(Kind.MIX, "combat potions", 36, intArrayOf(9741, 9739), Quests.DRUIDIC_RITUAL),
    PRAYER_POTIONS(Kind.MIX, "prayer potions", 38, intArrayOf(139, 2434), Quests.DRUIDIC_RITUAL),
    SUPER_ATTACKS(Kind.MIX, "super attacks", 45, intArrayOf(145, 2436), Quests.DRUIDIC_RITUAL),
    SUPER_ANTIPOISONS(Kind.MIX, "super antipoisons", 48, intArrayOf(181, 2448), Quests.DRUIDIC_RITUAL),
    FISHING_POTIONS(Kind.MIX, "fishing potions", 50, intArrayOf(151, 2438), Quests.DRUIDIC_RITUAL),
    SUPER_ENERGIES(Kind.MIX, "super energies", 52, intArrayOf(3018, 3016), Quests.DRUIDIC_RITUAL),
    HUNTER_POTIONS(Kind.MIX, "hunter potions", 53, intArrayOf(10000, 9998), Quests.DRUIDIC_RITUAL),
    SUPER_STRENGTHS(Kind.MIX, "super strengths", 55, intArrayOf(157, 2440), Quests.DRUIDIC_RITUAL),
    WEAPON_POISONS(Kind.MIX, "weapon poisons", 60, intArrayOf(187), Quests.DRUIDIC_RITUAL),
    SUPER_RESTORES(Kind.MIX, "super restores", 63, intArrayOf(3026, 3024), Quests.DRUIDIC_RITUAL),
    SUPER_DEFENCES(Kind.MIX, "super defences", 66, intArrayOf(163, 2442), Quests.DRUIDIC_RITUAL),
    ANTIFIRES(Kind.MIX, "antifires", 69, intArrayOf(2454, 2452), Quests.DRUIDIC_RITUAL),
    RANGING_POTIONS(Kind.MIX, "ranging potions", 72, intArrayOf(169, 2444), Quests.DRUIDIC_RITUAL),
    MAGIC_POTIONS(Kind.MIX, "magic potions", 76, intArrayOf(3042, 3040), Quests.DRUIDIC_RITUAL),
    ZAMORAK_BREWS(Kind.MIX, "Zamorak brews", 78, intArrayOf(189, 2450), Quests.DRUIDIC_RITUAL),
    SARADOMIN_BREWS(Kind.MIX, "Saradomin brews", 81, intArrayOf(6687, 6685), Quests.DRUIDIC_RITUAL),

    // Crafting: by the item made
    LEATHER_GLOVES(Kind.MAKE, "leather gloves", 1, intArrayOf(1059)),
    BALLS_OF_WOOL(Kind.MAKE, "balls of wool", 1, intArrayOf(1759)),
    BOWLS(Kind.MAKE, "unfired bowls", 8, intArrayOf(1791)),
    BOW_STRINGS(Kind.MAKE, "bow strings", 10, intArrayOf(1777)),
    GOLD_RINGS(Kind.MAKE, "gold rings", 5, intArrayOf(1635)),
    GOLD_AMULETS(Kind.MAKE, "gold amulets", 8, intArrayOf(1673)),
    LEATHER_BODIES(Kind.MAKE, "leather bodies", 14, intArrayOf(1129)),
    CUT_SAPPHIRES(Kind.MAKE, "cut sapphires", 20, intArrayOf(1607)),
    TIARAS(Kind.MAKE, "tiaras", 23, intArrayOf(5525)),
    CUT_EMERALDS(Kind.MAKE, "cut emeralds", 27, intArrayOf(1605)),
    HARDLEATHER_BODIES(Kind.MAKE, "hardleather bodies", 28, intArrayOf(1131)),
    VIALS(Kind.MAKE, "vials", 33, intArrayOf(229)),
    CUT_RUBIES(Kind.MAKE, "cut rubies", 34, intArrayOf(1603)),
    FISHBOWLS(Kind.MAKE, "fishbowls", 42, intArrayOf(6667)),
    CUT_DIAMONDS(Kind.MAKE, "cut diamonds", 43, intArrayOf(1601)),
    UNPOWERED_ORBS(Kind.MAKE, "unpowered orbs", 46, intArrayOf(567)),
    LANTERN_LENSES(Kind.MAKE, "lantern lenses", 49, intArrayOf(4542)),
    WATER_BATTLESTAVES(Kind.MAKE, "water battlestaves", 54, intArrayOf(1395)),
    EARTH_BATTLESTAVES(Kind.MAKE, "earth battlestaves", 58, intArrayOf(1399)),
    FIRE_BATTLESTAVES(Kind.MAKE, "fire battlestaves", 62, intArrayOf(1393)),
    AIR_BATTLESTAVES(Kind.MAKE, "air battlestaves", 66, intArrayOf(1397)),
    GREEN_DHIDE_VAMBRACES(Kind.MAKE, "green d'hide vambraces", 57, intArrayOf(1065)),
    GREEN_DHIDE_BODIES(Kind.MAKE, "green d'hide bodies", 63, intArrayOf(1135)),
    BLUE_DHIDE_VAMBRACES(Kind.MAKE, "blue d'hide vambraces", 66, intArrayOf(2487)),
    BLUE_DHIDE_BODIES(Kind.MAKE, "blue d'hide bodies", 71, intArrayOf(2499)),
    RED_DHIDE_VAMBRACES(Kind.MAKE, "red d'hide vambraces", 73, intArrayOf(2489)),
    RED_DHIDE_BODIES(Kind.MAKE, "red d'hide bodies", 77, intArrayOf(2501)),
    BLACK_DHIDE_VAMBRACES(Kind.MAKE, "black d'hide vambraces", 79, intArrayOf(2491)),
    BLACK_DHIDE_BODIES(Kind.MAKE, "black d'hide bodies", 84, intArrayOf(2503)),
    LIGHT_ORBS(Kind.MAKE, "light orbs", 87, intArrayOf(10973)),

    // Fletching: by the item made; a bow counts cut and again strung
    ARROW_SHAFTS(Kind.FLETCH, "arrow shafts", 1, intArrayOf(52)),
    HEADLESS_ARROWS(Kind.FLETCH, "headless arrows", 1, intArrayOf(53)),
    SHORTBOWS(Kind.FLETCH, "shortbows", 5, intArrayOf(50, 841)),
    LONGBOWS(Kind.FLETCH, "longbows", 10, intArrayOf(48, 839)),
    OAK_SHORTBOWS(Kind.FLETCH, "oak shortbows", 20, intArrayOf(54, 843)),
    OAK_LONGBOWS(Kind.FLETCH, "oak longbows", 25, intArrayOf(56, 845)),
    WILLOW_SHORTBOWS(Kind.FLETCH, "willow shortbows", 35, intArrayOf(60, 849)),
    WILLOW_LONGBOWS(Kind.FLETCH, "willow longbows", 40, intArrayOf(58, 847)),
    MAPLE_SHORTBOWS(Kind.FLETCH, "maple shortbows", 50, intArrayOf(64, 853)),
    MAPLE_LONGBOWS(Kind.FLETCH, "maple longbows", 55, intArrayOf(62, 851)),
    YEW_SHORTBOWS(Kind.FLETCH, "yew shortbows", 65, intArrayOf(68, 857)),
    YEW_LONGBOWS(Kind.FLETCH, "yew longbows", 70, intArrayOf(66, 855)),
    MAGIC_SHORTBOWS(Kind.FLETCH, "magic shortbows", 80, intArrayOf(72, 861)),
    MAGIC_LONGBOWS(Kind.FLETCH, "magic longbows", 85, intArrayOf(70, 859)),
    IRON_ARROWS(Kind.FLETCH, "iron arrows", 15, intArrayOf(884)),
    STEEL_ARROWS(Kind.FLETCH, "steel arrows", 30, intArrayOf(886)),
    MITHRIL_ARROWS(Kind.FLETCH, "mithril arrows", 45, intArrayOf(888)),
    ADAMANT_ARROWS(Kind.FLETCH, "adamant arrows", 60, intArrayOf(890)),
    RUNE_ARROWS(Kind.FLETCH, "rune arrows", 75, intArrayOf(892)),
    RUNE_CROSSBOWS(Kind.FLETCH, "rune crossbows", 69, intArrayOf(9465, 9185));

    /** Whether only a world with ServerConstants.SKILLING_LIKE_SLAYER gives it. */
    val added: Boolean get() = this > RUNE

    /** Whether a gather of [id] by [kind] from [node], where there is one, counts towards it. */
    fun counts(kind: Kind, id: Int, node: Node?): Boolean = kind == this.kind && id in ids && (nodes == null || node != null && node.id in nodes)

    private val verb: String get() = if (kind == Kind.SMITH && added) "Smith" else kind.verb

    /** The task without its count, as a Slayer task's "kill goblins": "mine iron ore", "run laps of the Agility Pyramid". */
    val doing: String get() = verb.replaceFirstChar(Char::lowercase) + (if (kind == Kind.LAP) " laps of " else " ") + noun

    /** The task's line: "Mine 200 iron ore", "Steal from fur stalls 60 times", "Run 20 laps of the Agility Pyramid". */
    fun describe(amount: Int): String = when (kind) {
        Kind.STALL -> "$verb $noun $amount times"
        Kind.LAP -> "$verb $amount laps of $noun"
        else -> "$verb $amount $noun"
    }
}
