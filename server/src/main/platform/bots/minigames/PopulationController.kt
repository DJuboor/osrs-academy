package platform.bots.minigames

import core.game.bots.AIPlayer
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.repository.Repository
import kotlin.random.Random

/**
 * Keeps one minigame populated, all the time (the bots are the world's regulars, there before a person arrives and
 * after they go): it logs bots in at [spawnArea] up to the configured count; it runs each bot's [think] once a tick; it
 * retires a bot that has played its games or is no longer wanted, once the bot is out of any game ([committed]).
 * Subclasses say where people are, which side wants bots ([botsWanted] does the arithmetic), and how a role plays.
 */
abstract class PopulationController(val key: String) {
    val bots = ArrayList<MinigameBot>()
    private var nextSpawn = 0

    /** Where a new bot logs in: around the lobby. */
    abstract val spawnArea: ZoneBorders

    /** A fresh profile for a bot that is about to log in. */
    abstract fun newProfile(): BotProfile

    /** The brain: called once a tick for each bot. */
    abstract fun think(bot: MinigameBot)

    /** True while the bot is in a game (or queued for one) and must not log out yet. */
    abstract fun committed(bot: MinigameBot): Boolean

    /** How many bots to keep while a person is about: the configured count, unless a game keeps a crowd as well. */
    open fun population() = MinigameBots.count(key)

    /** False while a retiring bot still has somewhere to walk out of first (a pen); it logs out once this is true. */
    open fun readyToLeave(bot: MinigameBot) = true

    /** Gear and inventory a bot arrives with. */
    open fun dress(bot: MinigameBot) {}

    /** A bot is about to log out for good: what it holds can be accounted for. */
    open fun leaving(bot: MinigameBot) {}

    /** Once a tick before the bots think: hand out sides, count games played. */
    open fun organise() {}

    /** Which of the [free] bots takes an empty place among [team], a group of the Group Finder's; null leaves it empty for now. */
    open fun companion(free: List<Player>, team: List<Player>): Player? = free.firstOrNull()

    val now: Int get() = GameWorld.ticks

    fun isPerson(p: Player?) = p != null && p.isActive && !p.isArtificial

    fun people(): List<Player> = Repository.players.filter { isPerson(it) }

    /** How many bots to keep now: fewer as the world fills with people ([MinigameBots.share]). */
    val wanted: Int get() = if (MinigameBots.enabled) (population() * MinigameBots.share).toInt() else 0

    fun tick() {
        val wanted = wanted
        // the bots live here whether or not a person is about: someone who walks up finds the place as busy as it will
        // be, not a lobby that fills while they watch
        // fewer as the world fills with people (MinigameBots.share): a bot never holds the slot a person logs into
        val active = bots.count { !it.retiring }
        if (active < wanted && now >= nextSpawn) {
            spawn()
            // a world coming up fills quickly; after that a replacement logs in every few ticks, as people do
            nextSpawn = now + if (active < wanted * 3 / 4) 1 else Random.nextInt(2, 7)
        }
        var surplus = active - wanted
        for (b in bots) {
            if (b.retiring || committed(b)) continue
            if (surplus > 0 || b.gamesPlayed >= b.gamesToPlay) { b.retiring = true; surplus-- }
        }
        organise()
        for (b in bots.toList()) {
            if (!b.player.isActive) { bots.remove(b); BotNames.release(b.name); platform.bots.BotTalk.unregister(b); continue }
            if (b.retiring && !committed(b) && readyToLeave(b)) { despawn(b); continue }
            // one bot's exception is that bot's: the rest of the game's bots still think this tick
            try { Pvp.tick(b); think(b) } catch (e: Exception) { MinigameBots.failed("$key ${b.name}", e) }
        }
    }

    /** Where the next bot logs in: a free tile of [spawnArea]. */
    open fun spawnLoc(): Location = spawnArea.randomWalkableLoc

    fun spawn(at: Location = spawnLoc()): MinigameBot {
        val bot = login(at, BotNames.next(), newProfile())
        dress(bot)
        Gear.polish(bot.player)
        bot.acted(Random.nextInt(0, 5))
        return bot
    }

    /** [name] is in the world at [at], with [profile]'s levels and nothing worn or carried yet. */
    protected fun login(at: Location, name: String, profile: BotProfile): MinigameBot {
        val player = AIPlayer(at, name)
        // a uid of its own: the impact logs, and the games that score from them, tell players apart by it
        player.details.accountInfo.uid = BOT_UID_BASE + nextUid++
        val bot = MinigameBot(player, profile)
        platform.bots.BotTalk.register(bot, key) // spoken to, it answers (platform.bots.BotTalk)
        bot.applyLevels()
        bots.add(bot)
        return bot
    }

    /**
     * Gives [bot], out of sight and in no game, the levels and kit of [profile] (one built for the people it is about to
     * play with: [Levels.matched]). What it wore and carried goes; what [dress] gives comes in its place.
     */
    fun refit(bot: MinigameBot, profile: BotProfile) {
        bot.profile = profile
        bot.player.equipment.clear(); bot.player.inventory.clear()
        bot.player.spellBookManager.setSpellBook(SpellBookManager.SpellBook.MODERN) // [dress] opens the ancients for a mage who can cast them
        bot.applyLevels()
        dress(bot)
        Gear.polish(bot.player)
        bot.player.fullRestore()
    }

    /** Logs the bot out as a disconnect would: the world's logout listeners first (an AIPlayer skips them), then gone. */
    fun despawn(bot: MinigameBot) {
        bots.remove(bot)
        platform.bots.BotTalk.unregister(bot)
        leaving(bot)
        val p = bot.player
        try { GameWorld.logoutListeners.forEach { it.logout(p) } } catch (e: Exception) { core.api.log(this::class.java, core.tools.Log.ERR, "bot logout ${bot.name}: $e") }
        AIPlayer.deregister((p as AIPlayer).uid)
        BotNames.release(bot.name)
    }

    /** Every bot out, now (tests, and the feature switched off with no game running). */
    fun clear() { for (b in bots.toList()) despawn(b) }

    companion object {
        /** far above any account's uid (the database counts from 1) */
        const val BOT_UID_BASE = 1_500_000_000
        private var nextUid = 0

        /**
         * Bots wanted per side: each side is filled to [perSide] players, people first; if people on one side
         * outnumber that, the other sides grow to match, up to [max].
         */
        fun <S> botsWanted(people: Map<S, Int>, perSide: Int, max: Int): Map<S, Int> {
            val size = maxOf(perSide, people.values.maxOrNull() ?: 0).coerceAtMost(max)
            return people.mapValues { (size - it.value).coerceAtLeast(0) }
        }
    }
}
