package core.rl

import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import platform.agent.Agents
import platform.agent.Tools
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

import platform.rl.Env
import platform.rl.Episodes
import platform.rl.Lockstep
import platform.rl.Space
/**
 * In a lockstep world, an episode reset in place from a seed and driven by one action list ends in
 * the same state every time, on three tasks (a skilling loop, a fight, a quest's first steps); another seed ends
 * elsewhere. The second run of each pair starts from a world the first one changed, so it checks the reset too.
 */
@Suppress("UNCHECKED_CAST")
class ReplayTest {
    companion object {
        private var settings: List<Boolean> = emptyList()
        private var limit = 0
        init {
            LockstepTest // its setup: the harness world, the agent layer's tick, the consumable and bone listeners
            // accounts in memory, made at first login, with no rights (an agent may not play a staff account)
            settings = listOf(core.ServerConstants.USE_AUTH, core.ServerConstants.PERSIST_ACCOUNTS, core.ServerConstants.NOAUTH_DEFAULT_ADMIN, core.ServerConstants.DAILY_RESTART)
            limit = core.ServerConstants.DAILY_ACCOUNT_LIMIT
            core.ServerConstants.USE_AUTH = false; core.ServerConstants.PERSIST_ACCOUNTS = false; core.ServerConstants.NOAUTH_DEFAULT_ADMIN = false
            core.ServerConstants.DAILY_ACCOUNT_LIMIT = 1000 // every character here comes from one address
            core.ServerConstants.DAILY_RESTART = false // the test world's config restarts at midnight, which would end this JVM
            core.auth.Auth.configure()
            content.skill.woodcutting.WoodcuttingListener().defineListeners()
            content.quest.cooksassistant.LumbridgeCookDialogue().init()
            content.npc.NPCTalkListener().defineListeners()
        }
        internal val conf = ServerConfigParser.tomlData
        // the settings this class changes go back for the classes after it (the regions an episode slept: WorldReset)
        @AfterAll @JvmStatic fun restore() {
            ServerConfigParser.tomlData = conf
            core.ServerConstants.USE_AUTH = settings[0]; core.ServerConstants.PERSIST_ACCOUNTS = settings[1]
            core.ServerConstants.NOAUTH_DEFAULT_ADMIN = settings[2]; core.ServerConstants.DAILY_RESTART = settings[3]
            core.ServerConstants.DAILY_ACCOUNT_LIMIT = limit
            core.auth.Auth.configure()
        }
        private val out = StringBuilder()
        /** Each step's state of the episode running, for finding where two runs part. */
        internal val trace = ArrayList<String>()
    }

    internal fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>

    /** One step of the environment: the click and [ticks] ticks. */
    private fun act(player: String, verb: String, ticks: Int = 4, vararg heads: Pair<String, Int>): Map<String, Any?> {
        val v = Space.HEADS.keys.map { h -> if (h == "verb") Space.VERBS.indexOf(verb) else heads.toMap()[h] ?: 0 }
        return tool("env_step", "player" to player, "act" to v, "ticks" to ticks)
    }

    /** A scripted policy reading the tables the observation lists; its actions are recorded so a replay can play them back. */
    private fun scripted(player: String, task: String, steps: Int): List<List<Int>> {
        val acts = ArrayList<List<Int>>()
        repeat(steps) {
            val e = Env.episode(player) ?: return acts
            if (e.done) return acts
            val p = Agents.get(player)!!.player!!
            val v = choose(player, task)
            acts.add(v)
            val res = tool("env_step", "player" to player, "act" to v, "ticks" to 2)
            if (task == "cooks_assistant") out.append("  ${Space.VERBS[v[0]]} ${v} -> ${(res["info"] as Map<*, *>)["did"]} chat=${Tools.dialogueBox(p)?.id} at=${p.location} npcs=${Env.episode(player)?.tables?.npcs?.map { it.name }}\n")
            trace.add(Env.state(player))
        }
        return acts
    }

