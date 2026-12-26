package platform.bots.minigames

import core.api.TickListener
import core.game.system.config.ServerConfigParser
import platform.bots.minigames.bountyhunter.BountyHunterBots
import platform.bots.minigames.castlewars.CastleWarsBots
import platform.bots.minigames.clanwars.ClanWarsBots
import platform.bots.minigames.clanwars.FfaBots
import platform.bots.minigames.duel.DuelArenaBots
import platform.bots.minigames.fistofguthix.FistOfGuthixBots
import platform.bots.minigames.stealingcreation.StealingCreationBots

/**
 * Minigame bots: scripted server-side players (AIPlayers, never residents) who fill minigame lobbies and play the
 * games, so a lone player gets a full game and the camps look busy. Each bot is an [AIPlayer][core.game.bots.AIPlayer]:
 * it never saves, the academy hiscores and Telemetry skip it, and its name comes from [BotNames].
 *
 * The parts, and how the next minigame reuses them:
 * - [BotProfile]: role, levels, gear tier, aggression and [Competence] (reaction ticks, mistake rate, eat threshold).
 *   A game rolls profiles from a [RoleMix] (role weights) and its own level and gear table.
 * - [MinigameBot]: one bot and the behaviour toolkit every brain uses (walk to, interact, use an item on, attack, eat
 *   or flee at a hitpoint fraction, pick up, wield, wait in the lobby). The toolkit only issues what a player's client
 *   would: object and item options through InteractionListeners, combat through Entity.attack, walking through the
 *   pathfinder, so a game's own rules (zones, checks, scoring) judge the bot like anyone else.
 * - [PopulationController]: one per minigame. It spawns bots near the lobby while a person is near, keeps the sides
 *   filled to the configured count around the people waiting ([PopulationController.botsWanted]), runs each bot's
 *   brain once a tick, and retires a bot after a few games so the faces change.
 *
 * A new minigame needs a controller (where the lobby is, who is waiting on which side, how a bot joins and leaves)
 * and a brain per role; Bounty Hunter, Clan Wars, the Duel Arena and Fist of Guthix are built that way in their packages here, from
 * the same toolkit as Stealing Creation and Castle Wars.
 *
 * World config (academy keys under [world]): `minigame_bots` (on unless the config says false: a fresh world
 * has its bots; on for every world unless config.yaml says otherwise) and a population per game, `minigame_bots_<key>`, with the defaults in [DEFAULTS].
 */
object MinigameBots {
    /** Bots per game when its key is not set: a whole game's worth (both sides) for the team games. */
    val DEFAULTS = mapOf("sc" to 40, "cw" to 10, "bh" to 36, "clanwars" to 51, "duel" to 4, "fog" to 100, "ffa" to 60, "ba" to 24, "sw" to 20, "pc" to 60, "dg" to 12,
        "ft" to 3, "temple" to 5, // helpers for one person at the Fishing Trawler and the Flamtaer temple: fewer as more people come
        "world" to platform.bots.world.WorldBots.DEFAULT) // the everyday world's residents (platform.bots.world.WorldBots), whose own key is `world_bots`

    /** Tests and the server switch this; null means "read the world config". */
    var enabledOverride: Boolean? = null
    val countOverride = HashMap<String, Int>()

    val enabled: Boolean get() = enabledOverride ?: platform.scaling.Preset.flag("minigame_bots", ServerConfigParser.tomlData, true)

    fun count(key: String): Int = countOverride[key]
        ?: ServerConfigParser.tomlData?.getLong("world.minigame_bots_$key", DEFAULTS.getValue(key).toLong())?.toInt()
        ?: DEFAULTS.getValue(key)

    val controllers: List<PopulationController> by lazy {
        listOf(StealingCreationBots, CastleWarsBots, BountyHunterBots, ClanWarsBots, FfaBots, DuelArenaBots, FistOfGuthixBots, platform.bots.minigames.barbassault.BarbAssaultBots, platform.bots.world.WorldBots)
            .plus(platform.bots.minigames.troublebrewing.TroubleBrewingBots) // Trouble Brewing: both crews, while a person waits or plays
            .plus(platform.bots.minigames.soulwars.SoulWarsBots) // Soul Wars: both teams, while a person waits or plays
            .plus(platform.bots.minigames.pestcontrol.PestControlBots) // Pest Control: the three landers, while a person is at one
            .plus(platform.bots.minigames.fishingtrawler.FishingTrawlerBots) // Fishing Trawler: deckhands, while a person is at the pier or at sea
            .plus(platform.bots.minigames.shadesofmortton.MorttonTempleBots) // Shades of Mort'ton: builders and guards, while a person is at the temple
            .plus(platform.bots.minigames.daemonheim.DaemonheimBots) // Daemonheim: the castle hall's parties and waiting rooms
    }

    /** Slots of the world's player list (ServerConstants.MAX_PLAYERS, the client's limit) the bots always leave free for people logging in. */
    const val PEOPLE_ROOM = 100

    /**
     * People first: the share of every game's population that fits beside the people online. A bot
     * holds a slot of the world's player list as a person does, and nothing made the bots leave as the world filled:
     * with some 700 of them a login found no slot at about 1,300 people. [others] are the artificial players no
     * controller owns (the world's gatherers, core.game.world.ImmerseWorld), [wanted] every controller's population.
     * [yieldAt] (`bots_yield_players` under [world]; 0, the default, is off) thins them earlier: the share also falls in
     * step with the people online and is nothing at that many, for a world whose `player_cap` is well under its slots.
     */
    fun share(people: Int, others: Int, wanted: Int, slots: Int = core.ServerConstants.MAX_PLAYERS - 1, yieldAt: Int = this.yieldAt): Double {
        val fit = if (wanted <= 0) 1.0 else ((slots - PEOPLE_ROOM - people - others).toDouble() / wanted).coerceIn(0.0, 1.0)
        return if (yieldAt <= 0) fit else minOf(fit, (1.0 - people.toDouble() / yieldAt).coerceAtLeast(0.0))
    }

    val yieldAt: Int get() = ServerConfigParser.tomlData?.getLong("world.bots_yield_players", 0L)?.toInt() ?: 0

    /** [share] as of this tick: what each controller scales its population by (PopulationController.tick). */
    var share = 1.0
        internal set

    fun tick() {
        if (platform.relay.Crossing.ahead) return
        platform.bots.BotTalk.tick()
        val artificial = core.game.world.repository.Repository.players.count { it.isArtificial }
        share = share(core.game.world.repository.Repository.players.size - artificial, artificial - controllers.sumOf { it.bots.size }, controllers.sumOf { it.population() })
        for (c in controllers) {
            try { platform.live.TickTimes.part("bots_${c.key}") { c.tick() } } catch (e: Exception) { failed(c.key, e) } // each controller's share, on /metrics
        }
    }

    /** the causes already logged: an exception's class and where it was thrown */
    val failures = HashSet<String>()

    /** Logs a brain's exception with its stack, once per distinct cause: a bot that throws every tick would bury the log. */
    fun failed(what: String, e: Exception) {
        if (failures.add("${e.javaClass.name} ${e.stackTrace.firstOrNull()}")) core.api.log(this::class.java, core.tools.Log.ERR, "minigame bots $what: ${e.stackTraceToString()}")
    }
}

/** The world's tick drives every controller; with the feature off they only retire the bots they still have. */
class MinigameBotsTicker : TickListener {
    // a lean world (platform.rl.Lean) never had bots to retire: its ticks skip the ten controllers
    override fun tick() { if (!platform.rl.Lean.on) MinigameBots.tick() }
}
