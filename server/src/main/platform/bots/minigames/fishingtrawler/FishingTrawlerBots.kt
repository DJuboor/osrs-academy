package platform.bots.minigames.fishingtrawler

import content.minigame.fishingtrawler.FishingTrawlerActivity
import content.minigame.fishingtrawler.FishingTrawlerSession
import core.api.amountInInventory
import core.api.getScenery
import core.api.inInventory
import core.game.activity.ActivityManager
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import org.rs09.consts.Items
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.PopulationController
import platform.bots.minigames.Scan
import kotlin.random.Random

/**
 * Fishing Trawler's deckhands: a few helpers (`minigame_bots_ft`) who come to Port Khazard's pier while a person is there,
 * cross the gangplank once one waits aboard, and fewer of them the more people there are ([crewFor]). At sea each does the
 * job the boat needs most, by a player's own clicks and from its own pack: the ripped net with rope, a leak with swamp
 * paste, then the water with a bailing bucket (the net's repair is a menu, called directly as Trouble Brewing's are).
 *
 * They help; they don't sail it for someone who only stands there: a trip where no person has mended or bailed for
 * [PATIENCE] ticks has its helpers down tools until one does, and an idle person's boat sinks as it would without them.
 * They take no share of the catch (FishingTrawlerSession). None sails without a person: when the last one leaves the ship
 * they cross back, and a trip its people have left is let sink, from which they paddle ashore like anyone.
 */
object FishingTrawlerBots : PopulationController("ft") {
    /** The shore end of the pier. */
    override val spawnArea = ZoneBorders(2666, 3161, 2667, 3162)
    private val PIER = ZoneBorders(2660, 3155, 2685, 3176)
    /** On the pier by the gangplank. */
    private val BY_PLANK = Location(2676, 3169, 0)
    /** The gangplank's end on the pier (its other tile is over the water). */
    private val PLANK_ON = Location(2675, 3170, 0)
    private const val ENTRANCE_PLANK = 2178
    private const val EXIT_PLANK = 2179
    private const val LADDER_UP = 2174
    private const val LADDER_DOWN = 2175
    /** The net at the stern, on the upper deck (the boat's own tiles). */
    private const val NET = 2164
    private const val NET_X = 24
    private const val NET_Y = 26
    private const val BARREL_1 = 2159
    private const val BARREL_2 = 2160

    /** Ticks without a person's work after which the helpers down tools. */
    const val PATIENCE = 150
    /** Water aboard from which the helpers bail (500 sinks the ship, a bucket takes 20): what is under it is the people's. */
    const val BAIL_FROM = 100
    const val PASTE = 25
    const val ROPES = 2

    /** What each job of a person's changes in their pack: paste, rope, and the bucket, empty or full. */
    private val SUPPLIES = intArrayOf(Items.SWAMP_PASTE_1941, Items.ROPE_954, Items.BAILING_BUCKET_583, Items.BAILING_BUCKET_585)

    /** A trip's people as last seen: what each carried of [SUPPLIES], and when one of them last worked. */
    private class Watch(var worked: Int) { val packs = HashMap<Player, List<Int>>(); var asked = false }
    private val watches = HashMap<FishingTrawlerSession, Watch>()

    private fun waiting(): List<Player> = (ActivityManager.getActivity("fishing trawler") as? FishingTrawlerActivity)?.waiting() ?: emptyList()

    /** The trip [p] is on, until it is won or they have paddled away from the wreck. */
    fun trip(p: Player): FishingTrawlerSession? =
        p.getAttribute<FishingTrawlerSession?>("ft-session", null)?.takeIf { it.isActive || it.boatSank && p.locks.isTeleportLocked }

    /** Helpers for [people]: the whole count for one, one fewer for each more. */
    fun crewFor(people: Int): Int = if (people == 0) 0 else (MinigameBots.count(key) + 1 - people).coerceAtLeast(0)

