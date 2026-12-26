package content.skill

import content.data.Quests
import content.skill.thieving.Pickpockets
import content.skill.thieving.Stall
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
    SMITH(Skills.SMITHING, "Smelt or smith");

    companion object {
        /** Broader horizons' kinds, which Rich pickings and the satchel leave alone. */
        val HORIZONS = setOf(LAP, BURN, COOK, SMITH)
    }
}

/**
 * The Skilling master's assignments: one resource each, at the level its skill needs, behind a quest where the
 * resource is ([quest]). [scale] shortens the count of a slow one (rare rocks and trees, Hunter, Farming's growth).
 */
enum class Target(val kind: Kind, val noun: String, val level: Int, val ids: IntArray, val quest: Quests? = null, val scale: Double = 1.0) {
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
    RUNE(Kind.SMITH, "rune bars or items", 85, intArrayOf(Items.RUNITE_BAR_2363), scale = 0.3);

    /** The task without its count, as a Slayer task's "kill goblins": "mine iron ore", "run laps of the Agility Pyramid". */
    val doing: String get() = kind.verb.replaceFirstChar(Char::lowercase) + (if (kind == Kind.LAP) " laps of " else " ") + noun

    /** The task's line: "Mine 200 iron ore", "Steal from fur stalls 60 times", "Run 20 laps of the Agility Pyramid". */
    fun describe(amount: Int): String = when (kind) {
        Kind.STALL -> "${kind.verb} $noun $amount times"
        Kind.LAP -> "${kind.verb} $amount laps of $noun"
        else -> "${kind.verb} $amount $noun"
    }
}
