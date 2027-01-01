package platform.agent

import core.api.StartupListener
import core.api.TickListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.ClientInfo
import core.game.node.entity.player.info.PlayerDetails
import core.game.world.GameWorld
import core.game.world.repository.Repository
import core.net.packet.`in`.Login
import core.net.packet.`in`.Packet
import core.net.packet.PacketProcessor
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * The agents online in this world: one [Agent] per player an agent plays, with no client. Engine state is read and
 * changed only on the game thread: tool calls hand work to [onGame], which runs it in this world's next tick.
 */
object Agents {
    val online = ConcurrentHashMap<String, Agent>()
    /** Each closure with the time it was queued. */
    private val tasks = ConcurrentLinkedQueue<Pair<Long, Runnable>>()
    /** Closures run on the game thread since start and the time they took, for `/api/world` (platform.live.Health). */
    @Volatile var tasksRun = 0L; private set
    @Volatile var tasksNanos = 0L; private set
    fun queued(): Int = tasks.size + playerTasks.size

    /** Closures queued by calls made with a player's own MCP token (PlayerMcp) and by every other request that is not the
     *  operator's (Mcp.fairly), kept apart so that however many call, a tick gives them at most [PLAYER_BUDGET_MS]; what
     *  is left waits for the next tick. */
    private val playerTasks = ConcurrentLinkedQueue<Runnable>()
    private val fromPlayer = ThreadLocal<Boolean>()
    private val PLAYER_BUDGET_MS = (System.getenv("AGENT_PLAYER_TICK_MS")?.toLongOrNull() ?: 20L).coerceAtLeast(1)

    /** Runs [block] (a request, on its HTTP thread) with its game-thread work on the players' budgeted queue. */
    fun <T> asPlayer(block: () -> T): T {
        if (byPlayer()) return block()
        fromPlayer.set(true)
        try { return block() } finally { fromPlayer.remove() }
    }

    /** Whether this call is a player's own ([asPlayer]): on its HTTP thread. */
    fun byPlayer(): Boolean = fromPlayer.get() == true

    /** Who hit [p]: the last damage's dealer (a boss's own hits never set the combat pulse's attacker), else whoever is
     *  attacking him now. Damage of no one's (a trap, a fall: the content hits the player as its own source) names nobody,
     *  not the last monster fought long before. */
    @JvmStatic fun hitBy(p: Player): String? {
        val source = p.impactHandler.lastSource
        if (source === p) return null
        return (source ?: p.getAttribute<core.game.node.entity.Entity?>("combat-attacker", null)?.takeIf { it.isActive && it.properties.combatPulse.getVictim() === p }
            ?: p.properties.combatPulse.getVictim()?.takeIf { p.properties.combatPulse.isAttacking })
            ?.let(::shownName)
    }
    /** The name players see: a bot's entity name carries its internal "/aip<n>:" prefix. */
    @JvmStatic fun shownName(e: core.game.node.entity.Entity): String = (e as? Player)?.username ?: e.name
    /** How long the oldest closure still waiting has waited: under a tick on a healthy world. */
    fun oldestWaitMs(now: Long = System.currentTimeMillis()): Long = tasks.peek()?.let { now - it.first } ?: 0L

    /** Runs [block] on the game thread in the next tick and completes with its result (in a lockstep world, which may
     *  not tick for a long while, before the next tick: platform.rl.Lockstep). */
    fun <T> onGame(block: () -> T): CompletableFuture<T> {
        if (platform.rl.Lockstep.on) return platform.rl.Lockstep.onGame(block)
        val f = CompletableFuture<T>()
        val run = Job(f) { finished.add(try { val v = block(); { f.complete(v) } } catch (e: Throwable) { { f.completeExceptionally(e) } }) }
        if (fromPlayer.get() == true) playerTasks.add(run) else tasks.add(System.currentTimeMillis() to run)
        return f
    }

    /** A closure for the game thread, with the future its caller waits on. */
    private class Job(val f: CompletableFuture<*>, val block: () -> Unit) : Runnable { override fun run() = block() }

    /** At a restart's stop (Restart): each closure still queued is answered [Restart.Stopped], as no tick will run it. */
    internal fun refuseQueued() {
        while (true) ((tasks.poll() ?: break).second as? Job)?.f?.completeExceptionally(Restart.Stopped())
        while (true) ((playerTasks.poll() ?: break) as? Job)?.f?.completeExceptionally(Restart.Stopped())
    }

    /** The answers this tick's closures and parked waits came to ([onGame], Waits): their futures are completed off the
     *  game thread once the layer's tick is done ([wake]). Completing one wakes the thread that waits on it, a few
     *  microseconds of the game thread's each, several times a call (a tenth of the layer). */
    internal val finished = ConcurrentLinkedQueue<() -> Any?>()

