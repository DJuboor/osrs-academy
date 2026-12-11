package core.rl

import content.minigame.inferno.Inferno
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import platform.rl.InfernoRl
import platform.rl.Lockstep
import platform.rl.PlayArea
import platform.rl.Rolls

/**
 * The engine's side of the kernel's TzKal-Zuk (pvm_inferno's `zuk` task): fights on forced rolls (the
 * player's own generators, Rolls.pair, which the arena's monsters and the run's own pulse draw from too: Rolls.area,
 * InfernoRun.begin), held against server/src/test/kernel-golden/zuk.txt as KernelCavesGoldenTest holds the cave's. Each fight is
 * played twice in one JVM and must come out alike: the fight replays from its seed, which the kernel's port needs.
 *
 * zuk.txt: a header; per fight an R line (the seed, the player's tile from the arena's corner, its levels, prayer, worn,
 * carried, the restore counter); per step a Z line (the act, reward, ends, Zuk's damage, damage taken, success,
 * hitpoints, prayer, the player's tile, the monsters in slot order id:hp:x:y:victim (p the player, g the glyph), the
 * fight's state (Zuk's hitpoints, ticks to his blast, the glyph's x, way and rest, ticks to the set, paused, Jad,
 * enraged), the row's hash and the masks). zuk_mejjak.txt: the same for fights with Zuk set to 240 hitpoints once he
 * stands (its header's zuk_hp), the MejJak phase the plan alone does not reach. zuk_data.txt: the arena's ground, the kit's items, the fight's npc lines and the
 * rolls both ways (zukData).
 */
@Suppress("UNCHECKED_CAST")
class KernelInfernoGoldenTest {
    companion object {
        init {
            KernelGoldenTest // its setup: the agent layer, the listeners and handlers the fights reach
            for (b in listOf(content.minigame.inferno.Jal.Behavior(), content.minigame.inferno.Jal.SupportBehavior(), content.minigame.inferno.ZukFight.Behavior(),
                    content.minigame.inferno.ZukFight.GlyphBehavior(), content.minigame.inferno.ZukFight.MejJakBehavior()))
                core.game.node.entity.npc.NPCBehavior.register(b.ids, b) // as ClassScanner does
            if (core.game.node.entity.combat.CombatStyle.RANGE.swingHandler.getSpecial(content.boss.nex.NexIds.ZARYTE_CROSSBOW) == null) content.boss.nex.ZaryteCrossbowSpecial().newInstance(null)
        }
        @org.junit.jupiter.api.AfterAll @JvmStatic fun restore() { PlayArea.forced = null; ReplayTest.restore() }
        private const val ROLLS = 20261206L
        private const val NAME = "kzuka"
        private val S = intArrayOf(Skills.ATTACK, Skills.DEFENCE, Skills.STRENGTH, Skills.HITPOINTS, Skills.RANGE, Skills.PRAYER, Skills.MAGIC)
        /** The fights: their seed, the share of heads drawn at random instead of the plan's, their step cap. */
        private val FIGHTS = listOf(Triple(1L, 0.0, 1500), Triple(2L, 0.1, 1000), Triple(3L, 0.3, 600))
        /** zuk_mejjak.txt's: the plan's fights with Zuk at [MEJJAK_HP] once he stands, so Jad and the enrage come on the
         *  next tick with the four Jal-MejJak's heals and lava (the plan alone dies in Jad's phase with him at 390-480 over
         *  16 seeds; set at 300, Jad's healers hold him there until it dies). */
        private val MEJJAK = (4L..7L).map { Triple(it, 0.0, 4000) }
        private const val MEJJAK_HP = 240
    }

    private val g = KernelGoldenTest()

    private fun worn(q: Player) = (0 until 14).joinToString(",") { s -> q.equipment[s]?.let { "${it.id}x${it.amount}" } ?: "0" }
    private fun carried(q: Player) = (0 until 28).joinToString(",") { s -> q.inventory[s]?.let { "${it.id}x${it.amount}" } ?: "0" }

    /** The plan's act, each head now and then a legal draw instead, at [noise]. */
    private fun act(r: Map<String, Any?>, rng: java.util.Random, noise: Double): List<Int> {
        val m = r["mask"] as Map<String, List<Int>>
        return InfernoRl.HEADS.keys.zip(ZukPlan.act(r, true)).map { (h, v) ->
            val open = m[h]!!.withIndex().filter { it.value == 1 }.map { it.index }
            if (rng.nextDouble() < noise) (if (rng.nextInt(2) == 0) 0 else open[rng.nextInt(open.size)]) else v
        }
    }

