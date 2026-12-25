package platform.bots.world

import content.skill.fishing.FishingSpot
import content.skill.mining.MiningNode
import content.skill.woodcutting.WoodcuttingNode
import core.game.container.Container
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.info.login.PlayerSaver
import core.game.node.entity.player.link.request.trade.TradeModule
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.config.ServerConfigParser
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import org.json.simple.JSONObject
import platform.bots.BotExchange
import platform.bots.BotTrade
import platform.bots.minigames.BotNames
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Crowd
import platform.bots.minigames.Gear
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.PopulationController
import platform.bots.minigames.Route
import platform.bots.minigames.Scan
import kotlin.math.abs
import kotlin.random.Random

/**
 * Residents of the everyday world: scripted players who are always logged in at the
 * Grand Exchange and at six banks, as the minigames' bots are at theirs. `world_bots` (default 68, with the
 * `minigame_bots` switch) are shared out by [Home.share], most where upstream's own bots are few (the Grand Exchange,
 * Edgeville, Falador), fewest where they already stand (Draynor's willows, Lumbridge, Varrock west bank); Al Kharid's
 * bank is the seventh home.
 * Each resident is a trader ([BotTrade]: a purse and stock by level, a real trade for whoever asks) and answers when
 * spoken to ([platform.bots.BotTalk]); beyond that it is one of:
 * - a [Role.CROWD] bot: the place's [Crowd] (stands about, runs to the bank, chats, advertises its stock);
 * - a [Role.SKILLER] (banks only): trips from the bank to a resource near it and back, mining, chopping or fishing with
 *   the handlers a person's click runs, at any level from 1 to 99 with the tool and armour its levels allow. It gives
 *   way: a rock, tree or fishing spot a person stands at is left alone, and one a person walks up to is given up
 *   (rule A3). What it gathers it banks; the tradeable part becomes notes it will sell. It picks nothing up, ever.
 *   Some trips end at a furnace or a range ([Make]): the ore is smelted or the fish cooked before the bank. A trip
 *   of [Skills.ATTACK] is combat training ([train]) on monsters half its level at most that nobody else is fighting.
 * - a [Role.TRAVELLER] (about one in eight, any home): one of the place's crowd for a few minutes, then a walk to
 *   another town to be one of its crowd ([road]).
 * - a [Role.EXCHANGER] (Grand Exchange only): now and then it walks to a clerk and places a small real offer from its
 *   stock or for something it wants ([BotExchange]), and later walks back to collect it.
 * While nobody is within [Crowd.reach] tiles of a place its residents stand still. A resident logs out after a while
 * and another logs in, so the faces change.
 */
object WorldBots : PopulationController("world") {
    enum class Role { CROWD, SKILLER, EXCHANGER, TRAVELLER }

    /** What a trip's haul is made into on the way back: smelted (Smithing) at the furnace or cooked (Cooking) on the range near [at]. */
    class Make(val skill: Int, val at: Location) {
        var station: Scenery? = null
    }

    /**
     * A trip: the skill, where its rocks, trees or spots are (within [radius] tiles), and the levels a bot goes between.
     * A trip of [Skills.ATTACK] is combat training on whatever stands there to be fought.
     */
    class Trip(val skill: Int, val at: Location, val radius: Int, val minLevel: Int = 1, val maxLevel: Int = 99, val make: Make? = null) {
        var sites: List<Location> = emptyList()
        var scanned = -10_000
    }

    class Home(val name: String, val share: Int, val area: ZoneBorders, val bank: Location, val trips: List<Trip>, chat: List<String>) {
        val centre: Location = Location((area.southWestX + area.northEastX) / 2, (area.southWestY + area.northEastY) / 2, 0)
        /** Where a person walks from to every spot: the bank, or the centre where the bank is upstairs (Lumbridge's). */
        val origin: Location = if (bank.z == centre.z) bank else centre
        private val onBankFloor = bank.z == centre.z
        val crowd = Crowd(centre, { listOf(spot()) }, bank, chat, ADVERTS,
            publicSpot = true, approach = if (onBankFloor) ::approach else null)

        fun free(at: Location, bot: MinigameBot? = null): Boolean =
            area.insideBorder(at) && RegionManager.getLocalPlayers(at, 0).none { it !== bot?.player } &&
                RegionManager.getLocalNPCs(at, 0).isEmpty() && standable(at)

        fun approach(bot: MinigameBot, goal: Location, reach: Int) =
            BankApproach.arrive(this, bot, goal, reach)

        var crowdBots: List<MinigameBot> = emptyList()

        /**
         * A tile of [area] a bot logs in at or stands on: open floor a person walks to from [origin] (a free tile behind
         * the booths passes the area's own check).
         */
        fun spot(): Location {
            repeat(20) {
                val at = area.randomWalkableLoc
                if (free(at)) return at
            }
            // Try the whole public floor before falling back in a completely filled bank.
            for (x in area.southWestX..area.northEastX) for (y in area.southWestY..area.northEastY) {
                val at = Location(x, y, origin.z)
                if (free(at)) return at
            }
            return origin
        }

