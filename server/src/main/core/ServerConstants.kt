package core

import core.game.system.SystemShutdownHook
import core.game.world.map.Location
import core.tools.LogLevel
import core.tools.mysql.Database
import core.tools.secondsToTicks
import content.minigame.castlewars.CastleWars
import java.math.BigInteger
import java.util.*

/**
 * A class holding various variables for the server.
 * @author Ceikry
 */
class ServerConstants {
    companion object {
        var NOAUTH_DEFAULT_ADMIN: Boolean = true
        // academy: the game tick in milliseconds (600 is the real game; a bots-only dev world runs 50)
        @JvmField
        var TICK_MS: Long = (System.getenv("TICK_MS") ?: "600").toLong()

        @JvmField
        var CURRENT_SAVEFILE_VERSION = 6

        @JvmField
        var DAILY_ACCOUNT_LIMIT = 3

        @JvmField
        var REVENANT_POPULATION: Int = 30

        @JvmField
        var BOTS_INFLUENCE_PRICE_INDEX = true

        @JvmField
        var SHUTDOWN_HOOK: Thread = Thread(SystemShutdownHook())

        @JvmField
        var ALLOW_GUI: Boolean = false

        @JvmField
        var DATA_PATH: String? = null

        //path to the cache
        @JvmField
        var CACHE_PATH: String? = null

        //path for the server store
        @JvmField
        var STORE_PATH: String? = null

        //path for player saves
        @JvmField
        var PLAYER_SAVE_PATH: String? = null

        @JvmField
        var PLAYER_ATTRIBUTE_PATH = "ish"

        //path to the various config files, such as npc_spawns.json
        var CONFIG_PATH: String? = null

        @JvmField
        var GRAND_EXCHANGE_DATA_PATH: String? = null

        @JvmField
        var RDT_DATA_PATH: String? = null

        @JvmField
        var OBJECT_PARSER_PATH: String? = null

        @JvmField
        var SCRIPTS_PATH: String? = null

        @JvmField
        var DIALOGUE_SCRIPTS_PATH: String? = null

        @JvmField
        var LOGS_PATH: String? = null

        @JvmField
        var BOT_DATA_PATH: String? = null

        @JvmField
        var CELEDT_DATA_PATH: String? = null

        @JvmField
        var USDT_DATA_PATH: String? = null

        @JvmField
        var HDT_DATA_PATH: String? = null

        @JvmField
        var GDT_DATA_PATH: String? = null

        @JvmField
        var RSDT_DATA_PATH: String? = null

        @JvmField
        var ASDT_DATA_PATH: String? = null

        @JvmField
        var GRAFANA_PATH: String? = null

        // the max number of players: their indices are 14 bits on the wire (PlayerRenderer; 530's 11 held 2,000), 1 to
        // 16382 with 16383 the client's own slot and the list's end marker
        @JvmField
        var MAX_PLAYERS = 16000

        // the population the respawn timers of ground spawns and resources run to (530's 2,000 slots): from their
        // minimum on an empty world to their maximum at this many players, where they stay as a world holds more
        const val RESPAWN_FULL_WORLD = 2000

        //the max number of NPCs
        @JvmField
        var MAX_NPCS = 32000

        //the location where new players are placed on login.
        @JvmField
        var START_LOCATION: Location = Location(2524, 5002, 0)

        //Location for all home teleports/respawn location
        @JvmField
        var HOME_LOCATION: Location? = null

        //the name for the database
        @JvmField
        var DATABASE_NAME: String? = null

        //username for the database
        @JvmField
        var DATABASE_USER: String? = null

        //password for the database
        @JvmField
        var DATABASE_PASS: String? = null

        //address for the database
        @JvmField
        var DATABASE_ADDRESS: String? = null

        @JvmField
        var DATABASE_PORT: String? = null

        @JvmField
        var WRITE_LOGS: Boolean = false

        @JvmField
        var BANK_SIZE: Int = 496

        @JvmField
        var BANK_BOOTH_QUICK_OPEN: Boolean = false

        @JvmField
        var BANK_BOOTH_NOTE_ENABLED: Boolean = true

        @JvmField
        var BANK_BOOTH_NOTE_UIM: Boolean = true

        @JvmField
        var GE_AUTOSAVE_FREQUENCY = secondsToTicks(3600) //1 hour

        @JvmField
        var GE_AUTOSTOCK_ENABLED = false

        @JvmField
        var MS_SECRET_KEY = ""

        @JvmField
        var LOG_CUTSCENE = true

        @JvmField
        var RULES_AND_INFO_ENABLED = false

        @JvmField
        var WATCHDOG_ENABLED = true

        @JvmField
        var I_AM_A_CHEATER = false

        @JvmField
        var LOG_LEVEL = LogLevel.VERBOSE

        @JvmField
        var JAVA_VERSION = 8

        @JvmField
        var GRAFANA_LOGGING = true

        @JvmField
        var GRAFANA_TTL_DAYS = 7

        //location names for the ::to command.
        val TELEPORT_DESTINATIONS = arrayOf(
            arrayOf(Location.create(2974, 4383, 2), "corp", "corporal", "corporeal"),
            arrayOf(Location.create(2659, 2649, 0), "pc", "pest control", "pest"),
            arrayOf(Location.create(3293, 3184, 0), "al kharid", "alkharid", "kharid"),
            arrayOf(Location.create(3222, 3217, 0), "lumbridge", "lumby"),
            arrayOf(Location.create(3110, 3168, 0), "wizard tower", "wizards tower", "tower", "wizards"),
            arrayOf(Location.create(3083, 3249, 0), "draynor", "draynor village"),
            arrayOf(Location.create(3019, 3244, 0), "port sarim", "sarim"),
            arrayOf(Location.create(2956, 3209, 0), "rimmington"),
            arrayOf(Location.create(2965, 3380, 0), "fally", "falador"),
            arrayOf(Location.create(2895, 3436, 0), "taverley"),
            arrayOf(Location.create(3080, 3423, 0), "barbarian village", "barb"),
            arrayOf(Location.create(3213, 3428, 0), "varrock"),
            arrayOf(Location.create(3164, 3485, 0), "grand exchange", "ge"),
            arrayOf(Location.create(2917, 3175, 0), "karamja"),
            arrayOf(Location.create(2450, 5165, 0), "tzhaar"),
            arrayOf(Location.create(2795, 3177, 0), "brimhaven"),
            arrayOf(Location.create(2849, 2961, 0), "shilo village", "shilo"),
            arrayOf(Location.create(2605, 3093, 0), "yanille"),
            arrayOf(Location.create(2663, 3305, 0), "ardougne", "ardy"),
            arrayOf(Location.create(2450, 3422, 0), "gnome stronghold", "gnome"),
            arrayOf(Location.create(2730, 3485, 0), "camelot", "cammy", "seers"),
            arrayOf(Location.create(2805, 3435, 0), "catherby"),
            arrayOf(Location.create(2659, 3657, 0), "rellekka"),
            arrayOf(Location.create(2890, 3676, 0), "trollheim"),
            arrayOf(Location.create(2914, 3746, 0), "godwars", "gwd", "god wars"),
            arrayOf(Location.create(3180, 3684, 0), "bounty hunter", "bh"),
            arrayOf(Location.create(3272, 3687, 0), "clan wars", "clw"),
            arrayOf(Location.create(3090, 3957, 0), "mage arena", "mage", "magearena", "arena"),
            arrayOf(Location.create(3069, 10257, 0), "king black dragon", "kbd"),
            arrayOf(Location.create(3359, 3416, 0), "digsite"),
            arrayOf(Location.create(3488, 3489, 0), "canifis"),
            arrayOf(Location.create(3428, 3526, 0), "slayer tower", "slayer"),
            arrayOf(Location.create(3502, 9483, 2), "kalphite queen", "kq", "kalphite hive", "kalphite"),
            arrayOf(Location.create(3233, 2913, 0), "pyramid"),
            arrayOf(Location.create(3419, 2917, 0), "nardah"),
            arrayOf(Location.create(3482, 3090, 0), "uzer"),
            arrayOf(Location.create(3358, 2970, 0), "pollnivneach", "poln"),
            arrayOf(Location.create(3305, 2788, 0), "sophanem"),
            arrayOf(Location.create(2898, 3544, 0), "burthorpe", "burthorp"),
            arrayOf(Location.create(3088, 3491, 0), "edge", "edgeville"),
            arrayOf(Location.create(3169, 3034, 0), "bedabin"),
            arrayOf(Location.create(3565, 3289, 0), "barrows"),
            arrayOf(Location.create(3016, 3513, 0), "bkf", "black knights fortress"),
            arrayOf(Location.create(3052, 3481, 0), "monastery"),
            arrayOf(Location.create(1945, 4959, 0), "blast furnace", "blast"),
            arrayOf(Location.create(2408, 4449, 0), "zanaris"),
            arrayOf(Location.create(3656, 3517, 0), "ectofuntus", "ecto"),
            arrayOf(Location.create(2408, 4449, 0), "tower of life lower"),
            arrayOf(Location.create(2894, 4756, 0), "test area"),
            arrayOf(Location.create(2722, 4886, 0), "quest the golem 1"),
            arrayOf(Location.create(2704, 5349, 0), "dorgeshuun", "dorg"),
            arrayOf(Location.create(2711, 10132, 0), "brine rats"),
            arrayOf(Location.create(2328, 3677, 0), "piscatoris"),
            arrayOf(Location.create(2660, 3158, 0), "fishing trawler", "trawler"),
            arrayOf(Location.create(2800, 3667, 0), "mountain camp"),
            arrayOf(Location.create(2575, 3250, 0), "clocktower"),
            arrayOf(Location.create(2544, 3759, 0), "waterbirth"),
            arrayOf(Location.create(2899, 4450, 0), "dks"),
            arrayOf(CastleWars.lobbyBankArea.randomLoc, "cwars", "castle wars", "castle war", "castlewars", "castlewar", "castle")
        )

        @JvmField
        var DATABASE: Database? = null

        //if SQL is enabled
        @JvmField
        var MYSQL = true

        //the server name
        @JvmField
        var SERVER_NAME: String = ""

        /** academy: the default clan's owner where the group's worlds share one channel; blank: SERVER_NAME. */
        @JvmStatic
        var DEFAULT_CLAN: String = ""

        //the server's grand exchange name
        @JvmField
        var SERVER_GE_NAME: String = ""

        //The RSA_KEY for the server.
        @JvmField
        var EXPONENT = BigInteger("52317200263721308660411803146360972546561037484450290559823448967617618536819222494429186211525706853703641369936136465589036631055945454547936148730495933263344792588795811788941129493188907621550836988152620502378278134421731002382361670176785306598134280732756356458964850508114958769985438054979422820241")

        //The MODULUS for the server.
        @JvmField
        var MODULUS = BigInteger("96982303379631821170939875058071478695026608406924780574168393250855797534862289546229721580153879336741968220328805101128831071152160922518190059946555203865621183480223212969502122536662721687753974815205744569357388338433981424032996046420057284324856368815997832596174397728134370577184183004453899764051")

        @JvmField
        var DAILY_RESTART = false

        @JvmField
        var DISCORD_GE_WEBHOOK = ""

        @JvmField
        var DISCORD_MOD_WEBHOOK = ""

        @JvmField
        var DISCORD_OPENRSC_HOOK = ""

        @JvmField
        var PRELOAD_MAP = false

        @JvmField
        var USE_AUTH = false

        @JvmField
        var PERSIST_ACCOUNTS = false

        @JvmField
        var DRAGON_AXE_USE_OSRS_SPEC = false

        @JvmField
        var ENABLE_GLOBAL_CHAT = false

        @JvmField
        var MAX_PATHFIND_DISTANCE = 25

        @JvmField
        var XP_RATES = false
        // academy: the XP curve's exponent divisor (world.xp_curve_divisor): 7 is RuneScape's, 10 is LostCity's flatter curve
        @JvmField
        var XP_CURVE_DIVISOR: Double = 7.0
        // academy: skilling success per attempt, scaled (world.skill_success_multiplier): 1 is the real game, 2 is LostCity's feel
        @JvmField
        var SKILL_SUCCESS_MULTIPLIER: Double = 1.0
        // academy: the world's pace: about how many hours 99 in a skill takes (the preset's hours_to_max; platform.scaling.Preset, Scaling)
        @JvmField
        var HOURS_TO_MAX: Double = 0.0
        // academy: random events roll for players (world.random_events); off, only a forced one (::revent, the setup fixture) fires
        @JvmField
        var RANDOM_EVENTS: Boolean = false
        // academy: the worlds every server lists to clients, "id|name|ip|activity" each (world.world_list)
        @JvmField
        var WORLD_LIST: List<String> = emptyList()
        // academy: with use_auth on, the agent layer's first login of an unknown name registers it with the password given
        // (server.auto_register; platform.agent.Agents.credentials). A game client makes accounts only in its create window.
        @JvmField
        var AUTO_REGISTER: Boolean = false
        // academy: a world-wide experience multiplier (world.xp_multiplier); the per-player exp_multiplier stays 1-5
        @JvmField
        var XP_MULTIPLIER: Double = 1.0

        @JvmField
        var IRONMAN = false

        // academy: no Player stock to clear on a timer; this now sends each unstocked general-store sale to the GE bots
        @JvmField
        var PLAYER_STOCK_RECIRCULATE = true

        @JvmField
        var BOTSTOCK_LIMIT = 5000

        @JvmField
        var BETTER_AGILITY_PYRAMID_GP = false

        @JvmField
        var BETTER_DFS = false

        @JvmField
        var NEW_PLAYER_ANNOUNCEMENT = false

        @JvmField
        var INAUTHENTIC_CANDLELIGHT_RANDOM = false

        /** academy: the strange box random event (world.strange_box). Off, the Mysterious Old Man hands none out, and a
         *  box already held opens straight to a prize or drops away, and never multiplies */
        @JvmField
        var STRANGE_BOX = true

        /** academy: an update's countdown also says "Update in 3:00: ..." in chat (world.update_chat_line); off, the
         *  client's "System update in" timer alone says it */
        @JvmField
        var UPDATE_CHAT_LINE = true

        /** academy: whether a Zulrah kill leaves OSRS's scroll back to Zul-Andra on the island (world.zulrah_exit_scroll;
         *  content.boss.zulrah.Zulrah): off, players leave the shrine by their own teleport */
        @JvmField
        var ZULRAH_EXIT_SCROLL = true

        /** academy: coin shops price from the item's value (world.shop_prices_from_value), not its 2009 store price */
        @JvmField
        var SHOP_PRICES_FROM_VALUE = false

        /** academy: a closed economy's item values over the remap's (world.closed_economy_values; platform.market.ClosedEconomyValues):
         *  nothing bought from the bots or a coin shop turns into more coins than it cost, made into anything else or not */
        @JvmField
        var CLOSED_ECONOMY_VALUES = false
        /** academy: a Dungeoneering floor's start room holds one set for the whole party and a pack no arms or armour
         *  (world.dg_start_one_set; content.minigame.dungeoneering.StartRoom.party): off, the tables' two random pieces a
         *  member and the pack's tier-1 gear as well */
        @JvmField
        var DG_START_ONE_SET = false
        /** academy: whether a new Slayer or skilling task comes only from the masters, in person or by NPC Contact
         *  (world.tasks_in_person): on, no gem, ring, helmet, satchel, cape or hood offers "Get new task"; off, they all do */
        @JvmField
        var TASKS_IN_PERSON = false
        /** academy: whether the Skilling master's Green thumb protects only what is planted while on a Farming task
         *  (world.green_thumb_on_task; content.skill.GreenThumb); off, everything planted once it is bought */
        @JvmField
        var GREEN_THUMB_ON_TASK = false
        /** academy: whether armour traps the desert's heat, as in OSRS (world.desert_armour_heat;
         *  content.area.desert.DesertZone): off, a player in armour drinks as seldom as one in ordinary clothes */
        @JvmField
        var DESERT_ARMOUR_HEAT = true
        /** academy: whether a skilling task pays by the player's level in its skill, as the Slayer master of that level pays
         *  (world.skilling_points_by_level; content.skill.SkillingTasks.base); off, 10 points at every level */
        @JvmField
        var SKILLING_POINTS_BY_LEVEL = false
        /** academy: whether the Skilling master gives a skill's three highest tasks the player can do, seldom the same skill
         *  or task twice in a row (world.skilling_top_tiers; content.skill.TopTiers); off, any task, weighted towards their level */
        @JvmField
        var SKILLING_TOP_TIERS = false
        /** academy: whether the Skilling master's tasks are as rewarding and as mixed as a Slayer master's (world.skilling_like_slayer;
         *  content.skill.LikeSlayer): many more of them, in every skill's eight highest, about as long as each other, up to 15 points
         *  by the level and a tenth of their XP again on finishing. It takes the place of SKILLING_TOP_TIERS and SKILLING_POINTS_BY_LEVEL */
        @JvmField
        var SKILLING_LIKE_SLAYER = false
        /** academy: the least a skilling task pays at any level, before the preset's slayer_points and the streak's bonus
         *  (world.skilling_points_least; content.skill.SkillingTasks.base) */
        @JvmField
        var SKILLING_POINTS_LEAST = 1
        /** academy: what a task swapped for an easier one pays, before the same two (world.skilling_points_easier;
         *  content.skill.LikeSlayer.easier): Turael's 1 unless set, whatever SKILLING_POINTS_LEAST is */
        @JvmField
        var SKILLING_POINTS_EASIER = 1
        /** academy: whether each reward has one home and OSRS's price (world.one_home_rewards; content.skill.slayer.RewardHomes):
         *  the Slayer masters sell what helps in a fight, the Skilling master what helps gathering; off, both sell every
         *  container and belt for either points */
        @JvmField
        var ONE_HOME_REWARDS = false
        /** academy: whether a kill's drops are picked up by hand (world.no_auto_loot; content.skill.slayer.RewardHomes): the
         *  containers' top tiers and the Gold accumulator do something else than loot; off, they take drops by themselves */
        @JvmField
        var NO_AUTO_LOOT = false
        /** academy: whether the Skilling master's satchel banks what is stolen on a Thieving task, as it does the other skills'
         *  resources (world.satchel_thieving; content.skill.Satchel.stolen); off, it goes to the inventory */
        @JvmField
        var SATCHEL_THIEVING = true
        /** academy: the most, in percent, the satchel's bonus haul chance grows to, 0.5 a task in a row from 1
         *  (world.satchel_bonus_max, 1 to 100; content.skill.Satchel.bonusChance) */
        @JvmField
        var SATCHEL_BONUS_MAX = 15
        /** academy: the least, in percent of the guide, the world's bots keep between it and their exchange prices, either way:
         *  they sell at that much over it or more, and buy at that much under it or less (world.ge_bot_margin, 0 to 25;
         *  platform.market.BotMarket.caps). 0: their market makers quote as close to the guide as an item's trade allows */
        @JvmField
        var GE_BOT_MARGIN = 0
        /** academy: whether the Void Knights sell Korasi's sword (world.korasi_sword; content.minigame.pestcontrol.KorasiReward):
         *  one to a player, and Pest Control points held to 4,000, as in OSRS, not 500, as its price is past that */
        @JvmField
        var KORASI_SWORD = false
        /** academy: whether the random events pay what they pay in OSRS today, and come as seldom, every one to two hours
         *  (world.osrs_random_rewards; content.event.random.OsrsRewards); off, the tables they had, every 30 to 90 minutes */
        @JvmField
        var OSRS_RANDOM_REWARDS = false
        /** academy: whether the loot whose odds were far from OSRS's has OSRS's (world.osrs_loot_odds): five marks'
         *  pockets (content.skill.thieving.OsrsPickpockets), the Fishing Trawler's key halves and caskets and the crystal chest; off, as it was */
        @JvmField
        var OSRS_LOOT_ODDS = false
        /** academy: whether the crystal chest has OSRS's odds (world.osrs_crystal_chest; content.area.taverley.CrystalChestPlugin);
         *  a world that doesn't say goes by world.osrs_loot_odds */
        @JvmField
        var OSRS_CRYSTAL_CHEST = false

        /** academy: whether a thief who is caught is stunned for as long as in OSRS (world.osrs_thieving_stuns,
         *  content.skill.thieving.ThiefStun): 4.8 seconds for most marks; off, 3 */
        @JvmField
        var OSRS_THIEVING_STUNS = false
        /** academy: whether the Barrows chest goes by OSRS's reward potential (world.osrs_barrows_chest;
         *  content.minigame.barrows.BarrowsPotential): its runes, bolt racks and rarer loot by the combat levels killed, and
         *  nothing for a player who killed nothing; off, every roll from the whole table */
        @JvmField
        var OSRS_BARROWS_CHEST = false
        /** academy: whether Barrows totems are as in RuneScape 3 (world.authentic_barrows_totems): 1 in 20 less the brothers killed a
         *  roll of the chest without a brother's piece (content.minigame.barrows.RewardChest), and their exchange guide set
         *  once to 35,000 (platform.market.TotemGuide); off, about 1 in 13 however many fell, the guide as it is */
        @JvmField
        var AUTHENTIC_BARROWS_TOTEMS = false
        /** academy: whether a random event that waits to be spoken to can be ignored, as in OSRS (world.optional_random_events;
         *  content.event.random.OptionalEvents): it leaves after a minute, or when dismissed, and one that takes its player somewhere asks first; off, it waits three
         *  minutes and then punishes, or takes its player at once */
        @JvmField
        var OPTIONAL_RANDOM_EVENTS = false
        /** academy: whether a level up's jingle is a sound effect (world.level_up_sound_effect): heard at the player's sound effects
         *  volume, the music on or off; off, at the music's, as in OSRS. Every other jingle stays the music's */
        @JvmField
        var LEVEL_UP_SOUND_EFFECT = false
        /** academy: whether Hunter goes at the real game's pace (world.hunter_osrs_pace; content.skill.hunter.HunterPace): a set trap
         *  looks for creatures and draws them in, caught ones are back sooner, and a deadfall stands beside other traps; off, the
         *  source engine's, whose creatures seldom make for a trap */
        @JvmField
        var HUNTER_OSRS_PACE = false
        /** academy: whether run energy drains and comes back as in OSRS (world.osrs_run_energy;
         *  core.game.node.entity.player.link.OsrsRunEnergy): Agility slows the drain and the refill is slower; off, the source
         *  engine's, whose drain takes no notice of Agility */
        @JvmField
        var OSRS_RUN_ENERGY = false
        /** academy: whether the Culinaromancer's Chest sells its gloves at OSRS's prices (world.osrs_glove_prices;
         *  content.area.lumbridge.CulinomancerShop): 130% of their value, 130,000 coins for the Barrows gloves; off, 2009's 100,000 */
        @JvmField
        var OSRS_GLOVE_PRICES = false
        /** academy: whether the Culinaromancer's Chest waits for Recipe for Disaster's frozen feast, as in OSRS: no shop and no
         *  bank before (world.rfd_chest_needs_quest); off, its bank is anyone's and 18 quest points open each tier without the quest */
        @JvmField
        var RFD_CHEST_NEEDS_QUEST = false
        /** academy: whether every staff power is an administrator's alone (world.admin_only_powers; platform.live.AdminOnly): a
         *  moderator has a crown and a player's rights, and players are shown no commands; off, moderators mute, ban and
         *  teleport to players, and so does every character of a staff login */
        @JvmField
        var ADMIN_ONLY_POWERS = false
        /** academy: the staff portal's Player reports tab (world.player_reports): an administrator reads the world's bug
         *  reports and feature requests from its outbox and marks them handled (platform.live.PlayerReports), for a host
         *  whose reports stay on it (no reports_s3) */
        @JvmField
        var PLAYER_REPORTS = false
        /** academy: the staff portal's Players, Bot watch and Gold tabs (world.staff_tools): account controls, players who
         *  play like a script flagged, and each player's net worth with where it came from (platform.live.StaffTools) */
        @JvmField
        var STAFF_TOOLS = false
        /** academy: whether the portal's Bot watch starts on where the staff tools are (world.bot_watch): off, no click is
         *  looked at until an owner turns it on in the portal's settings */
        @JvmField
        var BOT_WATCH = true

        /** academy: the three holidays as one yearly event each (world.holiday_seasons; content.event.holiday.Seasons):
         *  the holiday rares come from training in their season and from nothing else in the world. Off, the holiday
         *  switches below, the hard clue's discontinued roll and the Questing shop's holiday items stay as they are */
        @JvmField
        var HOLIDAY_SEASONS = false
        /** academy: the time zone whose midnight starts and ends a season (world.holiday_zone); blank, the system's */
        @JvmField
        var HOLIDAY_ZONE = ""

        @JvmField
        var HOLIDAY_EVENT_RANDOMS = false

        @JvmField
        var FORCE_HALLOWEEN_EVENTS = false

        @JvmField
        var FORCE_CHRISTMAS_EVENTS = false

        @JvmField
        var FORCE_EASTER_EVENTS = false

        @JvmField
        var APRIL_FOOLS_EVENT = false

        @JvmField
        var FORCE_APRIL_FOOLS = false

        @JvmField
        var RUNECRAFTING_FORMULA_REVISION = 530

        @JvmField
        var ENHANCED_DEEP_WILDERNESS = false

        @JvmField
        var WILDERNESS_EXCLUSIVE_LOOT = false

        @JvmField
        var SHOOTING_STAR_RING = false

        @JvmField
        var SECOND_BANK = false

        @JvmField
        var PLAYER_COMMANDS = false

        @JvmField
        var BOOSTED_TRAWLER_REWARDS = false

        @JvmField
        var STARTUP_MOMENT = Calendar.getInstance()

        @JvmField
        var CONNECTIVITY_CHECK_URL = "https://google.com,https://2009scape.org"

        @JvmField
        var CONNECTIVITY_TIMEOUT = 500

        @JvmField
        var WEBSOCKET_ENABLED = false

        @JvmField
        var WEBSOCKET_PORT = 0

        /** The page origins the browser transport accepts (server.websocket_origins, comma-separated; none: no browser). */
        @JvmField
        var WEBSOCKET_ORIGINS: Set<String> = emptySet()

        @JvmField
        var WEBSOCKET_TLS_ENABLED = false

        @JvmField
        var WEBSOCKET_TLS_KEYSTORE_PATH = ""

        @JvmField
        var WEBSOCKET_TLS_KEYSTORE_PASSWORD = ""
    }
}
