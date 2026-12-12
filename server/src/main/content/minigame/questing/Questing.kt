package content.minigame.questing

import core.api.LoginListener
import core.api.LogoutListener
import core.api.PersistPlayer
import core.api.StartupListener
import core.api.TickListener
import core.api.getVarp
import core.api.sendMessage
import core.api.setVarp
import core.auth.Auth
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.repository.Repository
import core.storage.SQLStorageProvider
import platform.agent.Fixtures
import platform.agent.QuestHelper
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Future

/**
 * Quest speedruns on the Questing world (world.questing; deploy/config.py's `quest` role). A run puts the character
 * in a quest's start state ([Kits]) and times it in server ticks from that setup to the tick the quest's stage reaches
 * 100, with a split at each quest_helper guide step it passes (at each stage change where the quest has no guide). Its
 * record and points go to the account database the world shares with live (QuestingStore).
 *
 * the owner's rules: any quest can be run whatever its prerequisites, which the kit sets done for the run only;
 * a finished run records that quest alone; and when a run ends (finished, or abandoned by a new setup or the window's
 * Abandon) the character's quest state, and the varps and attributes the kit set, go back to what they were before it.
 * A logout pauses a run, as OSRS's speedrunning worlds do: the run is saved with the character ([QuestingSave]) and goes
 * on at its next login with the ticks it had, so a client taking over from its AI, a dropped connection and a server
 * restart (whose downtime is logged-out time) all keep it, and none of them is counted.
 */
object Questing {
    val on: Boolean get() = ServerConfigParser.tomlData?.getBoolean("world.questing") == true

    /** Who may say what they are: an agent is a resident unless it says rl or scripted (the harness: on no board). */
    val AGENT_SOURCES = setOf("resident", "rl", "scripted")

    class Split(val id: String, val ticks: Int)

    class Run(val account: String, val kit: Kit, val source: String, val startTick: Int, val steps: List<Map<String, Any?>>?, val guide: String?,
              private val stagesBefore: Map<Int, Int>, private val varpsBefore: Map<Int, Int>, private val attributesBefore: Map<String, Any?>,
              /** The run's own id from its setup (the account and the setup's time), kept on its row and in bug reports. */
              val id: String = "$account-${platform.clock.GameClock.wallMillis().toString(36)}") {
        val splits = ArrayList<Split>()
        var step: String? = null
        /** Another account of the same owner or address was on this world during the run (speedrun.com's "Alts?"):
         *  listed on the boards, not ranked in Standard (notes.md, anti-cheat). */
        var multi = false
        var endTick = -1
        /** When its character left the world for its player's client to take it from their AI (ms), else -1: [logout]. */
        var away = -1L

        fun split(id: String, ticks: Int) { if (splits.none { it.id == id }) splits.add(Split(id, ticks)) }
        fun ticks(now: Int = GameWorld.ticks) = (if (endTick >= 0) endTick else now) - startTick

        /** The character's quest state, and what the kit set, as they were before the run. */
        fun restore(p: Player) = putBack(p, stagesBefore, varpsBefore, attributesBefore)

        /** The run as the character's save keeps it ([QuestingSave]): the ticks so far in place of its start tick. */
        fun save(now: Int = GameWorld.ticks): JSONObject {
            val o = JSONObject()
            fun items(key: String) = JSONArray().also { a -> (kit.json()[key] as List<*>).forEach { e -> e as Map<*, *>; a.add(JSONObject(mapOf("id" to e["id"], "count" to e["count"]))) } }
            o["id"] = id; o["quest"] = kit.quest.questName; o["category"] = kit.category; o["source"] = source
            if (kit.category == Kits.OPEN) { o["worn"] = items("worn"); o["inventory"] = items("inventory") }
            o["ticks"] = ticks(now); o["finished"] = endTick >= 0; o["guide"] = guide; o["step"] = step; o["multi"] = multi
            o["splits"] = JSONArray().also { a -> splits.forEach { a.add(JSONObject(mapOf("id" to it.id, "ticks" to it.ticks))) } }
            o["stagesBefore"] = JSONObject(stagesBefore.mapKeys { it.key.toString() })
            o["varpsBefore"] = JSONObject(varpsBefore.mapKeys { it.key.toString() })
            o["attributesBefore"] = JSONObject(attributesBefore)
            return o
        }

        fun record() = QuestingStore.Record(account, kit.quest.questName, kit.category, source, kit.json(), kit.value,
            if (kit.category == Kits.OPEN) kit.bracket else "", ticks(), splits.toList(), guide, id, multi)

        /** The category as the window and the boards name it: Standard, or Open with its bracket. */
        fun category() = if (kit.category == Kits.OPEN) "Open ${Kits.label(kit.bracket)}" else "Standard"

        fun view(now: Int = GameWorld.ticks): Map<String, Any?> = linkedMapOf("quest" to kit.quest.questName, "category" to kit.category,
            "source" to source, "ticks" to ticks(now), "finished" to (endTick >= 0), "step" to step, "multi" to multi,
            "splits" to splits.map { mapOf("id" to it.id, "ticks" to it.ticks) }, "kit" to kit.json(), "trophies" to kit.trophies)
    }