        fun standable(at: Location): Boolean = RegionManager.isTeleportPermitted(at) &&
            core.game.world.map.path.Pathfinder.find(origin, at).let { it.isSuccessful && !it.isMoveNear }
    }

    private val ADVERTS = listOf("Looking for a clan, any lvl", "Anyone want to train together?", "Anyone doing clan wars later?", "Castle wars anyone? going soon")
    private val BANK_CHAT = listOf("brb", "bank is packed", "one more inv", "lol", "gz", "what lvl for yews?", "back to it", "this takes forever", "hi all",
        "anyone else lagging?", "nearly lvl", "full inv again", "nice", "wb", "so close to 60", "i need a better pickaxe", "anyone know a good fishing spot?", "afk a sec")
    private val GE_CHAT = listOf("ge prices are mad today", "sold!", "cmon buy", "lol", "brb bank", "what should i flip", "nice", "how long do offers take",
        "need 2k more", "gz", "anyone doing clues?", "my offer finally went", "who buys this stuff", "clerk pls", "prices went up again", "hi all",
        "anyone selling food?", "waiting on an offer", "this place is packed", "undercut again ffs")

    private val GE = Home("ge", 22, ZoneBorders(3155, 3480, 3174, 3499), Location(3169, 3490, 0), emptyList(), GE_CHAT)
    val HOMES = listOf(
        GE,
        Home("edgeville", 10, ZoneBorders(3091, 3488, 3098, 3499), Location(3094, 3491, 0), listOf(
            Trip(Skills.WOODCUTTING, Location(3087, 3476, 0), 12), Trip(Skills.FISHING, Location(3105, 3430, 0), 10, 20, make = Make(Skills.COOKING, Location(3079, 3495, 0))),
            Trip(Skills.MINING, Location(3081, 3421, 0), 8), Trip(Skills.ATTACK, Location(3081, 3418, 0), 10, 15, 60)), BANK_CHAT), // the barbarians of Barbarian Village
        Home("falador", 9, ZoneBorders(3008, 3353, 3020, 3362), Location(3013, 3356, 0), listOf(Trip(Skills.WOODCUTTING, Location(3000, 3373, 0), 14)), BANK_CHAT),
        Home("varrock", 8, ZoneBorders(3181, 3428, 3190, 3446), Location(3185, 3440, 0), listOf(
            Trip(Skills.MINING, Location(3181, 3371, 0), 10), Trip(Skills.WOODCUTTING, Location(3160, 3415, 0), 14),
            Trip(Skills.ATTACK, Location(3175, 3427, 0), 7, 30, 70)), BANK_CHAT), // the guards at the west gate
        Home("lumbridge", 6, ZoneBorders(3217, 3212, 3226, 3225), Location(3208, 3220, 2), listOf(
            Trip(Skills.WOODCUTTING, Location(3193, 3243, 0), 14), Trip(Skills.FISHING, Location(3242, 3152, 0), 10), // (the castle's range is the cook's until his quest is done)
            Trip(Skills.MINING, Location(3227, 3147, 0), 8, make = Make(Skills.SMITHING, Location(3226, 3254, 0))),
            Trip(Skills.ATTACK, Location(3247, 3240, 0), 10, 1, 30), Trip(Skills.ATTACK, Location(3258, 3270, 0), 10, 1, 40)), BANK_CHAT), // goblins over the bridge, the cow field
        Home("catherby", 4, ZoneBorders(2806, 3436, 2813, 3441), Location(2809, 3439, 0), listOf(
            Trip(Skills.FISHING, Location(2837, 3432, 0), 15, make = Make(Skills.COOKING, Location(2816, 3443, 0))),
            Trip(Skills.FISHING, Location(2845, 3429, 0), 14)), BANK_CHAT),
        Home("draynor", 5, ZoneBorders(3088, 3240, 3097, 3248), Location(3092, 3243, 0), listOf(
            Trip(Skills.FISHING, Location(3087, 3229, 0), 8), Trip(Skills.WOODCUTTING, Location(3087, 3234, 0), 7, 30)), BANK_CHAT),
        // the classic loops: iron from the mine up the road smelted at the furnace, shrimps cooked on the range, the palace's warriors
        Home("alkharid", 8, ZoneBorders(3269, 3161, 3272, 3173), Location(3269, 3167, 0), listOf(
            Trip(Skills.MINING, Location(3299, 3300, 0), 14, 15, make = Make(Skills.SMITHING, Location(3275, 3186, 0))),
            Trip(Skills.FISHING, Location(3270, 3145, 0), 12, make = Make(Skills.COOKING, Location(3272, 3181, 0))),
            Trip(Skills.ATTACK, Location(3293, 3173, 0), 9, 10, 50)), BANK_CHAT),
    )

