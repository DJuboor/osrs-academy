package platform.rl

import content.minigame.duel.DuelRule
import core.game.node.entity.player.Player
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import platform.bots.minigames.Competence
import platform.bots.minigames.MinigameBot
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.atomic.AtomicReference

/**
 * Minigame bots fighting through the seat server (research/rl/rs_rl/seats.py), a game at a time. With `rl_seats_url` in
 * the world's config and a game's dial `rl_bots_<game>` on (off by default), that game's brain seats a bot for each tick
 * it wants it fighting ([seat]); Pvp.kt's targeting, prayers and eating give way to the policy, and routing and the
 * game's objectives stay the brain's.
 *
 * At each tick's end ([tickEnd], MajorUpdateWorker after the paced seats' step) every seat steps as a paced champion does
 * (Env.paced): the end of its last step, its observation in duel_macro's space, then the act the server chose on the
 * observation of the tick before: one tick of reaction, as the wall's champions play (--reaction-delay 1). The tick's
 * rows go to the server in one request (Env.packAll's layout, each row's seat, policy and whether its fight is new); the
 * answer is waited for nowhere. An act not back by the tick's end is played at the next tick's start ([tickStart]) if it
 * is back by then, where the world is as that tick end left it and the click goes in on the same tick (Env.paced's late
 * step, c92e79cf); the rows that tick end observed go out then. One not back by then (late), or that the server answered
 * null, fights that tick with the scripted fighter (its game's fallback); while the server is down (refused, an error,
 * no answer in [DOWN_AFTER_MS]) no bot is seated for [RETRY_TICKS] ticks. So the world never waits on it.
 *
 * A bot is seated in its own gear as it stands (Duel.read, as env_seat's duel seat: its worn set, the weapons it
 * carries as sets of their own, its specials' weapons, food, potions, runes, book and levels; no kit named, the gear
 * entry telling what it carries), with the duel seat's arms (every spell and special it holds) and its fight zone about
 * where it stands. Its game's kit nearest its role ([kit]) and its Competence pick the wall's tier in that kit (novice
 * Novice ... elite Champion: the server's policy keys "<kit>:<tier>", rs_rl.seats --wall) and that tier's click budget
 * (scaled to the world's tick). It fights without forced engagement, as the scripted bots and people at the Duel
 * Arena do and as the wall's tiers are ordered (the unengaged lines). The duel's rules close what they forbid in the
 * masks, and an act's forbidden options are dropped before it is applied (Q4).
 *
 * Live play as training data: with `rl_log_live` (off by default, on for the dev world) each row says `log`, its fight's first
 * row carries the game, the opponent's kind (a person, a scripted bot, an RL bot), both sides' gear, the tick and the
 * clicks, every row the fate of the act before it ("did": policy, start, null, scripted, pending while it waits for the
 * next tick's start), and a fight's end goes to the server as POST /end with its seat and outcome ([record]); the server
 * writes the episode (rs_rl.seats --log-dir).
 *
 * A minigame's whole play (a Group Finder place filled by RL plays every act of the game, not only
 * its fights): its brain seats the bot for the game with a [Play] ([play]), whose rows are in the game's own space (the
 * row's `space`; its policy key the space's name, rs_rl.seats --game) and whose acts go through the game's own act path.
 * The tick end, the late step at the next tick's start, the scripted fallback (its brain's turn), the server's being down
 * and the live log are the duels'; the game's end is told with [result]. Stealing Creation's is Sc.Live; Fist of
 * Guthix, Castle Wars, the Fight Pit, Bounty Hunter and the Wilderness each have a Play over their space too (Fog.Live,
 * Castle.Live, Pit.Live, Bounty.Live, Wild.Live: a person's character its own AI handed over, [playPerson]); their
 * bots take one once a policy passes its place check. A world hands a person's game over only where its seat server
 * serves that space ([serves]: `rl_seats_games`, the server's --game list as deploy/config.py renders it).
 */
object Seats {
    /** A minigame's whole play by a policy: its rows in its own space, its acts through its game's act path. */
    interface Play {
        /** The contract's space its rows are in; the server answers them with that space's policy (its key the name). */
        val space: String
        /** This tick end's row (obs, mask and privileged, as env_step's), or null once its player is out of the game. */
        fun row(): Map<String, Any?>?
        /** Applies an act the row's mask allows (game thread); what it did. */
        fun act(a: platform.agent.Agent, act: List<Int>): String
        /** The seat let go (its game over, its bot gone, the server down). */
        fun release()
    }