    /** Runs in progress, by account. */
    val runs = ConcurrentHashMap<String, Run>()
    /** Each account's last finished run, as the store wrote it (or why it could not). */
    val last = ConcurrentHashMap<String, Future<QuestingStore.Result>>()
    /** Each account's last run's id, finished or abandoned (a bug report between runs names it). */
    val lastRun = ConcurrentHashMap<String, String>()
    /** The player a run is being set up for: Fixtures applies a kit for this player only. */
    @Volatile var kitting: Player? = null

    fun key(p: Player) = p.username.lowercase().replace(' ', '_')

    /** [p]'s quest stages (by quest index), varps and attributes put back as [stages], [varps] and [attributes] give them. */
    fun putBack(p: Player, stages: Map<Int, Int>, varps: Map<Int, Int>, attributes: Map<String, Any?>) {
        val repo = p.questRepository
        for (q in QuestRepository.getQuests().values) repo.setStageNonmonotonic(q, stages[q.index] ?: 0)
        varps.forEach { (id, v) -> setVarp(p, id, v, true) }
        attributes.forEach { (k, v) -> if (v == null) p.removeAttribute(k) else p.setAttribute(k, v) }
        repo.syncPoints()
        repo.syncronizeTab(p) // each quest's varps too
    }

    /** Times runs by the quests' stages (QuestRepository's setters tell it every change). */
    fun install() { QuestRepository.stageListener = QuestRepository.StageListener { p, q, stage -> stageChanged(p, q, stage) } }

    fun source(p: Player, declared: String?): String = when {
        platform.agent.Copilot.session(p.username)?.state == "running" -> "copilot"
        p.session is platform.agent.AgentSession -> (declared ?: if (key(p).startsWith("rl_")) "rl" else "resident").also {
            require(it in AGENT_SOURCES) { "an agent's run is ${AGENT_SOURCES.joinToString(", ")}, not \"$it\"" }
            // an RL policy runs an rl_ character, on a world that takes them (notes.md: as platform.rl.Env drives the arena's on live)
            if (it == "rl") require(rl && key(p).startsWith("rl_")) { "an RL run is an rl_ character's, on a world with world.questing_rl" }
        }
        else -> "player"
    }

    /** The season's sheet once read (tests: [forgetPrices]). */
    private val sheets = ConcurrentHashMap<String, Map<Int, Int>>()
    fun forgetPrices() = sheets.clear()

    /**
     * The guide prices an Open kit is valued at: on Questing the season's frozen sheet (QuestingStore.sheet, which live
     * writes at its start: world.questing_prices), until one exists this world's own; elsewhere this world's own.
     */
    fun prices(): Map<Int, Int> {
        val own = { core.game.ge.PriceIndex.allValues() }
        if (!on || QuestingStore.connect == null) return own()
        val season = QuestingStore.season()
        sheets[season]?.let { return it }
        val sheet = try { QuestingStore.sheet(season) } catch (e: Exception) { emptyMap() }
        return if (sheet.isEmpty()) own() else sheet.also { sheets[season] = it }
    }

    /** RL policies' rl_ characters may run here (world.questing_rl), their rows tagged RL. */
    val rl: Boolean get() = ServerConfigParser.tomlData?.getBoolean("world.questing_rl") == true