    private fun ashoreOrWaiting() = people().let { all -> val aboard = waiting(); all.filter { it in aboard || PIER.insideBorder(it) } }

    override fun peopleAround() = ashoreOrWaiting().isNotEmpty() || people().any { trip(it) != null }

    /** Those at sea, and a crew for whoever is at the pier or aboard for the next trip. */
    override fun population() = crewFor(ashoreOrWaiting().size) + bots.count { trip(it.player) != null }

    override fun newProfile(): BotProfile {
        val around = ashoreOrWaiting()
        val near = around.getOrNull(if (around.isEmpty()) 0 else bots.size % around.size)
        val levels = Levels.combat(Levels.matched(around, bots.size)?.let { Levels.centreFor(it) } ?: Levels.around(45, 30), 8).toMutableMap()
        for (s in intArrayOf(Skills.FISHING, Skills.CRAFTING)) levels[s] = Levels.around(near?.skills?.getStaticLevel(s) ?: 50, 25)
        levels[Skills.FISHING] = levels.getValue(Skills.FISHING).coerceAtLeast(15) // the gangplank's own rule
        return BotProfile("deckhand", levels, 0, 0.0, Competence.roll())
    }

    override fun dress(bot: MinigameBot) = stock(bot.player)

    private fun stock(p: Player) {
        p.inventory.clear()
        p.inventory.add(Item(Items.SWAMP_PASTE_1941, PASTE), Item(Items.ROPE_954, ROPES), Item(Items.BAILING_BUCKET_583))
    }

    override fun committed(bot: MinigameBot) = trip(bot.player) != null || bot.player in waiting()

    override fun organise() {
        for (b in bots) {
            val s = trip(b.player)
            if (s == null && b.memory.remove("trip") != null) {
                // home, or ashore up the coast after a sinking: from there they are done for the day
                b.gamesPlayed++
                b.side = null
                if (PIER.insideBorder(b.player) || b.player.properties.teleportLocation?.let { PIER.insideBorder(it) } == true) stock(b.player) else b.retiring = true
            }
            if (s != null) b.memory["trip"] = s
        }
        watch()
        val wanted = crewFor(waiting().count { isPerson(it) })
        val crew = bots.filter { it.side != null && trip(it.player) == null }
        if (crew.size > wanted) crew.sortedBy { committed(it) }.take(crew.size - wanted).forEach { it.side = null }
        else bots.filter { it.side == null && !it.retiring && trip(it.player) == null }.take(wanted - crew.size).forEach { it.side = "aboard" }
    }

    /** Notes when a person on each trip last used paste, rope or a bucket. */
    private fun watch() {
        val trips = bots.mapNotNull { trip(it.player) }.toSet()
        watches.keys.retainAll(trips)
        for (s in trips) {
            val w = watches.getOrPut(s) { Watch(now) }
            for (p in s.players) {
                if (!isPerson(p)) continue
                val pack = SUPPLIES.map { amountInInventory(p, it) }
                val had = w.packs.put(p, pack)
                if (had != null && had != pack) { w.worked = now; w.asked = false }
            }
        }
    }

    /** Whether [s]'s helpers work: a person is aboard and has been working too. */
    private fun helping(s: FishingTrawlerSession): Boolean =
        s.players.any { isPerson(it) } && now - (watches[s]?.worked ?: now) <= PATIENCE

    override fun think(bot: MinigameBot) {
        if (!bot.ready() || bot.busy()) return
        bot.acted()
        val p = bot.player
        bot.closeInterfaces() // the trip's opening screen, or a repair's words
        val s = trip(p)
        when {
            s == null -> ashore(bot)
            s.boatSank -> {
                bot.task = "swimming for a barrel"
                Scan.nearest(p.location, 15, BARREL_1, BARREL_2)?.let { bot.interact(it, "climb-on") }
            }
            helping(s) -> if (!bot.fumble()) work(bot, s)
            else -> {
                bot.task = "waiting for a hand"
                watches[s]?.let { if (!it.asked && s.players.any { q -> isPerson(q) }) { it.asked = true; bot.say("we need everyone on this, grab some paste or a bucket") } }
            }
        }
    }