    /** The scripted policy's next action for [player] at [task], from the tables its last observation listed. */
    internal fun choose(player: String, task: String): List<Int> {
        val e = Env.episode(player)!!
        val p = Agents.get(player)!!.player!!
        return Agents.onGame {
                val t = e.tables
                fun opt(o: Array<core.game.interaction.Option?>, name: String) = o.filter { it != null && it.name.isNotEmpty() && it.name != "null" && !it.name.equals("hidden", true) }.indexOfFirst { it!!.name.equals(name, true) }
                fun head(verb: String, vararg h: Pair<String, Int>) = Space.HEADS.keys.map { k -> if (k == "verb") Space.VERBS.indexOf(verb) else h.toMap()[k] ?: 0 }
                val busy = p.walkingQueue.isMoving || p.pulseManager.hasPulseRunning() || p.properties.combatPulse.isAttacking
                val chat = Tools.dialogueBox(p)
                when {
                    chat != null && chat.id in Tools.OPTION_MENUS -> {
                        val texts = (2 until 2 + (chat.id - 224) / 2).map { Agents.get(player)!!.session.texts[chat.id]?.get(it) ?: "" }
                        val want = listOf("What's wrong?", "I'm always happy to help a cook in distress.", "Actually, I know where to find this stuff.")
                        head("dialogue_choose", "option" to texts.indexOfFirst { t -> want.any { t.contains(it, true) } }.coerceAtLeast(0))
                    }
                    chat != null -> head("dialogue_continue")
                    busy -> head("noop")
                    task == "woodcutting" -> t.objects.indexOfFirst { (it.getChild(p) ?: it).name == "Tree" }.takeIf { it >= 0 }
                        ?.let { i -> head("object", "object" to i, "option" to opt((t.objects[i].getChild(p) ?: t.objects[i]).interaction.options, "Chop down")) } ?: head("walk", "dir" to 6)
                    task == "cow" -> t.npcs.indexOfFirst { it.name == "Cow" && !it.inCombat() }.takeIf { it >= 0 }
                        ?.let { i -> head("npc", "npc" to i, "option" to opt(t.npcs[i].getShownNPC(p).interaction.options, "Attack")) } ?: head("noop")
                    else -> t.npcs.indexOfFirst { it.name == "Cook" }.takeIf { it >= 0 }
                        ?.let { i -> head("npc", "npc" to i, "option" to opt(t.npcs[i].getShownNPC(p).interaction.options, "Talk-to")) } ?: head("noop")
                }
            }.get()
    }

    private fun replay(player: String, acts: List<List<Int>>) {
        for (v in acts) { if (Env.episode(player)?.done != false) return; tool("env_step", "player" to player, "act" to v, "ticks" to 2); trace.add(Env.state(player)) }
    }

    internal fun episode(player: String, task: String, seed: Long, acts: List<List<Int>>?, steps: Int): Pair<String, List<List<Int>>> {
        val r = tool("env_reset", "player" to player, "task" to task, "seed" to seed)
        out.append("RESET $task seed=$seed reset_ms=${(r["info"] as Map<*, *>)["reset_ms"]} tick=${r["tick"]}\n")
        trace.clear(); trace.add(Env.state(player))
        val played = acts?.also { replay(player, it) } ?: scripted(player, task, steps)
        return Env.state(player) to played
    }