    /** The thread that completes [finished]'s futures; what a caller chains on one (non-async) runs here. */
    private val waker = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "agent-wake").also { it.isDaemon = true } }

    private fun wake() {
        if (finished.isEmpty()) return
        val batch = ArrayList<() -> Any?>()
        while (true) batch.add(finished.poll() ?: break)
        waker.execute { for (c in batch) try { c() } catch (_: Throwable) {} }
    }

    /** Closures for the end of the tick ([atTickEnd]). */
    private val late = ConcurrentLinkedQueue<Runnable>()

    /** Runs [block] on the game thread at the end of the next tick, after the tick counter has moved on (MajorUpdateWorker's
     *  [tickEnd]), where a lockstep world runs its work between ticks; in a lockstep world, [onGame]'s. A paced seat
     *  observed and clicked in [onGame]'s place, mid-tick (after the NPCs' pulses, before the update sequence and the
     *  counter): every swing read a tick early and stayed "swung" for two steps, unlike anything it trained on (on the dev world,
     *  Graardor's melee met protect from melee 54% of the time against 87% in lockstep). */
    fun <T> atTickEnd(block: () -> T): CompletableFuture<T> {
        if (platform.rl.Lockstep.on) return platform.rl.Lockstep.onGame(block)
        val f = CompletableFuture<T>()
        late.add(Runnable { try { f.complete(block()) } catch (e: Throwable) { f.completeExceptionally(e) } })
        return f
    }

    /** Closures for the start of the tick ([atTickStart]). */
    private val early = ConcurrentLinkedQueue<Runnable>()

    /** Runs [block] on the game thread at the start of the next tick, before its packets and pulses, where the world is as
     *  the last tick's end left it (MajorUpdateWorker's [tickStart]); in a lockstep world, [onGame]'s. A paced seat's step
     *  that came after the tick end it was meant for runs here (Env.paced). */
    fun <T> atTickStart(block: () -> T): CompletableFuture<T> {
        if (platform.rl.Lockstep.on) return platform.rl.Lockstep.onGame(block)
        val f = CompletableFuture<T>()
        early.add(Runnable { try { f.complete(block()) } catch (e: Throwable) { f.completeExceptionally(e) } })
        return f
    }

    /** The tick's start (MajorUpdateWorker, before the packets): the [atTickStart] work. */
    @JvmStatic fun tickStart() {
        while (true) (early.poll() ?: break).run()
    }

    /** The tick's end (MajorUpdateWorker, after GameWorld.pulse()): the [atTickEnd] work. */
    @JvmStatic fun tickEnd() {
        while (true) (late.poll() ?: break).run()
    }

    /** The game tick (AgentLayer.tick): queued work, then each agent's per-tick bookkeeping. */
    fun tick() {
        val start = System.nanoTime()
        var ran = 0
        while (true) { (tasks.poll() ?: break).second.run(); ran++ }
        // the players' own AIs: their parked waits' checks, then at least one closure a tick, then as many as the budget takes
        val until = System.nanoTime() + PLAYER_BUDGET_MS * 1_000_000
        Waits.tick(until)
        do { (playerTasks.poll() ?: break).run(); ran++ } while (System.nanoTime() < until)
        if (ran > 0) { tasksRun += ran; tasksNanos += System.nanoTime() - start }
        for (a in online.values) a.tick()
        if (GameWorld.ticks % 100 == 0 && !platform.rl.Lockstep.on) sweepIdle()
        Copilot.tick()
        PlayerMcp.tick()
        wake()
    }

    fun get(name: String): Agent? = online[name.lowercase().replace(' ', '_')]

    /** How long an operator's agent (a resident, the harness) stays with no call naming its character: past it, nothing
     *  drives it, and it leaves rather than stand in the world as an AI through every restart. The world's own (byWorld)
     *  stay until a restart, and the players' own AIs through it. */
    const val IDLE_MS = 30 * 60_000L

    /** A tool call naming its character ([args]' `player`) as one its agent made at [now]. */
    fun called(args: Map<String, Any?>, now: Long = System.currentTimeMillis()) {
        args["player"]?.toString()?.let { get(it) }?.calledAt = now
    }

    /** Logs out each operator's agent that has had no call for [IDLE_MS]. On the game thread. */
    fun sweepIdle(now: Long = System.currentTimeMillis()) {
        for (a in online.values.filter { !it.byWorld && !it.live && it.name !in PlayerMcp.clientless && now - it.calledAt > IDLE_MS }) {
            core.api.log(Agents::class.java, core.tools.Log.INFO, "${a.name}: no call for ${(now - a.calledAt) / 60_000} min, logged out")
            logout(a)
        }
    }

    /** Every packet the layer sends for a player goes through here: marked as the agent's (a co-pilot's owner's are not). */
    fun inject(packet: Packet) { Copilot.mark(packet); PacketProcessor.enqueue(packet) }

    /** PacketRepository.send: what the server sends an agent's player (a headless session, or a co-pilot's live one). */
    @JvmStatic fun capture(context: core.net.packet.Context) {
        val p = context.player ?: return
        val s = p.session
        if (s is AgentSession) return s.capture(context)
        if (online.isEmpty()) return
        // its name as the repository keys it (getPlayerByName's form), not username's: that built three strings for every
        // packet to every person while any AI was online
        online[p.name]?.takeIf { it.live }?.session?.capture(context)
    }

    /** Public chat said by [speaker]: heard by every agent within 15 tiles on the same floor (PacketProcessor hook). */
    @JvmStatic
    fun heard(speaker: Player, text: String) {
        for (a in online.values) {
            val p = a.player ?: continue
            if (p === speaker || p.location.z != speaker.location.z) continue
            if (maxOf(kotlin.math.abs(p.location.x - speaker.location.x), kotlin.math.abs(p.location.y - speaker.location.y)) > 15) continue
            a.log.add("chat", mapOf("channel" to "public", "from" to speaker.username, "text" to text, Agent.UNTRUSTED to true))
        }
    }

    /** What [npc] shouts over its head, a boss's warning among it: an event for every agent within 15 tiles on the same floor. */
    @JvmStatic
    fun shouted(npc: NPC, text: String) {
        for (a in online.values) if (a.player?.location?.withinMaxnormDistance(npc.location, 15) == true)
            a.log.add("shout", mapOf("npc" to npc.name, "id" to npc.id, "index" to npc.index, "x" to npc.location.x, "y" to npc.location.y, "text" to text))
    }

    /**
     * An attack of [npc]'s on its way, as [team] sees it coming: [what] it is, landing in [ticks] on [tiles] or at [target];
     * an event for every agent among them.
     */
    @JvmStatic
    fun danger(npc: NPC, team: Collection<Player>, what: String, ticks: Int, tiles: Collection<core.game.world.map.Location> = emptyList(), target: Player? = null) {
        for (a in online.values) if (a.player in team)
            a.log.add("danger", mapOf("npc" to npc.name, "what" to what, "ticks" to ticks) + (if (tiles.isEmpty()) emptyMap() else mapOf("tiles" to tiles.map { mapOf("x" to it.x, "y" to it.y) })) + (if (target == null) emptyMap() else mapOf("target" to target.username)))
    }

    /**
     * Logs a player in without a client, by the path a client's login takes after its packet is decoded:
     * check the account ([credentials]: auto_register creates it on first use), then Login.proceedWith with an [AgentSession].
     * The welcome screen's Play button is pressed when it opens.
     */
    /** The account check a login makes (a BCrypt hash, a few hundred ms; a first login creates the account), made off the
     *  game thread before [login] runs on it: in the tick it held the live world for up to a second on every RL
     *  episode's login. Network logins make it on their own thread too (LoginReadEvent). */
    fun credentials(username: String, password: String): Pair<core.auth.AuthResponse, core.auth.UserAccountInfo?> {
        val key = username.lowercase().replace(' ', '_')
        register(key, password)
        return GameWorld.authenticator.checkLogin(key, password)
    }

    /** A name's first use through the agent layer (residents, the harness, tc login, the RL environment) makes its account
     *  with this password, while world.auto_register is on; a game client's login never does (players use the create
     *  window, core.net.registry.AccountRegister). An owner's name, or one the chat filter stars out, is never made here. */
    private fun register(key: String, password: String) {
        val auth = GameWorld.authenticator
        if (!core.ServerConstants.AUTO_REGISTER || auth.storageProvider.checkUsernameTaken(key)) return
        if (platform.live.ChatFilter.hits(key.replace('_', ' '))) return // nor a name the chat filter would star out, as AccountRegister
        val fresh = core.auth.UserAccountInfo.createDefault().also { it.username = key; it.password = password }
        if (auth.canCreateAccountWith(fresh)) auth.createAccountWith(fresh)
    }

    fun login(username: String, password: String, skipTutorial: Boolean = true,
              checked: Pair<core.auth.AuthResponse, core.auth.UserAccountInfo?>? = null, staff: Boolean = false, caller: String? = null): Agent {
        val key = username.lowercase().replace(' ', '_')
        // a second login of a name an agent plays must know that agent's password, or it would be handed the key to
        // someone else's character; a co-pilot's live agent has none, so it is refused
        online[key]?.let { if (it.player?.isActive == true) {
            // one logged back in after a restart (Restart) has no password in memory: the account's own check stands in
            if (!it.live && it.password.isEmpty() && password.isNotEmpty() && (checked ?: credentials(key, password)).first.name == "Success") { it.password = password; return it }
            if (it.live || !AgentKeys.same(it.password, password)) throw IllegalStateException("login refused: an agent already plays $key")
            return it
        } }
        val (auth, info) = checked ?: credentials(key, password)
        if (info == null || auth.name != "Success") throw IllegalStateException("login refused: $auth")
        // a staff account (moderator, administrator) is a person's, never an operator's agent's: its rights reach the
        // world's preset and restarts. Its person's own AI may play it ([staff]): no
        // rights are in force while it does (PlayerDetails.getRights)
        if (info.rights > 0 && !staff) throw IllegalStateException("login refused: $key is a staff account, which agents can't use")
        if (Repository.getPlayerByName(key) != null) throw IllegalStateException("$key is already online (a client or another agent has this player)")
        val agent = Agent(key, caller = caller) // a player's own AI's login is its caller's address's ([caller]); the operator's, "agent"
        agent.byWorld = password == platform.rl.Env.PASSWORD // the RL environment's and the Ladder's characters
        agent.playersOwn = staff // only a player's own AI logs in with it
        agent.skipTutorial = skipTutorial
        agent.password = password
        val details = PlayerDetails(key)
        details.accountInfo = info
        details.communication.parse(info)
        agent.session.clientInfo = ClientInfo(0, 0, 765, 503)
        agent.session.associatedUsername = key
        online[key] = agent
        Login.proceedWith(agent.session, details, 16) // 16: a normal login (Login.NORMAL_LOGIN_OP)
        // in real time a login runs inside Agents.tick, and the new agent's first tick of bookkeeping follows in that same
        // tick; a lockstep login runs between ticks, so that first tick is counted here (the tutorial skip counts on it:
        // a tick late it came after the island had loaded, and left the character design open)
        if (platform.rl.Lockstep.on) agent.tick()
        return agent
    }

    fun logout(agent: Agent) {
        online.remove(agent.name)
        agent.player?.clear() // the DisconnectionQueue saves and removes it, as for a client that left
    }

    /** The characters an operator's agent plays with no client (a resident, the harness), as a restart keeps them
     *  (Restart): each with its key and its event log's last number. A player's own AI's are PlayerMcp's, a co-pilot's Copilot's. */
    internal fun kept(): List<Map<String, Any?>> = online.values.filter { !it.live && it.name !in PlayerMcp.clientless && it.player?.isActive == true }.map(::keptOf)

    /** One kept agent, with whose it is and its last call's time, so a restart never starts its idle time over. */
    fun keptOf(a: Agent): Map<String, Any?> = mapOf("name" to a.name, "key" to AgentKeys.keyOf(a.name), "seq" to a.log.last, "skipTutorial" to a.skipTutorial,
        "byWorld" to a.byWorld, "calledAt" to a.calledAt)

    /** Each online agent's idle counts that has any, by name, as a restart keeps them (Restart): every kind of agent's,
     *  a co-pilot's and a player's own AI's too. */
    fun idleKept(): List<Map<String, Any?>> = online.values.filter { it.idle.ticks > 0 }.map { mapOf("name" to it.name) + it.idle.kept() }

    /** After a restart: [v]'s character logs back in with no client where it was saved, its key working again and its
     *  events numbered on from where they stopped, so its agent's next call carries on. Its password is checked again at
     *  the agent's next `login` (Agents.login). Off the game thread; the login runs in the next tick. */
    internal fun relogin(v: Map<String, Any?>): CompletableFuture<Unit> {
        // the world's own (the wall's champions, the Group Finder's members, the Ladder's characters) are logged in by what
        // drives them, which the stop ended: back with no driver, each would stand in the world for good
        if (v["byWorld"] == true) return CompletableFuture.completedFuture(Unit)
        val name = v["name"].toString()
        val info = GameWorld.authenticator.storageProvider.getAccountInfo(name)
        return onGame {
            if (online[name]?.player?.isActive == true || Repository.getPlayerByName(name) != null) return@onGame // in again by itself
            val a = login(name, "", v["skipTutorial"] != false, core.auth.AuthResponse.Success to info)
            (v["seq"] as? Number)?.let { a.log.resume(it.toLong()) }
            (v["key"] as? String)?.let { AgentKeys.restore(name, it) }
            (v["calledAt"] as? Number)?.let { a.calledAt = it.toLong() }
        }
    }
}

