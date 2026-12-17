package core.rl

import core.game.node.entity.npc.NPC
import core.game.system.config.NPCSpawner
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.repository.Repository
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestMethodOrder
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.Duel
import platform.rl.DuelMacro
import platform.rl.Lockstep
import platform.rl.PlayArea

/**
 * Play areas: a duel fought in its pair's copy of the duel's play area ends tick for tick as the same seeded duel in
 * the fight zone itself (damage, deaths, timings, where each side stood), two pairs fight in two copies, and a second
 * area (General Graardor's chamber) holds its boss and minions with their own AI in a copy, fences an agent in and lets
 * it fight (BossTest: a seeded fight in a copy ends as in the real chamber).
 */
@Suppress("UNCHECKED_CAST")
@TestMethodOrder(MethodOrderer.OrderAnnotation::class) // the single pair's comparison first, while the world holds no copies but its own
class PlayAreaTest {
    companion object {
        init {
            DuelMacroTest // its setup: ReplayTest's accounts and listeners, the macro kit's specials and spells
            content.area.trollheim.GodwarsBossNPC().newInstance(null)
            content.area.trollheim.GodWarsMinionNPC().newInstance(null)
        }
        @AfterAll @JvmStatic fun restore() { PlayArea.forced = null; ReplayTest.restore() }
        private val PLAYERS = listOf("rlareaa", "rlareab", "rlareac", "rlaread")
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun p(n: String) = Agents.get(n)!!.player!!
    private val space: Map<String, Any?> by lazy { (tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)["duel_macro"]!! }
    private fun cols(r: Map<String, Any?>, entry: String): Map<String, Double> {
        val c = (space["observation"] as List<Map<String, Any?>>).first { it["name"] == entry }
        val v = (r["obs"] as Map<String, List<Double>>)[entry]!!
        return (c["columns"] as List<String>).withIndex().associate { (i, n) -> n to v[i] }
    }

    /** A lean lockstep world (the pool's: NPCs far from every player do not tick). */
    private fun world(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        try { LockstepTest.lockstep(block) } finally { platform.rl.Lean.forced = null }
    }

    /** The world's generator's state (RandomFunction.RANDOM), so a trace shows the tick two runs' draws part. */
    private fun generator(): Long = java.util.Random::class.java.getDeclaredField("seed").let { it.isAccessible = true; (it.get(core.tools.RandomFunction.RANDOM) as java.util.concurrent.atomic.AtomicLong).get() }
    /** The NPCs that tick this tick, by id, and where they stand from their spawn. */
    private fun ticking(): String = Lockstep.onGame { val near = platform.rl.Lean.Near(core.game.world.update.UpdateSequence.renderablePlayers.toList())
        val at = Duel.anchor(p(PLAYERS[0]))
        Repository.renderableNpcs.filter { platform.rl.Lean.ticks(it, near) }.map { "${it.id}@${it.location.x - at.x},${it.location.y - at.y} r${it.respawnTick} i${it.index}" }.sorted().toString() }.get()

    /** A plain fighter: prays against the opponent's weapon, attacks a style it does not protect, eats below half, and
     *  every fifth step farcasts at a distance by the step (the walks put the pathfinder in the trace too). */
    private fun plan(r: Map<String, Any?>, step: Int): List<Int> {
        val s = cols(r, "self"); val o = cols(r, "opponent"); val m = r["mask"] as Map<String, List<Int>>
        fun ok(h: String, k: Int) = m[h]!![k] == 1
        val a = HashMap<String, Int>()
        val theirs = listOf("weapon_melee", "weapon_ranged", "weapon_magic").withIndex().maxByOrNull { o[it.value]!! }!!.index
        a["prayer"] = listOf(listOf(3, 2, 1)[theirs], 1, 2, 3, 4).firstOrNull { ok("prayer", it) } ?: 0
        if (s["hitpoints"]!! < 0.5 * s["max_hitpoints"]!! && ok("food", 1)) a["food"] = 1
        if (step % 5 == 4 && ok("move", 3)) { a["move"] = 3; a["farcast"] = 1 + step % 6 }
        else for ((attack, head, avoid) in listOf(Triple(1, "mage", "protect_magic"), Triple(2, "", "protect_missiles"), Triple(3, "melee", "protect_melee")))
            if (o[avoid] == 0.0 && ok("attack", attack) && (head.isEmpty() || ok(head, 1))) { a["attack"] = attack; if (head.isNotEmpty()) a[head] = 1; break }
        return DuelMacro.HEADS.keys.map { a[it] ?: 0 }
    }

    /** [pairs] pairs' seeded duel_macro fights to their ends, a line a step for each side: the tick into the fight, its
     *  hitpoints and its opponent's, damage dealt and taken, hits taken, where it stands from its fight zone's middle. */
    private fun fight(seed: Long, pairs: Int): Pair<List<String>, List<Location>> {
        val names = PLAYERS.take(2 * pairs)
        var rs = tool("env_reset", "players" to names, "task" to "duel_macro", "seed" to seed)["agents"] as List<Map<String, Any?>>
        val anchors = names.map { Duel.anchor(p(it)) }
        val t0 = GameWorld.ticks
        val out = arrayListOf("reset t$t0 generator ${generator()} ticking ${ticking()}")
        val done = BooleanArray(names.size)
        for (step in 0 until 400) {
            rs = tool("env_step", "players" to names, "acts" to names.indices.map { i -> if (done[i]) null else plan(rs[i], step) }, "ticks" to 1)["agents"] as List<Map<String, Any?>>
            for ((i, r) in rs.withIndex()) {
                if (done[i]) continue
                val info = r["info"] as Map<String, Any?>
                val me = p(names[i]); val at = anchors[i]
                if (i == 0) out.add("$step generator ${generator()} ticking ${ticking()}")
                out.add("$step ${names[i]} t${GameWorld.ticks - t0} hp ${me.skills.lifepoints}/${p(names[i xor 1]).skills.lifepoints} dealt ${info["dealt"]} taken ${info["taken"]} " +
                    "hits ${info["hits"]} at ${me.location.x - at.x},${me.location.y - at.y} ${if (r["terminated"] == true) "end ${info["success"]}" else ""}")
                if (r["terminated"] == true || r["truncated"] == true) done[i] = true
            }
            if (done.all { it }) break
        }
        tool("env_logout", "players" to names)
        Lockstep.step(5)
        return out to anchors
    }

    /** One test, in this order: a reset makes each copy's NPCs again, so the single pair's comparison runs while the
     *  world holds one copy, as a full world holds one fight zone. */
    @Test @Order(1) fun aDuelInItsCopyOfThePlayAreaEndsTickForTickAsInTheFightZoneAndTwoPairsGetTwoCopies() = world {
        PlayArea.forced = emptyList()
        val (ring, ringAt) = fight(41L, 1)
        PlayArea.forced = listOf(Duel.PLAY_AREA)
        val (copy, copyAt) = fight(41L, 1)
        assertEquals(Duel.ANCHOR, ringAt[0])
        assertNotEquals(Duel.ANCHOR, copyAt[0], "the pair fought in a copy")
        assertTrue(ring.last().contains("end"), "the fight ended in a death: ${ring.last()}")
        assertTrue(ring.size > 20, "a fight of some length: ${ring.size} lines")
        assertEquals(ring, copy)
        val (_, at) = fight(43L, 2)
        assertEquals(at[0], at[1]); assertEquals(at[2], at[3])
        assertNotEquals(at[0], at[2], "each pair its own copy")
        assertTrue(maxOf(kotlin.math.abs(at[0].x - at[2].x), kotlin.math.abs(at[0].y - at[2].y)) >= 64, "the copies a region or more apart: ${at[0]} ${at[2]}")
        assertTrue(Repository.players.none { it != null && it.isActive && it.username in PLAYERS }, "all logged out")
    }

    /** Two duel sets at once (two env_resets, as two Bench runs make): each pair fights in a copy of its own, the later
     *  set's reset moves none of the earlier's, and stepped side by side each scores step by step what it scores alone
     *  (the earlier alone idling the ticks the later's reset took). */
    @Test @Order(3) fun twoDuelSetsAtOnceEachFightInACopyOfItsOwnAndScoreAsAlone() = world {
        PlayArea.forced = listOf(Duel.PLAY_AREA)
        val sets = listOf(PLAYERS.take(2), PLAYERS.drop(2))
        fun start(names: List<String>) = tool("env_reset", "players" to names, "task" to "duel_macro", "seed" to 41L, "rolls" to 7L)["agents"] as List<Map<String, Any?>>
        // each seat's reward, ending, damage dealt and taken, step by step, for [names] played by [plan] from their
        // reset's results [first] (a seat that ended starts over)
        fun play(names: List<String>, first: List<Map<String, Any?>>, count: Int): List<List<Any?>> {
            var rs = first
            return (0 until count).flatMap { step ->
                val acts = rs.map { r -> if (r["terminated"] == true || r["truncated"] == true) null else plan(r, step) }
                rs = tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                rs.map { r -> (r["info"] as Map<String, Any?>).let { listOf(r["reward"], r["terminated"], r["truncated"], it["dealt"], it["taken"]) } }
            }
        }
        fun out(names: List<String>) { tool("env_logout", "players" to names); Lockstep.step(5) }
        val n = 400
        val a = start(sets[0])
        val at = Duel.anchor(p(sets[0][0]))
        val before = GameWorld.ticks
        val b = start(sets[1])
        val idle = GameWorld.ticks - before
        assertTrue(idle > 0, "the world kept its clock for the set still fighting")
        assertEquals(at, Duel.anchor(p(sets[0][0])), "the later reset left the earlier pair where it fights")
        assertNotEquals(at, Duel.anchor(p(sets[1][0])), "each set its own copy")
        val all = play(sets.flatten(), a + b, n).chunked(4)
        val together = all.flatMap { it.take(2) } to all.flatMap { it.drop(2) }
        out(sets.flatten())
        val first = start(sets[0]).also { Lockstep.step(idle) }.let { play(sets[0], it, n) }
        out(sets[0])
        val second = play(sets[1], start(sets[1]), n)
        out(sets[1])
        assertTrue(together.first.any { it[1] == true } && together.second.any { it[1] == true }, "each set's fight ended")
        assertEquals(first, together.first, "the earlier set scores as alone")
        assertEquals(second, together.second, "the later set scores as alone")
    }

    @Test @Order(2) fun aBossRoomHoldsItsBossAndMinionsFencesAnAgentInAndItFights() = world {
        PlayArea.forced = listOf("gwd-bandos")
        // the world's generator from a seed of this test's own, not where the class's duel test left it
        core.tools.RandomFunction.RANDOM.setSeed(2009)
        val room = PlayArea.registry["gwd-bandos"]!!
        val name = "rlareabandos"
        // the chamber as a play-area world makes it: a copy with the spawns inside it (the boss, whose init brings its
        // three minions there), the real one empty
        val (copy, npcs) = Lockstep.onGame {
            for (n in Repository.npcs.toTypedArray()) if (room.has(n.location) || n.id in 6260..6265) { n.isRespawn = false; n.clear(); Repository.npcs.remove(n); Repository.removeRenderableNPC(n) }
            for (s in NPCSpawner.spawns()) if (PlayArea.spawns(s.location)) s.spawn()
            PlayArea.ready()
            val c = PlayArea.copy("gwd-bandos", 0)
            c to Repository.npcs.filter { c.rects.any { r -> r.has(it.location) } }.map { it.id }.sorted()
        }.get()
        assertTrue(npcs.containsAll(listOf(6260, 6261, 6263, 6265)), "Graardor and his three minions in the copy: $npcs")
        assertTrue(Lockstep.onGame { Repository.npcs.none { room.has(it.location) } }.get(), "the real chamber empty")
        Lockstep.exclusive { Lockstep.upTo(300) { tool("login", "username" to name, "password" to "rl-env-character") } }
        val a = Agents.get(name)!!
        Lockstep.onGame { platform.agent.Fixtures.setup(a.player!!, Duel.MAIN.fixture(copy.at(Location(2868, 5357, 2)))) }.get()
        Lockstep.step(2)
        val me = a.player!!
        Lockstep.onGame { me.equipment.replace(core.game.node.item.Item(org.rs09.consts.Items.ABYSSAL_WHIP_4151), 3) }.get() // the main's whip, not its staff
        fun inside() = copy.rects.any { it.has(me.location) }
        assertTrue(inside(), "placed in the chamber: ${me.location}")
        // a walk out of the chamber (its west wall is x 2864) stops at its edge
        Lockstep.onGame { core.game.world.map.path.Pathfinder.find(me, copy.at(Location(2858, 5357, 2))).walk(me) }.get()
        Lockstep.step(8)
        assertTrue(inside(), "still in the chamber after a walk out of it: ${me.location}")
        val boss = Lockstep.onGame { Repository.npcs.first { it.id == 6260 && copy.rects.any { r -> r.has(it.location) } } }.get()
        Lockstep.onGame { me.walkingQueue.reset(); me.attack(boss) }.get()
        platform.live.TickTimes.totals(clear = true)
        repeat(6) { Lockstep.onGame { me.skills.lifepoints = me.skills.maximumLifepoints }.get(); Lockstep.step(5) }
        val prof = platform.live.TickTimes.totals(clear = true)
        println("BENCH gwd-bandos: 30 ticks with one agent fighting Graardor: $prof")
        // a few swings are luck, and four against one is a death: kept alive, the agent and the boss's side each land one in time
        fun seen() = a.log.since(0).map { it.kind }
        for (i in 0 until 40) { if ("damage_dealt" in seen() && "under_attack" in seen()) break
            Lockstep.onGame { me.skills.lifepoints = me.skills.maximumLifepoints; if (!me.properties.combatPulse.isAttacking) me.attack(boss) }.get(); Lockstep.step(5) }
        val events = seen()
        val state = "agent ${me.location} hp ${me.skills.lifepoints}; boss hp ${boss.skills.lifepoints}; events ${events.groupingBy { it }.eachCount()}"
        assertTrue("damage_dealt" in events, "the agent hit the boss: $state")
        assertTrue("under_attack" in events, "the boss's side hit back (its own AI): $state")
        platform.rl.Env.call(Tools.all.first { it.name == "logout" }, mapOf("player" to name))
        Lockstep.step(5)
    }
}
