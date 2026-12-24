package content.minigame.questing

import content.event.holiday.Holiday
import content.event.holiday.Seasons
import core.api.LoginListener
import core.api.sendMessage
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Items
import java.util.concurrent.Executors

/**
 * The Questing Reward Shop (mockups f, f2): Questing Points buy cosmetics, spent from the ledger in the account
 * database (QuestingStore.spend), the same window on the Questing world and the main world. Two tabs:
 *  - Speedrun: OSRS's speedrun rewards at its prices (the three adventurer's outfits, the giant stopwatch and the speedy
 *    teleport scroll, whose Read turns on OSRS's speedy home teleport animation: QuestingItems), the Questing
 *    cape and hood (a recolour of the quest point cape's), and the five trophies, free, each claimed once the
 *    account's Standard best meets that tier's time on every quest with trophy times;
 *  - Holiday: Diango's holiday list (content.event.holiday.Holiday.SOLD), priced by event year (holiday
 *    items are earned in Questing; Diango sells none for coins), then the rares ([RARE_ENTRIES]).
 * Bought on the main world, an item goes in the pack; bought on Questing, it is recorded only. Either way it is earned
 * (Holiday.earned), so Diango hands a lost one back free: on Questing's purchases from the account's next main-world
 * login ([sync], also when Diango's window opens), which also records the main character's earned holiday items as
 * owned here, so the shop shows them Owned.
 */
object QuestingShop {
    const val SPEEDRUN = 0
    const val HOLIDAY = 1

    class Entry(val id: String, val tab: Int, val name: String, val items: List<Int>, val price: Int, val tier: Int = -1, val sub: String = "")

    /** The objs (server/tools/cache Edits.kt): adventurer's t1-t3, stopwatch, scroll, Questing cape and hood, trophies. */
    val SPEEDRUN_ENTRIES = listOf(
        Entry("adventurer-t1", SPEEDRUN, "Adventurer's t1", (16200..16203).toList(), 200, sub = "the set"),
        Entry("adventurer-t2", SPEEDRUN, "Adventurer's t2", (16204..16207).toList(), 600, sub = "the set"),
        Entry("adventurer-t3", SPEEDRUN, "Adventurer's t3", (16208..16213).toList(), 1800, sub = "the set"),
        Entry("stopwatch", SPEEDRUN, "Giant stopwatch", listOf(16214), 1200),
        Entry("speedy-scroll", SPEEDRUN, "Speedy teleport scroll", listOf(QuestingItems.SCROLL), 600),
        Entry("questing-cape", SPEEDRUN, "Questing cape", listOf(16216, 16217), 400, sub = "with the hood"),
    ) + QuestingStore.TIERS.mapIndexed { i, t ->
        Entry("trophy-$t", SPEEDRUN, "${t.replaceFirstChar { it.uppercase() }} speedrun trophy", listOf(16218 + i), 0, tier = i)
    }

    /** A holiday item's price by its event's year (notes.md: 2008 100 up to 2003 1,000). */
    val YEAR_POINTS = mapOf(2008 to 100, 2007 to 150, 2006 to 250, 2005 to 400, 2004 to 600, 2003 to 1000)

    /** A holiday item on another year's tier than its event's (the rubber chicken on the yo-yo's). */
    val TIER_YEAR = mapOf(org.rs09.consts.Items.RUBBER_CHICKEN_4566 to 2004)

    /** The year whose tier and price [item] has in the shop. */
    fun tierYear(item: Int): Int = TIER_YEAR[item] ?: Holiday.YEAR_OF[item]!!

    private val SOLD_ENTRIES = Holiday.SOLD.map { Entry("holiday-$it", HOLIDAY, ItemDefinition.forId(it).name, listOf(it), YEAR_POINTS[tierYear(it)]!!) }

    /** The holiday items on sale; with the seasons on, only those no holiday gives (content.event.holiday.Seasons). */
    val HOLIDAY_ENTRIES get() = SOLD_ENTRIES.filter { e -> e.items.none { Seasons.fromHoliday(it) } }

    /** The rares nothing else in the game gives: only Jangles, since a
     *  hard clue's discontinued roll gives the partyhats, h'ween masks, cracker and santa hat (clue_rewards.json). An
     *  untradeable Questing item like the rest, kept by Diango. */
    val RARE_ENTRIES = listOf(Entry("rare-${Items.JANGLES_THE_MONKEY_14648}", HOLIDAY, "Jangles the Monkey Backpack", listOf(Items.JANGLES_THE_MONKEY_14648), 1500))

    val ENTRIES get() = SPEEDRUN_ENTRIES + HOLIDAY_ENTRIES + RARE_ENTRIES

    fun entry(id: String): Entry = ENTRIES.first { it.id == id }
    fun holidayEntry(item: Int): Entry = entry("holiday-$item")