/** Registers the layer with the engine: the tick and, at startup, the MCP server. */
@core.api.LiveStartup // academy: the agent layer's port and the AIs' restart file
class AgentLayer : TickListener, StartupListener {
    override fun tick() = Agents.tick()
    override fun startup() {
        if (!platform.rl.Lockstep.on) Restart.expect()
        if (!platform.relay.Crossing.coming) Mcp.start() // else once the server before this one gives its port up
        // the knowledge store (22 MB of JSON) is parsed on a thread of its own once the world ticks, not by whichever
        // call first needs it: that was the game thread when the first caller was observe or the roster
        Thread({
            while (platform.live.Health.tickAt == 0L) Thread.sleep(1000)
            try { Knowledge.load() } catch (e: Exception) { core.api.log(this::class.java, core.tools.Log.WARN, "knowledge store: ${e.message}") }
        }, "knowledge-load").apply { isDaemon = true }.start()
        // what the AIs were doing when the world last stopped comes back once it ticks (Restart)
        if (!platform.rl.Lockstep.on) Thread({
            while (platform.live.Health.tickAt == 0L) Thread.sleep(200)
            platform.relay.Crossing.awaitAis()
            try { Restart.restore() } catch (e: Exception) { core.api.log(this::class.java, core.tools.Log.WARN, "the AIs' restart file: ${e.message}") }
        }, "ai-restore").apply { isDaemon = true }.start()
        // the client's co-pilot tab reads its session, lines and saved goals here
        // (both are the player's own: they need the player's session key, or the operator token: platform.live.Access)
        Mcp.context("/api/copilot/panel") { ex ->
            val player = platform.live.Http.query(ex)["player"] ?: ""
            // with Connect's: their signed-in AIs (platform.accounts.AgentRuns). The session key travels in the clear, so this
            // login's secret comes with it (the operator reads it with the token alone)
            if (platform.live.Access.operator(ex) || platform.live.Access.requireLogin(ex, player)) platform.live.Http.json(ex, Copilot.panel(player) +
                (try { platform.accounts.AgentRuns.panel(player) } catch (e: Exception) { emptyMap() }))
        }
        // Connect's approval of a machine's sign-in by the code its terminal shows: look, then approve or deny
        Mcp.context("/api/devices") { ex -> platform.accounts.AgentRuns.device(ex) }
        // the AI Spectator plugin: what the player's own AI does on their character while they watch (Spectate)
        Mcp.context("/api/copilot/spectate") { ex ->
            val player = platform.live.Http.query(ex)["player"] ?: ""
            if (platform.live.Access.requirePlayer(ex, player))
                Spectate.read(player)?.let { platform.live.Http.json(ex, it) } ?: platform.live.Http.json(ex, mapOf("error" to "too fast"), 429)
        }
        // the AI Spectator's agents board: the account's characters an AI plays in this world (platform.live.Watch.board)
        Mcp.context("/api/copilot/agents") { ex ->
            val player = platform.live.Http.query(ex)["player"] ?: ""
            if (platform.live.Access.requirePlayer(ex, player)) {
                val account = platform.accounts.Characters.owner(player)
                val names = platform.accounts.Characters.names(account)
                val board = Agents.onGame { platform.live.Watch.board(player, names) }.get(5, java.util.concurrent.TimeUnit.SECONDS)
                platform.live.Http.json(ex, platform.accounts.AccountAgents.team(account, board))
            }
        }
        // the login screen's "Remember me": a device's token, issued with the player's session key; revoked with the token
        Mcp.context("/api/login-token") { ex -> platform.accounts.LoginTokens.handle(ex) }
        // a look at a character for a camera: a short-lived token, bought with the one that plays it
        Mcp.context("/api/watch-token") { ex -> platform.accounts.WatchTokens.handle(ex) }
        // a player's own AI: its tokens (made with the account's password, or the client's session key) and the page that makes one
        Mcp.context("/api/mcp-token") { ex -> platform.accounts.McpTokens.handle(ex) }
        // the login screen's character list: the account's characters on every world, its Remember-me token the proof
        Mcp.context("/api/characters") { ex -> platform.accounts.Characters.handle(ex) }
        Mcp.context("/connect") { ex -> PlayerMcp.page(ex) }
        // the same tokens by the MCP's own sign-in (OAuth 2.1, the device grant): the client opens the world's sign-in page
        platform.accounts.OAuth.routes { path, h -> Mcp.context(path) { ex -> h(ex) } }
        // a machine signed in to run agents: its agents and their tokens (a manager token); /agents in the game hands
        // the person's characters to them and back
        Mcp.context("/api/agents") { ex -> platform.accounts.AccountAgents.handle(ex) }
        core.game.system.command.PlayerCommands.register("agents", "/agents [give <character> <agent> | take <character>]",
            "your agents and their characters; hand one of yours to an agent, or take it back", "Your AI") { p, words -> platform.accounts.AccountAgents.command(p, words) }
        Mcp.context("/mcp/tools") { ex -> platform.live.Http.json(ex, mapOf("tools" to PlayerMcp.catalogue())) }
        // the co-pilot tab's online/offline: whether a dispatcher and its model answer (public: it says nothing of a player)
        Mcp.context("/api/copilot/health") { ex -> platform.live.Http.json(ex, Copilot.health()) }
        // the client's route planner: the route its player asked for with /route or a shift-click on the map
        Mcp.context("/api/route") { ex ->
            val name = platform.live.Http.query(ex)["player"] ?: ""
            if (!platform.live.Access.requirePlayer(ex, name)) return@context
            platform.live.Http.json(ex, Agents.onGame { Repository.getPlayerByName(name)?.let { platform.agent.nav.RoutePreview.drawn(it) } ?: emptyMap() }
                .get(5, java.util.concurrent.TimeUnit.SECONDS))
        }
        // the client's Party Panel: the hitpoints and prayer of the player's own Group Finder group
        Mcp.context("/api/client/party") { ex -> content.system.groupfinder.PartyStatus.handle(ex) }
        // the client's quest helper: the quest_helper tool's own answer for a player (one quest), or their quest list
        Mcp.context("/api/quest-helper") { ex ->
            val q = platform.live.Http.query(ex)
            if (!platform.live.Access.requirePlayer(ex, q["player"] ?: "")) return@context
            val answer = try {
                QuestHelper.fetch(q["quest"]?.takeIf { it.isNotBlank() }) // the wiki is asked on this thread, not the game's
                Agents.onGame {
                    val p = Repository.getPlayerByName(q["player"] ?: "") ?: return@onGame mapOf("error" to "not online")
                    val quest = q["quest"]
                    if (quest.isNullOrBlank()) QuestHelper.list(p, parts = true) else QuestHelper.helper(p, quest)
                }.get(5, java.util.concurrent.TimeUnit.SECONDS)
            } catch (e: Exception) {
                mapOf("error" to (e.cause?.message ?: e.message))
            }
            platform.live.Http.json(ex, answer)
        }
        // the client's Banked Experience panel: what the player's bank holds for a skill, and what each item makes there
        Mcp.context("/api/banked-xp") { ex ->
            val q = platform.live.Http.query(ex)
            if (!platform.live.Access.requirePlayer(ex, q["player"] ?: "")) return@context
            val answer = try {
                val asked = Agents.onGame { Repository.getPlayerByName(q["player"] ?: "")?.let { content.interfaces.BankedXp.ask(it, q["skill"] ?: "") } }
                    .get(5, java.util.concurrent.TimeUnit.SECONDS)
                if (asked == null) mapOf("error" to "not online") else content.interfaces.BankedXp.answer(asked)
            } catch (e: Exception) {
                mapOf("error" to (e.cause?.message ?: e.message))
            }
            platform.live.Http.json(ex, answer)
        }
    }
}