    // pickaxes and hatchets, bronze to rune, with the level each is used from
    private val PICKAXES = listOf(1265 to 1, 1267 to 1, 1269 to 6, 1273 to 21, 1271 to 31, 1275 to 41)
    private val HATCHETS = listOf(1351 to 1, 1349 to 1, 1353 to 6, 1355 to 21, 1357 to 31, 1359 to 41)
    private const val NET = 303; private const val ROD = 307; private const val FLY_ROD = 309; private const val POT = 301; private const val HARPOON = 311
    private const val BAIT = 313; private const val FEATHERS = 314

    /** the home the next bot logs in at: chosen as [spawnArea] is read, used by [newProfile] and [dress] */
    private var next: Home = GE
    private var swept = false

    override fun population(): Int = MinigameBots.countOverride[key] ?: ServerConfigParser.tomlData?.getLong("world.world_bots", DEFAULT.toLong())?.toInt() ?: DEFAULT

    /** the homes' shares added up */
    const val DEFAULT = 68

    fun home(bot: MinigameBot): Home = bot.memory["w:home"] as? Home ?: GE
    fun role(bot: MinigameBot): Role = Role.valueOf(bot.profile.role)

    override fun spawnLoc(): Location = spawnArea.let { next.spot() }

    /** The home shortest of its share. */
    override val spawnArea: ZoneBorders get() {
        val total = HOMES.sumOf { it.share }.toDouble()
        val want = population()
        next = HOMES.maxByOrNull { h -> h.share / total * want - bots.count { !it.retiring && home(it) === h } } ?: GE
        return next.area
    }

    override fun peopleAround() = HOMES.any { it.crowd.awake(this) }
    /** Not logged out in the middle of a trade or a fight. */
    override fun committed(bot: MinigameBot) = TradeModule.getExtension(bot.player) != null || bot.player.properties.combatPulse.isAttacking

    override fun newProfile(): BotProfile {
        val role = when {
            Random.nextInt(100) < 12 -> Role.TRAVELLER
            next === GE -> if (Random.nextInt(100) < 35) Role.EXCHANGER else Role.CROWD
            else -> if (Random.nextInt(100) < 55) Role.SKILLER else Role.CROWD
        }
        // from a new account to a maxed one
        val lv = Random.nextInt(1, 100)
        val levels = HashMap(Levels.combat((lv * 4 / 5).coerceAtLeast(3)))
        for (s in intArrayOf(Skills.MINING, Skills.WOODCUTTING, Skills.FISHING, Skills.SMITHING, Skills.COOKING)) levels[s] = Levels.around(lv, 12)
        return BotProfile(role.name, levels, Levels.tierFor(levels[Skills.ATTACK] ?: 1, levels[Skills.DEFENCE] ?: 1), 0.0, Competence.roll())
    }

    override fun dress(bot: MinigameBot) {
        bot.memory["w:home"] = next
        val p = bot.player
        Gear.dress(p, bot.profile.gearTier, ranged = Random.nextInt(5) == 0, helm = Random.nextBoolean())
        if (role(bot) == Role.SKILLER) {
            val trip = next.trips.filter { bot.level(it.skill) in it.minLevel..it.maxLevel }.randomOrNull()
            if (trip != null) { bot.memory["w:trip"] = trip; tools(bot, trip.skill) }
        }
        BotTrade.enlist(bot)
    }

    /** The tools a trip needs, the best the bot's level uses; they are its own, never sold. */
    private fun tools(bot: MinigameBot, skill: Int) {
        val lv = bot.level(skill)
        val ids = when (skill) {
            Skills.ATTACK -> { restock(bot); Gear.FOOD.toList() }
            Skills.MINING -> listOf(PICKAXES.last { it.second <= lv }.first)
            Skills.WOODCUTTING -> listOf(HATCHETS.last { it.second <= lv }.first)
            else -> listOfNotNull(NET, ROD.takeIf { lv >= 5 }, FLY_ROD.takeIf { lv >= 20 }, HARPOON.takeIf { lv >= 35 }, POT.takeIf { lv >= 40 })
        }
        val inv = bot.player.inventory
        if (skill != Skills.ATTACK) for (id in ids) if (!inv.contains(id, 1)) inv.add(Item(id))
        if (skill == Skills.FISHING && lv >= 5 && !inv.contains(BAIT, 1)) { inv.add(Item(BAIT, 500)); if (lv >= 20) inv.add(Item(FEATHERS, 500)) }
        BotTrade.keeps(bot).addAll(ids + listOf(BAIT, FEATHERS))
    }

    /** A fighter's food, topped up at the bank: its own, never sold. */
    private fun restock(bot: MinigameBot) {
        val inv = bot.player.inventory
        val short = 8 - Gear.FOOD.sumOf { inv.getAmount(it) }
        if (short > 0) inv.add(Item(Gear.foodFor(bot.profile.gearTier), short))
    }

