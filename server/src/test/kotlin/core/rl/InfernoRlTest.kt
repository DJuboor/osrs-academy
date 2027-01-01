package core.rl

import content.minigame.inferno.Inferno
import content.minigame.inferno.Jal
import content.minigame.inferno.ZukFight
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import platform.agent.Agents
import platform.agent.ToolError
import platform.agent.Tools
import platform.rl.InfernoRl
import platform.rl.Lockstep
import platform.rl.PlayArea
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * pvm_inferno (platform.rl.InfernoRl): the Inferno and TzKal-Zuk as RL tasks. The contract's columns are what the steps
 * send; the glyph's columns say where its cover is; a scripted Zuk plan that stands in that cover for each blast is paid
 * more and lives longer than the same plan standing in the open (an eval baseline, tagged scripted: never training data).
 */
@Suppress("UNCHECKED_CAST")
class InfernoRlTest {
    companion object {
        init {
            DuelMacroTest // its setup: ReplayTest's accounts and listeners, the equip handler
            for (b in listOf(Jal.Behavior(), Jal.SupportBehavior(), ZukFight.Behavior(), ZukFight.GlyphBehavior(), ZukFight.MejJakBehavior()))
                NPCBehavior.register(b.ids, b) // as ClassScanner does
            if (CombatStyle.RANGE.swingHandler.getSpecial(content.boss.nex.NexIds.ZARYTE_CROSSBOW) == null) content.boss.nex.ZaryteCrossbowSpecial().newInstance(null)
        }
        @AfterAll @JvmStatic fun restore() { PlayArea.forced = null; ReplayTest.restore() }
        private const val NAME = "rlinfa"
        private const val ROLLS = 20261209L
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun p(): Player = Agents.get(NAME)!!.player!!
    private fun mask(r: Map<String, Any?>) = r["mask"] as Map<String, List<Int>>
    private val space: Map<String, Any?> by lazy { (tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)[InfernoRl.SPACE]!! }
    private fun cols(r: Map<String, Any?>, entry: String): Map<String, Double> {
        val c = (space["observation"] as List<Map<String, Any?>>).first { it["name"] == entry }
        val v = (r["obs"] as Map<String, List<Double>>)[entry]!!
        assertEquals((c["columns"] as List<String>).size, v.size, "$entry's columns")
        return (c["columns"] as List<String>).withIndex().associate { (i, n) -> n to v[i] }
    }
    private fun step(a: List<Int>) = tool("env_step", "player" to NAME, "act" to a, "ticks" to 1)
    private fun info(r: Map<String, Any?>) = r["info"] as Map<String, Any?>
    private fun over(r: Map<String, Any?>) = r["terminated"] == true || r["truncated"] == true

    private fun world(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        PlayArea.forced = emptyList() // a full world: the arena is a copy of its own the engine makes
        try { LockstepTest.lockstep(block) } finally { platform.rl.Lean.forced = null }
    }

    @Test fun theSpaceSendsTheContractsColumns() = world {
        val tasks = (tool("env_contract")["tasks"] as List<Map<String, Any?>>).filter { it["space"] == InfernoRl.SPACE }.map { it["name"] }
        assertEquals(listOf(InfernoRl.RUN_TASK, InfernoRl.ZUK_TASK), tasks)
        val heads = (space["actions"] as Map<String, Any?>)["heads"] as List<Map<String, Any?>>
        assertEquals(InfernoRl.HEADS.values.toList(), heads.map { it["n"] })
        assertThrows<ToolError> { tool("env_reset", "player" to NAME, "task" to InfernoRl.RUN_TASK, "seed" to 1L, "wave" to 70) }
        // a run from wave 66: its monsters in the slots, the supports gone by then or standing
        val r = tool("env_reset", "player" to NAME, "task" to InfernoRl.RUN_TASK, "seed" to 1L, "wave" to 66)
        for (e in InfernoRl.OBS) cols(r, e.name)
        assertEquals(InfernoRl.sizes.first, (r["obs"] as Map<String, List<Double>>).values.sumOf { it.size } + (r["privileged"] as List<*>).size)
        assertEquals(InfernoRl.HEADS.values.toList(), mask(r).values.map { it.size })
        assertEquals(66.0 / 69, cols(r, "fight")["wave"]!!, 1e-9)
        var s = r
        for (i in 0 until 12) s = step(act())
        assertTrue(cols(s, "npcs")["npc1_present"] == 1.0, "wave 66's monsters in the slots")
        // the blowpipe switch and back: two-handed, the elysian comes off with it and goes back on
        s = step(act("weapon" to 2)); s = step(act())
        assertEquals(1.0, cols(s, "self")["blowpipe"], "the blowpipe worn: ${info(s)["did"]}")
        s = step(act("weapon" to 1)); s = step(act())
        assertEquals(0.0, cols(s, "self")["blowpipe"])
        assertEquals(13742, Lockstep.onGame { p().equipment[core.game.container.impl.EquipmentContainer.SLOT_SHIELD]?.id }.get(), "the elysian back on")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(15)
        assertEquals("", Lockstep.onGame { core.game.world.repository.Repository.npcs.filter { it.id in Inferno.NIB..Inferno.SUPPORT }.joinToString { "${it.id}@${it.location} active ${it.isActive}" } }.get(), "the arena left empty")
    }

    private fun act(vararg h: Pair<String, Int>) = InfernoRl.HEADS.keys.map { h.toMap()[it] ?: 0 }

    /** One zuk episode under [plan]: its info.fight with the return. [each] sees every step's result. */
    private fun zuk(seed: Long, cover: Boolean, each: ((Map<String, Any?>) -> Unit)? = null): Map<String, Any?> {
        var r = tool("env_reset", "player" to NAME, "task" to InfernoRl.ZUK_TASK, "seed" to seed)
        // the fight on rolls of its own, as KernelInfernoGoldenTest's: on the world's, any NPC added anywhere moved it
        // (Daemonheim's spawns turned this plan's cover fight from 557 ticks to 912)
        Lockstep.onGame {
            val q = p(); q.settings.isRunToggled = true
            platform.rl.Rolls.pair(q, q, ROLLS + seed, 0)
            platform.rl.Rolls.area(Inferno.run(q)!!.regionIds, q)
        }.get()
        var ret = 0.0
        val paid = ArrayList<Double>()
        for (i in 0 until 4000) {
            r = step(ZukPlan.act(r, cover)); ret += r["reward"] as Double; paid.add(ret)
            each?.invoke(r)
            if (over(r)) break
        }
        val f = info(r)["fight"] as Map<String, Any?>
        println("BENCH ${InfernoRl.ZUK_TASK} scripted ${if (cover) "in the glyph's cover" else "in the open"} seed $seed: return ${"%.3f".format(ret)} $f")
        assertEquals(ret, info(r)["return"] as Double, 1e-9)
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(15)
        return f + ("return" to ret) + ("paid" to paid)
    }

    @Test fun standingInTheGlyphsCoverIsPaidAndTheOpenIsNot() = world {
        // the columns agree with the fight: covered is ZukFight.shielded, and a blast read while covered_at_blast showed lands nothing
        var mismatched = 0; var steps = 0
        val covered = zuk(1L, cover = true) { r ->
            val z = cols(r, "zuk")
            if (z["present"] == 1.0 && z["glyph_present"] == 1.0) {
                steps++
                val shielded = Lockstep.onGame { Inferno.run(p())?.zuk?.shielded() }.get()
                if (shielded != null && shielded != (z["covered"] == 1.0)) mismatched++
            }
        }
        val open = zuk(1L, cover = false)
        assertTrue(steps > 50, "the glyph seen: $steps steps")
        assertEquals(0, mismatched, "covered as ZukFight.shielded reads it")
        assertEquals(true, open["died"], "in the open Zuk's blasts kill: $open")
        assertTrue(covered["ticks"] as Int > open["ticks"] as Int, "in the cover the fight lasts longer: $covered vs $open")
        // over the ticks the open lasted: the set and Jad, which this plan fights badly, come after
        val paid = (covered["paid"] as List<Double>)[(open["paid"] as List<Double>).size - 1]
        assertTrue(paid > open["return"] as Double, "and is paid more by then: $paid, $covered vs $open")
        // over three fights: one's rolls can end the cover's early, or let the open's few shots all land (seeds 5 and 8 did)
        fun dealt(first: Map<String, Any?>, cover: Boolean) = first["dealt_zuk"] as Int + (2L..3L).sumOf { zuk(it, cover)["dealt_zuk"] as Int }
        val (inCover, inOpen) = dealt(covered, true) to dealt(open, false)
        assertTrue(inCover > inOpen, "and deals Zuk more: $inCover vs $inOpen")
    }
}

/** The scripted Zuk plan (InfernoRlTest's baseline and KernelInfernoGoldenTest's acts): eval only, tagged scripted. */
@Suppress("UNCHECKED_CAST")
internal object ZukPlan {
    private fun cols(r: Map<String, Any?>, entry: String): Map<String, Double> {
        val v = (r["obs"] as Map<String, List<Double>>)[entry]!!
        return InfernoRl.OBS.first { it.name == entry }.columns.withIndex().associate { (i, n) -> n to v[i] }
    }

    /** The first slot (1-10) whose monster is of [kind] and [and] holds, else 0. */
    private fun slot(n: Map<String, Double>, kind: String, and: (Int) -> Boolean = { true }) =
        (1..InfernoRl.SLOTS).firstOrNull { n["npc${it}_present"] == 1.0 && n["npc${it}_$kind"] == 1.0 && and(it) } ?: 0

    /**
     * The scripted Zuk plan (eval only), from the observation alone. [cover]: it stands in the glyph's cover (the middle of
     * its five tiles, the middle row), else in the open in front of Zuk. In place it prays magic (ranged while a Jal-Xil or
     * Jad's ranged is up), keeps Rigour on, and shoots by OSRS's guide's order: a healer still healing, a set monster still on
     * the glyph, Jad, the Xil, the HurKot, Zuk, the Zek. A brew under half hitpoints, a restore under a third of prayer.
     */
    fun act(r: Map<String, Any?>, cover: Boolean): List<Int> {
        val s = cols(r, "self"); val z = cols(r, "zuk"); val n = cols(r, "npcs"); val m = r["mask"] as Map<String, List<Int>>
        val a = HashMap<String, Int>()
        a["consume"] = listOf(1 to (s["hitpoints"]!! < 0.5), 2 to (s["prayer"]!! < 0.33), 3 to (s["ranged"]!! < 1.0)).firstOrNull { (k, w) -> w && m["consume"]!![k] == 1 }?.first ?: 0
        if (s["rigour_on"] == 0.0 && m["boost"]!![1] == 1) a["boost"] = 1
        val ranged = slot(n, "xil") > 0 || slot(n, "jad") { n["npc${it}_swing_ranged"] == 1.0 } > 0
        val pray = if (ranged) 2 else 3
        if (s[listOf("", "protect_melee", "protect_missiles", "protect_magic")[pray]] == 0.0 && m["prayer"]!![pray] == 1) a["prayer"] = pray
        // where to stand for the next blast: the middle of the cover the glyph will give when Zuk reads it, the middle row; in
        // the open, that row in front of Zuk. It shoots while there is time to get there before the blast, and walks only then
        if (z["glyph_present"] == 1.0) {
            val gdy = (z["glyph_dy"]!! * 16).roundToInt()
            val tx = if (cover) (z["blast_glyph_dx"]!! * 16).roundToInt() + 1 else -(s["dx"]!! * 32).roundToInt() - 3
            val ty = gdy - 3
            val dt = (z["ticks_to_blast"]!! * 10).roundToInt()
            val placed = if (cover) z["covered_at_blast"] == 1.0 && ty == 0 else tx == 0 && ty == 0
            if (!placed && (abs(ty) > 1 || dt <= (maxOf(abs(tx), abs(ty)) + 1) / 2 + 2)) {
                if (abs(tx) >= 2 || abs(ty) >= 2) {
                    a["move"] = 1 + listOf(0 to 1, 1 to 1, 1 to 0, 1 to -1, 0 to -1, -1 to -1, -1 to 0, -1 to 1).indexOf(tx.sign to ty.sign)
                    return InfernoRl.HEADS.keys.map { a[it] ?: 0 }
                }
                val k = 1 + platform.rl.Terrain.COMPASS.indexOf(tx.sign to ty.sign)
                if (m["tile"]!![k] == 1) { a["tile"] = k; return InfernoRl.HEADS.keys.map { a[it] ?: 0 } }
            }
            // in place for a blast about to be read: still, so no chase walks it out of the cover
            if (placed && dt <= 2) { if (m["attack"]!![InfernoRl.SLOTS + 1] == 1) a["attack"] = InfernoRl.SLOTS + 1; return InfernoRl.HEADS.keys.map { a[it] ?: 0 } }
        }
        val target = listOf(slot(n, "mejjak") { n["npc${it}_healing"] == 1.0 }, slot(n, "hurkot") { n["npc${it}_healing"] == 1.0 },
            slot(n, "xil") { n["npc${it}_attacking_glyph"] == 1.0 }, slot(n, "zek") { n["npc${it}_attacking_glyph"] == 1.0 },
            slot(n, "jad"), slot(n, "xil"), slot(n, "hurkot"), slot(n, "zuk"), slot(n, "zek")).firstOrNull { it > 0 && m["attack"]!![it] == 1 } ?: 0
        if (target > 0) a["attack"] = target
        if (target == slot(n, "zuk") && m["special"]!![1] == 1) a["special"] = 1
        return InfernoRl.HEADS.keys.map { a[it] ?: 0 }
    }
}