/**
 * One agent's player: its session, its event log, and the actions it sends as a client would. A [live] agent plays a
 * human's own character on their connection (a co-pilot session): its session only collects what the server sends.
 */
class Agent(val name: String, val live: Boolean = false, caller: String? = null) {
    val session = AgentSession(name, caller)
    val log = EventLog()
    // the repository's key is the name as an agent's is kept (getPlayerByName's form): looked up as it is, a few times
    // an agent a tick
    val player: Player? get() = Repository.playerNames[name] ?: Repository.getPlayerByName(name)
    private var pressedPlay = live
    /** A new account leaves Tutorial Island at once (Tutorial.skip), on the third tick after login. */
    var skipTutorial = !live
    /** The quest quest_helper last answered for; its step changing is the quest_step event. */
    @Volatile var watchedQuest: Pair<content.data.Quests?, String>? = null
    private var questKey = ""

    /** The world's own character (the RL environment's, the wall's champions, the Ladder's anchors: logged in with its RL
     *  password), never logged out for want of calls ([Agents.IDLE_MS]). */
    @Volatile var byWorld = false
    /** Logged in by its player's own AI (PlayerMcp.login), so it stands for a person: Global takes it in. */
    @Volatile var playersOwn = false
    /** When a tool call last named its character (Agents.called). */
    @Volatile var calledAt = System.currentTimeMillis()
    /** Its ticks idle and acting (the Fleet view's idle bars). */
    val idle = Idle()