    /** the people online, read once a tick */
    private var persons: List<core.game.node.entity.player.Player> = emptyList()

    override fun organise() {
        persons = people()
        if (!swept) { swept = true; if (!platform.relay.Crossing.coming) BotExchange.sweep() } // else once the server before this one trades no more
        for (h in HOMES) h.crowdBots = bots.filter { home(it) === h && role(it) != Role.SKILLER }
    }

    override fun leaving(bot: MinigameBot) {
        (bot.memory.remove("ge:placed") as? BotExchange.Placed)?.let { BotExchange.collect(bot, it) }
    }

    /**
     * The residents as they stand, for the server after this one (platform.relay.Crossing): someone who plays on through an
     * update has the same people about them. Who each is, wears, carries and wants, its town and its trip; what it was in the
     * middle of it decides anew.
     */
    fun written(): List<JSONObject> = bots.filter { it.player.isActive && !it.retiring }.map { bot ->
        val p = bot.player; val f = bot.profile; val l = p.location
        fun items(c: Container) = c.toArray().withIndex().filter { it.value != null }.map { (slot, i) -> listOf(slot, i.id, i.amount) }
        JSONObject().also { o ->
            o["name"] = bot.name; o["at"] = listOf(l.x, l.y, l.z); o["faces"] = p.direction.ordinal
            o["role"] = f.role; o["levels"] = f.levels.map { listOf(it.key, it.value) }; o["tier"] = f.gearTier; o["aggression"] = f.aggression; o["competence"] = f.competence.name
            PlayerSaver(p).saveAppearance(o)
            o["worn"] = items(p.equipment); o["carried"] = items(p.inventory)
            val home = home(bot)
            o["home"] = home.name; o["to"] = (bot.memory["w:to"] as? Home)?.name; o["leg"] = bot.memory["w:leg"]
            o["trip"] = home.trips.indexOf(bot.memory["w:trip"])
            o["keeps"] = BotTrade.keeps(bot).toList(); o["wants"] = BotTrade.wants(bot).map { it.id }
        }
    }

    /** The residents of the server before this one ([written]), in place of those this one began with. */
    @Suppress("UNCHECKED_CAST")
    fun carryOn(residents: List<JSONObject>) {
        if (residents.isEmpty() || !MinigameBots.enabled) return
        clear()
        fun ints(v: Any?) = (v as List<Number>).map { it.toInt() }
        for (o in residents) try {
            val (x, y, z) = ints(o["at"])
            val home = HOMES.firstOrNull { it.name == o["home"] } ?: continue
            val name = o["name"] as String
            BotNames.take(name)
            val bot = login(Location(x, y, z), name, BotProfile(o["role"] as String, (o["levels"] as List<*>).associate { ints(it).let { (s, n) -> s to n } },
                (o["tier"] as Number).toInt(), (o["aggression"] as Number).toDouble(), Competence.valueOf(o["competence"] as String)))
            val p = bot.player
            for ((to, from) in listOf(p.equipment to "worn", p.inventory to "carried")) for (i in o[from] as List<*>) ints(i).let { (slot, id, n) -> to.replace(Item(id, n), slot) }
            p.appearance.parse(o["appearance"] as JSONObject)
            p.appearance.sync()
            p.direction = Direction.values()[(o["faces"] as Number).toInt()]
            bot.memory["w:home"] = home
            HOMES.firstOrNull { it.name == o["to"] }?.let { bot.memory["w:to"] = it; bot.memory["w:legAt"] = bot.now }
            home.trips.getOrNull((o["trip"] as Number).toInt())?.let { bot.memory["w:trip"] = it }
            (o["leg"] as? String)?.let { leg(bot, it) }
            BotTrade.carryOn(bot, ints(o["keeps"]), ints(o["wants"]))
            bot.acted(Random.nextInt(0, 5))
        } catch (e: Exception) { MinigameBots.failed("$key ${o["name"]}", e) }
    }

    override fun think(bot: MinigameBot) {
        val home = home(bot)
        if (TradeModule.getExtension(bot.player) == null) BankApproach.watch(bot)
        when (role(bot)) {
            Role.CROWD -> home.crowd.think(bot, this, home.crowdBots)
            Role.EXCHANGER -> {
                if (BotTrade.think(bot)) return
                if (home.crowd.awake(this) && bot.ready() && !bot.busy() && exchange(bot)) return
                home.crowd.think(bot, this, home.crowdBots)
            }
            Role.TRAVELLER -> road(bot, home)
            Role.SKILLER -> {
                if (BotTrade.think(bot)) return
                if (!home.crowd.awake(this)) return
                // a fighter eats in the middle of its fight
                if ((bot.memory["w:trip"] as? Trip)?.skill == Skills.ATTACK && platform.bots.minigames.Pvp.sustain(bot, *Gear.FOOD)) return
                // A fishing or woodcutting pulse can keep a resident busy for a whole bag.
                // Release the spot on the visitor's arrival, before the busy check.
                if (home.bank.z > home.origin.z && bot.memory["w:leg"] == "back") rememberStairs(bot)
                releaseSpot(bot)
                if (!bot.ready() || bot.busy()) return
                val leaveAt = bot.memory.getOrPut("w:leaveAt") { bot.now + Random.nextInt(3000, 9000) } as Int
                if (bot.now > leaveAt) { bot.retiring = true; return }
                bot.closeInterfaces()
                skill(bot, home)
                bot.acted()
            }
        }
    }