    private fun ashore(bot: MinigameBot) {
        val p = bot.player
        when {
            p in waiting() -> if (bot.side == null) {
                bot.task = "leaving the ship"
                Scan.nearest(p.location, 12, EXIT_PLANK)?.let { bot.interact(it, "cross") }
            } else bot.task = "waiting to sail"
            bot.retiring -> {}
            bot.side != null -> {
                bot.task = "boarding"
                val plank = getScenery(PLANK_ON)?.takeIf { it.id == ENTRANCE_PLANK }
                if (plank != null) bot.interact(plank, "cross") else bot.walkTo(BY_PLANK)
            }
            else -> { bot.task = "on the pier"; bot.idleAround(BY_PLANK, 2) }
        }
    }

    // ---- at sea ----

    private fun work(bot: MinigameBot, s: FishingTrawlerSession) {
        val p = bot.player
        val mates = bots.filter { it !== bot && trip(it.player) === s }
        // the net: the nearest of the helpers with rope, and only one
        if (s.netRipped && inInventory(p, Items.ROPE_954) && mates.none { it.memory["job"] == NET }) {
            bot.memory["job"] = NET
            bot.task = "mending the net"
            if (!deck(bot, s, 1)) return
            getScenery(s.base.transform(NET_X, NET_Y, 1))?.let { net -> bot.reachThen(net) { if (s.netRipped) s.repairNet(p) } }
            return
        }
        bot.memory.remove("job")
        if (inInventory(p, Items.BAILING_BUCKET_585)) {
            bot.task = "emptying the bucket"
            bot.interact(p.inventory.getItem(Item(Items.BAILING_BUCKET_585)), "empty")
            return
        }
        if (inInventory(p, Items.SWAMP_PASTE_1941)) {
            val leak = leakFor(bot, s, mates)
            if (leak != null) {
                bot.memory["job"] = leak.location
                bot.task = "patching a leak"
                if (deck(bot, s, 0)) bot.interact(leak, "fill")
                return
            }
        }
        if (s.waterAmount >= BAIL_FROM && inInventory(p, Items.BAILING_BUCKET_583)) {
            bot.task = "bailing"
            if (deck(bot, s, 0)) bot.interact(p.inventory.getItem(Item(Items.BAILING_BUCKET_583)), "bail-with")
            return
        }
        bot.task = "watching for leaks"
        if (deck(bot, s, 0)) bot.idleAround(s.base.transform(33, 24, 0), 3)
    }

    /** The nearest leak no other helper is at and no person stands beside. */
    private fun leakFor(bot: MinigameBot, s: FishingTrawlerSession, mates: List<MinigameBot>): Scenery? {
        val taken = mates.map { it.memory["job"] }
        val people = s.players.filter { isPerson(it) }
        return s.leaks().filter { l -> l.location !in taken && people.none { it.location.withinMaxnormDistance(l.location, 1) } }
            .minByOrNull { it.location.getDistance(bot.player.location) }
    }

    /** True on the boat's floor [z]; otherwise takes the nearest ladder to it. */
    private fun deck(bot: MinigameBot, s: FishingTrawlerSession, z: Int): Boolean {
        if (bot.player.location.z == z) return true
        // the two ladders amidships and at the bow
        val ladder = listOf(28 to 26, 37 to 24).mapNotNull { (x, y) -> getScenery(s.base.transform(x, y, 1 - z)) }
            .filter { it.id == LADDER_UP || it.id == LADDER_DOWN }.minByOrNull { it.location.getDistance(bot.player.location) } ?: return false
        bot.interact(ladder, if (z > 0) "climb-up" else "climb-down")
        return false
    }
}
