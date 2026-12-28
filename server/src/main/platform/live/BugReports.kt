package platform.live

import com.sun.net.httpserver.HttpExchange
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.skill.Skills
import core.game.world.repository.Repository
import org.json.simple.JSONValue
import platform.agent.Agent
import platform.agent.Agents
import platform.agent.Character
import platform.agent.Copilot
import platform.agent.Knowledge
import platform.agent.Tools
import core.tools.Log
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * Bug reports, kept for the developers (the worlds file nothing on GitHub and hold no key for it). A player's own client posts one to POST /api/bugreport with its session key (rule M1: a player's
 * own route), carrying the text, its frame as a PNG and what only it knows; a resident files one through the agent tool
 * report_bug. The world adds its own view at that moment, answers with the report's id (<yyyymmdd-hhmmss>-<player>),
 * thanks the player in chat, and writes the report to its outbox ([ReportOutbox]: one zip, which deploy/host/reports.sh moves
 * to the bucket's reports/ every five minutes) holding:
 *
 * - report.json: id, player, kind (bug, or feature for a feature request: the client's second button),
 *   text, source (client or agent), time, whether a developer filed it, the world (build, preset,
 *   dials, tick health) and the client's view (open interfaces, chat, settings, version, renderer, window), with the files;
 * - state.json: the player as the world has it (position, skills, containers, quests, varps, attributes, prayer and
 *   effects), what is within [RADIUS] tiles, and `setup`: the same state in the agent layer's setup form, which
 *   `just bugs stage` hands a fresh account on the dev world;
 * - screen.jpg, client.log (the client's), server.log (the world's last lines naming the player), copilot.jsonl (the
 *   co-pilot session's transcript and its agent's events) and agent.jsonl (a resident's own events), each when it has any;
 * - repro.json on Beta (platform.beta), and on live for a bug report from the player's client: their last 90 seconds of
 *   actions (Recorder.buffer) as Beta's repro script, set up as the snapshot taken before the first
 *   of them and ending in an `expect` of the state now (Recorder.liveRepro), which `deploy/issues/bugs.py repro` replays on the dev world.
 *
 * A developer reads them on their machine (`just bugs inbox`, `pull <id>`) and files one as a GitHub issue with their own login
 * (`just bugs promote <id>`: deploy/issues/bugs.py writes the issue and commits the files to the reports branch).
 *
 * A report about a bot (its right-click "Report Bug"; source "bot") holds the bot's side instead: report.json's `bot` (what
 * it runs and is doing, and clues to why), bot.json (its script's or brain's memory, the engine's work for it, its trail),
 * bot-history.txt, bot-map.txt (the walkable tiles about it), bot-state.json, and the server's lines naming it.
 *
 * Each account files at most [PER_DAY] a day; a request is at most [MAX_BYTES] and its text [TEXT_MAX] characters
 * (4,000, from 500: at most 16 KB of a request whose screenshot alone is up to 2 MB). Everyone but a developer (a world
 * owner or an administrator) is held to the outbox's caps too.
 */
object BugReports {
    private const val ROUTE_MISS = "bot:last-route-failure"

    @JvmStatic fun missedRoute(bot: core.game.node.entity.player.Player, to: core.game.world.map.Location?) {
        if (to == null || platform.bots.NameIcon.kind(bot) !in platform.bots.NameIcon.BOT..platform.bots.NameIcon.RESIDENT) return
        platform.bots.BotLog.noPath(bot, to)
        val from = bot.location
        bot.setAttribute(ROUTE_MISS, listOf(core.game.world.GameWorld.ticks, from.x, from.y, from.z, to.x, to.y, to.z))
    }

    const val MAX_BYTES = 3 shl 20
    const val TEXT_MAX = 4000
    /** An unsigned request is read this far, for its player's name only ([handle]). */
    const val UNSIGNED_HEAD = 256
    private val HEAD_PLAYER = Regex(""""player"\s*:\s*"([^"\\]{1,32})"""")
    const val BUG = "bug"
    const val FEATURE = "feature"
    const val RADIUS = 15
    const val PER_DAY = 30
    private const val LOG_MAX = 256 shl 10
    private val PNG = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())
    /** The session key's varps are this login's secret: never in a report, nor staged on another account. */
    private val KEY_VARPS = setOf(Access.VARP_KEY_HI, Access.VARP_KEY_LO)


    @Volatile var now: () -> Long = System::currentTimeMillis

    class Refused(message: String, val status: Int) : Exception(message)

    /** Reports filed in the last day per account, oldest first: at most [PER_DAY] a day (no
     *  one-a-minute rule). */
    private val filed = HashMap<String, ArrayDeque<Long>>()

    @Synchronized fun take(player: String) {
        val t = now()
        val q = filed.getOrPut(player) { ArrayDeque() }
        while (q.isNotEmpty() && q.first() <= t - 86_400_000L) q.removeFirst()
        if (q.size >= PER_DAY) throw Refused("$PER_DAY bug reports a day: that is today's last", 429)
        q.addLast(t)
    }

    @Synchronized fun reset() { filed.clear() }

    /** The last id handed out per account, so two reports in one second differ. */
    private val ids = HashMap<String, String>()

    @Synchronized private fun id(name: String): String {
        val first = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + "-$name"
        val last = ids[name]
        val id = if (last == null || !last.startsWith(first)) first else "$first-${(last.removePrefix(first).removePrefix("-").toIntOrNull() ?: 1) + 1}"
        return id.also { ids[name] = it }
    }

    /** POST {player, kind, text, screen (base64 PNG), log, client}: the player's own client, with its session key. */
    fun handle(ex: HttpExchange) {
        if (ex.requestMethod != "POST") return Http.json(ex, mapOf("error" to "POST {player, text, screen, log, client}"), 405)
        if (ex.requestURI.path.endsWith("/title")) return title(ex)
        // a request with no key of anyone online is read only as far as its player's name (the client writes it first):
        // that client is sent its key again and retries signed. Megabytes were read for it first, so two strangers'
        // slow uploads held the unsigned places for two minutes each
        if (!Access.signed(ex)) {
            val head = String(ex.requestBody.readNBytes(UNSIGNED_HEAD), Charsets.UTF_8)
            val player = HEAD_PLAYER.find(head)?.groupValues?.get(1)?.let(Live::key)?.takeIf { it.isNotEmpty() } ?: return Http.json(ex, mapOf("error" to "player?"), 400)
            Access.requirePlayer(ex, player)
            return
        }
        val max = if (platform.beta.Beta.on) platform.beta.Beta.MAX_BYTES else MAX_BYTES // Beta's carry the client's last screens
        val bytes = ex.requestBody.readNBytes(max + 1)
        if (bytes.size > max) return Http.json(ex, mapOf("error" to "a bug report is at most ${max shr 20} MB"), 413)
        val b = try { JSONValue.parse(String(bytes, Charsets.UTF_8)) as? Map<*, *> } catch (e: Exception) { null }
            ?: return Http.json(ex, mapOf("error" to "the body is a JSON object"), 400)
        val player = b["player"]?.toString()?.let(Live::key)?.takeIf { it.isNotEmpty() } ?: return Http.json(ex, mapOf("error" to "player?"), 400)
        if (!Access.requirePlayer(ex, player)) return
        val screen = (b["screen"] as? String)?.let { try { Base64.getDecoder().decode(it) } catch (e: IllegalArgumentException) { null } }
        if (screen != null && !(screen.size > 4 && screen.copyOf(4).contentEquals(PNG))) return Http.json(ex, mapOf("error" to "screen is a PNG"), 400)
        try {
            val screens = (b["screens"] as? List<*>).orEmpty().mapNotNull { (it as? String)?.let { s -> try { Base64.getDecoder().decode(s) } catch (e: IllegalArgumentException) { null } } }.take(12)
            if (b["bot"] is String) {
                val id = file(player, b["text"]?.toString().orEmpty(), "bot", screen = screen, address = Access.address(ex),
                    bot = b["bot"].toString(), trail = b["trail"]?.toString().orEmpty())
                return Http.json(ex, mapOf("id" to id))
            }
            val id = file(player, b["text"]?.toString() ?: "", "client", client = b["client"] as? Map<*, *>, clientLog = b["log"]?.toString(), screen = screen, kind = b["kind"]?.toString(), screens = screens, address = Access.address(ex))
            Http.json(ex, mapOf("id" to id))
        } catch (e: Refused) {
            Http.json(ex, mapOf("error" to e.message), e.status)
        }
    }

    /** A login-screen report is at most this big: its screen is the title, small as a JPEG, and it has no world view. */
    const val TITLE_MAX = 1 shl 20

    /**
     * POST /api/bugreport/title {kind, text, screen, log, client}: a report from a client at the login or logout screen,
     * which holds no session key. It is unsigned, so it names nobody (its player is "title"), carries no world view, and is counted by the sender's address against the
     * outbox's caps ([ReportOutbox.take]) as anyone's is.
     */
    private fun title(ex: HttpExchange) {
        val bytes = ex.requestBody.readNBytes(TITLE_MAX + 1)
        if (bytes.size > TITLE_MAX) return Http.json(ex, mapOf("error" to "a login-screen report is at most ${TITLE_MAX shr 20} MB"), 413)
        val b = try { JSONValue.parse(String(bytes, Charsets.UTF_8)) as? Map<*, *> } catch (e: Exception) { null }
            ?: return Http.json(ex, mapOf("error" to "the body is a JSON object"), 400)
        val screen = (b["screen"] as? String)?.let { try { Base64.getDecoder().decode(it) } catch (e: IllegalArgumentException) { null } }
        if (screen != null && !(screen.size > 4 && screen.copyOf(4).contentEquals(PNG))) return Http.json(ex, mapOf("error" to "screen is a PNG"), 400)
        val feature = b["kind"]?.toString() == FEATURE
        val said = (b["text"]?.toString() ?: "").lines().map { it.trim().replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() }.joinToString("\n").take(TEXT_MAX)
        if (said.isEmpty()) return Http.json(ex, mapOf("error" to if (feature) "say what you would like" else "say what went wrong"), 400)
        if (!ReportOutbox.on) return Http.json(ex, mapOf("error" to "this world takes no bug reports (its report outbox is off)"), 503)
        val address = Access.address(ex)
        try { ReportOutbox.take("title@$address", address) } catch (e: Refused) { return Http.json(ex, mapOf("error" to e.message), e.status) }
        val id = id("title")
        val files = LinkedHashMap<String, ByteArray>()
        if (screen != null) files["screen.png"] = screen
        b["log"]?.toString()?.takeLast(LOG_MAX)?.takeIf { it.isNotEmpty() }?.let { files["client.log"] = it.toByteArray() }
        val kept = ReportOutbox.shrink(files)
        val report = linkedMapOf<String, Any?>("id" to id, "player" to "", "kind" to (if (feature) FEATURE else BUG), "text" to said, "source" to "title",
            "signed" to false, "time" to java.time.Instant.ofEpochMilli(now()).toString(), "client" to ReportOutbox.client(b["client"] as? Map<*, *>),
            "files" to listOf("report.json") + kept.keys)
        ReportOutbox.write(id, linkedMapOf("report.json" to JSONValue.toJSONString(report).toByteArray()) + kept)
        core.api.log(this::class.java, Log.INFO, "bug report $id from the login screen kept for the developers")
        Http.json(ex, mapOf("id" to id))
    }

    private fun <T> game(block: () -> T): T = Agents.onGame(block).get(10, TimeUnit.SECONDS)

    /**
     * Files a report for [player] (online): the world's view is read on the game thread, the report written to the
     * outbox and its id returned. [Refused] when it may not be filed. [kind] is [FEATURE] for a feature request; anything else is a [BUG].
     */
    fun file(player: String, text: String, source: String, client: Map<*, *>? = null, clientLog: String? = null, screen: ByteArray? = null, agent: Agent? = null, kind: String? = null, dry: Boolean = false, screens: List<ByteArray> = emptyList(), address: String? = null, bot: String? = null, trail: String = ""): String {
        val feature = kind == FEATURE
        val said = text.lines().map { it.trim().replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() }.joinToString("\n").take(TEXT_MAX)
        if (said.isEmpty()) throw Refused(if (feature) "say what you would like" else "say what went wrong", 400)
        if (!ReportOutbox.on) throw Refused("this world takes no bug reports (its report outbox is off)", 503)
        val name = Live.key(player)
        val developer = developer(name)
        if (!developer) take(name)
        if (!developer) ReportOutbox.take(name, address)
        if (bot != null) {
            // The bot's own side of it (platform.bots.BotLog), never the reporter's save, chat or log. Who reported it, and
            // their screen, go with it only where the reports stay on the host for its staff (world.player_reports).
            val kept = core.ServerConstants.PLAYER_REPORTS
            val target = bot.take(32)
            val path = trail.take(1024).split(" / ").filter { it.matches(Regex("[0-9]{1,5},[0-9]{1,5},[0-3]")) }.takeLast(32)
            val files = LinkedHashMap<String, ByteArray>()
            fun add(file: String, body: () -> String?) { (try { body() } catch (e: Exception) { "not read: $e" })?.takeIf { it.isNotEmpty() }?.let { files[file] = it.toByteArray() } }
            val (about, at) = game {
                val p = Repository.getPlayerByName(name) ?: throw Refused("log in to report a bot", 400)
                val log = platform.bots.BotLog.find(target, p.location)
                val left = if (log == null) platform.bots.BotLog.left(target) else null
                val other = log?.bot
                val miss = other?.getAttribute<List<Int>?>(ROUTE_MISS, null)?.takeIf { core.game.world.GameWorld.ticks - it.first() in 0..100 }
                if (log != null) {
                    add("bot.json") { JSONValue.toJSONString(platform.bots.BotLog.detail(log)) }
                    add("bot-history.txt") { platform.bots.BotLog.history(log.all()) }
                    if (log.bot.isActive) {
                        add("bot-map.txt") { platform.bots.BotLog.map(log) }
                        add("bot-state.json") { JSONValue.toJSONString(state(log.bot) - setOf("setup", "bank", "quests", "varps", "savedVarps")) }
                    }
                    log.bot.takeIf { it.session is platform.agent.AgentSession }?.let { Agents.get(log.name) }?.let { a -> add("agent.jsonl") { events(a) } }
                }
                if (left != null) {
                    add("bot.json") { JSONValue.toJSONString(left.detail) }
                    add("bot-history.txt") { platform.bots.BotLog.history(left.events) }
                    if (left.trained) Agents.get(left.name)?.let { a -> add("agent.jsonl") { events(a) } }
                }
                (log?.let { platform.bots.BotLog.summary(it) } ?: left?.let { platform.bots.BotLog.summary(it) } ?: mapOf("name" to target, "clues" to listOf("The world has no bot of this name now, nor had one in the last 5 minutes."))) +
                    mapOf("observedTiles" to path, "lastFailureTickFromTo" to miss) to world()
            }
            add("server.log") { serverLog(Live.key(target)).joinToString("\n") }
            if (kept && screen != null) files["screen.png"] = screen
            val shrunk = ReportOutbox.shrink(files)
            val id = id("bot")
            val data = mapOf("id" to id, "player" to if (kept) name else "", "kind" to BUG, "source" to "bot", "text" to said,
                "time" to java.time.Instant.ofEpochMilli(now()).toString(), "world" to at, "bot" to about, "files" to listOf("report.json") + shrunk.keys)
            if (!dry) {
                ReportOutbox.write(id, linkedMapOf("report.json" to JSONValue.toJSONString(data).toByteArray()) + shrunk)
                Agents.onGame { Repository.getPlayerByName(name)?.sendMessage(SENT) }
            }
            return id
        }
        // on the Questing world the run's block (content.minigame.questing.Questing.report), in state.json with its start in
        // setup form; on Beta the test's setup and repro
        val (view, at, extra) = game { Repository.getPlayerByName(name)?.takeIf { it.isActive }?.let { p ->
            val v = state(p)
            val q = content.minigame.questing.Questing.report(p)
            Triple(if (q == null) v else v + ("questing" to q), world(), q to when {
                platform.beta.Beta.on && source == "client" -> betaView(p, v, client)
                platform.beta.Recorder.live && source == "client" && !feature -> liveView(p, v)
                else -> null
            })
        } } ?: throw Refused("$name is not online", 404)
        val (questing, beta) = extra
        val id = id(name)
        var files = LinkedHashMap<String, ByteArray>()
        fun add(file: String, body: String?) { if (!body.isNullOrEmpty()) files[file] = body.toByteArray() }
        val test = beta?.test
        add("state.json", JSONValue.toJSONString(if (test != null) view + ("test" to test) else view))
        if (screen != null) files["screen.png"] = screen
        add("client.log", clientLog?.takeLast(LOG_MAX))
        add("server.log", serverLog(name).joinToString("\n"))
        add("copilot.jsonl", Copilot.session(name)?.let(::transcript))
        add("agent.jsonl", agent?.let { events(it) })
        if (beta != null) { // Beta: the test's setup snapshot and the repro script go with it, the rest stays on the world; live: the script alone
            beta.atSetup?.let { add("setup.json", JSONValue.toJSONString(it)) }
            add("repro.json", JSONValue.toJSONString(beta.repro))
        }
        files = LinkedHashMap(ReportOutbox.shrink(files))
        val text = test?.let { "Test #${it["issue"]}, step ${it["step"]} of ${(it["steps"] as List<*>).size}: ${it["stepText"]}\n$said" } ?: said
        val report = linkedMapOf<String, Any?>("id" to id, "player" to name, "kind" to (if (feature) FEATURE else BUG), "text" to text, "source" to source, "time" to java.time.Instant.ofEpochMilli(now()).toString(),
            "developer" to developer, "world" to at, "client" to ReportOutbox.client(client), "files" to listOf("report.json") + files.keys)
        if (questing != null) report["questing"] = questing
        if (test != null) report["test"] = test
        val all = linkedMapOf("report.json" to JSONValue.toJSONString(report).toByteArray()) + files
        if (beta != null && platform.beta.Beta.on && !dry) platform.beta.Beta.keep(java.io.File(platform.beta.Beta.dir, "recordings/report-$id"), screen, screens, clientLog, beta.atSetup, view, beta.repro, beta.record)
        if (dry) return id // the harness's check of the tool (A45) files nothing
        ReportOutbox.write(id, all)
        core.api.log(this::class.java, Log.INFO, "bug report $id kept for the developers")
        Agents.onGame { Repository.getPlayerByName(name)?.sendMessage(SENT) }
        return id
    }

    /** The chat lines after a report (a thank-you). */
    const val SENT = "Thanks! Your report was sent to the developers."

    /**
     * One of the world's developers, whose reports are marked so and pass the outbox's caps: a world owner or an
     * administrator (rights from the database only).
     */
    /** The account owning character [name] (itself when none: a test puts its own answer here). */
    @Volatile var ownerOf: (String) -> String = { platform.accounts.Characters.owner(it) }

    private fun developer(name: String): Boolean {
        // a developer's characters too: the account that owns a character decides (a developer's own
        // characters must not hit the players' caps)
        // not while an AI drives the character: its report_bug would pass the caps for a looping or misled AI
        if (game { Repository.getPlayerByName(name)?.let { platform.agent.Copilot.driven(it.details) } == true }) return false
        val account = try { ownerOf(name) } catch (e: Exception) { name }
        return listOf(name, account).distinct().any { n -> WorldPreset.ownerName(n) || game { Repository.getPlayerByName(n)?.let { it.isAdmin } == true } ||
            try { core.game.world.GameWorld.authenticator.storageProvider.getAccountInfo(n).rights == 2 } catch (e: Exception) { false } }
    }

    /** On Beta, what a report carries beside today's: the test it was filed in, the recording, the repro script. */
    class BetaView(val test: Map<String, Any?>?, val atSetup: Map<String, Any?>?, val record: Map<String, List<Map<String, Any?>>>, val repro: List<Map<String, Any?>>)

    /** [p]'s test (the client's [client] says which step its box is on) and their recording: since Set up, or the last minutes. */
    private fun betaView(p: Player, view: Map<String, Any?>, client: Map<*, *>?): BetaView {
        val run = platform.beta.Beta.runs[Live.key(p)]
        val step = ((client?.get("test") as? Map<*, *>)?.get("step") as? Number)?.toInt()?.takeIf { run != null && it in 1..run.issue.steps.size } ?: 1
        val test = run?.issue?.let { t -> linkedMapOf<String, Any?>("issue" to t.number, "title" to t.title, "check" to t.check, "steps" to t.steps,
            "step" to step, "stepText" to t.steps[step - 1], "setup" to t.setup, "covers" to t.covers) }
        val record = platform.beta.Recorder.take(p, run?.startMs ?: (now() - platform.beta.Recorder.KEEP_MS))
        @Suppress("UNCHECKED_CAST")
        val setup = run?.issue?.setup ?: view["setup"] as Map<String, Any?>?
        return BetaView(test, run?.atSetup, record, platform.beta.Recorder.repro(setup, record["actions"].orEmpty(), run?.atSetup, view, platform.beta.Recorder.eventItems(p)))
    }

    /** On live, a bug report's repro script: from the snapshot before the buffer's first action to the state now (Recorder.liveRepro). */
    private fun liveView(p: Player, view: Map<String, Any?>): BetaView = BetaView(null, null, emptyMap(), platform.beta.Recorder.liveRepro(p, view))

    /** The world at this moment: its id and build, preset and dials (world_info), and the tick's health. */
    private fun world(): Map<String, Any?> {
        @Suppress("UNCHECKED_CAST")
        val info = Tools.all.first { it.name == "world_info" }.run(emptyMap()) as Map<String, Any?>
        return info + TickTimes.view() + Health.metrics() + mapOf("players" to Repository.players.count { it != null && it.isActive })
    }

    private fun quests(p: Player) = content.data.Quests.values().mapNotNull { q -> (try { p.questRepository.getStage(q) } catch (e: Exception) { 0 }).takeIf { it > 0 }?.let { q.questName to it } }.toMap()
    private fun varps(p: Player) = p.varpMap.filter { (k, v) -> v != 0 && k !in KEY_VARPS }.toSortedMap()

    /** [p] in the agent layer's setup form, which stages it again on another account (state's `setup`, live's snapshots). On the game thread. */
    fun setup(p: Player): Map<String, Any?> {
        val sk = p.skills
        fun items(c: core.game.container.Container) = Character.slots(c).map { mapOf("id" to it["id"], "count" to it["count"]) }
        val book = SpellBookManager.SpellBook.forInterface(p.spellBookManager.spellBook)?.name?.lowercase()
        val setup = linkedMapOf<String, Any?>(
            "stats" to Skills.SKILL_NAME.indices.associate { Skills.SKILL_NAME[it] to sk.getStaticLevel(it) },
            "inventory" to items(p.inventory), "bank" to items(p.bank), "worn" to items(p.equipment),
            "quests" to quests(p), "varps" to varps(p).filterKeys { p.saveVarp[it] == true }.mapKeys { it.key.toString() },
            "hitpoints" to sk.lifepoints, "prayerPoints" to sk.prayerPoints.toInt(), "runEnergy" to p.settings.runEnergy.toInt(), "specialEnergy" to p.settings.specialEnergy,
            "x" to p.location.x, "y" to p.location.y, "z" to p.location.z,
        )
        if (book != null) setup["spellbook"] = book
        return setup
    }

    /** The player as the world has it, what is around it, and `setup` to stage it again. On the game thread. */
    fun state(p: Player): Map<String, Any?> {
        val sk = p.skills
        val quests = quests(p)
        val varps = varps(p)
        val saved = varps.filterKeys { p.saveVarp[it] == true }
        val attributes = p.attributes.filterKeys { !it.startsWith("academy:session") }.mapValues { (_, v) -> when (v) { null, is Number, is Boolean, is String -> v; else -> v.toString().take(200) } }.toSortedMap()
        val im = p.interfaceManager
        return linkedMapOf(
            "name" to p.username, "x" to p.location.x, "y" to p.location.y, "z" to p.location.z,
            "place" to try { Knowledge.place(p.location) } catch (e: Exception) { null },
            "combatLevel" to p.properties.currentCombatLevel, "hitpoints" to sk.lifepoints, "maxHitpoints" to sk.maximumLifepoints,
            "runEnergy" to p.settings.runEnergy.toInt(), "running" to p.settings.isRunToggled, "rights" to p.rights.toString(), "ironman" to p.ironmanManager.mode.name,
            "skills" to Skills.SKILL_NAME.indices.associate { Skills.SKILL_NAME[it] to mapOf("level" to sk.getLevel(it), "max" to sk.getStaticLevel(it), "xp" to sk.getExperience(it).toLong()) },
            "inventory" to Character.slots(p.inventory), "equipment" to Character.slots(p.equipment, named = true), "bank" to Character.slots(p.bank),
            "quests" to quests, "questPoints" to p.questRepository.points,
            "varps" to varps.mapKeys { it.key.toString() }, "savedVarps" to saved.keys.toList(), "attributes" to attributes,
            "interfaces" to mapOf("main" to im.opened?.id, "chatbox" to im.chatbox?.id, "overlay" to im.overlay?.id, "singleTab" to im.singleTab?.id),
            "character" to Character.state(null, p),
            "nearby" to Tools.nearby(p, RADIUS, optionless = true, capped = false),
            "setup" to setup(p),
        )
    }

    /** The world's last log lines naming the player (its name with a space or an underscore). */
    private fun serverLog(name: String): List<String> =
        (core.tools.SystemLogger.recentWith(name, 100) + core.tools.SystemLogger.recentWith(name.replace('_', ' '), 100)).distinct().takeLast(100)

    /** A co-pilot session as JSON lines: the session, its status lines, then its agent's events. */
    private fun transcript(s: Copilot.Session): String {
        val lines = ArrayList<String>()
        lines.add(JSONValue.toJSONString(mapOf("kind" to "session") + s.view()))
        synchronized(s.lines) { s.lines.forEach { lines.add(JSONValue.toJSONString(mapOf("kind" to "status") + it)) } }
        s.agent?.let { lines.add(events(it)) }
        return lines.filter { it.isNotEmpty() }.joinToString("\n")
    }

    /** An agent's event log as JSON lines, oldest first. */
    private fun events(a: Agent): String = a.log.since(0).joinToString("\n") {
        JSONValue.toJSONString(mapOf("kind" to "event", "seq" to it.seq, "tick" to it.tick, "event" to it.kind, "data" to it.data))
    }
}