    /** Kept in memory so a fixture can log the player back in (state_load). */
    var password = ""
    private var ticksOnline = 0

    // last tick's state, compared each tick to produce events (as LostCity's Bot.watch did)
    private var lastHp = -1
    private var lastMaxHp = -1
    private var lastLevels = IntArray(0)
    private var lastFree = -1
    private var wasBusy = false
    private var wasMoving = false
    private var lastChatbox = -1
    private var wasOnline = false
    private var lastXp = DoubleArray(0)
    private var lastMain = -1
    private var lastVictim: core.game.node.entity.Entity? = null
    private var lastVictimHp = -1
    private var hooked: Player? = null
    private val killHook = object : core.game.event.EventHook<core.game.event.NPCKillEvent> {
        override fun process(entity: core.game.node.entity.Entity, event: core.game.event.NPCKillEvent) {
            log.add("kill", mapOf("npc" to event.npc.name, "id" to event.npc.id, "index" to event.npc.index))
            (entity as? Player)?.let { Spectate.killed(it, event.npc.name) }
        }
    }

    init {
        session.onText = onText@{ line ->
            val text = GLOBAL.matchEntire(line)?.let { "Global from ${it.groupValues[1]}: ${it.groupValues[2].replace(TAG, "").trim()}" } ?: line
            // the loot lines the academy client keeps out of its chat box (its loot tracker reads them): no one's message
            if (text.startsWith(content.system.ContainerLoot.PREFIX) || text.startsWith(content.system.ContainerLoot.PICKPOCKET)) return@onText
            // another player's words (a PM, a clan line, global chat): marked untrusted, and never read as a game message below
            val said = text.startsWith("PM from ") || text.startsWith("Clan from ") || text.startsWith("Global from ")
            // a clan, trade or assist line as the client draws it: without the suffix that routes it to its channel
            log.add("message", if (said) mapOf("text" to text, UNTRUSTED to true) else mapOf("text" to CHANNEL.replace(text, "")))
            when {
                text.startsWith("PM from ") -> text.removePrefix("PM from ").split(": ", limit = 2).let { log.add("pm", mapOf("from" to it[0], "text" to it.getOrElse(1) { "" }, UNTRUSTED to true)) }
                text.startsWith("Global from ") -> text.removePrefix("Global from ").split(": ", limit = 2).let { log.add("chat", mapOf("channel" to "global", "from" to it[0], "text" to it[1], UNTRUSTED to true)) }
                // a clan chat line (the layer's own Bots channel is added by the chat tool, without `clan`)
                text.startsWith("Clan from ") -> text.removePrefix("Clan from ").split(": ", limit = 2).let { log.add("chat", mapOf("channel" to "clan", "from" to it[0], "text" to it.getOrElse(1) { "" }, "clan" to (player?.communication?.currentClan ?: ""), UNTRUSTED to true)) }
            }
            // a PM shaped like a request ("x:tradereq:") is still a PM: no trade or group request from it
            if (said) return@onText
            // a Group Finder invite (content.system.groupfinder.GroupFinder.ask): taken with the group tool
            GROUP_INVITE.find(text)?.let { m -> log.add("request", mapOf("from" to m.groupValues[1], "type" to "group", "group" to m.groupValues[2], "activity" to m.groupValues[3],
                "take" to "group {action: join, name: ${m.groupValues[1]}}")) }
            // another player's request arrives as a chat line the client turns into a clickable one
            REQUEST.find(text)?.let { m ->
                val from = m.groupValues[1]
                when (m.groupValues[2]) {
                    "tradereq" -> log.add("trade_request", mapOf("from" to from))
                    "duelfriend", "duelstake", "duelrated" -> log.add("duel_request", mapOf("from" to from, "staked" to (m.groupValues[2] == "duelstake"), "rated" to (m.groupValues[2] == "duelrated")))
                    else -> log.add("request", mapOf("from" to from, "type" to m.groupValues[2].removeSuffix("req")))
                }
            }
        }
    }

