package content.event.holiday

import content.minigame.dungeoneering.Dungeon
import content.minigame.questing.Questing
import content.event.random.RandomEventPlaces
import content.system.CollectionLog
import core.ServerConstants
import core.api.*
import core.cache.def.impl.ItemDefinition
import core.game.event.EventHook
import core.game.event.XPGainEvent
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.IronmanMode
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.command.Privilege
import core.game.system.config.ItemConfigParser
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.ZoneRestriction
import core.game.worldevents.holiday.HolidayRandoms
import core.game.worldevents.holiday.easter.EasterEvent
import core.tools.Log
import core.tools.RandomFunction
import core.tools.StringUtils
import core.tools.colorize
import org.rs09.consts.Items
import platform.clock.GameClock
import java.time.LocalDate
import java.time.ZoneId

/**
 * The three holidays as one yearly event each (world.holiday_seasons; off, none of this runs and the holiday switches
 * work as before). By the calendar of [zone], with no restart and no admin switch:
 *  - Hallowe'en, 17 October to 7 November: rares and visitors;
 *  - Christmas, December: rares, presents from training ([Presents]) and visitors;
 *  - Easter, April: rares and the egg hunt (EasterEvent).
 *
 * The rares: a player's first experience in each active minute (100 ticks) of a season rolls once on its table
 * ([Rares]), whatever the skill, level or amount. Nothing else in the world gives one ([closed]): with the switch on,
 * a hard clue's discontinued roll, the Christmas cracker, the Questing shop's holiday items, the collection log's
 * partyhats and every bot's outfit and exchange stock go without. The untradeable ones are earned, so Diango gives a
 * lost one back; a tradeable one lost is gone. Bots, administrators and characters that aren't a person's own play
 * never roll ([rolls]).
 *
 * Logging in or gaining experience in a season unlocks its Diango set for good ([SETS]).
 */
object Seasons {
    @JvmStatic val on: Boolean get() = ServerConstants.HOLIDAY_SEASONS

    /** One item of a season's rare table. */
    class Rare(val item: Int, val weight: Int)

    /** A season's rares: one roll in [oneIn] wins, then one item by weight. */
    class Rares(val oneIn: Int, val table: List<Rare>) {
        val total = table.sumOf { it.weight }

        fun pick(): Int {
            var left = RandomFunction.random(total)
            for (r in table) { left -= r.weight; if (left < 0) return r.item }
            return table.last().item
        }

        /** One active minute's roll: an item, or null. */
        fun roll(): Int? = if (RandomFunction.random(oneIn) == 0) pick() else null

        /** How many active minutes [item] takes on average, the N of its "1 in N". */
        fun odds(item: Int): Double = oneIn.toDouble() * total / table.first { it.item == item }.weight
    }

    @JvmField val RARES: Map<Holiday.Season, Rares> = mapOf(
        Holiday.Season.HALLOWEEN to Rares(40_000, listOf(
            Rare(Items.PUMPKIN_1959, 40), Rare(1057, 15), Rare(1055, 15), Rare(1053, 15), Rare(1419, 15))),
        Holiday.Season.CHRISTMAS to Rares(66_667, listOf(
            Rare(Items.SANTA_HAT_1050, 25), Rare(1038, 5), Rare(1040, 5), Rare(1042, 5), Rare(1044, 5), Rare(1046, 5), Rare(1048, 5),
            Rare(Items.YO_YO_4079, 10), Rare(Items.SNOW_GLOBE_11949, 10))),
        Holiday.Season.EASTER to Rares(78_571, listOf(
            Rare(Items.EASTER_RING_7927, 30), Rare(Items.RUBBER_CHICKEN_4566, 30), Rare(1037, 10))),
    )

    /** What Diango has for everyone who took part in a season. */
    @JvmField val SETS: Map<Holiday.Season, List<Int>> = mapOf(
        Holiday.Season.HALLOWEEN to listOf(6722, 9920, 9925, 9924, 9923, 9922, 9921, 11789, 14076, 14077, 14081),
        Holiday.Season.CHRISTMAS to listOf(10507, 10508, 6856, 6857, 6858, 6859, 6860, 6861, 6862, 6863,
            14595, 14602, 14603, 14605, 14596, 6867, 6866, 6865),
        Holiday.Season.EASTER to listOf(11021, 11020, 11022, 11019, 12645),
    )

    /** Every item on a rare table. */
    @JvmField val RARE_ITEMS: Set<Int> = RARES.values.flatMap { r -> r.table.map { it.item } }.toSet()

