package core.rl

import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.DuelMacro

/**
 * Stage 7, duel_macro_mixed: one macro space for every build. Each build's masks close what its kit cannot do (the
 * pure's magic and range, the specials of weapons it does not carry), the kit entry says what each side is, a special
 * with a two-handed weapon takes the shield off, and a fight between drawn builds runs to a death.
 */
@Suppress("UNCHECKED_CAST")
class DuelMacroMixedTest {
    companion object {
        init {
            DuelMacroTest // its setup: the specials, spells, equip and freeze listeners
            ReplayTest
        }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val A = "rlmixa"
        private const val B = "rlmixb"
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun act(vararg h: Pair<String, Int>) = DuelMacro.HEADS.keys.map { h.toMap()[it] ?: 0 }
    private val idle = act()
    private fun reset(seed: Long) = tool("env_reset", "players" to listOf(A, B), "task" to "duel_macro_mixed", "seed" to seed)["agents"] as List<Map<String, Any?>>
    private fun step(a: List<Int>?, b: List<Int>?) = tool("env_step", "players" to listOf(A, B), "acts" to listOf(a, b), "ticks" to 1)["agents"] as List<Map<String, Any?>>
    private fun p(n: String): Player = Agents.get(n)!!.player!!
    private fun mask(r: Map<String, Any?>) = r["mask"] as Map<String, List<Int>>
    private fun built(r: Map<String, Any?>) = ((r["info"] as Map<String, Any?>)["build"] as Map<String, Any?>)["build"] as String
    private fun worn(p: Player, id: Int) = p.equipment.containsItem(Item(id))

    private val space: Map<String, Any?> by lazy { (tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)["duel_macro"]!! }
    private fun cols(r: Map<String, Any?>, entry: String): Map<String, Double> {
        val c = (space["observation"] as List<Map<String, Any?>>).first { it["name"] == entry }
        val v = (r["obs"] as Map<String, List<Double>>)[entry]!!
        return (c["columns"] as List<String>).withIndex().associate { (i, n) -> n to v[i] }
    }

    private fun duel(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep(block)
    }

    /** DuelMacroTest's plain fighter, with a special below half the opponent's hitpoints. */
    private fun plan(r: Map<String, Any?>): List<Int> {
        val s = cols(r, "self"); val o = cols(r, "opponent"); val m = mask(r)
        fun ok(h: String, k: Int) = m[h]!![k] == 1
        val a = HashMap<String, Int>()
        val theirs = listOf("weapon_melee", "weapon_ranged", "weapon_magic").withIndex().maxByOrNull { o[it.value]!! }!!.index
        a["prayer"] = listOf(listOf(3, 2, 1)[theirs], 1, 2, 3, 4).firstOrNull { ok("prayer", it) } ?: 0
        if (s["hitpoints"]!! < 0.5 * s["max_hitpoints"]!! && ok("food", 1)) a["food"] = 1
        if (s["hitpoints"]!! < 0.34 * s["max_hitpoints"]!! && ok("karambwan", 1)) a["karambwan"] = 1
        val spec = (2..5).firstOrNull { o["hitpoints"]!! < 0.5 && ok("melee", it) }
        for ((attack, head, avoid) in listOf(Triple(1, "mage", "protect_magic"), Triple(2, "", "protect_missiles"), Triple(3, "melee", "protect_melee")))
            if (o[avoid] == 0.0 && ok("attack", attack) && (head.isEmpty() || ok(head, 1))) { a["attack"] = attack; if (head.isNotEmpty()) a[head] = 1; break }
        if (spec != null && ok("attack", 3)) { a["attack"] = 3; a["melee"] = spec; a.remove("mage") }
        if ((a["attack"] ?: 0) == 0 && ok("attack", 3) && ok("melee", 1)) { a["attack"] = 3; a["melee"] = 1 } // every style prayed against: melee anyway
        return DuelMacro.HEADS.keys.map { a[it] ?: 0 }
    }

    /** The first seed (from 1) whose draw gives side A each build. */
    private fun seeds(): Map<String, Long> {
        val out = LinkedHashMap<String, Long>()
        for (seed in 1L..80L) { out.putIfAbsent(built(reset(seed)[0]), seed); if (out.size == 4) break }
        assertEquals(setOf("pure", "tribrid", "nh", "main"), out.keys, "every build drawn within 80 seeds")
        return out
    }

    /** One seed resets to the same builds, kits and masks however many ticks the logins stepped (Seed.draws: the gate once
     *  drew a main on nh's seed); a reset of another seed between the two moves every generator. */
    @Test fun oneSeedResetsToTheSameBuildsKitsAndMasks() = duel {
        fun look(r: List<Map<String, Any?>>) = r.map { listOf(built(it), mask(it), cols(it, "kit")) }
        for (seed in 1L..12L) {
            val first = look(reset(seed))
            reset(seed + 100)
            assertEquals(first, look(reset(seed)), "seed $seed")
        }
    }

    @Test fun eachBuildsMasksAndKitEntryFollowWhatItCarries() = duel {
        // the melee head (none, the set's weapon, godsword, claws, maul, dragon dagger) at full energy, and the styles carried
        val melee = mapOf("pure" to listOf(1, 1, 0, 0, 0, 1, 0), "tribrid" to listOf(1, 1, 0, 0, 0, 1, 0), "nh" to listOf(1, 1, 1, 1, 1, 0, 0), "main" to listOf(1, 1, 1, 0, 0, 0, 0))
        for ((build, seed) in seeds()) {
            val r = reset(seed)
            val m = mask(r[0]); val k = cols(r[0], "kit")
            assertEquals(melee[build]!! + List(23) { 0 }, m["melee"], "$build: its specials (the arms shut without env_reset's arms)")
            val ranged = build != "pure"
            assertEquals(if (ranged) 1 else 0, m["attack"]!![2], "$build: range"); assertEquals(1, m["attack"]!![3], "$build: melee")
            assertEquals(if (ranged) 1 else 0, m["mage"]!![1], "$build: ice barrage (both start within 10 tiles)")
            assertEquals(if (ranged) 1 else 0, m["attack"]!![1], "$build: magic")
            assertEquals(1.0, k["build_$build"], "$build: the kit entry names it")
            assertEquals(1.0, k.filterKeys { it.startsWith("build_") }.values.sum())
            assertEquals(1.0, k["opp_build_${built(r[1])}"], "$build: the opponent's build")
            assertEquals(if (ranged) 1.0 else 0.0, k["has_magic_set"]); assertEquals(if (ranged) 1.0 else 0.0, k["has_ranged_set"]); assertEquals(1.0, k["has_melee_set"])
            assertEquals(melee[build]!!.drop(2).take(4).map { it.toDouble() }, listOf("godsword", "claws", "maul", "dragon_dagger").map { k["has_$it"] }, "$build: specials carried")
            assertEquals(if (build == "main") 1.0 else 0.0, k["has_piety"])
            assertEquals(if (ranged) 1.0 else 0.0, k["has_ice_barrage"])
        }
    }

    /** The main's godsword special takes its dragonfire shield off (two-handed); the pure's dragon dagger special goes on in its melee set. */
    @Test fun aSpecialWearsItsWeaponInTheBuildsMeleeSet() = duel {
        val seed = seeds()
        reset(seed["main"]!!)
        step(act("attack" to 3, "melee" to 2), idle)
        val a = p(A)
        assertTrue(worn(a, Items.ARMADYL_GODSWORD_11694) && a.settings.isSpecialToggled, "the godsword on, its bar on")
        assertNull(a.equipment[5], "no shield beside a two-handed sword")
        assertTrue(worn(a, Items.BANDOS_CHESTPLATE_11724) || worn(a, Items.DRAGON_CHAINBODY_3140), "the melee set's body")
        step(act("attack" to 3, "melee" to 1), idle)
        assertTrue(a.equipment[5] != null && !a.settings.isSpecialToggled, "back to the whip set: its shield on, the bar off")
        reset(seed["pure"]!!)
        step(act("attack" to 3, "melee" to 5), idle)
        assertTrue(worn(p(A), Items.DRAGON_DAGGERP_PLUS_PLUS_5698) && p(A).settings.isSpecialToggled, "the pure's dragon dagger on, its bar on")
    }

    /** Drawn builds fight through the environment to a death, each step in the space's shapes, the builds told at the end. */
    @Test fun aFightBetweenDrawnBuildsRunsToADeath() = duel {
        val sizes = (space["observation"] as List<Map<String, Any?>>).associate { it["name"] as String to ((it["shape"] as List<Int>)[0]) }
        assertEquals(DuelMacro.sizes.first - platform.rl.Duel.PRIVILEGED.n, sizes.values.sum())
        for (seed in listOf(11L, 12L)) {
            var r = reset(seed)
            var steps = 0
            while (r[0]["terminated"] != true && r[0]["truncated"] != true && steps < 1000) {
                r = step(plan(r[0]), plan(r[1])); steps++
                for (x in r) for ((n, k) in sizes) assertEquals(k, (x["obs"] as Map<String, List<Double>>)[n]!!.size, "$n")
            }
            assertTrue(r[0]["terminated"] == true, "seed $seed: the fight ended by a death within the budget ($steps steps)")
            assertTrue(r.all { ((it["info"] as Map<String, Any?>)["build"] as Map<String, Any?>)["build"] in listOf("pure", "tribrid", "nh", "main") })
        }
    }

    /** The handover: a click-space pure (duel_pure) against the macro space fixed to the pure's kit, each side seeing and
     *  acting in its own space, fight to a death; the pair starts over side by side, the macro side still in the kit. */
    @Test fun aCrossSpacePairFightsInOneKitEachSideInItsOwnSpace() = duel {
        val spaces = tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>
        fun sizes(s: String) = (spaces[s]!!["observation"] as List<Map<String, Any?>>).associate { it["name"] as String to (it["shape"] as List<Int>)[0] }
        val clickHeads = platform.rl.Duel.HEADS.keys.toList()
        fun click(r: Map<String, Any?>): List<Int> { // the click space's plain fighter: eat below half, else attack
            val m = mask(r); val a = HashMap<String, Int>()
            val hp = (r["obs"] as Map<String, List<Double>>)["self"]!![0]
            if (hp < 0.45 && m["eat"]!![1] == 1) a["eat"] = 1
            if (m["attack"]!![1] == 1) a["attack"] = 1
            return clickHeads.map { a[it] ?: 0 }
        }
        val start = tool("env_reset", "players" to listOf(A, B), "tasks" to listOf("duel_pure", "duel_macro_mixed"), "kit" to "pure", "seed" to 21L)["agents"] as List<Map<String, Any?>>
        assertEquals("pure", built(start[1]), "the macro side fixed to the kit")
        assertEquals(1, p(A).location.getDistance(p(B).location).toInt(), "side by side, as the click space starts")
        assertEquals(clickHeads.toSet(), mask(start[0]).keys, "the click side's masks are the duel space's")
        assertEquals(DuelMacro.HEADS.keys, mask(start[1]).keys, "the macro side's the macro space's")
        assertEquals(listOf(0, 0), listOf(mask(start[1])["attack"]!![1], mask(start[1])["attack"]!![2]), "a pure's magic and range closed in the macro space")
        var r = start
        var steps = 0
        while (r[0]["terminated"] != true && r[0]["truncated"] != true && steps < 1000) {
            r = step(click(r[0]), plan(r[1])); steps++
            for ((k, x) in r.zip(listOf("duel", "duel_macro"))) for ((n, w) in sizes(x)) assertEquals(w, (k["obs"] as Map<String, List<Double>>)[n]!!.size, "$x $n")
        }
        assertTrue(r[0]["terminated"] == true && r[1]["terminated"] == true, "the fight ended by a death within the budget ($steps steps)")
        assertTrue(r.any { (it["info"] as Map<String, Any?>)["success"] == true }, "one side won")
        // the binary reply carries each row in its own space's width
        val meta = org.json.simple.JSONValue.toJSONString(r.map { x -> x.filterKeys { it != "obs" && it != "mask" && it != "privileged" } }).toByteArray().size
        assertEquals(8 + meta + 4 * (platform.rl.Duel.sizes.first + DuelMacro.sizes.first) + platform.rl.Duel.sizes.second + DuelMacro.sizes.second,
            platform.rl.Env.packAll(r, listOf("duel", "duel_macro")).size)
        val again = step(null, null)
        assertTrue(again.all { (it["info"] as Map<String, Any?>)["reset"] == true })
        assertEquals("pure", platform.rl.Env.episode(B)!!.build!!.name, "still the kit after the pair starts over")
        assertEquals(1, p(A).location.getDistance(p(B).location).toInt(), "side by side again")
    }
}