    /** No answer for this long: the server is down. */
    const val DOWN_AFTER_MS = 2000L
    /** Ticks a down server is left before bots are seated again. */
    const val RETRY_TICKS = 50
    /** The wall's tiers' clicks a 600 ms tick (rs_rl.arena TIER_CLICKS), novice to elite. */
    private val TIER_CLICKS = intArrayOf(3, 4, 6, 8)
    /** The wall's tiers (rs_rl.arena TIERS), by competence: novice Novice, average Adept, skilled Expert, elite Champion. */
    private val TIERS = listOf("novice", "adept", "expert", "champion")
    /** A competence as the live check's lines name it. */
    fun competence(c: Competence) = c.name.lowercase()
    /** The server's policy key for [bot]: its kit's wall tier for its competence ("main:novice"). */
    fun policy(bot: MinigameBot) = "${kit(bot)}:${TIERS[bot.profile.competence.ordinal]}"

    /** Tests set these; null reads the world's config. */
    @Volatile var urlOverride: String? = null
    @Volatile var shadowOverride: Boolean? = null
    val dialOverride = HashMap<String, Boolean>()
    private val configured by lazy { ServerConfigParser.tomlData?.getString("world.rl_seats_url", "")?.takeIf { it.isNotBlank() } }
    private val shadowConfigured by lazy { ServerConfigParser.tomlData?.getBoolean("world.rl_seats_shadow", false) ?: false }
    @Volatile var logOverride: Boolean? = null
    private val logConfigured by lazy { ServerConfigParser.tomlData?.getBoolean("world.rl_log_live", false) ?: false }
    /** `rl_log_live`: live play kept for training (the seats' rows and ends here; env_info's log_live for fight()). */
    @JvmStatic val logging: Boolean get() = logOverride ?: logConfigured
    private val url: String? get() = urlOverride ?: configured
    /** Whether [game]'s bots fight through the server (its dial on, a server configured). */
    fun on(game: String): Boolean = url != null && (dialOverride[game] ?: ServerConfigParser.tomlData?.getBoolean("world.rl_bots_$game", false) ?: false)

    @Volatile var gamesOverride: Set<String>? = null
    private val gamesConfigured by lazy { (ServerConfigParser.tomlData?.getString("world.rl_seats_games", "stealingcreation") ?: "stealingcreation").split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet() }
    /** Whether the world's seat server plays [space]'s rows (`rl_seats_games`: config.yaml's seats.games as the server
     *  was started with them, Stealing Creation's alone where the key is absent): a row of a space it does not serve
     *  refuses the whole batch, so a person's game is handed over only where this says so. */
    fun serves(space: String): Boolean = url != null && space in (gamesOverride ?: gamesConfigured)

    val shareOverride = HashMap<String, Double>()
    /** Whether [bot] is one of [game]'s RL bots: the game's dial on and the bot among `rl_bots_<game>_share` of them (by
     *  its uid, so a bot is one or the other for its whole stay; default all), so a live check meets RL against scripted.
     *  The uid is hashed: bots' uids run in order, and uid mod 100 put whole runs of fifty arrivals on one side. */
    fun rl(bot: MinigameBot, game: String): Boolean = on(game) &&
        java.util.SplittableRandom(bot.player.details.accountInfo.uid.toLong()).nextDouble() < (shareOverride[game] ?: ServerConfigParser.tomlData?.getDouble("world.rl_bots_${game}_share", 1.0) ?: 1.0)

    val stageOverride = HashMap<String, Boolean>()
    /** `rl_bots_<game>_stage` (a measuring world's, off by default, with the game's dial on): its live check staged, the
     *  game pairing each idle RL bot with an idle scripted one of its own competence as fast as they come free, instead
     *  of waiting on the crowd's own pairings (r40-duel-live-2: the first check met 278 such duels in 5 hours). */
    fun staged(game: String): Boolean = on(game) &&
        (stageOverride[game] ?: ServerConfigParser.tomlData?.getBoolean("world.rl_bots_${game}_stage", false) ?: false)

    private val results = java.io.File("data/logs/rl-seats.jsonl")
    /** A finished fight of [game]'s, from [bot]'s side, for its live check: who fought (RL or scripted, competence, a
     *  person), whether [bot] won; one JSON line in data/logs/rl-seats.jsonl, kept under 16 MB (one older file beside it). */
    fun record(game: String, bot: MinigameBot, foe: Player, won: Boolean) {
        if (!on(game)) return
        val them = platform.bots.minigames.MinigameBots.controllers.firstNotNullOfOrNull { c -> c.bots.firstOrNull { it.player === foe } }
        val line = org.json.simple.JSONValue.toJSONString(linkedMapOf("tick" to GameWorld.ticks, "game" to game, "bot" to bot.name,
            "competence" to competence(bot.profile.competence), "rl" to rl(bot, game), "policy" to policy(bot), "role" to bot.profile.role,
            "foe" to foe.username, "person" to !foe.isArtificial, "foe_competence" to them?.let { competence(it.profile.competence) },
            "foe_rl" to them?.let { rl(it, game) }, "won" to won, "tick_ms" to core.ServerConstants.TICK_MS))
        ids.remove(bot.player)?.let { id -> if (logging) post("/end", linkedMapOf("seat" to id, "world" to WORLD, "won" to won, "game" to game,
            "opp" to opp(foe, game), "foe_competence" to them?.let { competence(it.profile.competence) }, "tick" to GameWorld.ticks)) }
        write(line)
    }

