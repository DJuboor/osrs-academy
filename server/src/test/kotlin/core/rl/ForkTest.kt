package core.rl

import core.game.node.entity.player.Player
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.repository.Repository
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.Duel
import platform.rl.DuelMacro
import platform.rl.Env

/**
 * A duel forked exactly (platform.rl.Fork): saved mid-fight with a hit on its way, put into a sandbox pair and stepped
 * from the saved generator state, it sees, is offered and is paid what the original then sees, is offered and is paid
 * over the same actions, step by step; and a fight with a look-ahead branched and restored every few steps ends exactly
 * as the same fight with none. The world's NPCs are taken out of the tick first: they draw from the same generators, and a
 * save holds the duellists, not the world around them.
 */
@Suppress("UNCHECKED_CAST")
class ForkTest {
    companion object {
        init { DuelMacroTest } // its setup: the specials, spells, freeze timers and listeners a macro duel needs
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val A = "rlforka"; private const val B = "rlforkb"
        private const val C = "rlforkc"; private const val D = "rlforkd"
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun reset(seed: Long) = (tool("env_reset", "players" to listOf(A, B, C, D), "task" to "duel_macro", "seed" to seed)["agents"] as List<Map<String, Any?>>)
        .also { Agents.onGame { for (n in Repository.RENDERABLE_NPCS.toList()) Repository.removeRenderableNPC(n) }.get() }
    private fun step(names: List<String>, acts: List<List<Int>>) = tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
    private fun p(n: String): Player = Agents.get(n)!!.player!!
    private fun duel(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep(block)
    }

    private val space: Map<String, Any?> by lazy { (tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)["duel_macro"]!! }
    private fun cols(r: Map<String, Any?>, entry: String): Map<String, Double> {
        val c = (space["observation"] as List<Map<String, Any?>>).first { it["name"] == entry }
        val v = (r["obs"] as Map<String, List<Double>>)[entry]!!
        return (c["columns"] as List<String>).withIndex().associate { (i, n) -> n to v[i] }
    }

    /** A fighter that changes its mind: prays against the opponent's weapon, cycles its attack style with the tick, eats low,
     *  specs with the claws at full energy and farcasts now and then, so a fight goes through switches, specials, freezes and moves. */
    private fun plan(r: Map<String, Any?>, salt: Int): List<Int> {
        val s = cols(r, "self"); val o = cols(r, "opponent"); val m = r["mask"] as Map<String, List<Int>>
        fun ok(h: String, k: Int) = m[h]!![k] == 1
        val a = HashMap<String, Int>()
        val tick = (r["tick"] as Number).toInt() + salt
        val theirs = listOf("weapon_melee", "weapon_ranged", "weapon_magic").withIndex().maxByOrNull { o[it.value]!! }!!.index
        a["prayer"] = listOf(listOf(3, 2, 1)[theirs], 1, 2, 3, 4).firstOrNull { ok("prayer", it) } ?: 0
        if (s["hitpoints"]!! < 0.5 * s["max_hitpoints"]!! && ok("food", 1)) a["food"] = 1
        if (s["hitpoints"]!! < 0.34 * s["max_hitpoints"]!! && ok("karambwan", 1)) a["karambwan"] = 1
        if (tick % 11 == 0 && ok("potion", 1)) a["potion"] = 1
        when {
            ok("melee", 3) && tick % 7 == 0 && ok("attack", 3) -> { a["attack"] = 3; a["melee"] = 3 }
            tick % 3 == 0 && ok("attack", 1) && ok("mage", 1) -> { a["attack"] = 1; a["mage"] = 1 + (tick / 3) % 2 }
            tick % 3 == 1 && ok("attack", 2) -> a["attack"] = 2
            ok("attack", 3) && ok("melee", 1) -> { a["attack"] = 3; a["melee"] = 1 }
            ok("move", 3) && tick % 5 == 0 -> { a["move"] = 3; a["farcast"] = 1 + tick % 6 }
        }
        return DuelMacro.HEADS.keys.map { a[it] ?: 0 }
    }

    /** What a step showed one side: its observation, masks, privileged block, reward and end, and its info's numbers. */
    private fun seen(r: Map<String, Any?>): String {
        val info = r["info"] as Map<String, Any?>
        return listOf(r["obs"], r["mask"], r["privileged"], r["reward"], r["terminated"], r["truncated"], r["tick"],
            info["dealt"], info["taken"], info["hits"], info["shape"]).toString()
    }

    /** One side of a fight on the server, by what it is (not its name). */
    private fun state(p: Player): String {
        val o = Duel.partner(p)!!
        return listOf(p.skills.lifepoints, p.skills.prayerPoints, (0 until 7).map { p.skills.getLevel(it) }, p.settings.specialEnergy, p.settings.isSpecialToggled,
            p.inventory.toArray().map { it?.id to it?.amount }, p.equipment.toArray().map { it?.id }, p.location.x - o.location.x, p.location.y - o.location.y,
            p.clocks.toList(), p.properties.combatPulse.getNextAttack(), p.properties.combatPulse.isAttacking, Duel.frozen(p),
            p.timers.getTimer("frozen:immunity")?.nextExecution, Duel.log(p).map { listOf(it.tick, it.style, it.special, it.lands, it.damage) },
            Duel.incoming(p)?.lands, Duel.dead(p)).toString()
    }

    private fun inFlight() = Duel.incoming(p(A)) != null || Duel.incoming(p(B)) != null

    @Test fun aForkSeesWhatTheOriginalSeesOverTheSameActions() = duel {
        var r = reset(21L).take(2)
        // into the fight, until a hit is on its way
        var t = 0
        while (t < 12 || !inFlight()) { r = step(listOf(A, B), listOf(plan(r[0], 0), plan(r[1], 5))); t++; assertTrue(t < 200, "no hit in flight") }
        val saved = listOf(state(p(A)), state(p(B)))
        val id = tool("env_fork", "op" to "save", "players" to listOf(A))["id"]
        tool("env_fork", "op" to "branch", "id" to id, "into" to listOf(listOf(A, C, D)))
        assertEquals(saved, listOf(state(p(C)), state(p(D))), "the sandbox pair stands as the saved pair")
        // the sandbox, stepped from the saved generators with the plan's actions (on the source's first observation)
        val acts = ArrayList<List<List<Int>>>(); val fork = ArrayList<String>()
        var rs = r
        for (k in 0 until 40) {
            val a = listOf(plan(rs[0], 0), plan(rs[1], 5)); acts.add(a)
            rs = step(listOf(C, D), a)
            fork.add(rs.joinToString(" | ") { seen(it) } + " :: " + state(p(C)) + " / " + state(p(D)))
            if (rs[0]["terminated"] == true) break
        }
        tool("env_fork", "op" to "restore", "id" to id, "drop" to true)
        assertEquals(saved, listOf(state(p(A)), state(p(B))), "the original stands as saved")
        val orig = ArrayList<String>()
        for (a in acts) {
            val ro = step(listOf(A, B), a)
            orig.add(ro.joinToString(" | ") { seen(it) } + " :: " + state(p(A)) + " / " + state(p(B)))
        }
        for (k in acts.indices) assertEquals(orig[k], fork[k], "step $k after the fork")
        assertTrue(acts.size >= 10, "the fork ran ${acts.size} steps")
    }

    @Test fun aFightWithLookAheadsEndsAsTheSameFightWithNone() = duel {
        fun fight(look: Boolean): List<String> {
            var r = reset(33L).take(2)
            val out = ArrayList<String>()
            for (t in 0 until 120) {
                if (look && t % 3 == 1) {
                    val id = tool("env_fork", "op" to "save", "players" to listOf(A))["id"]
                    tool("env_fork", "op" to "branch", "id" to id, "into" to listOf(listOf(A, C, D)), "seed" to 1000L + t)
                    var rs = r
                    for (k in 0 until 6) { rs = step(listOf(C, D), listOf(plan(rs[0], 3), plan(rs[1], 1))); if (rs[0]["terminated"] == true) break }
                    tool("env_fork", "op" to "restore", "id" to id, "drop" to true)
                }
                r = step(listOf(A, B), listOf(plan(r[0], 0), plan(r[1], 5)))
                out.add(r.joinToString(" | ") { seen(it) })
                if (r[0]["terminated"] == true || r[0]["truncated"] == true) break
            }
            return out
        }
        val plain = fight(false); val looked = fight(true)
        assertEquals(plain.size, looked.size, "the same length")
        for (k in plain.indices) assertEquals(plain[k], looked[k], "step $k")
        assertTrue(GameWorld.ticks > 0)
    }
}
