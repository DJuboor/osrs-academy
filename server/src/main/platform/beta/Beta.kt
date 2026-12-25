package platform.beta

import com.sun.net.httpserver.HttpExchange
import core.JSONUtils
import core.ServerConstants
import core.api.LoginListener
import core.api.LogoutListener
import core.api.StartupListener
import core.api.TickListener
import core.api.sendMessage
import core.api.setVarp
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.login.PlayerSaveParser
import core.game.node.entity.player.info.login.PlayerSaver
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.repository.Repository
import core.tools.Log
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.JSONValue
import org.json.simple.parser.JSONParser
import platform.agent.Agents
import platform.live.Access
import platform.live.BugReports
import platform.live.Http
import platform.live.Live
import java.io.File
import java.time.Instant
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Beta, the manual-test world (world.manual_tests; deploy/config.py's `beta` role, world 9). It runs
 * live's build and restarts with every ship, and shares live's accounts with characters of its own (`saves: own`), so
 * anything a test does touches only a Beta character.
 *
 * Any player can take a test ([TestIssues]: GitHub issues, pushed here from the developer's machine). **Set up** keeps the Beta character whole (its save as
 * PlayerSaver writes it, in memory and in data/beta/snapshots/<player>.json, so a crash mid-test puts it back at the
 * next login) and applies the test's setup through Fixtures.setup's `test` path, which holds only for the player Beta
 * is setting up. A result (any of pass, nits, fail), End test, or a logout puts the character back from that snapshot.
 *
 * A result goes to the outbox (platform.live.ReportOutbox, test-<issue>-<stamp>.zip: result.json with the comment, each
 * step's result and note, and notes.md's label moves; the screenshot, the setup and moment snapshots and the repro
 * script), which `deploy/issues/tests.py apply` on the developer's machine puts on the issue; the world holds no GitHub key. A player's
 * AI takes tests too (beta_start, beta_result: [aiResult]): its result is an AI check that closes nothing. The rest of the
 * recording (the client's last screens and log, the messages and chat, the trail) stays in data/beta/recordings/<issue>/
 * for [KEEP_DAYS] days and never leaves the world.
 */
object Beta {
    val on: Boolean get() = ServerConfigParser.tomlData?.getBoolean("world.manual_tests") == true
    const val KEEP_DAYS = 30L
    /** A result's request at most: the screenshot and the client's ring of screens. */
    const val MAX_BYTES = 16 shl 20
    const val NOTE_MAX = BugReports.TEXT_MAX
    /** The login line's disclosure, under the engine's own "Welcome to Beta." */
    const val WELCOME = "<col=a00000>Tests and reports here are recorded to help fix them.</col>"

    /** The player a test is being set up for: Fixtures applies a test's setup for this player only. */
    @Volatile var staging: Player? = null
    @Volatile var dir: File = File(ServerConstants.DATA_PATH ?: "data", "beta")
    @Volatile var build: () -> String = { platform.live.Build.current() ?: "unknown" }
    @Volatile var now: () -> Long = System::currentTimeMillis

    class Run(val player: String, val issue: TestIssues.TestIssue, val startTick: Int, val startMs: Long, val snapshot: JSONObject, val atSetup: Map<String, Any?>,
              val invulnerable: Boolean = false)

    /** Tests set up, by account. */
    val runs = ConcurrentHashMap<String, Run>()

    /** Whether [p]'s test was set up `invulnerable` (a boss fight to watch: Zuk, Rise of the Six, the Kalphite King): its
     *  lifepoints stop at 1 (Skills.hit), the hits still shown. On Beta only, for as long as the test runs: End test, a
     *  result or a logout ends the Run and the flag with it. */
    @JvmStatic fun invulnerable(p: Player): Boolean = runs.isNotEmpty() && on && runs[Live.key(p)]?.invulnerable == true
    /** Passes this world has sent since it started, for the Tests window's footer. */
    @Volatile var passed = 0

    private val filer = Executors.newSingleThreadExecutor { r -> Thread(r, "beta-results").apply { isDaemon = true } }

    /** Waits until the results filed so far are in the outbox or failed (a test's teardown: a result still filing
     *  closed or dropped the next test's issue of the same number in BetaTest). */
    fun settle() { filer.submit {}.get(30, java.util.concurrent.TimeUnit.SECONDS) }

    fun snapshotFile(account: String) = File(dir, "snapshots/$account.json")

    /** The account group's home saves (Express's), mounted read-only (deploy/docker/world.group.yml's HOME_SAVES). */
    @Volatile var homeSaves: File = File(ServerConstants.DATA_PATH ?: "data", "home-players")

    /**
     * A Beta character's first login: the account's Express character copied into this world's saves as
     * it stands, its levels, worn gear, pack, bank and quests, standing in Lumbridge. After that the Beta character
     * keeps its own saves. False when the account has no Express character (a new one starts in Lumbridge, skipping
     * the tutorial: TutorialLoginCheck) or this world already has one.
     */
    fun seed(name: String, saves: File = File(ServerConstants.PLAYER_SAVE_PATH ?: "data/players")): Boolean {
        val to = File(saves, "$name.json")
        val from = File(homeSaves, "$name.json")
        if (to.exists() || !from.isFile || from.canonicalFile == to.canonicalFile) return false
        val save = try { from.reader().use { JSONParser().parse(it) as JSONObject } } catch (e: Exception) {
            core.api.log(Beta::class.java, Log.WARN, "$name's Express save does not parse ($e): a new Beta character instead")
            return false
        }
        val home = ServerConstants.HOME_LOCATION ?: platform.agent.Tutorial.LUMBRIDGE
        (save["core_data"] as? JSONObject)?.put("location", "${home.x},${home.y},${home.z}")
        to.parentFile.mkdirs()
        to.writeText(save.toJSONString())
        core.api.log(Beta::class.java, Log.INFO, "$name's Beta character starts as a copy of the Express one")
        return true
    }

    // ---- set up and put back ----

    /** Sets [p] up for [t] (on the game thread): the character kept, then the setup applied. A run going is ended first. */
    fun setUp(p: Player, t: TestIssues.TestIssue): Run {
        check(on) { "tests are set up on Beta only" }
        require(t.settable) { "#${t.number} has nothing to set up here" }
        val name = Live.key(p)
        runs[name]?.let { end(p) }
        PlayerSaver(p).populate().let { snap ->
            val f = snapshotFile(name)
            f.parentFile.mkdirs()
            f.writeText(snap.toJSONString())
            val run = Run(name, t, GameWorld.ticks, now(), JSONParser().parse(snap.toJSONString()) as JSONObject, emptyMap())
            p.interfaceManager.close()
            staging = p
            try { platform.agent.Fixtures.setup(p, t.setup!!, test = true) }
            catch (e: Exception) { restore(p, run.snapshot, true); f.delete(); throw if (e is platform.agent.ToolError) IllegalArgumentException(e.message) else e }
            finally { staging = null }
            val started = Run(name, t, GameWorld.ticks, now(), run.snapshot, BugReports.state(p), t.setup!!["invulnerable"] == true)
            runs[name] = started
            sendMessage(p, "Set up: <col=0000ff>${t.title}</col>. Your Beta character is saved.")
            return started
        }
    }

    /** Ends [p]'s test, if one runs: the character as it was before Set up. */
    fun end(p: Player, live: Boolean = true): Boolean {
        val run = runs.remove(Live.key(p)) ?: return false
        restore(p, run.snapshot, live)
        snapshotFile(run.player).delete()
        return true
    }

    /**
     * Puts [p] back as [s] (a save PlayerSaver wrote) has them: containers, skills, quest stages, saved varps and
     * attributes, spellbook and autocast, energies, bank PIN, house and position. [live] false at a login or a logout,
     * before the client is set up or after it has gone.
     */
    fun restore(p: Player, s: JSONObject, live: Boolean) {
        val parser = PlayerSaveParser(p).also { it.saveFile = s }
        if (live) {
            p.interfaceManager.close()
            p.properties.combatPulse.stop()
            p.pulseManager.clear()
            p.prayer.reset()
        }
        if (p.familiarManager.hasFamiliar()) p.familiarManager.dismiss()
        val core = s["core_data"] as JSONObject
        p.inventory.clear(false); p.inventory.parse(core["inventory"] as JSONArray)
        p.equipment.clear(false); p.equipment.parse(core["equipment"] as JSONArray)
        p.bankPrimary.clear(false); p.bankPrimary.parse(core["bank"] as JSONArray)
        p.bankSecondary.clear(false); p.bankSecondary.parse(core.getOrDefault("bankSecondary", JSONArray()) as JSONArray)
        for ((key, bank) in listOf("bankTabs" to p.bankPrimary, "bankTabsSecondary" to p.bankSecondary)) {
            java.util.Arrays.fill(bank.tabStartSlot, 0)
            (core[key] as? JSONArray)?.forEach { t -> (t as? JSONObject)?.let { bank.tabStartSlot[it["index"].toString().toInt()] = it["startSlot"].toString().toInt() } }
        }
        // saved varps: back to their values, and those the test saved anew to 0
        val varps = (core["varp"] as? JSONArray).orEmpty().mapNotNull { (it as? JSONObject)?.let { v -> v["index"].toString().toInt() to v["value"].toString().toInt() } }.toMap()
        for (id in p.varpMap.keys.filter { p.saveVarp[it] == true && it !in varps }) { if (live) setVarp(p, id, 0, false) else p.varpMap[id] = 0; p.saveVarp.remove(id) }
        for ((id, v) in varps) { if (live) setVarp(p, id, v, true) else { p.varpMap[id] = v; p.saveVarp[id] = true } }
        parser.parseSkills()
        val settings = s["settings"] as JSONObject
        p.settings.runEnergy = settings["runEnergy"].toString().toDouble()
        p.settings.specialEnergy = settings["specialEnergy"].toString().toDouble().toInt()
        val stages = ((s["quests"] as JSONObject)["questStages"] as JSONArray).associate { (it as JSONObject).let { q -> q["questId"].toString().toInt() to q["questStage"].toString().toInt() } }
        for (q in QuestRepository.getQuests().values) {
            p.questRepository.setStageNonmonotonic(q, stages[q.index] ?: 0)
            if (live) q.updateVarps(p)
        }
        // saved attributes: those the snapshot does not have go, its own come back
        if (s.containsKey("attributes")) {
            val keep = (s["attributes"] as JSONArray).map { (it as JSONObject)["key"].toString() }.toSet()
            p.gameAttributes.savedAttributes.filter { it !in keep && !it.startsWith("academy:session") }.forEach { p.removeAttribute(it) }
            parser.parseAttributes()
        }
        parser.parseSpellbook()
        p.properties.autocastSpell = null
        parser.parseAutocastSpell()
        parser.parseBankPin()
        parser.parseHouse()
        val at = JSONUtils.parseLocation(core["location"] as String)
        if (live) p.properties.teleportLocation = at else p.location = at
        p.questRepository.syncPoints()
        p.skills.updateCombatLevel()
        if (live) {
            p.inventory.refresh(); p.equipment.refresh(); p.bank.refresh()
            p.properties.combatPulse.updateStyle()
            p.skills.refresh()
            p.spellBookManager.update(p)
            p.questRepository.syncronizeTab(p)
            p.settings.updateWeight()
            p.settings.updateRunEnergy(0.0)
            p.appearance.sync()
            platform.live.EconomyWatch.look(p, given = true) // the character's own things are back: a tool's doing
        }
    }

    // ---- results ----

    class Step(val result: String, val note: String)

    /**
     * [p]'s result for their test [number] (checked: the one set up, a result for each step, notes capped): the comment
     * and label moves on the filer's thread, the character put back now. Returns the outcome.
     */
    fun result(p: Player, number: Int, steps: List<Step>, screen: ByteArray?, screens: List<ByteArray>, clientLog: String?): String {
        val run = runs[Live.key(p)] ?: throw IllegalArgumentException("no test is set up: Set up one first")
        require(run.issue.number == number) { "#$number is not the test you set up (#${run.issue.number})" }
        require(steps.size == run.issue.steps.size && steps.all { it.result in setOf(TestIssues.PASS, TestIssues.NIT, TestIssues.FAIL) }) { "a result for each of the ${run.issue.steps.size} steps" }
        val outcome = TestIssues.outcome(steps.map { it.result })
        val moment = BugReports.state(p)
        val record = Recorder.take(p, run.startMs)
        val repro = Recorder.repro(run.issue.setup, record["actions"].orEmpty(), run.atSetup, moment, Recorder.eventItems(p))
        end(p)
        if (outcome == TestIssues.PASS) passed++
        if (TestIssues.leaves(TestIssues.move(run.issue.kind, outcome))) TestIssues.drop(number) // off the list now, not once the Mac has applied it
        val by = Live.key(p)
        val clipped = steps.map { Step(it.result, it.note.take(NOTE_MAX)) }
        filer.execute { send(run.issue, outcome, by, clipped, screen, screens, clientLog, run.atSetup, moment, repro, record) }
        return outcome
    }

    /** What a player's AI says of its test (beta_result): it held, it did not, or the AI could not run it. */
    val AI_OUTCOMES = listOf(TestIssues.PASS, TestIssues.FAIL, TestIssues.COULDNT)
    /** The label an AI's result puts on its issue. */
    const val AI_CHECK = "ai-check"

    /**
     * A player's AI's result for its test [number] (beta_result): an "AI check", information for the
     * developer. It never closes the test or moves a label but [AI_CHECK], and the test stays listed: only a person's
     * pass closes one. It carries what a person's does but the client's own: the steps, the setup and moment snapshots
     * and the repro script, with the AI's [notes]; no screenshot (the world draws none). The character is put back now.
     */
    fun aiResult(p: Player, number: Int, outcome: String, notes: String): String {
        require(outcome in AI_OUTCOMES) { "outcome is ${AI_OUTCOMES.joinToString(", ")}" }
        val run = runs[Live.key(p)] ?: throw IllegalArgumentException("no test is set up: beta_start one first")
        require(run.issue.number == number) { "#$number is not the test you set up (#${run.issue.number})" }
        val moment = BugReports.state(p)
        val record = Recorder.take(p, run.startMs)
        val repro = Recorder.repro(run.issue.setup, record["actions"].orEmpty(), run.atSetup, moment, Recorder.eventItems(p))
        end(p)
        val by = Live.key(p)
        filer.execute { send(run.issue, outcome, by, emptyList(), null, emptyList(), null, run.atSetup, moment, repro, record, notes.take(NOTE_MAX)) }
        return outcome
    }

    /** Whether [account] has sent a result for test [number]: one of its recordings, kept [KEEP_DAYS] days. */
    fun ran(account: String, number: Int): Boolean = File(dir, "recordings/$number").list()?.any { it.endsWith("-$account") } == true

    /** Help reproduce: [reproduced] or not, with the taker's recording since Set up (or the last minutes). */
    fun reproduce(p: Player, number: Int, reproduced: Boolean, screen: ByteArray?, screens: List<ByteArray>, clientLog: String?) {
        val t = TestIssues.find(number)?.takeIf { it.kind == TestIssues.REPRODUCE } ?: throw IllegalArgumentException("#$number is not a report to reproduce")
        val run = runs[Live.key(p)]?.takeIf { it.issue.number == number }
        val moment = BugReports.state(p)
        val record = Recorder.take(p, run?.startMs ?: (now() - Recorder.KEEP_MS))
        val repro = Recorder.repro(t.setup, record["actions"].orEmpty(), run?.atSetup, moment, Recorder.eventItems(p))
        if (run != null) end(p)
        if (reproduced) TestIssues.drop(number) // off the list now, not once the Mac has applied it
        val by = Live.key(p)
        val outcome = if (reproduced) TestIssues.PASS else TestIssues.FAIL
        filer.execute { send(t, outcome, by, emptyList(), screen, screens, clientLog, run?.atSetup, moment, repro, record) }
    }

    private fun send(t: TestIssues.TestIssue, outcome: String, by: String, steps: List<Step>, screen: ByteArray?, screens: List<ByteArray>, clientLog: String?,
                     atSetup: Map<String, Any?>?, moment: Map<String, Any?>, repro: List<Map<String, Any?>>, record: Map<String, List<Map<String, Any?>>>,
                     ai: String? = null) {
        val stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + "-$by"
        try {
            keep(File(dir, "recordings/${t.number}/$stamp"), screen, screens, clientLog, atSetup, moment, repro, record)
            val files = LinkedHashMap<String, ByteArray>()
            if (screen != null) files["screen.png"] = screen
            if (atSetup != null) files["setup.json"] = JSONValue.toJSONString(atSetup).toByteArray()
            files["moment.json"] = JSONValue.toJSONString(moment).toByteArray()
            files["repro.json"] = JSONValue.toJSONString(repro).toByteArray()
            val kept = platform.live.ReportOutbox.shrink(files)
            // an AI's result ([ai]: its notes) only adds its label: never a close, `failed` or a nits issue
            val m = if (ai != null) TestIssues.Move(listOf(AI_CHECK), emptyList(), false, false) else TestIssues.move(t.kind, outcome)
            val nits = steps.withIndex().filter { it.value.result == TestIssues.NIT }
            val result = linkedMapOf<String, Any?>("issue" to t.number, "kind" to t.kind, "title" to t.title, "labels" to t.labels.toList(), "outcome" to outcome,
                "by" to by, "ai" to (ai != null), "build" to build(), "stamp" to stamp,
                "comment" to if (ai != null) aiComment(t, outcome, by, ai, kept.keys, FILES) else comment(t, outcome, by, steps, kept.keys, FILES),
                "move" to mapOf("add" to m.add, "remove" to m.remove, "close" to m.close),
                "nits" to if (m.nits) mapOf("title" to "Nits from #${t.number}: ${t.title}", "body" to "Nits from #${t.number} (${t.title}), by $by on Beta, build `${build()}`:\n\n" +
                    nits.joinToString("\n") { (i, s) -> "${i + 1}. ${t.steps.getOrElse(i) { "" }}\n" + s.note.lines().joinToString("\n") { "   > $it" } }) else null)
            platform.live.ReportOutbox.write("test-${t.number}-$stamp", linkedMapOf("result.json" to JSONValue.toJSONString(result).toByteArray()) + kept)
            core.api.log(this::class.java, Log.INFO, "test #${t.number}: $outcome by $by")
            refresh()
        } catch (e: Exception) {
            core.api.log(this::class.java, Log.WARN, "test #${t.number}'s result was not kept: ${e.message ?: e.javaClass.simpleName}")
            Agents.onGame { Repository.getPlayerByName(by)?.sendMessage("Your result for #${t.number} did not save. It is kept on the world; please tell the owner.") }
        }
    }

    /** Where a result's files will be, in its comment: `deploy/issues/tests.py apply` puts the link in once it has committed them. */
    const val FILES = "{files}"

    /** The comment a result leaves: the outcome, each step's result and note, the screenshot, the files at [web]. */
    fun comment(t: TestIssues.TestIssue, outcome: String, by: String, steps: List<Step>, files: Collection<String>, web: String): String {
        val head = when (t.kind) {
            TestIssues.REPRODUCE -> if (outcome == TestIssues.PASS) "**Reproduced** by $by" else "**Couldn't reproduce** by $by"
            else -> mapOf(TestIssues.PASS to "**Passed**", TestIssues.NIT to "**Passed with nits**", TestIssues.FAIL to "**Failed**")[outcome] + " by $by"
        }
        val b = StringBuilder("$head on Beta, build `${build()}`.\n")
        if (steps.isNotEmpty()) {
            b.append('\n')
            for ((i, s) in steps.withIndex()) {
                val mark = mapOf(TestIssues.PASS to "✓", TestIssues.NIT to "nit", TestIssues.FAIL to "✗")[s.result]
                b.append("${i + 1}. $mark ${t.steps.getOrElse(i) { "" }}\n")
                if (s.note.isNotBlank()) s.note.trim().lines().forEach { b.append("   > ").append(it.replace("```", "'''")).append('\n') }
            }
        }
        files.firstOrNull { it == "screen.png" || it == "screen.jpg" }?.let { b.append("\n![screen]($web/$it?raw=true)\n") }
        b.append("\nFiles: ").append(files.joinToString(" · ") { "[$it]($web/$it)" }).append('\n')
        return b.toString()
    }

    /** The comment an AI's result leaves: AI check, its outcome, the steps it was given, its notes, the files at [web]. */
    fun aiComment(t: TestIssues.TestIssue, outcome: String, by: String, notes: String, files: Collection<String>, web: String): String {
        val said = mapOf(TestIssues.PASS to "passed", TestIssues.FAIL to "failed", TestIssues.COULDNT to "couldn't run it")[outcome]
        val b = StringBuilder("**AI check: $said** by $by's AI on Beta, build `${build()}`. Information only: an AI's result closes nothing; a person's pass does.\n")
        if (t.steps.isNotEmpty()) {
            b.append("\nThe steps it was given:\n")
            t.steps.forEachIndexed { i, step -> b.append("${i + 1}. $step\n") }
        }
        if (notes.isNotBlank()) { b.append('\n'); notes.trim().lines().forEach { b.append("> ").append(it.replace("```", "'''")).append('\n') } }
        b.append("\nFiles: ").append(files.joinToString(" · ") { "[$it]($web/$it)" }).append('\n')
        return b.toString()
    }

    /** Everything recorded, on the world for [KEEP_DAYS] days: the screens, the client's log, the snapshots, the script,
     *  the actions, messages, chat and trail. */
    fun keep(to: File, screen: ByteArray?, screens: List<ByteArray>, clientLog: String?, atSetup: Map<String, Any?>?, moment: Map<String, Any?>,
             repro: List<Map<String, Any?>>, record: Map<String, List<Map<String, Any?>>>) {
        to.mkdirs()
        screen?.let { File(to, "screen.png").writeBytes(it) }
        screens.forEachIndexed { i, s -> File(to, "ring-%02d.png".format(i)).writeBytes(s) }
        clientLog?.let { File(to, "client.log").writeText(it) }
        atSetup?.let { File(to, "setup.json").writeText(JSONValue.toJSONString(it)) }
        File(to, "moment.json").writeText(JSONValue.toJSONString(moment))
        File(to, "repro.json").writeText(JSONValue.toJSONString(repro))
        for ((k, v) in record) File(to, "$k.jsonl").writeText(v.joinToString("\n") { JSONValue.toJSONString(it) })
    }

    /** Deletes recordings older than [KEEP_DAYS] days. */
    fun expire() {
        val cutoff = now() - KEEP_DAYS * 86_400_000L
        File(dir, "recordings").listFiles()?.forEach { issue ->
            issue.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.deleteRecursively() }
            if (issue.listFiles()?.isEmpty() == true) issue.delete()
        }
    }

    /** What Beta lists, read again from the last push; a change is logged. */
    fun refresh() {
        val before = TestIssues.listed.map { it.number }
        val now = TestIssues.refresh()
        if (now.map { it.number } != before) core.api.log(this::class.java, Log.INFO, "Beta lists ${now.size} tests on ${build()}: " +
            now.groupingBy { it.kind }.eachCount().entries.joinToString { "${it.value} ${it.key}" })
    }

    fun issuesFile() = File(dir, "issues.json")

    /** The last push of the issues, read at startup. */
    fun loadKept() {
        val f = issuesFile()
        if (f.exists()) try { TestIssues.load((JSONValue.parse(f.readText()) as List<*>).filterIsInstance<Map<*, *>>()) }
            catch (e: Exception) { core.api.log(this::class.java, Log.WARN, "data/beta/issues.json does not parse: ${e.message}") }
        refresh()
    }

    // ---- the client's routes (the player's own, with their session key) ----

    private fun <T> game(block: () -> T): T = Agents.onGame(block).get(10, TimeUnit.SECONDS)

    /** The Tests window's data: the three kinds, the build, the test set up and the counts. */
    fun view(name: String): Map<String, Any?> {
        val all = TestIssues.listed
        val run = runs[Live.key(name)]
        fun of(kind: String) = all.filter { it.kind == kind }.map { it.view() + kit(it.setup) }
        return linkedMapOf("build" to build(), "world" to core.game.world.GameWorld.settings?.worldId,
            "check" to of(TestIssues.CHECK), "verify" to of(TestIssues.VERIFY), "reproduce" to of(TestIssues.REPRODUCE),
            "current" to run?.issue?.view(), "passed" to passed)
    }

    /** What a setup stages, as the Tests window draws it: worn items with their slots, carried items, the stats it sets. */
    fun kit(setup: Map<String, Any?>?): Map<String, Any?> {
        if (setup == null) return emptyMap()
        fun items(v: Any?, worn: Boolean) = (v as? List<*>).orEmpty().mapNotNull { e ->
            val m = e as? Map<*, *> ?: mapOf("item" to e)
            val id = (m["id"] as? Number)?.toInt() ?: try { platform.agent.Economy.itemId(m["item"].toString()) } catch (x: Exception) { return@mapNotNull null }
            val o = linkedMapOf<String, Any?>("id" to id, "count" to ((m["count"] as? Number)?.toInt() ?: 1))
            if (worn) o["slot"] = core.cache.def.impl.ItemDefinition.forId(id).getConfiguration(core.game.system.config.ItemConfigParser.EQUIP_SLOT, -1)
            o
        }
        return mapOf("worn" to items(setup["equipment"], true) + items(setup["worn"], true), "carried" to items(setup["inventory"], false),
            "stats" to (setup["stats"] as? Map<*, *>).orEmpty())
    }

    private fun bytes(v: Any?): ByteArray? = (v as? String)?.let { try { Base64.getDecoder().decode(it) } catch (e: IllegalArgumentException) { null } }

    fun routes() {
        fun route(path: String, handler: (HttpExchange, String, Map<*, *>) -> Unit) = platform.agent.Mcp.context(path) { ex ->
            val serve: () -> Unit = context@{
            try {
                val body: Map<*, *> = if (ex.requestMethod == "POST") {
                    val raw = ex.requestBody.readNBytes(MAX_BYTES + 1)
                    if (raw.size > MAX_BYTES) return@context Http.json(ex, mapOf("error" to "at most ${MAX_BYTES shr 20} MB"), 413)
                    JSONValue.parse(String(raw, Charsets.UTF_8)) as? Map<*, *> ?: return@context Http.json(ex, mapOf("error" to "the body is a JSON object"), 400)
                } else emptyMap<Any, Any>()
                val player = (body["player"] ?: Http.query(ex)["player"])?.toString()?.let(Live::key)?.takeIf { it.isNotEmpty() }
                    ?: return@context Http.json(ex, mapOf("error" to "player?"), 400)
                if (!Access.requirePlayer(ex, player)) return@context
                handler(ex, player, body)
            } catch (e: IllegalArgumentException) { Http.json(ex, mapOf("error" to e.message), 400) }
            catch (e: IllegalStateException) { Http.json(ex, mapOf("error" to e.message), 409) }
            catch (e: Exception) { e.printStackTrace(); Http.json(ex, mapOf("error" to "internal error"), 500) }
            }
            if (ex.requestMethod == "POST") Access.upload(ex, serve) else serve() // a body's megabytes are read by a few requests at a time
        }
        fun online(player: String) = Repository.getPlayerByName(player)?.takeIf { it.isActive } ?: throw IllegalStateException("$player is not online")
        fun steps(b: Map<*, *>) = (b["steps"] as? List<*>).orEmpty().map { (it as? Map<*, *>).let { m -> Step(m?.get("result")?.toString() ?: "", m?.get("note")?.toString() ?: "") } }
        fun screens(b: Map<*, *>) = (b["screens"] as? List<*>).orEmpty().mapNotNull(::bytes).take(12)
        // the operator's: the developer's machine pushes the open issues (deploy/issues/tests.py push), as GitHub's JSON with holds and a report's files
        platform.agent.Mcp.context("/api/beta/issues") { ex ->
            if (!Access.requireOperator(ex)) return@context
            if (ex.requestMethod != "POST") return@context Http.json(ex, mapOf("error" to "POST {issues: [...]}"), 405)
            val raw = ex.requestBody.readNBytes(MAX_BYTES + 1)
            if (raw.size > MAX_BYTES) return@context Http.json(ex, mapOf("error" to "at most ${MAX_BYTES shr 20} MB"), 413)
            val issues = ((JSONValue.parse(String(raw, Charsets.UTF_8)) as? Map<*, *>)?.get("issues") as? List<*>)?.filterIsInstance<Map<*, *>>()
                ?: return@context Http.json(ex, mapOf("error" to "the body is {issues: [...]}"), 400)
            TestIssues.load(issues, issuesFile())
            refresh()
            Http.json(ex, mapOf("listed" to TestIssues.listed.map { it.number }))
        }
        route("/api/beta/tests") { ex, player, _ -> Http.json(ex, view(player)) }
        route("/api/beta/setup") { ex, player, b ->
            val n = (b["issue"] as? Number)?.toInt() ?: throw IllegalArgumentException("issue?")
            val t = TestIssues.find(n) ?: throw IllegalArgumentException("#$n is not listed on this build")
            val run = game { setUp(online(player), t) }
            Http.json(ex, mapOf("issue" to run.issue.number, "steps" to run.issue.steps))
        }
        route("/api/beta/end") { ex, player, _ -> Http.json(ex, mapOf("ended" to game { end(online(player)) })) }
        route("/api/beta/result") { ex, player, b ->
            val n = (b["issue"] as? Number)?.toInt() ?: throw IllegalArgumentException("issue?")
            val outcome = game { result(online(player), n, steps(b), bytes(b["screen"]), screens(b), b["log"]?.toString()) }
            Http.json(ex, mapOf("outcome" to outcome))
        }
        route("/api/beta/reproduce") { ex, player, b ->
            val n = (b["issue"] as? Number)?.toInt() ?: throw IllegalArgumentException("issue?")
            game { reproduce(online(player), n, b["reproduced"] == true, bytes(b["screen"]), screens(b), b["log"]?.toString()) }
            Http.json(ex, mapOf("sent" to true))
        }
    }
}

@core.api.LiveStartup // academy: the kept recordings and the tests' list
class BetaStartup : StartupListener {
    override fun startup() {
        if (!Beta.on) return
        Beta.routes()
        Beta.loadKept()
        // the list read again every few minutes (a result's hold expires); old recordings out once a day
        val timer = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "beta-tests").apply { isDaemon = true } }
        timer.scheduleWithFixedDelay({ try { Beta.refresh() } catch (e: Exception) { } }, 3, 3, TimeUnit.MINUTES)
        timer.scheduleWithFixedDelay({ try { Beta.expire() } catch (e: Exception) { } }, 1, 24 * 60, TimeUnit.MINUTES)
    }
}

class BetaTicks : TickListener {
    override fun tick() { if (Recorder.on) Recorder.tick() } // Beta's trail, live's snapshots
}

/** At login: a snapshot left by a crash mid-test puts the character back first; then the disclosure. */
class BetaLogin : LoginListener {
    override fun login(player: Player) {
        if (!Beta.on) return
        val f = Beta.snapshotFile(Live.key(player))
        if (f.exists()) { Beta.restore(player, JSONParser().parse(f.readText()) as JSONObject, false); f.delete() }
        sendMessage(player, Beta.WELCOME)
    }
}

/** A logout ends the test (before the save, so the save keeps the Beta character as it was) and drops the record. */
class BetaLogout : LogoutListener {
    override fun logout(player: Player) {
        if (!Beta.on) return
        Beta.end(player, live = false)
        Recorder.drop(player)
    }
}