    /**
     * Sets [p] up for a run of [quest] in [category] (Kits.STANDARD, or Kits.OPEN with its [worn] and [inventory]), on the
     * game thread; a run already going is abandoned first. Throws IllegalArgumentException for a kit that is refused.
     */
    fun start(p: Player, quest: String, category: String, worn: List<*>?, inventory: List<*>?, declared: String?): Run {
        check(on) { "quest runs are on the Questing world only" }
        val q = Kits.quest(quest)
        val kit = when (category.lowercase()) {
            Kits.STANDARD -> Kits.standard(q)
            Kits.OPEN -> Kits.open(q, worn, inventory)
            else -> throw IllegalArgumentException("category is ${Kits.STANDARD} or ${Kits.OPEN}")
        }
        val source = source(p, declared)
        runs[key(p)]?.let { end(p, it) }
        val repo = p.questRepository
        val stagesBefore = HashMap(repo.questList)
        // the quest's own varp holds what an earlier attempt did (a bridge mended, a lamp lit) beside its stage: a run starts it clear
        val questVarp = QuestRepository.getQuests().getValue(q).getConfig(p, 0)[0]
        val varpsBefore = (kit.varps.keys + questVarp).associateWith { getVarp(p, it) }
        val attributesBefore = kit.attributes.keys.associateWith { p.getAttribute<Any?>(it, null) }
        val guide = QuestHelper.guide(QuestHelper.slug(q), p.username)
        @Suppress("UNCHECKED_CAST")
        val steps = (guide?.get("steps") as? List<Map<String, Any?>>)?.takeIf { it.isNotEmpty() }
        val run = Run(key(p), kit, source, GameWorld.ticks, steps, guide?.let { "%08x".format(it.toJSONString().hashCode()) },
            stagesBefore, varpsBefore, attributesBefore)
        p.interfaceManager.close()
        // what the runner dropped before the setup is no help to the run
        GroundItemManager.getItems().filter { it.dropper === p }.forEach { GroundItemManager.destroy(it) }
        // the character as the setup leaves it for everyone: every skill at 1 (Hitpoints 10) but the kit's, no quest done
        // but the kit's, the kit's items only, at the start tile
        for (each in QuestRepository.getQuests().values) repo.setStageNonmonotonic(each, 0)
        setVarp(p, questVarp, 0, true)
        fun list(items: List<core.game.node.item.Item>) = items.map { mapOf("id" to it.id, "count" to it.amount) }
        val stats = Skills.SKILL_NAME.associateWith { if (it == "Hitpoints") 10 else 1 } + kit.stats
        kitting = p
        try {
            Fixtures.setup(p, mapOf("stats" to stats, "inventory" to emptyList<Any>(), "bank" to emptyList<Any>(), "quests" to kit.runQuests,
                "varps" to kit.varps.mapKeys { it.key.toString() }, "attributes" to kit.attributes, "equipment" to list(kit.worn), "pet" to "none"), kit = true)
            val unworn = Fixtures.unworn(p, list(kit.worn))
            if (unworn.isNotEmpty()) throw IllegalArgumentException(unworn.joinToString("; "))
            Fixtures.setup(p, mapOf("inventory" to list(kit.inventory), "bank" to list(kit.bank), "runEnergy" to 100,
                "prayerPoints" to p.skills.getStaticLevel(Skills.PRAYER), "x" to kit.at.x, "y" to kit.at.y, "z" to kit.at.z), kit = true)
        } catch (e: Exception) {
            run.restore(p)
            throw if (e is platform.agent.ToolError) IllegalArgumentException(e.message) else e
        } finally { kitting = null }
        runs[key(p)] = run
        sendMessage(p, "You've set yourself up for a quest speedrun: ${q.questName} (${kit.category}). The clock is running.")
        return run
    }

    private fun stageChanged(p: Player, quest: Quest, stage: Int) {
        val run = runs[key(p)] ?: return
        if (quest.quest != run.kit.quest || run.endTick >= 0 || kitting === p) return
        val t = GameWorld.ticks - run.startTick
        if (run.steps == null) run.split("stage-$stage", t)
        if (stage >= 100) {
            run.step?.let { run.split(it, t) } // the guide's last step is passed as the quest completes
            run.endTick = GameWorld.ticks
        }
    }

