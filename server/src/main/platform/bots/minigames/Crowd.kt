package platform.bots.minigames

import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import kotlin.random.Random

/**
 * A place's crowd: bots that never play, only make a lobby look like a 2009 world's. Each has a habit: standing about,
 * running to the nearest [bank] and back, chatting, advertising (its own line, repeated now and then, as advertisers
 * did), or trading (it finds another of the crowd, they face each other a while and settle up). Every crowd bot is a
 * trader ([platform.bots.BotTrade]): it carries a purse and stock that fit its level, a person's trade request opens a real
 * trade, and an advertiser's "selling"/"buying" lines are made from what it holds and wants. Lines never repeat
 * within the last dozen said, and the crowd speaks at most once every few ticks, so the chat box reads as a crowd's;
 * every public line, an advert too, also comes out of the region's [CrowdChat] budget, which shrinks as people arrive.
 * While no person is within [reach] tiles of [centre] the whole crowd stands still (nobody sees it; the CPU stays
 * free). A crowd bot logs out after a while and the controller logs a new one in, so the faces change.
 */
class Crowd(
    val centre: Location,
    /** where people stand about: each bot picks one and stands near it */
    val spots: () -> List<Location>,
    /** the nearest bank's banker or booth tile */
    val bank: Location,
    val chat: List<String>,
    val adverts: List<String>,
    val reach: Int = 100,
    val publicSpot: Boolean = false,
    val approach: ((MinigameBot, Location, Int) -> Boolean)? = null,
) {
    enum class Habit(val weight: Int) { IDLER(30), BANKER(18), CHATTER(20), ADVERTISER(12), TRADER(20) }

    /** Yes, no, bow, wave, cheer, think, laugh, dance, clap, beckon. */
    private val EMOTES = intArrayOf(855, 856, 858, 863, 862, 857, 861, 866, 865, 864)
    private val TRADE_ASK = listOf("trade?", "u still selling?", "ill take it", "how much for it", "deal", "can i see?", "trade me")
    private val TRADE_OK = listOf("k", "sure", "ok", "1 sec", "yeah", "kk")
    private val TRADE_DONE = listOf("ty", "thx", "ty!", "pleasure", "np", "thanks m8")

    private var awakeAt = -1
    private var awake = false
    private var nextLine = 0
    private val recent = ArrayDeque<String>()

    /** True while a person is near enough to see the crowd (asked once a tick). */
    fun awake(controller: PopulationController): Boolean {
        if (awakeAt != controller.now) { awakeAt = controller.now; awake = controller.people().any { it.location.withinDistance(centre, reach) } }
        return awake
    }

    fun habit(bot: MinigameBot): Habit = bot.memory.getOrPut("crowd:habit") { pick(Habit.values().toList()) { it.weight } } as Habit

    fun think(bot: MinigameBot, controller: PopulationController, others: List<MinigameBot>) {
        platform.bots.BotTrade.enlist(bot)
        if (platform.bots.BotTrade.think(bot)) return // a person's trade has its attention
        if (!awake(controller)) return
        if (!bot.ready() || bot.busy()) return
        val leaveAt = bot.memory.getOrPut("crowd:leaveAt") { bot.now + Random.nextInt(1500, 4500) } as Int
        if (bot.now > leaveAt && bot.memory["crowd:partner"] == null) { bot.retiring = true; return }
        bot.closeInterfaces()
        // the other half of a trade stands and waits for it
        (bot.memory["crowd:partner"] as? MinigameBot)?.let { trade(bot, it); bot.acted(); return }
        when (habit(bot)) {
            Habit.BANKER -> bankRun(bot)
            Habit.TRADER -> if (!seekTrade(bot, others)) stand(bot, chatty = 60)
            Habit.CHATTER -> stand(bot, chatty = 6)
            Habit.ADVERTISER -> advertise(bot)
            Habit.IDLER -> stand(bot, chatty = 90)
        }
        bot.acted()
    }

    /** Stands near its spot: now and then a step, an emote, a line (one in [chatty] decisions, the crowd permitting). */
    private fun stand(bot: MinigameBot, chatty: Int) {
        val spot = spot(bot)
        if (!bot.near(spot, 3)) {
            // a spot with no way to it (a walkable tile walled off) is given up after a while for another
            if (bot.now - (bot.memory["crowd:spotAt"] as? Int ?: bot.now) > SPOT_TICKS) { bot.memory.remove("crowd:spot"); return }
            bot.task = "walking over"; Route.go(bot, spot, 2); return
        }
        bot.task = "standing about"
        when {
            Random.nextInt(chatty) == 0 && say(bot, chat) -> {}
            Random.nextInt(30) == 0 -> bot.player.animate(Animation(EMOTES.random()))
            Random.nextInt(50) == 0 -> bot.memory.remove("crowd:spot")
            else -> bot.idleAround(spot, 1)
        }
    }

    private fun spot(bot: MinigameBot): Location = bot.memory.getOrPut("crowd:spot") {
        bot.memory["crowd:spotAt"] = bot.now
        val chosen = spots().random()
        if (publicSpot) chosen else chosen.transform(Random.nextInt(-2, 3), Random.nextInt(-2, 3), 0)
    } as Location

    /** To the bank, a while at the booth, back to a spot, a while there, and again. */
    private fun bankRun(bot: MinigameBot) {
        val until = bot.memory["crowd:until"] as? Int ?: 0
        when (bot.memory["crowd:leg"] ?: "there") {
            "there" -> if (bot.now < until) stand(bot, 120) else {
                bot.task = "running to the bank"
                if (approach?.invoke(bot, bank, 2) ?: bot.near(bank, 2)) { bot.memory["crowd:leg"] = "banking"; bot.memory["crowd:until"] = bot.now + Random.nextInt(6, 20); bot.player.faceLocation(bank) }
                else if (approach == null) Route.go(bot, bank, 2)
            }
            "banking" -> {
                bot.task = "banking"
                if (bot.now >= until) { bot.memory["crowd:leg"] = "there"; bot.memory.remove("crowd:spot"); bot.memory["crowd:until"] = bot.now + Random.nextInt(100, 300) }
                // walking back is the standing leg's first step, once the time is up
                if (bot.memory["crowd:leg"] == "there") Route.go(bot, spot(bot), 2)
            }
        }
    }

    /** An advertiser keeps its own line and says it every half a minute or so; every other time it advertises what it has to sell or wants to buy. */
    private fun advertise(bot: MinigameBot) {
        val line = bot.memory.getOrPut("crowd:advert") { adverts.random() } as String
        val next = bot.memory["crowd:nextAd"] as? Int ?: 0
        if (bot.now >= next && bot.near(spot(bot), 3)) {
            bot.memory["crowd:nextAd"] = bot.now + Random.nextInt(40, 90)
            bot.task = "advertising"
            val goods = bot.memory["crowd:adGoods"] != true
            bot.memory["crowd:adGoods"] = goods
            if (CrowdChat.allow(bot.player.location, advert = true)) bot.say((if (goods) platform.bots.BotTrade.advert(bot) else null) ?: line)
            return
        }
        stand(bot, chatty = 200)
    }

    /** A trader looks for another of the crowd standing near, walks over and starts a trade. */
    private fun seekTrade(bot: MinigameBot, others: List<MinigameBot>): Boolean {
        // a trade now and then with someone a few steps off: one every few decisions walks a trader to and fro
        if (Random.nextInt(30) != 0) return false
        val other = others.filter {
            it !== bot && !it.retiring && it.memory["crowd:partner"] == null && it.memory["crowd:leg"] != "banking" &&
                it.player.location.withinDistance(bot.player.location, 8)
        }.randomOrNull() ?: return false
        val until = bot.now + Random.nextInt(15, 40)
        bot.memory["crowd:partner"] = other; bot.memory["crowd:until"] = until; bot.memory["crowd:asked"] = false
        other.memory["crowd:partner"] = bot; other.memory["crowd:until"] = until; other.memory["crowd:asked"] = true
        trade(bot, other)
        return true
    }

    /** Beside the partner, facing it, a word to open and one to close; the one who asked walks over. */
    private fun trade(bot: MinigameBot, other: MinigameBot) {
        val until = bot.memory["crowd:until"] as? Int ?: 0
        if (!other.player.isActive || other.memory["crowd:partner"] !== bot || bot.now >= until) {
            if (other.player.isActive && Random.nextBoolean()) say(bot, TRADE_DONE, force = true)
            bot.memory.remove("crowd:partner")
            if (other.memory["crowd:partner"] === bot) other.memory.remove("crowd:partner")
            return
        }
        bot.task = "trading ${other.name}"
        if (!bot.near(other.player.location, 1)) { if (bot.memory["crowd:asked"] == false) bot.walkTo(other.player.location); return }
        platform.bots.BotTrade.face(bot, other.player)
        if (bot.memory["crowd:spoke"] != until) {
            bot.memory["crowd:spoke"] = until
            say(bot, if (bot.memory["crowd:asked"] == false) TRADE_ASK else TRADE_OK, force = true)
        }
    }

    /** A line from [pool] that the crowd hasn't said lately; false when the crowd spoke a moment ago ([force] skips that) or the region's [CrowdChat] budget is spent. */
    private fun say(bot: MinigameBot, pool: List<String>, force: Boolean = false): Boolean {
        if (!force && bot.now < nextLine) return false
        if (!CrowdChat.allow(bot.player.location, advert = false)) return false
        val line = pool.filter { it !in recent }.randomOrNull() ?: pool.random()
        recent.addLast(line); while (recent.size > 12) recent.removeFirst()
        if (!force) nextLine = bot.now + Random.nextInt(4, 12)
        bot.say(line)
        return true
    }

    companion object {
        /** ticks a crowd bot walks toward its spot before it picks another */
        const val SPOT_TICKS = 100

        /** A crowd's size from the world config (`minigame_bots_<key>`), else [default]; tests set [MinigameBots.countOverride]. */
        fun size(key: String, default: Int): Int = MinigameBots.countOverride[key]
            ?: core.game.system.config.ServerConfigParser.tomlData?.getLong("world.minigame_bots_$key", default.toLong())?.toInt() ?: default
    }
}