    /** What [p]'s account owns of the shop's: its unlocks, and on the main world its character's earned items too. */
    fun owned(p: Player): Set<Int> = QuestingStore.unlocks(Questing.key(p)).toSet() + (if (Questing.on) emptySet() else Holiday.earned(p))

    /** A tier's progress: how many quests with trophy times the account's Standard best doesn't meet yet. */
    class Tier(val tier: Int, val toGo: Int)

    fun trophies(account: String): List<Tier> {
        val bests = QuestingStore.bests(account, Kits.STANDARD)
        val derived = QuestingStore.derivedAll()
        val times = Kits.standard().values.mapNotNull { k -> (k.trophies ?: derived[k.quest.questName])?.let { k.quest.questName to it } }
        return QuestingStore.TIERS.indices.map { i -> Tier(i, times.count { (q, t) -> (bests[q] ?: Int.MAX_VALUE) > t[i] }) }
    }

    /** The line under an entry's items: Owned, a trophy's Claim or how many quests to go, else its price. */
    fun status(owned: Set<Int>, e: Entry, balance: Int, tiers: List<Tier>? = null): String = when {
        e.items.all { it in owned } -> "Owned"
        e.tier >= 0 -> tiers?.get(e.tier)?.toGo?.let { if (it == 0) "Claim" else "$it to go" } ?: "Claim"
        else -> "%,d".format(e.price)
    }

    /** Buys (or claims) [e] for [p]; null when bought, else why not (nothing is spent then). */
    fun buy(p: Player, e: Entry): String? {
        val account = Questing.key(p)
        if (e.items.all { it in owned(p) }) return "You already own the ${e.name.lowercase()}."
        // a rare sells once per account, to whichever of its characters buys it first
        if (e in RARE_ENTRIES && platform.accounts.Characters.names(platform.accounts.Characters.owner(account))
                .any { it != account && e.items.all { id -> id in QuestingStore.unlocks(it) } })
            return "Your account has the ${e.name.lowercase()} on another character already."
        if (e.tier >= 0) {
            val toGo = trophies(account)[e.tier].toGo
            if (toGo > 0) return "$toGo ${if (toGo == 1) "quest" else "quests"} still to beat at ${QuestingStore.TIERS[e.tier]} time for the ${e.name.lowercase()}."
        }
        if (!Questing.on && p.inventory.freeSlots() < e.items.size) return "You need ${e.items.size} free inventory ${if (e.items.size == 1) "slot" else "slots"}."
        val balance = QuestingStore.balance(account)
        if (balance < e.price || !QuestingStore.spend(account, e.items, e.price))
            return "You need %,d Questing Points; you have %,d.".format(e.price, balance)
        for (id in e.items) {
            Holiday.earn(p, id)
            if (!Questing.on) p.inventory.add(Item(id))
        }
        val what = if (e.price > 0) "You buy the ${e.name.lowercase()} for %,d Questing Points.".format(e.price) else "You claim the ${e.name.lowercase()}."
        sendMessage(p, if (Questing.on) "$what Diango in Draynor Village keeps it for you on the main world." else "$what Diango will give it back free if you lose it.")
        return null
    }

    /**
     * The main world's side of the crossing, at login and when Diango's window opens: what the account bought on
     * Questing becomes earned on this character, and this character's earned items are recorded as owned there.
     */
    fun sync(p: Player) {
        if (Questing.on || QuestingStore.connect == null) return
        val account = Questing.key(p)
        val unlocks = QuestingStore.unlocks(account).toSet()
        unlocks.filter { it in Holiday.KEPT }.forEach { Holiday.earn(p, it) }
        val missing = Holiday.earned(p).filter { it !in unlocks && it in Holiday.KEPT }.sorted()
        if (missing.isNotEmpty()) QuestingStore.spend(account, missing, 0)
    }

    private val syncer = Executors.newSingleThreadExecutor { r -> Thread(r, "questing-sync").apply { isDaemon = true } }

    /** [sync] off the game thread for its reads, its earnings put on the character on the game thread. */
    fun syncLater(p: Player) {
        if (Questing.on || QuestingStore.connect == null || p.isArtificial) return
        syncer.execute {
            try {
                val unlocks = QuestingStore.unlocks(Questing.key(p)).toSet()
                platform.agent.Agents.onGame {
                    unlocks.filter { it in Holiday.KEPT }.forEach { Holiday.earn(p, it) }
                    Holiday.earned(p).filter { it !in unlocks && it in Holiday.KEPT }.sorted()
                }.thenAccept { missing -> if (missing.isNotEmpty()) syncer.execute { QuestingStore.spend(Questing.key(p), missing, 0) } }
            } catch (e: Exception) {
                core.api.log(this::class.java, core.tools.Log.WARN, "questing sync for ${p.username}: ${e.message}")
            }
        }
    }
}

/** At each main-world login: the Questing purchases reach the character (QuestingShop.sync). */
class QuestingShopLogin : LoginListener {
    override fun login(player: Player) = QuestingShop.syncLater(player)
}