    /** Each tick: a finished run is recorded and its quest state put back; a run's guide step is followed for its splits. */
    fun tick() {
        for ((name, run) in runs) {
            val p = Repository.getPlayerByName(name) ?: continue
            if (!run.multi && multi(p)) { run.multi = true; sendMessage(p, "Another of your accounts is on this world: this run is listed, not ranked in Standard.") }
            if (run.endTick >= 0) { end(p, run); continue }
            val steps = run.steps ?: continue
            val i = QuestHelper.current(p, steps, p.questRepository.getStage(run.kit.quest)).first
            val id = steps.getOrNull(i)?.get("id")?.toString()
            if (id != run.step) { run.step?.let { run.split(it, run.ticks()) }; run.step = id }
        }
    }

    /**
     * Another account of [p]'s on this world now: one with the same owner (an alt and its owner, or two alts of one
     * owner: platform.live.Academy.owner), or a person's from the same address (agents all come from the host, so only
     * their owner counts).
     */
    fun multi(p: Player): Boolean {
        fun owner(x: Player) = (if (x.session is platform.agent.AgentSession) platform.live.Academy.owner(x.username.lowercase()) else null) ?: key(x)
        val mine = owner(p)
        val address = p.details.ipAddress?.takeIf { it.isNotEmpty() && p.session !is platform.agent.AgentSession }
        return Repository.players.any { o ->
            o != null && o !== p && o.isActive && !o.isArtificial &&
                (owner(o) == mine || (address != null && o.session !is platform.agent.AgentSession && o.details.ipAddress == address))
        }
    }

    /** Ends [run]: recorded when the quest is done, else abandoned; either way the quest state goes back. */
    fun end(p: Player, run: Run) {
        if (!runs.remove(run.account, run)) return
        lastRun[run.account] = run.id
        run.restore(p)
        QuestingRules.endRun(p) // its dropped items deleted, its spawns fresh
        if (run.endTick < 0) { sendMessage(p, "Your ${run.kit.quest.questName} speedrun was abandoned."); return }
        last[run.account] = QuestingStore.record(run.record())
        // once the record is written: the quest tab's list and points, and quest select on the quest just run (a client's)
        core.api.runTask(p, 3) {
            QuestingWindow.questTab(p)
            if (p.session !is platform.agent.AgentSession && runs[key(p)] == null) {
                QuestingWindow.state(p).quest = run.kit.quest.questName
                QuestingWindow.open(p, QuestingWindow.SELECT)
            }
        }
        val ms = run.ticks() * core.ServerConstants.TICK_MS
        sendMessage(p, "Speedrun complete: ${run.kit.quest.questName} in ${run.ticks()} ticks (${ms / 60000}:${"%02d".format(ms / 1000 % 60)}).")
    }

    /**
     * Abandon (OSRS's Abandon Speedrun): [p]'s run ends unrecorded ([end]: its quest state and what the kit set
     * put back, its dropped items deleted), and the character is back between runs: the kit's items gone (worn,
     * carried, banked), in Lumbridge. False with no run going.
     */
    fun abandon(p: Player): Boolean {
        val run = runs[key(p)] ?: return false
        end(p, run)
        p.inventory.clear(); p.equipment.clear(); p.bank.clear()
        p.appearance.sync()
        p.properties.teleportLocation = core.ServerConstants.HOME_LOCATION
        return true
    }

    /** Reset (OSRS's Abandon Speedrun's other choice): [p]'s run set up again from the start, the same quest and kit. */
    fun reset(p: Player): Run {
        val run = runs[key(p)] ?: throw IllegalArgumentException("No speedrun is going.")
        val kit = run.kit.json()
        return start(p, run.kit.quest.questName, run.kit.category, kit["worn"] as List<*>, kit["inventory"] as List<*>, null)
    }

    /** Off the step's path: farther than this from its target (or its route's next leg), or on another plane. */
    const val OFF_PATH = 32