    @Test fun twoEpisodesFromOneSeedAndOneActionListEndAlikeOnThreeTasks() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep {
            for ((task, steps) in listOf("woodcutting" to 150, "cow" to 100, "cooks_assistant" to 40)) {
                val player = "rlreplay${task.take(4)}"
                val (first, acts) = episode(player, task, 42L, null, steps)
                if (task == "cooks_assistant") Agents.get(player)!!.player!!.questRepository.getStage(content.data.Quests.COOKS_ASSISTANT).let { stage ->
                    out.append("COOK stage after the first episode: $stage\n"); File("target/replay.txt").writeText(out.toString())
                    assertTrue(stage >= 10, "the quest's first steps were taken: stage $stage")
                }
                val firstTrace = ArrayList(trace)
                val (second, _) = episode(player, task, 42L, acts, steps)
                val at = firstTrace.indices.firstOrNull { it >= trace.size || firstTrace[it] != trace[it] }
                if (at != null) {
                    val a = firstTrace[at].split('|', ';').toSet(); val b = trace.getOrNull(at)?.split('|', ';')?.toSet() ?: emptySet()
                    out.append("PART at step $at: only first ${(a - b).take(12)} only second ${(b - a).take(12)}\n")
                }
                val (other, _) = episode(player, task, 4242L, acts, steps)
                out.append("TASK $task actions=${acts.size} first=${Episodes.hash(first)} second=${Episodes.hash(second)} otherSeed=${Episodes.hash(other)}\n")
                if (first != second) out.append("DIFF\n  $first\n  $second\n")
                File("target/replay.txt").writeText(out.toString())
                assertEquals(first, second, "$task: one seed and one action list, two episodes")
                when (task) {
                    "woodcutting" -> { assertTrue(Agents.get(player)!!.player!!.skills.getExperience(core.game.node.entity.skill.Skills.WOODCUTTING) > 0.0, "it chopped"); assertNotEquals(first, other, "another seed: another woodcutting run (the axe's luck)") }
                    "cow" -> assertNotEquals(first, other, "another seed: another fight")
                }
                tool("logout", "player" to player)
                repeat(20) { if (core.game.world.repository.Repository.getPlayerByName(player) != null) Lockstep.step(1) }
            }
            assertTrue(GameWorld.ticks > 0)
        }
    }

    /** A lean world builds no packets for an agent's player (Player.update, and nothing PacketRepository is given for
     *  it); an episode there runs step for step as in a world that draws for it. */
    @Test fun anEpisodeInALeanWorldRunsAsInOneThatDrawsForItsPlayer() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep {
            for ((task, steps) in listOf("woodcutting" to 150, "cow" to 100)) {
                val player = "rllean${task.take(4)}"
                // both in a lean world, the first drawn for
                platform.rl.Lean.forced = true
                val (drawn, acts) = try { platform.rl.Lean.headlessForced = false; episode(player, task, 42L, null, steps) } finally { platform.rl.Lean.headlessForced = null }
                val drawnTrace = ArrayList(trace)
                val (lean, _) = try { episode(player, task, 42L, acts, steps) } finally { platform.rl.Lean.forced = null }
                assertTrue(acts.size > 20, "$task: the scripted policy played")
                drawnTrace.indices.firstOrNull { it >= trace.size || drawnTrace[it] != trace[it] }?.let { at ->
                    val a = drawnTrace[at].split('|', ';').toSet(); val b = trace.getOrNull(at)?.split('|', ';')?.toSet() ?: emptySet()
                    out.append("LEAN PART $task at step $at of ${drawnTrace.size}: only drawn ${(a - b).take(12)} only lean ${(b - a).take(12)}\n")
                    File("target/replay.txt").writeText(out.toString())
                }
                assertEquals(drawnTrace.size, trace.size, "$task: as many steps, drawn and lean")
                assertTrue(drawnTrace == trace, "$task: every step's state, drawn and lean (target/replay.txt has where they part)")
                assertEquals(drawn, lean)
                tool("logout", "player" to player)
                repeat(20) { if (core.game.world.repository.Repository.getPlayerByName(player) != null) Lockstep.step(1) }
            }
        }
    }

    /** In a lean world NPCs beyond the observation's radius and a margin skip their tick (platform.rl.Lean.ticks);
     *  an episode there still replays step for step, the second run after a world the first changed. It does not run as
     *  one where every NPC ticks: the frozen NPCs' draws no longer come between the others' (one generator). */
    @Test fun anEpisodeWithFarNpcsFrozenReplays() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep {
            platform.rl.Lean.forced = true
            try {
                for ((task, steps) in listOf("woodcutting" to 150, "cow" to 100)) {
                    val player = "rlfreeze${task.take(4)}"
                    val (first, acts) = episode(player, task, 42L, null, steps)
                    val firstTrace = ArrayList(trace)
                    val (second, _) = episode(player, task, 42L, acts, steps)
                    val frozen = Lockstep.onGame { core.game.world.repository.Repository.RENDERABLE_NPCS.count { !platform.rl.Lean.ticks(it, core.game.world.update.UpdateSequence.renderablePlayers.toList()) } }.get()
                    firstTrace.indices.firstOrNull { it >= trace.size || firstTrace[it] != trace[it] }?.let { at ->
                        val a = firstTrace[at].split('|', ';').toSet(); val b = trace.getOrNull(at)?.split('|', ';')?.toSet() ?: emptySet()
                        out.append("FROZEN PART $task at step $at of ${firstTrace.size}: only first ${(a - b).take(12)} only second ${(b - a).take(12)}\n")
                        File("target/replay.txt").writeText(out.toString())
                    }
                    assertTrue(acts.size > 20, "$task: the scripted policy played")
                    assertTrue(frozen > 0, "$task: NPCs far from the player stand still")
                    assertTrue(firstTrace == trace, "$task: every step's state, twice (target/replay.txt has where they part)")
                    assertEquals(first, second)
                    tool("logout", "player" to player)
                    repeat(20) { if (core.game.world.repository.Repository.getPlayerByName(player) != null) Lockstep.step(1) }
                }
            } finally { platform.rl.Lean.forced = null }
        }
    }

    /** Four agents in one lean world (two at woodcutting to level 2, two at the cow), stepped together by env_step's batched form
     *  from one env_reset of the set, each started over in place as its episode ends: the whole set replays
     *  step for step from one seed and one list of everyone's actions; another seed ends elsewhere. */
    @Test fun aSharedWorldsAgentsReplayStepForStep() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(conf).read("[world]\nfixtures = true")
        val players = listOf("rlsetwood0", "rlsetwood1", "rlsetcow0", "rlsetcow1")
        val tasks = listOf("woodcutting", "woodcutting", "cow", "cow")
        fun state() = players.joinToString("#") { Env.state(it) }
        fun run(seed: Long, given: List<List<List<Int>?>>?): Triple<List<String>, List<List<List<Int>?>>, Int> {
            val r = tool("env_reset", "players" to players, "tasks" to tasks, "seed" to seed, "level" to 2)
            assertEquals(players.size, (r["agents"] as List<*>).size)
            val states = arrayListOf(state())
            val played = ArrayList<List<List<Int>?>>()
            var resets = 0
            repeat(given?.size ?: 250) { s ->
                // a list given to another seed's run: an episode ends at another step there, and an ended one takes no act
                val v = given?.get(s)?.mapIndexed { i, a -> if (Env.episode(players[i])!!.done) null else a }
                    ?: players.mapIndexed { i, p -> if (Env.episode(p)!!.done) null else choose(p, tasks[i]) }
                played.add(v)
                val got = tool("env_step", "players" to players, "acts" to v, "ticks" to 2)["agents"] as List<Map<String, Any?>>
                resets += got.count { (it["info"] as Map<*, *>)["reset"] == true }
                states.add(state())
            }
            return Triple(states, played, resets)
        }
        LockstepTest.lockstep {
            platform.rl.Lean.forced = true
            try {
                val (first, acts, resets) = run(42L, null)
                out.append("SHARED ${players.size} agents, ${acts.size} steps, ${resets} in-place restarts\n"); File("target/replay.txt").writeText(out.toString())
                val (second, _, _) = run(42L, acts)
                val (other, _, _) = run(4242L, acts)
                first.indices.firstOrNull { it >= second.size || first[it] != second[it] }?.let { at ->
                    val a = first[at].split('|', ';', '#').toSet(); val b = second.getOrNull(at)?.split('|', ';', '#')?.toSet() ?: emptySet()
                    out.append("SHARED PART at step $at of ${first.size}: only first ${(a - b).take(12)} only second ${(b - a).take(12)}\n")
                    File("target/replay.txt").writeText(out.toString())
                }
                assertTrue(resets > 0, "an episode ended and started over in place")
                assertTrue(first == second, "every agent's state at every step, twice from one seed (target/replay.txt has where they part)")
                assertNotEquals(first.last(), other.last(), "another seed: another run")
                for (p in players) tool("logout", "player" to p)
                repeat(20) { if (players.any { core.game.world.repository.Repository.getPlayerByName(it) != null }) Lockstep.step(1) }
            } finally { platform.rl.Lean.forced = null }
        }
    }

    /** env_contract's reply, as the agent layer writes it, is JSON a strict parser reads: no value written as its toString
     *  (a Kotlin pair came out "(attack, 3)" and every client's contract load failed). */
    @Test fun theContractIsStrictJson() {
        val text = org.json.simple.JSONValue.toJSONString(tool("env_contract"))
        try { org.json.simple.parser.JSONParser().parse(text) }
        catch (e: org.json.simple.parser.ParseException) { throw AssertionError("not JSON at ${e.position}: ${text.substring(maxOf(0, e.position - 200), minOf(text.length, e.position + 50))}") }
    }

    /** Every observation entry, mask and the privileged block come back in the contract's shapes; the contract is written
     *  for research/rl/contract.json. */
    @Test fun anEpisodesArraysHaveTheContractsShapes() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep {
            val c = tool("env_contract")
            val r = tool("env_reset", "player" to "rlshapes", "task" to "cow", "seed" to 7L)
            val s = act("rlshapes", "noop", 1)
            for (got in listOf(r, s)) {
                for (e in c["observation"] as List<Map<String, Any?>>) assertEquals((e["shape"] as List<Int>).reduce(Int::times), ((got["obs"] as Map<*, *>)[e["name"]] as List<*>).size, "${e["name"]}")
                for (m in c["masks"] as List<Map<String, Any?>>) assertEquals((m["shape"] as List<Int>).reduce(Int::times), ((got["mask"] as Map<*, *>)[m["name"]] as List<*>).size, "${m["name"]}")
                assertEquals(((c["privileged"] as List<Map<String, Any?>>)[0]["shape"] as List<Int>)[0], (got["privileged"] as List<*>).size)
            }
            // the binary route's reply (/env/step) carries the same arrays: JSON, then obs and privileged as float32, masks as int8
            val b = java.nio.ByteBuffer.wrap(Env.pack(s)).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            val n = b.int
            val floats = (s["obs"] as Map<String, List<Double>>).values.flatten() + (s["privileged"] as List<Double>)
            val bytes = (s["mask"] as Map<String, List<Int>>).values.flatten()
            assertEquals(4 + n + 4 * floats.size + bytes.size, b.capacity())
            assertEquals(floats.map { it.toFloat() }, floats.indices.map { b.getFloat(4 + n + 4 * it) })
            assertEquals(bytes, bytes.indices.map { b.get(4 + n + 4 * floats.size + it).toInt() })
            assertEquals((s["tick"] as Number).toLong(), ((org.json.simple.JSONValue.parse(String(b.array(), 4, n)) as Map<*, *>)["tick"] as Number).toLong())
            val verbs = (s["mask"] as Map<*, *>)["verb"] as List<Int>
            assertEquals(1, verbs[Space.VERBS.indexOf("npc")], "cows about: the npc verb is open")
            File("target/contract.json").writeText(org.json.simple.JSONValue.toJSONString(c))
            tool("logout", "player" to "rlshapes")
            repeat(20) { if (core.game.world.repository.Repository.getPlayerByName("rlshapes") != null) Lockstep.step(1) } // gone before the next test's world
        }
    }
}