    /** The Christmas cracker, the Easter eggs (food and coloured): bots never sell these either. */
    private val KIN = setOf(962, 1961, 11027, 11028, 11029, 11030)

    /** The rest of the hard clue's discontinued roll, gone with it: the disk of returning and the half full wine jug. */
    private val CLUE_ONLY = setOf(981, 1989)

    private fun unnoted(id: Int): Int {
        val def = ItemDefinition.forId(id) ?: return id
        return if (!def.isUnnoted && def.noteId >= 0) def.noteId else id
    }

    /** With the seasons on, whether [id] (noted or not) is a holiday item no bot may wear, hold or sell. */
    @JvmStatic fun closed(id: Int): Boolean =
        on && unnoted(id).let { it in RARE_ITEMS || it in KIN || it in CollectionLog.REWARDS }

    /** With the seasons on, whether [id] (noted or not) is one of the seasons' rares. */
    @JvmStatic fun rare(id: Int): Boolean = on && unnoted(id) in RARE_ITEMS

    /** With the seasons on, whether the Questing shop leaves [item] to its holiday. */
    @JvmStatic fun fromHoliday(item: Int): Boolean = on && (item in RARE_ITEMS || SETS.values.any { item in it })

    /** The collection log's categories with the seasons on: the rares under Holiday, and nothing the world can't give. */
    fun logItems(category: String, items: List<Int>): List<Int> = when {
        !on -> items
        category == "Holiday" -> (items + RARE_ITEMS.filter { ItemDefinition.forId(it).isTradeable }.sorted()).distinct()
        else -> items.filter { it !in RARE_ITEMS && it !in KIN && it !in CLUE_ONLY }
    }

    // ---- the calendar ----

    private var zoneName: String? = null
    private var zoneId: ZoneId = ZoneId.systemDefault()

    /** The time zone whose midnight turns the seasons (world.holiday_zone), the system's when unset or unknown. */
    val zone: ZoneId
        get() {
            val name = ServerConstants.HOLIDAY_ZONE
            if (name != zoneName) {
                zoneId = if (name.isBlank()) ZoneId.systemDefault() else try { ZoneId.of(name.trim()) } catch (e: Exception) {
                    log(Seasons::class.java, Log.ERR, "world.holiday_zone \"$name\" is no time zone: using ${ZoneId.systemDefault()}.")
                    ZoneId.systemDefault()
                }
                zoneName = name
            }
            return zoneId
        }

    /** A test's day in place of the calendar's. */
    @JvmField var day: LocalDate? = null

    /** Today in [zone] (the system's zone with the seasons off, as the rest of the holiday code reads it). */
    @JvmStatic fun today(): LocalDate = day ?: if (on) GameClock.localDate(zone) else GameClock.localDate()

    /** The season running now, or null. One an admin forces goes before the calendar's, Hallowe'en first, then Christmas, then Easter. */
    @JvmStatic fun active(): Holiday.Season? = when {
        !on || Questing.on -> null
        ServerConstants.FORCE_HALLOWEEN_EVENTS -> Holiday.Season.HALLOWEEN
        ServerConstants.FORCE_CHRISTMAS_EVENTS -> Holiday.Season.CHRISTMAS
        ServerConstants.FORCE_EASTER_EVENTS -> Holiday.Season.EASTER
        else -> Holiday.season(today())
    }

    /** The current active minute: a block of 100 ticks. It keeps counting over a restart. */
    @JvmStatic fun minute(): Int = (GameClock.millis() / (100 * GameClock.TICK_MS)).toInt()

    fun title(season: Holiday.Season): String = when (season) {
        Holiday.Season.HALLOWEEN -> "Halloween"
        Holiday.Season.CHRISTMAS -> "Christmas"
        Holiday.Season.EASTER -> "Easter"
    }

    /** When each season starts, by month and day ([Holiday.season]'s dates). */
    private val STARTS = listOf(Holiday.Season.EASTER to (4 to 1), Holiday.Season.HALLOWEEN to (10 to 17), Holiday.Season.CHRISTMAS to (12 to 1))

    /** The first day after [from] that is no longer [season]'s. */
    private fun ends(season: Holiday.Season, from: LocalDate): LocalDate = generateSequence(from) { it.plusDays(1) }.first { Holiday.season(it) != season }