    /**
     * What a bug report filed on this world carries (platform.live.BugReports): during a run its id, quest, category,
     * kit, elapsed ticks, guide version, build, the quest stage and the guide step the player is on (its number, text,
     * and the split it ends), whether the player is off that step's path, and whether the last step passed still meets
     * its `expect`; between runs, the last run's id. Null off the Questing world.
     */
    fun report(p: Player): Map<String, Any?>? {
        if (!on) return null
        val build = java.io.File(core.ServerConstants.DATA_PATH, "academy/build.txt").takeIf { it.exists() }?.readText()?.trim()
        val run = runs[key(p)] ?: return linkedMapOf("world" to GameWorld.settings?.worldId, "lastRun" to lastRun[key(p)], "build" to build)
        val stage = p.questRepository.getStage(run.kit.quest)
        val out = linkedMapOf<String, Any?>("run" to run.id, "quest" to run.kit.quest.questName, "category" to run.category(), "source" to run.source,
            "kit" to run.kit.json(), "ticks" to run.ticks(), "split" to run.splits.lastOrNull()?.let { mapOf("id" to it.id, "ticks" to it.ticks) },
            "splits" to run.splits.size, "guide" to run.guide, "build" to build, "stage" to stage, "start" to start(run.kit))
        val steps = run.steps ?: return out
        val i = QuestHelper.current(p, steps, stage).first
        val step = steps.getOrNull(i)
        if (step != null) out["step"] = linkedMapOf("n" to i + 1, "of" to steps.size, "id" to step["id"], "text" to step["text"], "split" to step["id"])
        @Suppress("UNCHECKED_CAST")
        val target = (step?.get("target") as? Map<String, Any?>)
        val tx = (target?.get("x") as? Number)?.toInt(); val ty = (target?.get("y") as? Number)?.toInt(); val tz = (target?.get("z") as? Number)?.toInt() ?: 0
        if (tx != null && ty != null) {
            val far = maxOf(Math.abs(p.location.x - tx), Math.abs(p.location.y - ty))
            if (tz != p.location.z || far > OFF_PATH) out["off"] = "off the step's path: $far tiles from ${target["name"] ?: "its target"} at $tx,$ty,$tz"
        }
        val passed = run.splits.lastOrNull()?.let { s -> steps.firstOrNull { it["id"] == s.id } }
        @Suppress("UNCHECKED_CAST")
        (passed?.get("expect") as? Map<String, Any?>)?.let { expect ->
            if (!QuestHelper.holds(p, expect, stage)) out["expect"] = "step ${passed["id"]}'s expect does not hold: ${org.json.simple.JSONValue.toJSONString(expect)}"
        }
        return out
    }

    /** [kit]'s start in the agent layer's setup form (what Questing.start applies), for `just bug-stage`. */
    fun start(kit: Kit): Map<String, Any?> {
        fun list(items: List<core.game.node.item.Item>) = items.map { mapOf("id" to it.id, "count" to it.amount) }
        return linkedMapOf("stats" to Skills.SKILL_NAME.associateWith { if (it == "Hitpoints") 10 else 1 } + kit.stats, "quests" to kit.runQuests,
            "varps" to kit.varps.mapKeys { it.key.toString() }, "attributes" to kit.attributes, "worn" to list(kit.worn), "inventory" to list(kit.inventory),
            "bank" to list(kit.bank), "runEnergy" to 100, "x" to kit.at.x, "y" to kit.at.y, "z" to kit.at.z)
    }

    /** The attribute a logged-out run waits in for the logout's save ([QuestingSave]); its clock stopped at the logout. */
    const val PAUSED = "questing:paused"

    /** A logout pauses the run: it leaves the world's runs, its clock stopped, and the save that follows keeps it. */
    fun logout(p: Player) {
        val run = runs[key(p)] ?: return
        if (!runs.remove(run.account, run)) return
        p.setAttribute(PAUSED, run.save())
    }

