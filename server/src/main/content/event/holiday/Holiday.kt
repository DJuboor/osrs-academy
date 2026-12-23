package content.event.holiday

import content.skill.construction.StorableFamily
import core.api.PersistPlayer
import core.api.sendMessage
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import content.system.CollectionLog
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.rs09.consts.Items
import java.time.LocalDate

/**
 * The untradeable holiday items of 2003 to 2008 and who may have them. Diango (NPC 970) keeps them:
 *  - an item the account has earned comes back from him free ([reclaimable]); earned means given by a season
 *    ([seasonGift]) or bought with Questing Points (content.minigame.questing.QuestingShop);
 *  - he sells none for coins: holiday items are earned in Questing.
 * The seasons are the world's calendar, no admin switch: Easter is April, Hallowe'en 17 October to 7 November,
 * Christmas is December (the dates the engine's own holiday hooks use). Each season gives an account one past
 * event's items a year, the newest it lacks first ([SEASONS]), through the hook of that season.
 * Each first earning of a holiday item is logged in the collection log's Holiday category; the Questing shop's own
 * cosmetics ([QUESTING]) he keeps the same way, outside the log.
 */
object Holiday {
    class State {
        val earned: MutableSet<Int> = HashSet()
        val seasons: MutableMap<String, Int> = HashMap()
    }

    enum class Season { EASTER, HALLOWEEN, CHRISTMAS }

    private const val ATTR = "academy:holiday"
    private const val SAVE_KEY = "academyHoliday"

    /** Each event's items: season, year, name, ids. The order within a season is the order its gifts come in. */
    class Event(val season: Season, val year: Int, val name: String, val items: List<Int>)

    val EVENTS = listOf(
        Event(Season.EASTER, 2008, "the chocatrice cape", listOf(12645)),
        Event(Season.EASTER, 2007, "the chicken outfit", listOf(11021, 11020, 11022, 11019)),
        Event(Season.EASTER, 2006, "the Easter ring", listOf(Items.EASTER_RING_7927)),
        Event(Season.EASTER, 2005, "the rubber chicken", listOf(Items.RUBBER_CHICKEN_4566)),
        Event(Season.EASTER, 2003, "the bunny ears", listOf(1037)),
        Event(Season.HALLOWEEN, 2008, "the warlock and witch outfits", listOf(14076, 14077, 14081, 14078, 14079, 14080)),
        Event(Season.HALLOWEEN, 2007, "the grim reaper hood", listOf(11789)),
        Event(Season.HALLOWEEN, 2006, "the jack lantern mask and skeleton outfit", listOf(9920, 9925, 9924, 9923, 9922, 9921)),
        Event(Season.HALLOWEEN, 2005, "the zombie head", listOf(Items.ZOMBIE_HEAD_6722)),
        Event(Season.HALLOWEEN, 2003, "the scythe", listOf(1419)),
        Event(Season.CHRISTMAS, 2008, "the Santa costume and ice amulet", listOf(14595, 14603, 14602, 14605, 14596)),
        Event(Season.CHRISTMAS, 2007, "the snow globe and snowman hats", listOf(11949, 11955, 11956, 11957, 11958)),
        Event(Season.CHRISTMAS, 2006, "the reindeer hat and wintumber tree", listOf(10507, 10508)),
        Event(Season.CHRISTMAS, 2005, "the marionettes, hats and scarves", listOf(6865, 6866, 6867, 6856, 6857, 6858, 6859, 6860, 6861, 6862, 6863)),
        Event(Season.CHRISTMAS, 2004, "the yo-yo", listOf(Items.YO_YO_4079)),
    )

    /** The holiday list in the order his window lists it, newest event first: what the Questing shop sells (once his
     *  coin stock, hence the name). */
    @JvmField val SOLD: List<Int> = EVENTS.sortedByDescending { it.year }.flatMap { it.items }

    /** Earned-only items of his: the April egg hunt's bunny ears, the staff of the raven's own purchase. */
    @JvmField val EARNED_ONLY = listOf(14658, 14654)

    /** The 15th egg's bunny ears: with the seasons on ([Seasons]) a lost pair is gone until the next year's 15th egg. */
    private const val EGG_HUNT_EARS = 14658

    /** Every holiday item he keeps (the collection log's Holiday category). */
    val ALL: List<Int> = SOLD + EARNED_ONLY

    /** The Questing shop's own items (content.minigame.questing.QuestingShop, objs 16200-16222 and Jangles): kept and handed back free. */
    @JvmField val QUESTING: List<Int> = (16200..16222).toList() + Items.JANGLES_THE_MONKEY_14648

    /** Everything he hands back. */
    val KEPT: List<Int> = ALL + QUESTING