    // ---- the Grand Exchange -------------------------------------------------------------------------------------------

    private var clerks: List<NPC>? = null
    private fun clerks(): List<NPC> = clerks?.takeIf { it.isNotEmpty() }
        ?: RegionManager.getLocalNPCs(GE.centre, 16).filter { it.name.contains("clerk", true) }.also { clerks = it }

    /** To a clerk when an offer is due: to place one, or to collect the one placed. True while that has the bot's attention. */
    private fun exchange(bot: MinigameBot): Boolean {
        val due = bot.memory.getOrPut("ge:next") { bot.now + Random.nextInt(40, 250) } as Int
        if (bot.now < due) return false
        val here = bot.player.location
        val clerk = clerks().minByOrNull { abs(it.location.x - here.x) + abs(it.location.y - here.y) } ?: return false
        if (!GE.approach(bot, clerk.location, 3)) { bot.task = "walking to a clerk"; bot.acted(); return true }
        bot.player.faceLocation(clerk.location)
        val placed = bot.memory.remove("ge:placed") as? BotExchange.Placed
        if (placed != null) {
            bot.task = "collecting an offer"
            BotExchange.collect(bot, placed)
            bot.memory["ge:next"] = bot.now + Random.nextInt(60, 200)
        } else {
            bot.task = "placing an offer"
            BotExchange.place(bot)?.let { bot.memory["ge:placed"] = it }
            bot.memory["ge:next"] = bot.now + Random.nextInt(250, 700)
        }
        bot.acted(Random.nextInt(4, 10))
        return true
    }

    // ---- travellers ---------------------------------------------------------------------------------------------------

    /** ticks a walk between towns may take before the traveller gives up (and another resident logs in) */
    private const val ROAD_TICKS = 1500

    /**
     * A traveller stands about a town as one of its crowd for a few minutes, then walks to another (the world
     * planner's road, gates and doors and all) and is one of that town's crowd. On the road it walks only while a
     * person is near enough to see it.
     */
    internal fun road(bot: MinigameBot, home: Home) {
        val to = bot.memory["w:to"] as? Home
        if (to == null) {
            val until = bot.memory.getOrPut("w:stay") { bot.now + Random.nextInt(300, 900) } as Int
            if (bot.now < until || bot.memory["crowd:partner"] != null || TradeModule.getExtension(bot.player) != null) return home.crowd.think(bot, this, home.crowdBots)
            bot.memory.remove("w:stay")
            bot.memory["w:to"] = HOMES.filter { it !== home && it.centre.withinDistance(home.centre, 230) }.randomOrNull() ?: return
            bot.memory["w:legAt"] = bot.now
            return
        }
        if (BotTrade.think(bot)) return
        val here = bot.player.location
        if (!bot.ready() || persons.none { it.location.withinDistance(here, home.crowd.reach) }) return
        if (bot.near(to.centre, 8)) {
            bot.memory["w:home"] = to
            for (k in listOf("w:to", "crowd:spot", "crowd:leg", "crowd:until")) bot.memory.remove(k)
            return
        }
        bot.task = "travelling to ${to.name}"
        if (bot.now - (bot.memory["w:legAt"] as? Int ?: bot.now) > ROAD_TICKS) { bot.retiring = true; return }
        Route.go(bot, to.centre, 6)
        bot.acted()
    }

    // ---- skilling trips -----------------------------------------------------------------------------------------------

    internal fun skill(bot: MinigameBot, home: Home) {
        val trip = bot.memory["w:trip"] as? Trip ?: return home.crowd.think(bot, this, home.crowdBots)
        val inv = bot.player.inventory
        when (bot.memory["w:leg"] ?: "out") {
            "out" -> {
                if (inv.freeSlots() == 0) { leg(bot, if (trip.make != null) "make" else "back"); return }
                if (home.bank.z > home.origin.z && descend(bot)) return
                if (!bot.near(trip.at, trip.radius)) { bot.task = "heading out"; travel(bot, trip.at, (trip.radius - 3).coerceAtLeast(2)); return }
                if (trip.skill == Skills.ATTACK) train(bot, trip) else gather(bot, trip)
            }
            "make" -> make(bot, trip.make!!)
            "back" -> {
                bot.task = "running to the bank"
                if (home.origin.z == home.bank.z) {
                    if (!home.approach(bot, home.bank, 2)) return
                } else if (!bot.near(home.bank, 3)) {
                    travel(bot, home.bank, 2)
                    return
                }
                bot.player.faceLocation(home.bank)
                bank(bot)
                if (trip.skill == Skills.ATTACK) { restock(bot); bot.player.fullRestore() }
                leg(bot, "rest")
                bot.memory["w:until"] = bot.now + Random.nextInt(8, 30)
            }
            else -> {
                bot.task = "banking"
                if (bot.now >= (bot.memory["w:until"] as? Int ?: 0)) leg(bot, "out")
            }
        }
    }