    /**
     * [p]'s run from their save, going on: its clock picks up at the ticks it had when it was saved. One that can no
     * longer be set up (its quest or kit gone) ends as abandoned, its quest state put back.
     */
    fun resume(p: Player, o: JSONObject) {
        fun ints(k: String) = (o[k] as? Map<*, *>).orEmpty().map { (a, b) -> a.toString().toInt() to (b as Number).toInt() }.toMap()
        val stages = ints("stagesBefore"); val varps = ints("varpsBefore")
        // a whole number comes back a Long: the content reads attributes as Ints (as Fixtures sets them)
        val attributes = (o["attributesBefore"] as? Map<*, *>).orEmpty().map { (k, v) -> k.toString() to (if (v is Long && v in Int.MIN_VALUE..Int.MAX_VALUE) v.toInt() else v) }.toMap()
        val quest = o["quest"].toString()
        val kit = try {
            val q = Kits.quest(quest)
            if (o["category"] == Kits.OPEN) Kits.open(q, o["worn"] as? List<*>, o["inventory"] as? List<*>) else Kits.standard(q)
        } catch (e: IllegalArgumentException) {
            putBack(p, stages, varps, attributes)
            sendMessage(p, "Your $quest speedrun was abandoned: ${e.message}")
            return
        }
        val ticks = (o["ticks"] as Number).toInt()
        @Suppress("UNCHECKED_CAST")
        val steps = (QuestHelper.guide(QuestHelper.slug(kit.quest), p.username)?.get("steps") as? List<Map<String, Any?>>)?.takeIf { it.isNotEmpty() }
        val run = Run(key(p), kit, o["source"].toString(), GameWorld.ticks - ticks, steps, o["guide"] as? String, stages, varps, attributes, o["id"].toString())
        (o["splits"] as? List<*>).orEmpty().forEach { s -> s as Map<*, *>; run.split(s["id"].toString(), (s["ticks"] as Number).toInt()) }
        run.step = o["step"] as? String
        run.multi = o["multi"] == true
        if (o["finished"] == true) run.endTick = GameWorld.ticks // recorded on the next tick
        runs[key(p)] = run
        if (run.endTick < 0) sendMessage(p, "Your ${kit.quest.questName} speedrun goes on from ${ticks} ticks. The clock is running.")
    }
}

/** A run in progress goes with the character's save, and goes on at its next login ([Questing.resume]). */
class QuestingSave : PersistPlayer {
    override fun savePlayer(player: Player, save: JSONObject) {
        val run = Questing.runs[Questing.key(player)]?.save() ?: player.getAttribute<JSONObject?>(Questing.PAUSED, null) ?: return
        save["questingRun"] = run
    }

    override fun parsePlayer(player: Player, data: JSONObject) {
        val run = data["questingRun"] as? JSONObject ?: return
        if (Questing.on && !player.isArtificial) Questing.resume(player, run)
    }
}

@core.api.LiveStartup // academy: the account database's ledger
class QuestingStartup : StartupListener {
    override fun startup() {
        // every world of an account database reads its ledger: the main world's shop and Diango's crossing too
        (Auth.storageProvider as? SQLStorageProvider)?.let { sql -> QuestingStore.connect = sql::getConnection }
        // the live world freezes this season's price sheet for Open's brackets, once (notes.md, the season price sheet)
        if (ServerConfigParser.tomlData?.getBoolean("world.questing_prices") == true && QuestingStore.connect != null) Thread({
            try {
                // the GE's database opens later in startup than this thread: wait for it
                var waited = 0
                while (!core.game.ge.GEDB.ready() && waited++ < 300) Thread.sleep(1_000)
                if (QuestingStore.freeze(QuestingStore.season(), core.game.ge.PriceIndex.allValues())) core.api.log(Questing::class.java, core.tools.Log.INFO, "froze the Questing price sheet for ${QuestingStore.season()}") }
            catch (e: Exception) { core.api.log(Questing::class.java, core.tools.Log.WARN, "the Questing price sheet was not frozen: $e") }
        }, "questing-prices").apply { isDaemon = true }.start()
        if (!Questing.on) return
        // every quest's guide read once, off the game thread: the kits derive and outfit from them (Kits.warm)
        Thread({ try { Kits.warm() } catch (e: Exception) { core.api.log(Questing::class.java, core.tools.Log.WARN, "the quest guides were not read: $e") } },
            "questing-guides").apply { isDaemon = true }.start()
        Questing.install()
        QuestingStore.routes()
    }
}

class QuestingTicks : TickListener {
    override fun tick() { if (Questing.runs.isNotEmpty()) Questing.tick() }
}


class QuestingLogout : LogoutListener {
    override fun logout(player: Player) { if (Questing.runs.isNotEmpty()) Questing.logout(player) }
}