    /**
     * What the website's home page says of the seasons (/api/world's event): the one running with its last day (none for
     * one an admin forces) and its rares, each with the 1 in N of an active minute; between seasons the next one and its
     * first day; null with the seasons off.
     */
    fun view(): Map<String, Any>? {
        if (!on || Questing.on) return null
        val today = today()
        val season = active()
        if (season == null) {
            val (next, day) = STARTS.map { (s, d) -> s to LocalDate.of(today.year, d.first, d.second).let { if (it > today) it else it.plusYears(1) } }.minByOrNull { it.second }!!
            return mapOf("season" to next.name.lowercase(), "title" to title(next), "on" to false, "starts" to day.toString())
        }
        val rares = RARES[season]!!
        val view = mapOf("season" to season.name.lowercase(), "title" to title(season), "on" to true,
            "rares" to rares.table.map { mapOf("id" to it.item, "name" to ItemDefinition.forId(it.item).name, "oneIn" to Math.round(rares.odds(it.item))) })
        return if (Holiday.season(today) == season) view + ("until" to ends(season, today).minusDays(1).toString()) else view
    }

    // ---- who ----

    /** Whether [p] is a person's own character, past the tutorial (whose end takes the pack away). */
    fun person(p: Player): Boolean = !p.isArtificial && getAttribute(p, "tutorial:complete", false) &&
        !platform.rl.Duel.arenaCharacter(p) && !platform.rl.Seat.seated(p)

    /** Whether [p] can win a rare or find a present: a person, no administrator. */
    fun rolls(p: Player): Boolean = person(p) && !p.isAdmin

    // ---- the set ----

    /** [season]'s Diango set becomes [p]'s for good, once, with one message. */
    fun unlockSet(p: Player, season: Holiday.Season): Boolean {
        val earned = Holiday.earned(p)
        val fresh = SETS[season]!!.filter { it !in earned }
        if (fresh.isEmpty()) return false
        fresh.forEach { Holiday.earn(p, it, quiet = true) }
        sendMessage(p, colorize("%GYou can now claim the ${title(season)} holiday items from Diango in Draynor Village!"))
        return true
    }

    // ---- the rares ----

    private const val LAST_ROLL = "holiday:rare-minute"

    /** Experience gained: the first of an active minute unlocks the season's set and rolls once on its rares. */
    fun trained(p: Player) {
        val season = active() ?: return
        val minute = minute()
        if (getAttribute(p, LAST_ROLL, -1) == minute || !person(p)) return
        setAttribute(p, "/save:$LAST_ROLL", minute) // saved: a relog in the same minute brings no second roll
        unlockSet(p, season)
        if (!rolls(p)) return
        award(p, season, RARES[season]!!.roll() ?: return)
    }

    /** Where a handed-out item went. */
    enum class Place { PACK, BANK, BANK_AWAY, FLOOR, NOWHERE }

    /** Whether [p] is somewhere the pack may be taken from them on leaving: Daemonheim, an instance, a quest's or a minigame's place. */
    private fun away(p: Player): Boolean = Dungeon.of(p) != null || p.location.region is DynamicRegion ||
        p.zoneMonitor.isRestricted(ZoneRestriction.TELEPORT) || p.zoneMonitor.zones.any {
            val owner: Any = MapArea.areas[it.zone] ?: it.zone
            RandomEventPlaces.questPlace(it.zone) || owner.javaClass.name.startsWith("content.minigame.")
        }

    private fun bank(p: Player, item: Item): Boolean =
        p.ironmanManager.mode != IronmanMode.ULTIMATE && (p.bankPrimary.add(item) || p.bankSecondary.add(item))

    /** Gives [p] one [id]: the pack, else the bank, else the floor ([floor]); the bank first where the pack isn't theirs to keep. */
    fun give(p: Player, id: Int, floor: Boolean): Place {
        val item = Item(id)
        if (away(p) && bank(p, item)) return Place.BANK_AWAY
        if (p.inventory.add(item)) return Place.PACK
        if (bank(p, item)) return Place.BANK
        if (!floor) return Place.NOWHERE
        GroundItemManager.create(item, p)
        return Place.FLOOR
    }

    /** "a Pumpkin", "an Easter ring", "a pair of Bunny ears". */
    private fun named(name: String): String = when {
        name.endsWith("ears") -> "a pair of $name"
        StringUtils.isPlusN(name) -> "an $name"
        else -> "a $name"
    }

    private fun with(name: String): String = named(name).let { it.substringBefore(' ') + " very rare " + it.substringAfter(' ') }