    /** A minigame's end for [bot], seated by [play] in it ([outcome]: what the game says of its play, its team's score and
     *  whether it won): one line in data/logs/rl-seats.jsonl for the game's live check, and the live log's POST /end. */
    fun result(game: String, bot: MinigameBot, space: String, outcome: Map<String, Any?>) {
        val line = linkedMapOf<String, Any?>("tick" to GameWorld.ticks, "game" to game, "bot" to bot.name, "competence" to competence(bot.profile.competence),
            "rl" to true, "policy" to space, "tick_ms" to core.ServerConstants.TICK_MS) + outcome
        ids.remove(bot.player)?.let { id -> if (logging) post("/end", linkedMapOf<String, Any?>("seat" to id, "world" to WORLD, "game" to game) + outcome) }
        write(org.json.simple.JSONValue.toJSONString(line))
    }

    private fun write(line: String) {
        try {
            results.parentFile.mkdirs()
            if (results.length() > 16L shl 20) results.renameTo(java.io.File(results.parentFile, "rl-seats.1.jsonl"))
            results.appendText(line + "\n")
        } catch (_: Exception) {}
    }

    /** `rl_seats_shadow` (a measuring world's, off by default): every minigame bot that engages a foe (Pvp.engage, any
     *  game) is seated in shadow: its rows go to the server and are answered, its acts are never applied and its game
     *  fights it as before, so a whole crowd's load on the tick and the server is measured with nothing it does changed. */
    private val shadowing: Boolean get() = url != null && (shadowOverride ?: shadowConfigured)
    /** Ticks a shadow seat is kept without an engage (a bot engages again only as its reaction allows). */
    const val SHADOW_HOLD = 8

    private val TASK by lazy { Episodes.task("duel_macro_mixed") }
    /** This world's id, sent with every row and end: each world counts its own seat ids ([nextId]), so two may have the same
     *  one, and a server that several worlds share keys its seats' queues and episodes by both. */
    private val WORLD by lazy { GameWorld.settings?.worldId ?: 0 }

    /** A seated bot, or a person's character its own AI handed over ([bot] null: [seatPerson]): a duel's (its foe, side,
     *  episode and rules) or a minigame's whole play ([play]; no foe or side). */
    class Seat(val id: Int, val p: Player, val bot: MinigameBot?, var foe: Player?, val game: String, val side: Duel.Side?, val ep: Episodes.Episode?,
               val agent: platform.agent.Agent, val rules: Set<DuelRule>, val shadow: Boolean, var fallback: () -> Unit, val play: Play? = null) {
        /** the tick its game last asked for it: a seat not asked for this tick is let go */
        var asked = GameWorld.ticks
        /** its first row starts the server's queue over */
        var fresh = true
        /** what became of its last act: policy, start, null, scripted, or pending (waiting for the next tick's start) */
        var did = "new"
    }

    /** A seated bot's last seat, until its game records the fight's end ([record]: the live log's POST /end). */
    private val ids = HashMap<Player, Int>()

    /** [foe]'s kind, as the live log tells it: a person, an RL bot of [game], or a scripted one. */
    private fun opp(foe: Player, game: String): String = if (!foe.isArtificial) "person" else
        platform.bots.minigames.MinigameBots.controllers.firstNotNullOfOrNull { c -> c.bots.firstOrNull { it.player === foe } }
            ?.let { if (rl(it, game)) "rl" else "scripted" } ?: "scripted"

    /** [b]'s gear as the live log keeps it: every set by item id, the single items, levels, food, potions, book, ammo, runes. */
    private fun gear(b: Duel.Build): Map<String, Any?> = linkedMapOf("sets" to b.sets, "items" to b.items, "stats" to b.stats,
        "food" to listOf(b.food, b.foods), "combo" to listOf(b.combo, b.combos), "potions" to b.potions.map { it.second },
        "book" to b.spellbook, "ammo" to b.ammo?.toList(), "runes" to b.runes.map { it.toList() })