    /** [zukHp]: Zuk's hitpoints set to it after the step on which he first stands (zuk_hp in the header), 0 to leave them. */
    private fun play(data: Boolean = false, fights: List<Triple<Long, Double, Int>> = FIGHTS, zukHp: Int = 0): String {
        val out = StringBuilder("zuk rolls $ROLLS fights ${fights.size}${if (zukHp > 0) " zuk_hp $zukHp" else ""}\n")
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        PlayArea.forced = emptyList() // a full world: the arena is a copy of its own the engine makes
        try {
            LockstepTest.lockstep {
                for ((seed, noise, cap) in fights) {
                    var r = g.tool("env_reset", "player" to NAME, "task" to InfernoRl.ZUK_TASK, "seed" to seed)
                    try {
                        val rng = java.util.Random(4747L + seed)
                        Lockstep.onGame {
                            val q = g.p(NAME); val run = Inferno.run(q)!!
                            q.settings.isRunToggled = true
                            Rolls.pair(q, q, ROLLS + seed, 0)
                            Rolls.area(run.regionIds, q)
                            out.append("R $seed ${q.location.x - run.base.x} ${q.location.y - run.base.y} ${S.joinToString(",") { q.skills.getLevel(it).toString() }} ${q.skills.prayerPoints} ")
                                .append("${worn(q)} ${carried(q)} ${q.properties.attackStyle.style} ${Rolls.counters(q)[0]}\n")
                        }.get()
                        var set = zukHp == 0
                        for (i in 0 until cap) {
                            val a = act(r, rng, noise)
                            r = g.tool("env_step", "player" to NAME, "act" to a, "ticks" to 1)
                            Lockstep.onGame {
                                out.append(line(g.p(NAME), a, r)).append('\n')
                                val z = Inferno.run(g.p(NAME))?.zuk?.zuk
                                if (!set && z != null && z.isActive) { z.skills.lifepoints = zukHp; set = true }
                            }.get()
                            if (r["terminated"] == true || r["truncated"] == true) break
                        }
                        if (data && seed == fights.last().first) Lockstep.onGame { zukData(g.p(NAME)) }.get() // after the last fight's last line
                    } finally { g.tool("env_logout", "players" to listOf(NAME)); Lockstep.step(15) }
                }
            }
        } finally { platform.rl.Lean.forced = null }
        return out.toString()
    }

    private fun line(q: Player, a: List<Int>, r: Map<String, Any?>): String {
        val info = r["info"] as Map<String, Any?>
        val run = Inferno.run(q); val base = run?.base ?: q.location
        val t = GameWorld.ticks
        val f = run?.zuk; val z = f?.zuk
        val glyph = f?.glyph
        fun victim(n: NPC) = when (val v = n.properties.combatPulse.getVictim()) { null -> "-"; q -> "p"; glyph -> "g"; else -> v.id.toString() }
        val npcs = run?.let { (it.monsters + (f?.minions ?: emptyList()) + listOfNotNull(z)).distinct().filter { n -> n.isActive } }
            ?.joinToString(";") { n -> "${n.id}:${n.skills.lifepoints}:${n.location.x - base.x}:${n.location.y - base.y}:${victim(n)}" }?.ifEmpty { "-" } ?: "-"
        val fight = if (f == null) "-" else listOf(z?.skills?.lifepoints ?: 0, f.nextAttack - t, glyph?.let { it.location.x - base.x } ?: -1, f.glyphDir, f.glyphPause,
            f.setAt - t, if (f.setPaused) 1 else 0, if (f.jadCalled) 1 else 0, if (f.enraged) 1 else 0).joinToString(",")
        val obs = (r["obs"] as Map<String, List<Double>>).values.flatten() + (r["privileged"] as List<Double>)
        val masks = (r["mask"] as Map<String, List<Int>>).values.joinToString(",") { it.joinToString("") }
        return listOf("Z", a.joinToString(","), r["reward"], r["terminated"], r["truncated"], info["dealt"] ?: 0, info["taken"] ?: 0, info["success"],
            q.skills.lifepoints, q.skills.prayerPoints, q.location.x - base.x, q.location.y - base.y, npcs, fight, g.hash(obs), masks).joinToString(" ")
    }