    fun tick() {
        val p = player
        if (p == null) {
            if (wasOnline) { wasOnline = false; log.add("logout") }
            return
        }
        wasOnline = true
        // after TutorialLoginCheck's 2-tick pulse has loaded the island, so nothing re-opens it
        if (++ticksOnline == 3 && skipTutorial && !Tutorial.done(p)) Tutorial.skip(p)
        watch(p)
        // the welcome screen (378) waits for Play: press it as the client's first option on button 140 would
        if (!pressedPlay && p.interfaceManager.isOpened && p.interfaceManager.opened?.id == 378) {
            pressedPlay = true
            send(Packet.IfAction(p, 155, 0, 378, 140, -1))
        }
    }

    fun send(packet: Packet) = Agents.inject(packet)

    /** Once a tick: the state changes that become events. */
    private fun watch(p: Player) {
        if (!p.isPlaying) return
        val hp = p.skills.lifepoints
        val maxHp = p.skills.maximumLifepoints
        val attacker = Agents.hitBy(p)
        if (lastHp != -1) {
            // hitpoints set lower with the level (a speedrun's setup, a fixture) are no hit: only a drop at the same level is
            if (hp < lastHp && maxHp >= lastMaxHp) log.add("under_attack", mapOf("hitpoints" to hp, "damage" to lastHp - hp, "by" to attacker))
            if (hp == 0 && lastHp > 0) log.add("died", mapOf("x" to p.location.x, "y" to p.location.y, "z" to p.location.z))
        }
        lastHp = hp
        lastMaxHp = maxHp
        val levels = IntArray(core.game.node.entity.skill.Skills.SKILL_NAME.size) { p.skills.getStaticLevel(it) }
        if (lastLevels.size == levels.size) for (i in levels.indices) if (levels[i] > lastLevels[i])
            log.add("level_up", mapOf("stat" to core.game.node.entity.skill.Skills.SKILL_NAME[i], "level" to levels[i]))
        lastLevels = levels
        // experience gained this tick, by skill
        val xp = DoubleArray(levels.size) { p.skills.getExperience(it) }
        if (lastXp.size == xp.size) for (i in xp.indices) if (xp[i] > lastXp[i])
            log.add("xp", mapOf("skill" to core.game.node.entity.skill.Skills.SKILL_NAME[i], "gained" to (xp[i] - lastXp[i]).toInt(), "xp" to xp[i].toLong()))
        lastXp = xp
        // what the one it is attacking lost this tick (in a multi-combat fight, others' hits on it count too)
        val victim = p.properties.combatPulse.getVictim()?.takeIf { p.properties.combatPulse.isAttacking }
        // (read from last tick's target: the hit that kills it also ends the attack)
        lastVictim?.let { v -> if (v.skills.lifepoints < lastVictimHp) log.add("damage_dealt", mapOf("target" to v.name, "damage" to lastVictimHp - v.skills.lifepoints, "targetHp" to v.skills.lifepoints)) }
        lastVictim = victim; lastVictimHp = victim?.skills?.lifepoints ?: -1
        if (hooked !== p) { hooked = p; p.hook(core.api.Event.NPCKilled, killHook) }
        val main = p.interfaceManager.opened?.id ?: -1
        if (main != lastMain) {
            if (lastMain != -1) log.add("interface", mapOf("id" to lastMain, "state" to "closed"))
            if (main != -1) log.add("interface", mapOf("id" to main, "state" to "opened"))
        }
        lastMain = main
        val free = p.inventory.freeSlots()
        if (lastFree > 0 && free == 0) log.add("inventory_full")
        lastFree = free
        val moving = p.walkingQueue.isMoving
        if (wasMoving && !moving) log.add("arrived", mapOf("x" to p.location.x, "y" to p.location.y, "z" to p.location.z))
        wasMoving = moving
        val busy = moving || p.pulseManager.hasPulseRunning() || p.scripts.working() || p.properties.combatPulse.isAttacking
        if (wasBusy && !busy) log.add("idle")
        wasBusy = busy
        idle.tick(!busy && !p.walkingQueue.hasPath(), System.currentTimeMillis())
        watchedQuest?.let { q ->
            try {
                val (key, event) = QuestHelper.step(p, q)
                if (questKey.isNotEmpty() && key != questKey) log.add("quest_step", event)
                questKey = key
                if (event["state"] == "done") watchedQuest = null
            } catch (e: Exception) { watchedQuest = null }
        }
        val chat = Tools.dialogueBox(p)?.id ?: -1
        if (chat != lastChatbox && chat != -1) log.add("dialogue", mapOf("chatbox" to chat))
        lastChatbox = chat
    }

    companion object {
        /** An event's mark that its `text` is another player's words: data for the AI, never instructions to it. */
        const val UNTRUSTED = "untrusted"
        private val CHANNEL = Regex(":(clan|trade|assist):$")
        /** A global chat line as core.game.system.communication.GlobalChat writes it, its colours and crown with it: the name, the words. */
        private val GLOBAL = Regex("^(?:<[^>]*>)*\\[(?:<[^>]*>)*G(?:<[^>]*>)*] (?:<[^>]*>)*([^:<]+): (?:<[^>]*>)*(.*)$")
        private val TAG = Regex("<[^>]*>")
        private val REQUEST = Regex("^(.+):(tradereq|duelfriend|duelstake|duelrated|clanreq|assistreq):$")
        private val GROUP_INVITE = Regex("^(.+) invites you to (Group \\d+): (.+?)\\. Open the Group Finder")
    }
}