    /** Keep the stairwell the planner actually took on the way to Lumbridge bank. */
    internal fun rememberStairs(bot: MinigameBot) {
        val at = bot.player.location
        if (at.z == 0 || at.x !in 3202..3213 || at.y !in 3206..3232) return
        val stair = Scan.objects(at.x - 3, at.y - 3, at.x + 3, at.y + 3, at.z) {
            it.id == 36777 || it.id == 36778
        }.minByOrNull { it.location.getDistance(at) } ?: return
        bot.memory["w:stairs"] = stair.location
    }

    /** On interruption, resume from the actual floor. If the stair is blocked let the planner choose again. */
    private fun descend(bot: MinigameBot): Boolean {
        val floor = bot.player.location.z
        if (floor == 0) { bot.memory.remove("w:stairs"); return false }
        val landing = bot.memory["w:stairs"] as? Location ?: return false
        if (bot.now - (bot.memory["w:legAt"] as? Int ?: bot.now) > 55) {
            bot.memory.remove("w:stairs")
            return false
        }
        val stair = Scan.objects(landing.x - 2, landing.y - 2, landing.x + 2, landing.y + 2, floor) {
            it.id == if (floor == 2) 36778 else 36777
        }.firstOrNull() ?: return false
        bot.task = "going downstairs"
        if (!bot.near(stair.location, 2)) travel(bot, stair.location, 1)
        else if (!bot.interact(stair, "climb-down")) {
            bot.memory.remove("w:stairs")
            return false
        }
        return true
    }

    private fun leg(bot: MinigameBot, leg: String) { bot.memory["w:leg"] = leg; bot.memory["w:legAt"] = bot.now; bot.memory.remove("w:node"); bot.memory.remove("w:fightUntil") }

    private val FURNACES = intArrayOf(2966, 3044, 3294, 4304, 6189, 11010, 11666, 12100, 12809, 18497, 18525, 18526, 21879, 22721, 26814, 28433, 28434, 30021, 30510, 36956, 37651)

    /** The furnace or range nearest [m]'s spot, within 10 tiles. */
    internal fun station(m: Make): Scenery? = Scan.objects(m.at.x - 10, m.at.y - 10, m.at.x + 10, m.at.y + 10, m.at.z) {
        if (m.skill == Skills.SMITHING) it.id in FURNACES || it.name.equals("Furnace", true) else it.name.equals("Range", true) || it.name.equals("Cooking range", true) || it.name.equals("Stove", true)
    }.minByOrNull { it.location.getDistance(m.at) }

    /**
     * On the way back from a trip with a [Make]: to its furnace or range, where the haul is smelted or cooked by the
     * pulses a person's own click starts (the best bar its ores and level make; every raw fish it can cook), then on to
     * the bank. What it can't work goes to the bank as it is.
     */
    internal fun make(bot: MinigameBot, m: Make) {
        val p = bot.player
        if (!bot.near(m.at, 10)) { bot.task = "heading to the ${if (m.skill == Skills.SMITHING) "furnace" else "range"}"; travel(bot, m.at, 6); return }
        val station = m.station ?: station(m)?.also { m.station = it } ?: return leg(bot, "back")
        // up to it, as near as there is a way (a furnace is three tiles a side and stands in a wall)
        if (!bot.near(station.location, 2)) { bot.walkTo(station.location); if (p.walkingQueue.isMoving || !bot.near(station.location, 6)) return }
        p.faceLocation(station.location)
        val inv = p.inventory
        if (m.skill == Skills.SMITHING) {
            val bar = content.skill.smithing.Bar.values().filter { b -> b.level <= bot.level(Skills.SMITHING) && b != content.skill.smithing.Bar.BLURITE && b.ores.all { inv.contains(it.id, it.amount) } }.maxByOrNull { it.level }
                ?: return leg(bot, "back")
            bot.task = "smelting"
            p.pulseManager.run(content.skill.smithing.SmeltingPulse(p, null, bar, 28))
        } else {
            val raw = inv.toArray().filterNotNull().firstOrNull { i -> content.skill.cooking.CookableItems.forId(i.id)?.let { it.raw == i.id && it.level <= bot.level(Skills.COOKING) } == true }
                ?: return leg(bot, "back")
            bot.task = "cooking"
            content.skill.cooking.CookingRewrite.cook(p, station, raw.id, content.skill.cooking.CookableItems.forId(raw.id).cooked, inv.getAmount(raw.id))
        }
    }