    /** zuk_data.txt: the arena's ground (from its copy's corner, jad_data.txt's cave lines), the kit's items, the npc lines
     *  of Zuk's fight (npc_data.txt's), and the kit's rolls at each of them and theirs at the player at drawn levels and
     *  prayers (jad_data.txt's F lines, Rigour among the prayers). */
    private fun zukData(q: Player) {
        val out = StringBuilder()
        val b = Inferno.run(q)!!.base
        for (x in -1 until 66) {
            var y = -1
            while (y < 66) {
                val cf = core.game.world.map.RegionManager.getClippingFlag(0, b.x + x, b.y + y); val pf = core.game.world.map.RegionManager.getProjectileFlag(0, b.x + x, b.y + y)
                var end = y
                while (end < 65 && core.game.world.map.RegionManager.getClippingFlag(0, b.x + x, b.y + end + 1) == cf && core.game.world.map.RegionManager.getProjectileFlag(0, b.x + x, b.y + end + 1) == pf) end++
                if (cf != 0 || pf != 0) out.append("arena $x $y $end ${Integer.toHexString(cf)} ${Integer.toHexString(pf)}\n")
                y = end + 1
            }
        }
        val ids = ((0 until 14).mapNotNull { q.equipment[it]?.id } + (0 until 28).mapNotNull { q.inventory[it]?.id } + listOf(content.boss.nex.NexIds.ZARYTE_CROSSBOW, 13742, 229)).distinct().sorted()
        for (id in ids) out.append(g.itemLine(id)).append('\n')
        val all = listOf(Inferno.ZUK, Inferno.ZUK_XIL, Inferno.ZUK_ZEK, Inferno.ZUK_JAD, Inferno.ZUK_HURKOT, Inferno.MEJJAK, Inferno.GLYPH).map { g.monster(it) }
        for (n in all) out.append(g.npcData(n))
        val rng = java.util.Random(106L)
        val range = core.game.node.entity.combat.CombatStyle.RANGE.swingHandler; val melee = core.game.node.entity.combat.CombatStyle.MELEE.swingHandler
        val magic = core.game.node.entity.combat.CombatStyle.MAGIC.swingHandler
        repeat(6 * all.size) { k ->
            val n = all[k % all.size]
            q.prayer.reset()
            q.skills.setLevel(Skills.RANGE, 99 + rng.nextInt(14)); q.skills.setLevel(Skills.DEFENCE, 80 + rng.nextInt(20))
            for (pr in listOf(core.game.node.entity.player.link.prayer.PrayerType.RIGOR, core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE,
                    core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MISSILES, core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MAGIC)) if (rng.nextInt(2) == 0) pr.toggle(q, true)
            out.append("F ${n.id} ${q.skills.getLevel(Skills.RANGE)} ${q.skills.getLevel(Skills.DEFENCE)} ${q.prayer.active.joinToString(",") { it.ordinal.toString() }.ifEmpty { "-" }} | ")
                .append(listOf(range.calculateAccuracy(q), range.calculateDefence(n, q), range.calculateHit(q, n, 1.0), range.calculateHit(q, n, 1.15),
                    melee.calculateAccuracy(n), range.calculateAccuracy(n), magic.calculateAccuracy(n), melee.calculateDefence(q, n), range.calculateDefence(q, n), magic.calculateDefence(q, n)).joinToString(" ")).append('\n')
        }
        q.prayer.reset()
        g.hold("zuk_data.txt", out.toString())
    }

    @Test fun zuksFightReplaysFromItsSeedAndIsTheGoldenFile() {
        val first = play(data = true)
        val again = play().lines()
        val lines = first.lines()
        val at = lines.indices.firstOrNull { lines[it] != again.getOrNull(it) }
        assertEquals(lines.getOrNull(at ?: 0), again.getOrNull(at ?: 0), "the second play's line ${(at ?: 0) + 1} differs: the fight does not replay from its seed")
        assertEquals(lines.size, again.size, "the second play's length")
        g.hold("zuk.txt", first)
    }

    @Test fun theMejJakPhaseReplaysFromItsSeedAndIsTheGoldenFile() {
        val first = play(fights = MEJJAK, zukHp = MEJJAK_HP)
        assertEquals(first, play(fights = MEJJAK, zukHp = MEJJAK_HP), "the MejJak fights do not replay from their seeds")
        g.hold("zuk_mejjak.txt", first)
        // every fight enraged: a Z line's fight column ends with the enrage
        val enraged = first.split("\nR ").drop(1).count { f -> f.lines().any { it.startsWith("Z ") && it.split(" ")[13].endsWith(",1") } }
        assertEquals(MEJJAK.size, enraged, "the MejJak fights that reach the enrage (Zuk at 240)")
    }
}
