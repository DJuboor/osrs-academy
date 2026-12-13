package core.rl

import content.minigame.duel.ChallengeOptionPlugin
import content.minigame.duel.DuelArea
import content.minigame.duel.DuelSession
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.system.config.ServerConfigParser
import core.game.world.repository.Repository
import core.net.packet.`in`.Packet
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.agent.Agent
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.Duel
import platform.rl.DuelMacro
import platform.rl.Episodes
import platform.rl.Lockstep
import platform.rl.People
import java.io.File
import java.util.zip.GZIPInputStream

/**
 * A person's own side of a duel against a champion is written tick by tick in the macro space (People): the
 * observation from their seat, the masks and the heads their clicks amount to; and a recorded side replays to the same
 * fight when its heads are played back from the same start.
 */
@Suppress("UNCHECKED_CAST")
class PeopleTest {
    companion object {
        init {
            ReplayTest // its setup: accounts in memory, the agent layer's tick, the consumable listener
            content.item.PunctureSpecialHandler().newInstance(null)
            content.item.JudgementSpecialHandler().newInstance(null); content.item.SliceAndDiceSpecialHandler().newInstance(null)
            content.item.QuickSmashSpecialHandler().newInstance(null)
            core.game.global.action.EquipHandler().defineListeners()
            content.item.ItemQuestRequirementListener().defineListeners()
            content.skill.magic.IceSpells().newInstance(null); content.skill.magic.BloodSpells().newInstance(null)
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.Frozen())
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.FrozenImmunity())
        }
        @AfterAll @JvmStatic fun restore() { ReplayTest.restore(); People.dir = File("data/logs/people"); People.keep = 2000 }
        private const val CHAMP = "rl_champ"
        private const val A = "rlpeoplea"
        private const val B = "rlpeopleb"
        private var arenaUp = false
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun p(n: String): Player = Agents.get(n)!!.player!!
    private val stub by lazy { Agent("rlpeoplestub") } // sends a person's clicks as their client would
    private fun world(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep(block)
    }
    private fun dir(name: String) = File("target/people-$name").also { it.deleteRecursively(); People.dir = it }

    /** A recorded duel's lines: the header, the rows, the end. */
    private fun read(f: File): Triple<Map<String, Any?>, List<Map<String, Any?>>, Map<String, Any?>> {
        val lines = GZIPInputStream(f.inputStream()).bufferedReader().readLines().map { JSONValue.parse(it) as Map<String, Any?> }
        return Triple(lines.first(), lines.drop(1).dropLast(1), lines.last())
    }
    private fun files(d: File, who: String) = File(d, who).listFiles { f -> f.name.endsWith(".jsonl.gz") }.orEmpty().sortedBy { it.name }
    private fun acts(row: Map<String, Any?>) = (row["act"] as List<Number>).map { it.toInt() }
    private fun head(row: Map<String, Any?>, h: String) = acts(row)[DuelMacro.HEADS.keys.indexOf(h)]

    // ---- a person against the champion ----

    private fun champStep() = tool("env_step", "player" to CHAMP, "act" to Duel.HEADS.keys.map { 0 }, "ticks" to 1)
    /** A tick: the champion's step while its fight lasts, the world's alone after. */
    private fun tick() { if (platform.rl.Env.episode(CHAMP)?.done == false) champStep() else Lockstep.step(1) }
    private fun stepUntil(max: Int = 60, done: () -> Boolean) { var n = 0; while (!done() && n++ < max) tick() }

    @Test fun aPersonsDuelInTheChampionsKitIsWrittenTickByTick() = world {
        if (!arenaUp) { core.game.world.map.zone.ZoneBuilder.configure(content.minigame.duel.DuelArenaActivity()); arenaUp = true }
        val d = dir("champion")
        File(d, "older").mkdirs(); File(d, "older/1-old.jsonl.gz").writeText("") // an older duel's file, past the cap below
        People.keep = 1
        tool("env_reset", "player" to CHAMP, "task" to "duel_tribrid", "world" to false, "champion" to true, "label" to "duel-tribrid-3/u100", "ladder" to "duel-tribrid-3:u100")
        val champ = p(CHAMP)
        val q = TestUtils.getMockPlayer("rlp5person").also { it.session.lastPing = Long.MAX_VALUE; it.setAttribute("tutorial:complete", true); it.location = champ.location.transform(1, 0, 0) }
        ChallengeOptionPlugin().handle(q, champ, "challenge")
        q.dialogueInterpreter.actions.removeLast().handle(q, 2) // its kit
        assertTrue(People.recording(q), "recorded from the duel's start")
        stepUntil(30) { q.zoneMonitor.zones.any { it.zone is DuelArea } && q.getExtension<DuelSession>(DuelSession::class.java)?.fightState == 1 }
        stepUntil(10) { false } // the countdown
        // a shark at half hitpoints with protect from melee put on, then the whip, then a walk away, then the kill
        Lockstep.onGame { q.skills.lifepoints = 45; Duel.click(stub, q, listOf(Items.SHARK_385), "Eat"); q.prayer.toggle(PrayerType.PROTECT_FROM_MELEE) }.get()
        tick()
        Lockstep.onGame { Duel.click(stub, q, listOf(Items.ABYSSAL_WHIP_4151), "Wield") }.get()
        tick()
        Lockstep.onGame { stub.send(Packet.WorldspaceWalk(q, champ.location.x + 4, champ.location.y, false)) }.get()
        tick(); tick()
        Lockstep.onGame { champ.skills.lifepoints = 1; q.attack(champ) }.get()
        stepUntil { !People.recording(q) }
        stepUntil(10) { false }
        People.flush()
        val f = files(d, "rlp5person").single()
        val (h, rows, end) = read(f)
        assertFalse(File(d, "older/1-old.jsonl.gz").exists(), "only the newest duel's file is kept")
        assertEquals(listOf("rlp5person", "rl_champ", "duel_tribrid", "tribrid", "duel_macro", "duel-tribrid-3/u100", "duel-tribrid-3:u100"),
            listOf("person", "opponent", "task", "build", "space", "plays", "ladder").map { h[it] })
        val sizes = (h["obs"] as List<List<Any?>>).associate { it[0] as String to (it[1] as Number).toInt() }
        assertEquals(DuelMacro.sizes.first - Duel.PRIVILEGED.n, sizes.values.sum(), "the macro space's observation")
        assertEquals(DuelMacro.HEADS.keys.toList(), (h["heads"] as List<List<Any?>>).map { it[0] })
        assertTrue(rows.size > 10, "a row a tick: ${rows.size}")
        for (r in rows) {
            assertEquals(sizes, (r["obs"] as Map<String, List<*>>).mapValues { it.value.size })
            assertEquals(DuelMacro.HEADS, (r["mask"] as Map<String, List<*>>).mapValues { it.value.size })
            assertEquals(DuelMacro.HEADS.size, acts(r).size)
        }
        val ate = rows.single { head(it, "food") == 1 }
        assertEquals(3, head(ate, "prayer"), "protect from melee from that tick on: ${ate["seen"]}")
        assertTrue(rows.dropWhile { it !== ate }.all { head(it, "prayer") == 3 })
        val whip = rows.first { "wielded ${Items.ABYSSAL_WHIP_4151}" in it["seen"].toString() }
        assertEquals(listOf(3, 1), listOf(head(whip, "attack"), head(whip, "melee")), "the whip: a melee attack")
        assertTrue(rows.any { head(it, "move") != 0 }, "the walk: ${rows.map { it["seen"] }}")
        assertEquals("win", end["result"]); assertEquals(rows.size, (end["rows"] as Number).toInt())
        Repository.removePlayer(q)
        tool("env_logout", "players" to listOf(CHAMP))
        repeat(40) { if (Repository.getPlayerByName(CHAMP) != null) Lockstep.step(1) }
    }

    @Test fun aBenchBotsDuelAgainstTheChampionIsNeverRecorded() = world {
        if (!arenaUp) { core.game.world.map.zone.ZoneBuilder.configure(content.minigame.duel.DuelArenaActivity()); arenaUp = true }
        val d = dir("bench")
        // Given a character that plays a Bench bot (a model's code) challenging the champion in its kit
        platform.live.Ladder.benchCharacters.add("rlp5bench")
        try {
            tool("env_reset", "player" to CHAMP, "task" to "duel_tribrid", "world" to false, "champion" to true, "label" to "duel-tribrid-3/u100", "ladder" to "duel-tribrid-3:u100")
            val champ = p(CHAMP)
            val q = TestUtils.getMockPlayer("rlp5bench").also { it.session.lastPing = Long.MAX_VALUE; it.setAttribute("tutorial:complete", true); it.location = champ.location.transform(1, 0, 0) }
            ChallengeOptionPlugin().handle(q, champ, "challenge")
            q.dialogueInterpreter.actions.removeLast().handle(q, 2) // its kit
            stepUntil(30) { q.getExtension<DuelSession>(DuelSession::class.java)?.fightState == 1 }
            stepUntil(5) { false }
            // Then its side is never recorded: no row of it reaches cloning or the human-play term (rs_rl.clone, rs_rl.duel --humans)
            assertTrue(q.getExtension<DuelSession>(DuelSession::class.java) != null, "the duel is on")
            assertFalse(People.recording(q))
            People.flush()
            assertTrue(files(d, "rlp5bench").isEmpty())
            Repository.removePlayer(q)
            tool("env_logout", "players" to listOf(CHAMP))
            repeat(40) { if (Repository.getPlayerByName(CHAMP) != null) Lockstep.step(1) }
        } finally { platform.live.Ladder.benchCharacters.remove("rlp5bench") }
    }

    // ---- replay ----

    private val space: Map<String, Any?> by lazy { (tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)["duel_macro"]!! }
    private fun cols(r: Map<String, Any?>, entry: String): Map<String, Double> {
        val c = (space["observation"] as List<Map<String, Any?>>).first { it["name"] == entry }
        val v = (r["obs"] as Map<String, List<Double>>)[entry]!!
        return (c["columns"] as List<String>).withIndex().associate { (i, n) -> n to v[i] }
    }

    /** A fighter on the masks (DuelMacroTest's, with a brew, moves and specials): what a scripted person plays. */
    private fun plan(r: Map<String, Any?>, t: Int): List<Int> {
        val s = cols(r, "self"); val o = cols(r, "opponent"); val m = r["mask"] as Map<String, List<Int>>
        fun ok(h: String, k: Int) = m[h]!![k] == 1
        val a = HashMap<String, Int>()
        val theirs = listOf("weapon_melee", "weapon_ranged", "weapon_magic").withIndex().maxByOrNull { o[it.value]!! }!!.index
        a["prayer"] = listOf(listOf(3, 2, 1)[theirs], 1, 2, 3, 4).firstOrNull { ok("prayer", it) } ?: 0
        if (s["hitpoints"]!! < 0.5 * s["max_hitpoints"]!! && ok("food", 1)) a["food"] = 1
        if (s["hitpoints"]!! < 0.34 * s["max_hitpoints"]!! && ok("karambwan", 1)) a["karambwan"] = 1
        if (s["hitpoints"]!! < 0.6 * s["max_hitpoints"]!! && ok("potion", 1)) a["potion"] = 1
        val styles = listOf(Triple(1, "mage", "protect_magic"), Triple(2, "", "protect_missiles"), Triple(3, "melee", "protect_melee"))
        for ((attack, head, avoid) in styles.drop(t / 9 % 3) + styles.take(t / 9 % 3))
            if (o[avoid] == 0.0 && ok("attack", attack) && (head.isEmpty() || ok(head, 1))) {
                a["attack"] = attack
                if (head.isNotEmpty()) a[head] = if (head == "melee" && t % 5 == 0) (2..4).firstOrNull { ok("melee", it) } ?: 1 else if (head == "mage" && t % 4 == 0 && ok("mage", 2)) 2 else 1
                break
            }
        val move = (t / 3) % 4 + 1
        if (t % 6 == 3 && ok("move", move)) { a["move"] = move; if (move == 3) a["farcast"] = (2..6).firstOrNull { ok("farcast", it) } ?: 0; if (a["farcast"] == 0) a.remove("move") }
        return DuelMacro.HEADS.keys.map { a[it] ?: 0 }
    }

    /** B's acts as its plan chose them in the last fight it played by plan (to set beside the heads read from it). */
    private val planned = ArrayList<List<Int>>()

    /** Both sides as a string: where, hitpoints, prayer, what each carries and wears, prayers on, special, attacking. */
    private fun state(): String = Lockstep.onGame { listOf(p(A), p(B)).joinToString(" # ") { x ->
        listOf(x.location, x.skills.lifepoints, x.skills.prayerPoints, x.inventory.toArray().joinToString { it?.let { i -> "${i.id}x${i.amount}" } ?: "-" },
            x.equipment.toArray().joinToString { it?.id?.toString() ?: "-" }, PrayerType.values().filter { x.prayer.get(it) }, x.settings.specialEnergy,
            x.settings.isSpecialToggled, x.properties.combatPulse.isAttacking, Duel.log(x).size).joinToString("|") } }.get()

    /** One fight from [seed]: A and B by [plan], or A by [acts] and B by the heads [recorded] gives (read once the reset
     *  has ended the last fight's recording); B's side recorded. (A's acts, each step's state, B's env results.) */
    private fun fight(seed: Long, acts: List<List<Int>>? = null, recorded: (() -> List<List<Int>>)? = null): Triple<List<List<Int>>, List<String>, List<Map<String, Any?>>> {
        // the pair's own rolls: its fight plays out alike whatever else the world spawns or draws (Rolls)
        var r = tool("env_reset", "players" to listOf(A, B), "task" to "duel_macro", "seed" to seed, "rolls" to seed)["agents"] as List<Map<String, Any?>>
        val heads = recorded?.invoke()
        if (heads == null) planned.clear()
        Lockstep.onGame { People.start(p(B), p(A), Duel.NH, Episodes.task("duel_macro")) }.get()
        val played = ArrayList<List<Int>>(); val states = ArrayList<String>(); val seen = arrayListOf(r[1])
        for (t in 0 until (acts?.size ?: 400)) {
            if (r[0]["terminated"] == true || r[0]["truncated"] == true) break
            val a = acts?.get(t) ?: plan(r[0], t); val b = heads?.get(t) ?: plan(r[1], t)
            played.add(a); if (heads == null) planned.add(b)
            r = tool("env_step", "players" to listOf(A, B), "acts" to listOf(a, b), "ticks" to 1)["agents"] as List<Map<String, Any?>>
            states.add(state()); seen.add(r[1])
        }
        return Triple(played, states, seen)
    }

    @Test fun aRecordedPersonSideReplaysToTheSameFight() = world {
        val d = dir("replay")
        tool("env_reset", "players" to listOf(A, B), "task" to "duel_macro", "seed" to 21L) // the pair online, as for the second run
        val (acts, first, envRows) = fight(21L)
        var rows: List<Map<String, Any?>> = emptyList(); var end: Map<String, Any?> = emptyMap()
        // (a fight the step cap cut runs on in the recording until the reset logs B out: its rows past the cap are dropped)
        val recorded = { People.flush(); read(files(d, B).first()).let { (_, rs, e) -> rows = rs.take(acts.size); end = e }; rows.map { acts(it) } }
        // the person's heads played back from the same start, the champion's acts as they were
        val (_, second, _) = fight(21L, acts, recorded)
        val heads = rows.map { acts(it) }
        val out = StringBuilder("first fight: ${acts.size} steps, ${rows.size} rows, ${end["result"]}\n")
        // the recorded observation is the policy's own from B's seat, row by row (the env's after the same tick)
        var same = 0; var cells = 0; var cellsSame = 0
        for ((k, row) in rows.withIndex()) {
            val mine = row["obs"] as Map<String, List<Number>>; val env = envRows[k]["obs"] as Map<String, List<Double>>
            val diff = mine.flatMap { (e, v) -> v.indices.filter { i -> Math.abs(v[i].toDouble() - env[e]!![i].toFloat()) > 1e-6 }.map { i -> "$e[$i]" } }
            cells += mine.values.sumOf { it.size }; cellsSame += mine.values.sumOf { it.size } - diff.size
            if (diff.isEmpty()) same++ else if (out.length < 20_000) out.append("row $k obs differs at $diff\n")
        }
        out.append("observation as the env's: $same of ${rows.size} rows, $cellsSame of $cells numbers\n")
        out.append("heads: ${DuelMacro.HEADS.keys.mapIndexed { i, h -> "$h ${heads.count { it[i] != 0 }}" }}\n")
        val at = first.indices.firstOrNull { first[it] != second.getOrNull(it) }
        for (k in 0 until minOf(planned.size, heads.size)) if (planned[k] != heads[k] && out.length < 40_000)
            out.append("step $k planned ${planned[k]} read ${heads[k]} (${rows[k]["seen"]})\n")
        if (at != null) out.append("PART at step $at (act ${heads[at]}, seen ${rows[at]["seen"]}; before: ${rows.getOrNull(at - 1)?.get("seen")})\n  ${first[at]}\n  ${second.getOrNull(at)}\n")
        File("target/people.txt").writeText(out.toString())
        assertEquals(acts.size, rows.size, "a row a step")
        for (h in listOf("attack", "food", "potion", "move", "prayer")) assertTrue(heads.any { it[DuelMacro.HEADS.keys.indexOf(h)] != 0 }, "$h read from the fight")
        assertEquals(first.size, second.size)
        assertTrue(at == null, "every step's state, played and replayed (target/people.txt has where they part)")
        assertTrue(cellsSame >= cells * 99 / 100, "the observation is the env's in nearly every number: $cellsSame of $cells")
        tool("env_logout", "players" to listOf(A, B))
        repeat(40) { if (Repository.getPlayerByName(B) != null) Lockstep.step(1) }
    }
}