    /** [p] wins [id], a rare of [season]. */
    fun award(p: Player, season: Holiday.Season, id: Int) {
        val name = ItemDefinition.forId(id).name
        val odds = RARES[season]!!.odds(id)
        val place = give(p, id, floor = true)
        platform.live.GameFeed.rare(p, id, title(season), odds)
        // an untradeable one is earned for good, which logs it too
        if (!Holiday.earn(p, id)) CollectionLog.obtain(p, id)
        sendMessage(p, colorize("%RA very rare ${title(season)} drop: you found ${named(name)}!" + when (place) {
            Place.BANK -> " Your inventory was full, so it was sent to your bank."
            Place.BANK_AWAY -> " It was sent to your bank."
            Place.FLOOR -> " Your inventory and bank were full, so it's on the floor - pick it up!"
            else -> ""
        }))
        sendNews("${p.username} found ${with(name)} during the ${title(season)} event!")
        log(Seasons::class.java, Log.INFO, "${p.name} won $name ($id), a ${title(season)} rare of 1 in ${Math.round(odds)} an active minute: $place at ${p.location}.")
    }

    // ---- the messages ----

    /** The season's line at login. */
    fun greet(p: Player, season: Holiday.Season) = when (season) {
        Holiday.Season.HALLOWEEN -> sendMessage(p, colorize("%OA chill goes down your spine... The Halloween event is on until Nov 7!"))
        Holiday.Season.CHRISTMAS -> sendMessage(p, colorize("%GHappy Holidays! The Christmas event is on until Dec 31: festive visitors may appear, and training any skill outside minigames can earn presents!"))
        Holiday.Season.EASTER -> sendMessage(p, colorize("%GThe Easter event is on until Apr 30! " +
            (EasterEvent.spotted?.let { "Eggs were last spotted in $it!" } ?: "Hunt for eggs around the world!")))
    }

    internal val xpHook = object : EventHook<XPGainEvent> {
        override fun process(entity: Entity, event: XPGainEvent) {
            val p = entity as? Player ?: return
            if (event.amount <= 0.0) return
            trained(p)
            Presents.trained(p, event.skillId, event.amount)
        }
    }

    /** The untradeable rares that say Drop ask before they are destroyed, as the snow globe and bunny ears do. */
    fun askBeforeDestroying() {
        for (id in listOf(1419, Items.YO_YO_4079, Items.EASTER_RING_7927, Items.RUBBER_CHICKEN_4566)) {
            val handlers = ItemDefinition.forId(id).handlers
            handlers[ItemConfigParser.DESTROY] = true
            handlers[ItemConfigParser.DESTROY_MESSAGE] = "Diango in Draynor Village will give it back if you earned it."
        }
    }
}

/** The seasons' ties to the world: login, the present count's clock, startup and the admin's test command. */
class SeasonListener : LoginListener, TickListener, StartupListener, Commands {
    private var minute = 0

    override fun startup() {
        if (Seasons.on) Seasons.askBeforeDestroying()
    }

    override fun login(player: Player) {
        if (player.isArtificial) return
        if (!Seasons.on) {
            // Hallowe'en by the world's calendar gives the account this year's past-event items, whether or not the randoms run
            if (HolidayRandoms.halloween()) arrived(player) { Holiday.seasonGift(player, Holiday.Season.HALLOWEEN) }
            return
        }
        player.hook(Event.XpGained, Seasons.xpHook)
        val season = Seasons.active() ?: return
        val moved = platform.relay.Passage.mutes(player) // come from another server as they play: no login of theirs
        arrived(player) {
            if (!Seasons.person(player)) return@arrived
            if (!moved) Seasons.greet(player, season)
            Seasons.unlockSet(player, season)
        }
    }

    /** Runs [then] once [player] is in the world: a login listener runs before what the save says is earned is read. */
    private fun arrived(player: Player, then: () -> Unit) {
        GameWorld.Pulser.submit(object : Pulse(1) {
            private var tries = 0
            override fun pulse(): Boolean {
                if (!player.isActive) return ++tries > 20
                then()
                return true
            }
        })
    }

    override fun tick() {
        if (!Seasons.on) return
        val now = Seasons.minute()
        if (now == minute) return
        minute = now
        Presents.minuteOver()
    }

    override fun defineCommands() {
        define("holidaydroptest", Privilege.ADMIN, "::holidaydroptest <lt>halloween|christmas|easter<gt>",
            "Gives one random item of a holiday's rare table, with no news and nothing earned.") { player, args ->
            val season = Holiday.Season.values().firstOrNull { it.name.equals(args.getOrNull(1), true) }
            if (season == null) reject(player, "Usage: ::holidaydroptest halloween|christmas|easter")
            val id = Seasons.RARES[season]!!.pick()
            Seasons.give(player, id, floor = true)
            notify(player, "Test: ${ItemDefinition.forId(id).name} from the ${Seasons.title(season!!)} table (1 in ${"%,d".format(Math.round(Seasons.RARES[season]!!.odds(id)))} an active minute).")
        }
    }
}