    private val seats = LinkedHashMap<Player, Seat>()
    /** Counted from the second the server started: while a world's players move on, two of its servers seat bots at once. */
    private var nextId = (System.currentTimeMillis() / 1000).toInt()
    /** The request on its way: the tick it was sent at, its seats in row order; [answer]: what came back for it. */
    private var inFlight: Pair<Int, List<Seat>>? = null
    private val answer = AtomicReference<Pair<Int, List<List<Int>?>>?>(null)
    private var sentAt = 0L
    private var downUntil = 0
    @Volatile private var failed: String? = null
    private val client: HttpClient by lazy { HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofMillis(DOWN_AFTER_MS)).build() }

    /** Seated ticks fought with the policy's act; of them, acts back after their tick's end and played at the next tick's
     *  start (lateStart); rows whose act was not back by then (late); rows answered null; seated ticks fought scripted for
     *  any reason (late, null, a new seat, a request still out); requests sent; round trips (ms, the last few thousand). */
    var steps = 0L; var lateStart = 0L; var late = 0L; var unanswered = 0L; var scripted = 0L; var batches = 0L
    /** The seats whose act the last tick end waited for in vain, each with that tick end's mask ([tickStart]). */
    private var deferred: Map<Seat, Map<String, List<Int>>> = emptyMap()
    /** The rows the last tick end observed while a request was still out (its tick, rows, seats): sent at the next tick's
     *  start once that request is answered ([tickStart]). */
    private var held: Triple<Int, List<Map<String, Any?>>, List<Seat>>? = null
    private val rtt = java.util.ArrayDeque<Long>()

    /** A request is on its way and nothing has come back for it yet (tests wait on it to play a server inside its tick). */
    val waiting: Boolean get() = inFlight != null && answer.get() == null && failed == null

    /** Whether [p] is a seated bot this tick (its game's scripted fighting stands aside: specials too). */
    @JvmStatic fun driven(p: Player): Boolean = seats[p]?.let { !it.shadow && it.asked >= GameWorld.ticks - 1 } == true

    /** The side [p] is seated with, if it is. */
    fun side(p: Player): Duel.Side? = seats[p]?.side

    /**
     * [bot] fights [foe] this tick through the server, under [rules], if [game]'s dial is on and the server up: true, and
     * the tick's end steps it ([fallback]: its game's scripted fight for the tick when no act came). False: the game
     * fights it as before. Called each tick the game wants it fighting; a seat not asked for in a tick is let go.
     */
    fun seat(bot: MinigameBot, foe: Player, game: String, rules: Collection<DuelRule> = emptyList(), fallback: () -> Unit): Boolean {
        if (!rl(bot, game) || GameWorld.ticks < downUntil) { seats[bot.player]?.takeIf { !it.shadow }?.let { release(it) }; return false }
        val p = bot.player
        val s = seats[p]?.takeIf { it.foe === foe && it.game == game && !it.shadow } ?: begin(p, bot, foe, game, rules.toSet(), false)
        s.asked = GameWorld.ticks
        s.fallback = fallback
        return true
    }

    /** The server's policy key for a person's seat: no wall tier serves it, so rs_rl.seats' `--policy default=model` (the
     *  one model, deploy/config.py's seats.policies) does; a server without a default answers null, and the AI's session ends
     *  on a server that plays no policy (platform.agent.Fights). */
    const val PERSON = "person"

    /**
     * A person's character whose own AI handed it the fight (platform.agent.Fights): [p] fights [foe] this tick through
     * the server as a bot is seated ([seat]: its own gear as it stands, the duel seat's arms, the champions' clicks), under
     * [PERSON]'s policy, while a server is configured and up; no game dial, since no bot is asked. A tick with no act
     * leaves it as it stands (no scripted turn). False: the server is down or absent. Called each tick it should fight.
     */
    fun seatPerson(p: Player, foe: Player, game: String, rules: Collection<DuelRule> = emptyList()): Boolean {
        if (url == null || GameWorld.ticks < downUntil) { seats[p]?.let { release(it) }; return false }
        val s = seats[p]?.takeIf { it.foe === foe && it.game == game && it.bot == null } ?: begin(p, null, foe, game, rules.toSet(), false)
        s.asked = GameWorld.ticks
        return true
    }

    /** A person's character in [game], its whole play by the server with [make]'s [Play] (the game's space, its policy
     *  key the space's name), as a Group Finder RL member's is ([play]); otherwise as [seatPerson]. */
    fun playPerson(p: Player, game: String, make: () -> Play): Boolean {
        if (url == null || GameWorld.ticks < downUntil) { seats[p]?.let { release(it) }; return false }
        val s = seats[p]?.takeIf { it.play != null && it.game == game && it.bot == null } ?: run {
            seats[p]?.let { release(it) }
            Seat(nextId++, p, null, null, game, null, null, platform.agent.Agent(p.username), emptySet(), false, {}, make()).also { seats[p] = it }
        }
        s.asked = GameWorld.ticks
        return true
    }

    /** What became of [p]'s seat's last act (policy, start, late, null, ...), or null with no seat: a person's AI's
     *  session counts the ticks the policy played. */
    fun did(p: Player): String? = seats[p]?.did

    /** [p]'s seat's play, if it has one: a person's AI's session reads its fight from it (its opponent, its kills). */
    fun playOf(p: Player): Play? = seats[p]?.play

    /**
     * [bot] plays its [game] this tick through the server with [make]'s [Play] (made once for its seat), if the game's dial
     * is on and the server up: true, and the tick's end steps it ([fallback]: its brain's own turn when no act came). False:
     * its brain plays it as before. Called each tick it is in the game; a seat not asked for in a tick is let go.
     */
    fun play(bot: MinigameBot, game: String, make: () -> Play, fallback: () -> Unit): Boolean {
        if (!rl(bot, game) || GameWorld.ticks < downUntil) { seats[bot.player]?.takeIf { !it.shadow }?.let { release(it) }; return false }
        val p = bot.player
        val s = seats[p]?.takeIf { it.play != null && it.game == game } ?: run {
            seats[p]?.let { release(it) }
            Seat(nextId++, p, bot, null, game, null, null, platform.agent.Agent(p.username), emptySet(), false, {}, make()).also { seats[p] = it; ids[p] = it.id }
        }
        s.asked = GameWorld.ticks
        s.fallback = fallback
        return true
    }

    /** [bot] engages [foe] (Pvp.engage): seated in shadow on a measuring world ([shadowing]), unless it holds a real seat. */
    @JvmStatic fun shadow(bot: MinigameBot, foe: Player) {
        if (!shadowing || GameWorld.ticks < downUntil) return
        val s = seats[bot.player]
        if (s != null && !s.shadow) return
        (s?.takeIf { it.foe === foe } ?: begin(bot.player, bot, foe, "shadow", emptySet(), true)).asked = GameWorld.ticks
    }

    private fun begin(p: Player, bot: MinigameBot?, foe: Player, game: String, rules: Set<DuelRule>, shadow: Boolean): Seat {
        seats[p]?.let { release(it) }
        val mine = stands(p, rules)
        // as env_seat's duel seat: its arms open, its fight zone about where it stands (Duel.ROAM); no forced engagement
        val side = Duel.begin(p, foe, mine, Duel.read(foe), p.location, roam = true).also {
            it.arms = true
            val tier = TIER_CLICKS[bot?.profile?.competence?.ordinal ?: TIER_CLICKS.lastIndex] // a person's: the champions'
            it.clicks = maxOf(1, Math.floor(tier * core.ServerConstants.TICK_MS / 600.0 + 0.5).toInt())
        }
        // the foe's swings at the bot are seen as a challenger's are (Duel.challenger), unless it fights a seat of its own
        if (Duel.partner(foe) == null || Duel.partner(foe) === p) Duel.challenger(foe, p)
        val ep = Episodes.Episode(p.username, TASK, 0L, 1.0, null).also { it.side = side; it.build = mine }
        return Seat(nextId++, p, bot, foe, game, side, ep, platform.agent.Agent(p.username), rules, shadow, {}).also { seats[p] = it; if (!shadow && bot != null) ids[p] = it.id }
    }

    /** The damage each player took since the last tick end (Duel.hits, which a read empties): read once a tick whoever
     *  asks, a seat for its own and for its foe's, so two seats that fight each other both see it. */
    private val hits = HashMap<Player, Int>()
    fun took(x: Player): Int = hits.getOrPut(x) { Duel.hits(x).sum() }

    /**
     * A person's seat's fight in a minigame's space over duel_macro's (Wild, Bounty, Pit and Castle's Live; Fog's for its
     * side's step end): its episode of the space's [task] in its own gear as it stands (Duel.read), and its side against
     * its focus, stepped at each tick's end as a duel seat's is ([step]). A focus that fights through no seat of its own
     * is seen as a challenger is (Duel.challenger: its swings at this player and the hits on it are kept) and let go when
     * the focus moves on.
     */
    class Fight(val p: Player, task: Episodes.Task) {
        val e = Episodes.Episode(p.username, task, 0L, 1.0, null).also { it.build = Duel.read(p) }
        val side: Duel.Side? get() = e.side
        /** the focus its links were last made for */
        private var foe: Player? = null

        /** A new fight against [o] in [ob] (its gear as it stands by default): a fresh side, the episode's clock at 0. */
        fun begin(o: Player, ob: Duel.Build = Duel.read(o)) {
            unlink()
            e.side = Duel.begin(p, o, e.build!!, ob, p.location, roam = true)
            e.steps = 0; e.ticks = 0
            link(o)
        }

        /** The same fight's focus moved to [o] (the Fight Pit's and Castle Wars' target, Duel.refocus), or begun with it. */
        fun focus(o: Player, ob: Duel.Build = Duel.read(o)) {
            val s = e.side ?: return begin(o, ob)
            if (Duel.partner(p) === o) return
            Duel.refocus(p, s, o, ob)
            unlink(); link(o)
        }

        private fun link(o: Player) { foe = o; if (Duel.partner(o) == null) Duel.challenger(o, p) }
        private fun unlink() { foe?.let { if (Duel.partner(it) === p && seats[it] == null) Duel.release(it) }; foe = null }

        /** This tick end's step of its side, before its row is read: the step's end, what it dealt and took, what it saw
         *  of its focus (the focus its act's target head chose linked first); the episode's clock, begun again at its
         *  task's budget (a live game has none: the row's time left stays the task's). */
        fun step() {
            val s = e.side ?: return
            val o = Duel.partner(p)
            if (o !== foe) { unlink(); if (o != null) link(o) }
            Duel.stepEnd(p, s)
            Duel.watch(p, s, o?.let { took(it) } ?: 0, took(p))
            e.steps++
            if (++e.ticks >= e.task.budget) e.ticks = 0
        }

        fun release() { unlink(); Duel.release(p); e.side = null }
    }

    private fun release(s: Seat) {
        seats.remove(s.p)
        s.play?.let { it.release(); return }
        val foe = s.foe!!
        if (Duel.partner(foe) === s.p && seats[foe] == null) Duel.release(foe)
        Duel.release(s.p)
    }

    /** [act] applied for [s], with every option [mask] closes taken back to nothing first (Q4). */
    private fun apply(s: Seat, act: List<Int>, mask: Map<String, List<Int>>) {
        val legal = legal(act, mask)
        if (s.play != null) s.play.act(s.agent, legal) else DuelMacro.act(s.agent, s.p, s.side!!, legal)
    }

    /** The tick's end: every seat's step, then the tick's request. */
    @JvmStatic fun tickEnd() {
        if (seats.isEmpty() && inFlight == null) return
        platform.live.TickTimes.part("rl_seats") { step() }
    }

    private fun step() {
        val now = GameWorld.ticks
        for (s in seats.values.toList()) if (s.asked < now - (if (s.shadow) SHADOW_HOLD else 1) || !s.p.isActive || s.foe?.isActive == false) release(s)
        failed?.let { why -> failed = null; goDown(why) }
        held = null
        // the answer to the request the last tick's end sent: its acts by seat; one that comes later than that is dropped
        val sent = inFlight
        val back = answer.getAndSet(null)
        val acts = HashMap<Seat, List<Int>?>()
        var due: Set<Seat> = emptySet() // the seats whose act this tick's answer should have brought
        if (sent != null) {
            if (sent.first == now - 1) due = sent.second.toSet()
            if (back != null && back.first == sent.first) {
                inFlight = null
                if (sent.first == now - 1) sent.second.forEachIndexed { i, s -> acts[s] = back.second.getOrNull(i) }
            } else if (System.currentTimeMillis() - sentAt > DOWN_AFTER_MS) goDown("no answer in $DOWN_AFTER_MS ms")
        }
        val up = now >= downUntil
        hits.clear()
        for (s in seats.values) { val foe = s.foe ?: continue; took(s.p); took(foe) }
        val rows = ArrayList<Map<String, Any?>>()
        val order = ArrayList<Seat>()
        val waits = HashMap<Seat, Map<String, List<Int>>>()
        for (s in seats.values.toList()) {
            val p = s.p
            val obs: Any?; val mask: Map<String, List<Int>>; val priv: Any?
            val play = s.play
            if (play != null) {
                // a minigame's row in its own space; out of its game, the seat is let go
                val r = play.row()
                if (r == null) { release(s); continue }
                @Suppress("UNCHECKED_CAST")
                mask = r["mask"] as Map<String, List<Int>>
                obs = r["obs"]; priv = r["privileged"]
            } else {
                val side = s.side!!; val ep = s.ep!!
                Duel.stepEnd(p, side)
                Duel.watch(p, side, took(s.foe!!), took(p))
                ep.steps++; ep.ticks++
                obs = DuelMacro.observe(p, side, ep, 1)
                mask = closed(DuelMacro.masks(p, side), s.rules)
                priv = Duel.privileged(p, side)
            }
            // the act chosen on the last tick's observation; one not back yet waits for the next tick's start ([tickStart]);
            // else the scripted fighter's turn (a new seat, a request still out from before, a policy the server has not
            // loaded); a shadow seat's act is counted and dropped
            if (s in acts) {
                val act = acts[s]
                if (act == null) { unanswered++; scripted++; s.did = "null"; if (!s.shadow) s.fallback() }
                else { steps++; s.did = "policy"; if (!s.shadow) apply(s, act, mask) }
            } else if (s in due && up) { waits[s] = mask; s.did = "pending" }
            else {
                if (s in due) late++
                scripted++; s.did = if (s.fresh) "new" else "scripted"; if (!s.shadow) s.fallback()
            }
            if (!up) continue
            val row = linkedMapOf<String, Any?>("seat" to s.id, "world" to WORLD, "policy" to (play?.space ?: s.bot?.let { policy(it) } ?: PERSON), "new" to s.fresh, "did" to s.did,
                "obs" to obs, "mask" to mask, "privileged" to priv)
            if (play != null) row["space"] = play.space
            // a seat whose foe plays a Bench bot is evaluation only: its rows never reach the live log a training arm reads
            if (logging && s.foe?.let { platform.live.Ladder.benchPlays(it.username) } != true) {
                row["log"] = true
                val competence = s.bot?.let { competence(it.profile.competence) } ?: PERSON; val role = s.bot?.profile?.role ?: PERSON
                if (s.fresh && play != null) row.putAll(linkedMapOf("game" to s.game, "competence" to competence,
                    "role" to role, "tick_ms" to core.ServerConstants.TICK_MS))
                else if (s.fresh) { val side = s.side!!; row.putAll(linkedMapOf("game" to s.game, "opp" to opp(s.foe!!, s.game), "competence" to competence,
                    "role" to role, "rules" to s.rules.map { it.name }, "tick_ms" to core.ServerConstants.TICK_MS, "clicks" to side.clicks,
                    "gear" to gear(side.build), "foe_gear" to gear(side.opp))) }
            }
            rows.add(row)
            order.add(s)
        }
        deferred = waits
        // one request on its way at a time: while one is out, this tick end's rows wait for its answer at the next tick's start
        if (rows.isNotEmpty() && up) { if (inFlight == null) send(now, rows, order) else held = Triple(now, rows, order) }
    }

    /**
     * The tick's start (MajorUpdateWorker, before the packets and pulses, where the world is as the last tick end left it):
     * the acts that tick end waited for, if back now, played as they would have been there (their clicks go in on this
     * tick, as Env.paced's late step); then the rows it observed go out. Acts still not back are late: their seats fight
     * this tick scripted, and the rows wait for the next tick end's.
     */
    @JvmStatic fun tickStart() {
        val wait = deferred
        if (wait.isEmpty()) return
        deferred = emptyMap()
        platform.live.TickTimes.part("rl_seats_start") {
            val sent = inFlight; val back = answer.get()
            val acts = if (sent != null && back != null && back.first == sent.first) {
                answer.set(null); inFlight = null
                sent.second.withIndex().associate { (i, s) -> s to back.second.getOrNull(i) }
            } else null
            for ((s, mask) in wait) {
                if (seats[s.p] !== s) continue
                val act = acts?.get(s)
                if (act != null) { steps++; lateStart++; s.did = "start"; if (!s.shadow) apply(s, act, mask); continue }
                if (acts == null) { late++; s.did = "late" } else { unanswered++; s.did = "null" }
                scripted++; if (!s.shadow) s.fallback()
            }
            val h = held
            held = null
            if (h != null && acts != null) {
                // the rows the last tick end observed say now what became of the acts they waited on
                h.third.forEachIndexed { i, s -> @Suppress("UNCHECKED_CAST") (h.second[i] as MutableMap<String, Any?>)["did"] = s.did }
                send(h.first, h.second, h.third)
            }
        }
    }

    /** A JSON body to the server's [path], nothing waited on and nothing done with its answer (the live log's /end). */
    private fun post(path: String, body: Map<String, Any?>) {
        val to = url ?: return
        val req = HttpRequest.newBuilder(URI.create(to.trimEnd('/') + path)).timeout(Duration.ofMillis(DOWN_AFTER_MS))
            .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(org.json.simple.JSONValue.toJSONString(body))).build()
        client.sendAsync(req, HttpResponse.BodyHandlers.discarding())
    }

    private fun send(tick: Int, rows: List<Map<String, Any?>>, order: List<Seat>) {
        val to = url ?: return
        val body = Env.packAll(rows, rows.map { it["space"] as? String ?: "duel_macro" })
        inFlight = tick to order
        for (s in order) s.fresh = false
        sentAt = System.currentTimeMillis()
        batches++
        val req = HttpRequest.newBuilder(URI.create(to.trimEnd('/') + "/act")).timeout(Duration.ofMillis(DOWN_AFTER_MS))
            .header("Content-Type", "application/octet-stream").POST(HttpRequest.BodyPublishers.ofByteArray(body)).build()
        val t0 = System.nanoTime()
        client.sendAsync(req, HttpResponse.BodyHandlers.ofString()).whenComplete { r, e ->
            if (e != null || r.statusCode() != 200) { failed = e?.toString() ?: "HTTP ${r.statusCode()}: ${r.body().take(200)}"; return@whenComplete }
            @Suppress("UNCHECKED_CAST")
            val acts = ((org.json.simple.JSONValue.parse(r.body()) as Map<String, Any?>)["acts"] as List<Any?>).map { a -> (a as? List<*>)?.map { (it as Number).toInt() } }
            synchronized(rtt) { rtt.addLast((System.nanoTime() - t0) / 1_000_000); while (rtt.size > 4000) rtt.removeFirst() }
            answer.set(tick to acts)
        }
    }

    private fun goDown(why: String) {
        if (GameWorld.ticks >= downUntil) core.api.log(this::class.java, core.tools.Log.WARN, "rl seats: the server is down ($why): the scripted fighter for $RETRY_TICKS ticks")
        downUntil = GameWorld.ticks + RETRY_TICKS
        inFlight = null
        answer.set(null)
        held = null
    }

    /** What /api/world and /metrics show: seats now, ticks stepped by the policy, late, unanswered and fought scripted, round trips. */
    fun metrics(): Map<String, Number> {
        val r = synchronized(rtt) { rtt.sorted() }
        fun pct(q: Double) = if (r.isEmpty()) 0L else r[minOf(r.size - 1, (q * r.size).toInt())]
        return linkedMapOf("rlSeats" to seats.size, "rlSeatSteps" to steps, "rlSeatLateStart" to lateStart, "rlSeatLate" to late, "rlSeatUnanswered" to unanswered,
            "rlSeatScripted" to scripted, "rlSeatBatches" to batches, "rlSeatsShadow" to seats.values.count { it.shadow }, "rlSeatRttP50Ms" to pct(0.5), "rlSeatRttP95Ms" to pct(0.95), "rlSeatRttMaxMs" to (r.lastOrNull() ?: 0L))
    }

    /** Tests: every seat let go, the counters at zero, the server up. */
    fun reset() {
        for (s in seats.values.toList()) release(s)
        inFlight = null; answer.set(null); downUntil = 0; failed = null; deferred = emptyMap(); held = null; ids.clear(); hits.clear()
        steps = 0; lateStart = 0; late = 0; unanswered = 0; scripted = 0; batches = 0
        synchronized(rtt) { rtt.clear() }
    }

    // ---- a bot as it stands ----

    /** The wall's kit nearest a bot's role, whose tiers it fights with: the pure's, the tribrid's for a ranger or a mage
     *  (the kit that ranges and casts), the main's for mains and tanks. */
    fun kit(bot: MinigameBot): String = when (bot.profile.role) {
        "PURE" -> "pure"
        "RANGER", "MAGE" -> "tribrid"
        else -> "main"
    }

    /** [p] as it stands (Duel.read), its prayers off the build under No Prayer, as the scripted fighter never prays then. */
    fun stands(p: Player, rules: Set<DuelRule>): Duel.Build {
        val b = Duel.read(p)
        if (DuelRule.NO_PRAYER !in rules) return b
        return Duel.Build(b.name, b.stats, b.sets, b.food, b.foods, b.combo, b.combos, b.potions, emptyList(), spellbook = b.spellbook,
            steps = b.steps, ammo = b.ammo, runes = b.runes, items = b.items)
    }

    // ---- the duel's rules ----

    /** duel_macro's options each rule forbids, by head (a melee or farcast option needs its attack or move: closed with it). */
    private val FORBIDS: Map<DuelRule, Map<String, List<Int>>> by lazy {
        fun from(head: String, k: Int) = (k until DuelMacro.HEADS.getValue(head)).toList() // a head's options from k to its last
        mapOf(
            DuelRule.NO_RANGE to mapOf("attack" to listOf(2, 5)),
            DuelRule.NO_MELEE to mapOf("attack" to listOf(3), "melee" to from("melee", 1)),
            DuelRule.NO_MAGIC to mapOf("attack" to listOf(1), "mage" to from("mage", 1)),
            DuelRule.NO_SPECIAL_ATTACKS to mapOf("attack" to listOf(5), "melee" to from("melee", 2)),
            DuelRule.NO_WEAPON to mapOf("attack" to listOf(5), "melee" to from("melee", 2)),
            DuelRule.NO_FOOD to mapOf("food" to listOf(1), "karambwan" to listOf(1)),
            DuelRule.NO_DRINKS to mapOf("potion" to from("potion", 1)),
            DuelRule.NO_PRAYER to mapOf("prayer" to from("prayer", 1)),
            DuelRule.NO_MOVEMENT to mapOf("move" to from("move", 1), "farcast" to from("farcast", 1)),
        )
    }

    /** [mask] with what [rules] forbid closed; a head left with nothing open keeps its option 0. */
    fun closed(mask: Map<String, List<Int>>, rules: Set<DuelRule>): Map<String, List<Int>> {
        val shut = rules.mapNotNull { FORBIDS[it] }
        if (shut.isEmpty()) return mask
        return mask.mapValues { (head, m) ->
            val off = shut.flatMap { it[head] ?: emptyList() }.toSet()
            val out = m.mapIndexed { k, v -> if (k in off) 0 else v }
            if (out.none { it == 1 }) out.mapIndexed { k, v -> if (k == 0) 1 else v } else out
        }
    }

    /** [act] with every option [mask] closes taken back to 0 (a head's 0 is always nothing). */
    fun legal(act: List<Int>, mask: Map<String, List<Int>>): List<Int> =
        mask.values.toList().let { ms -> act.mapIndexed { i, a -> if (ms.getOrNull(i)?.getOrNull(a) == 1) a else 0 } }
}