    /**
     * Combat training: the nearest thing at the spot that can be attacked, is no danger to the bot (half its combat
     * level at most) and is nobody's already. A monster a person is fighting or standing at is theirs (rule A3), and a
     * fight is dropped if a person comes for it. It picks nothing up. After a spell, or out of food and hurt, it goes
     * back to the bank.
     */
    private fun train(bot: MinigameBot, trip: Trip) {
        val p = bot.player
        val until = bot.memory.getOrPut("w:fightUntil") { bot.now + Random.nextInt(150, 400) } as Int
        val victim = p.properties.combatPulse.getVictim() as? NPC
        if (victim != null && victim.isActive && bot.fighting()) {
            // theirs now: no more swings, not even back at it, and a few steps off
            if (taken(victim)) { p.properties.isRetaliating = false; p.properties.combatPulse.stop(); bot.task = "giving way"; bot.idleAround(trip.at, 4); bot.acted(Random.nextInt(2, 6)) } else bot.task = "training"
            return
        }
        if (bot.now > until || (bot.hp < bot.maxHp / 2 && Gear.FOOD.none { p.inventory.contains(it, 1) })) { leg(bot, "back"); return }
        val foe = prey(bot, trip)
        if (foe == null) { bot.task = "waiting for a spot"; bot.idleAround(trip.at, 3); bot.acted(Random.nextInt(3, 8)); return }
        bot.task = "training"
        p.properties.isRetaliating = true
        bot.attack(foe)
    }

    /** Walks a leg; one that has taken far too long (no way found) ends the resident's stay, and another logs in. */
    private fun travel(bot: MinigameBot, to: Location, reach: Int) {
        if (bot.now - (bot.memory.getOrPut("w:legAt") { bot.now } as Int) > 600) { bot.retiring = true; return }
        Route.go(bot, to, reach)
    }

    /** A person (not a bot) is at this rock, tree or spot. */
    private fun taken(node: Node): Boolean = persons.any { it.location.withinDistance(node.location, 2) }

    /** A moved fishing spot no longer reserves its old tile. Never interrupt a fight or a bank trip. */
    internal fun releaseSpot(bot: MinigameBot) {
        val node = bot.memory["w:node"] as? Node ?: return
        if (bot.fighting() || (node !is NPC && node !is Scenery)) return
        if (node is NPC && node.isActive && node.location == bot.memory["w:nodeAt"] && !taken(node)) return
        if (node is Scenery && !taken(node)) return
        bot.memory.remove("w:node")
        bot.memory.remove("w:nodeAt")
        val p = bot.player
        if (p.pulseManager.current is core.game.node.entity.skill.SkillPulse<*> ||
            p.pulseManager.current is core.game.interaction.MovementPulse) p.pulseManager.clear()
        p.scripts.reset()
    }

    private fun gather(bot: MinigameBot, trip: Trip) {
        val inv = bot.player.inventory
        // what it is working, while that is still there and yielding, and no person has come to it
        val free = inv.freeSlots()
        if (free < (bot.memory["w:free"] as? Int ?: free)) bot.memory["w:gain"] = bot.now
        bot.memory["w:free"] = free
        val node = bot.memory["w:node"] as? Node
        if (node != null) {
            val there = if (node is NPC) node.isActive && node.location == bot.memory["w:nodeAt"] else same(node as Scenery)
            if (there && !taken(node) && bot.now - (bot.memory["w:gain"] as? Int ?: 0) < 25) { bot.task = TASKS[trip.skill] ?: "skilling"; return }
            if (there && taken(node)) bot.player.scripts.reset() // a person wants it: the bot stops and finds another
        }
        val pick = choose(bot, trip)
        if (pick == null) {
            // nothing free it can work: it waits about, and after a while heads back with what it has
            bot.task = "waiting for a spot"
            val misses = (bot.memory["w:misses"] as? Int ?: 0) + 1
            bot.memory["w:misses"] = misses
            if (misses > 12) { bot.memory.remove("w:misses"); leg(bot, "back") } else bot.idleAround(trip.at, 3)
            bot.acted(Random.nextInt(3, 8))
            return
        }
        bot.memory.remove("w:misses")
        bot.memory["w:node"] = pick.first
        bot.memory["w:nodeAt"] = pick.first.location.transform(0, 0, 0)
        bot.memory["w:gain"] = bot.now
        bot.task = TASKS[trip.skill] ?: "skilling"
        bot.interact(pick.first, pick.second)
    }

    /** What a fighter would attack at [trip]'s spot: the nearest monster of half its combat level at most that is in no fight and that no person stands at. */
    internal fun prey(bot: MinigameBot, trip: Trip): NPC? {
        val p = bot.player
        val limit = p.properties.currentCombatLevel / 2
        return RegionManager.getLocalNPCs(trip.at, trip.radius).filter {
            it.isActive && it.skills.lifepoints > 0 && it.definition.hasAction("attack") && it.definition.combatLevel in 1..limit && !it.inCombat() && !taken(it)
        }.minByOrNull { abs(it.location.x - p.location.x) + abs(it.location.y - p.location.y) }
    }