    /** Each holiday item's event year (the Questing shop prices by it). */
    val YEAR_OF: Map<Int, Int> = EVENTS.flatMap { e -> e.items.map { it to e.year } }.toMap()

    @JvmStatic fun state(player: Player): State =
        player.getAttribute<State>(ATTR, null) ?: State().also { player.setAttribute(ATTR, it) }

    /**
     * Whether [player] holds [item] anywhere Diango looks: worn, carried, banked, in the house's toy box, or on the
     * floor where they dropped or died with it (a grave's too), so a dropped one isn't handed back and then picked up.
     * The familiar's pack, a stake and the GE take no untradeable, and he keeps only untradeables ([reclaimable]).
     */
    @JvmStatic fun holds(player: Player, item: Int): Boolean =
        player.equipment.contains(item, 1) || player.inventory.contains(item, 1) || player.bank.contains(item, 1) ||
            player.pohStorageState.getContainer(StorableFamily.TOY_BOX).contains(item) ||
            GroundItemManager.getItems().any { it.id == item && it.dropperUid == player.details.uid && !it.isRemoved }

    /** The account's earned items. */
    @JvmStatic fun earned(player: Player): MutableSet<Int> = state(player).earned

    /** Marks [item] earned and logs it (a holiday item; a Questing cosmetic isn't in the log), [quiet] with no line in chat. True when it was new. */
    @JvmStatic @JvmOverloads fun earn(player: Player, item: Int, quiet: Boolean = false): Boolean {
        if (item !in KEPT || !state(player).earned.add(item)) return false
        if (item in QUESTING) return true
        if (quiet) CollectionLog.record(player, item) else CollectionLog.obtain(player, item)
        HolidayUnlocks.onEarn(player, item)
        return true
    }

    /**
     * What Diango hands back free: earned and not held, one each time it is lost. Earned is set only by a season's gift
     * or a Questing shop purchase, never by a clue, trade or GE buy. Only untradeables come back: they can't be traded,
     * sold to the GE or a shop, alched or staked, so an earned one can only leave the account by being destroyed or
     * lost; a tradeable item is never handed back, earned or not, so none can be sold and reclaimed.
     */
    @JvmStatic fun reclaimable(player: Player): List<Int> =
        earned(player).let { e -> KEPT.filter { it in e && !(Seasons.on && it == EGG_HUNT_EARS) && !ItemDefinition.forId(it).isTradeable && !holds(player, it) } }

    /** The season of [date], or null. */
    @JvmStatic fun season(date: LocalDate = Seasons.today()): Season? = when {
        date.monthValue == 4 -> Season.EASTER
        (date.monthValue == 10 && date.dayOfMonth >= 17) || (date.monthValue == 11 && date.dayOfMonth <= 7) -> Season.HALLOWEEN
        date.monthValue == 12 -> Season.CHRISTMAS
        else -> null
    }

    /** The event whose items [season] gives this account next: the newest with anything it hasn't earned. */
    @JvmStatic fun nextGift(player: Player, season: Season): Event? =
        earned(player).let { e -> EVENTS.firstOrNull { it.season == season && it.items.any { i -> i !in e } } }

    /**
     * With the seasons on ([Seasons]) there is none: the whole set and the rares are the season's.
     * This year's gift of [season], once a year per account, and only in the season: its next event's items become
     * earned, and Diango hands them over (nothing is put in the pack here, so a hook can call this anywhere).
     */
    @JvmStatic @JvmOverloads
    fun seasonGift(player: Player, season: Season, date: LocalDate = platform.clock.GameClock.localDate()): Event? {
        if (Seasons.on || player.isArtificial || season(date) != season) return null
        val s = state(player)
        if (s.seasons[season.name] == date.year) return null
        val event = nextGift(player, season) ?: return null
        s.seasons[season.name] = date.year
        event.items.forEach { earn(player, it) }
        sendMessage(player, "<col=7f0000>This season's holiday gift is ${event.name}: Diango in Draynor Village has it for you.</col>")
        return event
    }

    class Save : PersistPlayer {
        override fun savePlayer(player: Player, save: JSONObject) {
            val s = player.getAttribute<State>(ATTR, null) ?: return
            save[SAVE_KEY] = JSONObject().also { o ->
                o["earned"] = JSONArray().also { a -> s.earned.sorted().forEach { a.add(it) } }
                o["seasons"] = JSONObject().also { m -> s.seasons.forEach { (k, v) -> m[k] = v } }
            }
        }

        override fun parsePlayer(player: Player, data: JSONObject) {
            val saved = data[SAVE_KEY] as? JSONObject ?: return
            val s = state(player)
            (saved["earned"] as? JSONArray)?.forEach { s.earned.add(it.toString().toInt()) }
            (saved["seasons"] as? JSONObject)?.forEach { (k, v) -> s.seasons[k.toString()] = v.toString().toInt() }
        }
    }
}