    private val TASKS = mapOf(Skills.MINING to "mining", Skills.WOODCUTTING to "woodcutting", Skills.FISHING to "fishing")

    private fun same(o: Scenery) = Scan.objects(o.location.x, o.location.y, o.location.x, o.location.y, o.location.z) { it.id == o.id }.isNotEmpty()

    /** The best rock, tree or spot of the trip the bot's level can work that no person is at (the nearest of those), and the option to click. */
    private fun choose(bot: MinigameBot, trip: Trip): Pair<Node, String>? {
        val lv = bot.level(trip.skill)
        val here = bot.player.location
        val occupied = bots.asSequence().filter { it !== bot && !it.retiring && it.memory["w:node"] != null }
            .mapNotNull { it.memory["w:nodeAt"] as? Location }.groupingBy { it }.eachCount()
        fun gap(n: Node) = abs(n.location.x - here.x) + abs(n.location.y - here.y) + 8 * (occupied[n.location] ?: 0)
        if (trip.skill == Skills.FISHING) {
            val inv = bot.player.inventory
            return RegionManager.getLocalNPCs(trip.at, trip.radius).mapNotNull { npc ->
                val op = FishingSpot.forId(npc.id)?.options?.filter { o -> o.level <= lv && inv.contains(o.tool, 1) && (o.bait?.any { inv.contains(it, 1) } ?: true) }?.maxByOrNull { it.level }
                if (op == null || taken(npc)) null else Triple(npc, op.option, op.level)
            }.let { all -> val best = all.maxOfOrNull { it.third } ?: return null; all.filter { it.third == best }.minByOrNull { gap(it.first) }?.let { it.first to it.second } }
        }
        // where the trip's rocks or trees stand is looked up now and then; what stands there now is read each time
        if (bot.now - trip.scanned > 500 || trip.sites.isEmpty()) {
            trip.scanned = bot.now
            trip.sites = Scan.objects(trip.at.x - trip.radius, trip.at.y - trip.radius, trip.at.x + trip.radius, trip.at.y + trip.radius, trip.at.z) {
                if (trip.skill == Skills.MINING) MiningNode.forId(it.id) != null || MiningNode.isEmpty(it.id) else WoodcuttingNode.forId(it.id) != null || WoodcuttingNode.isEmpty(it.id)
            }.map { it.location }.distinct()
        }
        val found = trip.sites.flatMap { l -> Scan.objects(l.x, l.y, l.x, l.y, l.z) { o -> need(trip.skill, o.id)?.let { it <= lv } == true } }.filter { !taken(it) }
        val best = found.maxOfOrNull { need(trip.skill, it.id) ?: 0 } ?: return null
        // of the best rocks the one whose ore it holds least of, then the nearest: copper and tin in step make bronze
        val held = { o: Scenery -> if (trip.skill == Skills.MINING) bot.player.inventory.getAmount(MiningNode.forId(o.id)?.reward ?: 0) else 0 }
        val node = found.filter { need(trip.skill, it.id) == best }.minWithOrNull(compareBy({ held(it) }, { gap(it) })) ?: return null
        return node to (if (trip.skill == Skills.MINING) "mine" else node.interaction.options.firstOrNull { it != null && it.name.lowercase().startsWith("chop") }?.name ?: "chop down")
    }

    /** The level a rock or tree asks, or null for anything else. */
    private fun need(skill: Int, id: Int): Int? = if (skill == Skills.MINING) MiningNode.forId(id)?.level else WoodcuttingNode.forId(id)?.level

    /**
     * At the bank: what it gathered goes in. The tradeable part comes back out as notes, up to about twice a new
     * resident's goods, and is what it sells; the rest stays in its bank.
     */
    private fun bank(bot: MinigameBot) {
        val p = bot.player
        val keep = BotTrade.keeps(bot)
        var held = BotTrade.stock(bot).sumOf { it.amount.toLong() * BotTrade.quote(it.id).sell }
        val room = BotTrade.wealth(BotTrade.level(bot)) * 2
        for (i in p.inventory.toArray().filterNotNull()) {
            val def = i.definition
            if (i.id == BotTrade.COINS || i.id in keep || !def.isUnnoted || def.isStackable) continue
            val n = p.inventory.getAmount(i.id)
            if (n < 1 || !p.inventory.remove(Item(i.id, n))) continue
            val price = BotTrade.quote(i.id).sell
            if (price > 0 && def.noteId > -1 && held < room && (p.inventory.freeSlots() > 0 || p.inventory.contains(def.noteId, 1))) {
                p.inventory.add(Item(def.noteId, n)); held += n.toLong() * price
            } else p.bank.add(Item(i.id, n))
        }
    }
}
