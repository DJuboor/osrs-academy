package core.rl

import content.minigame.inferno.Inferno
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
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
 *
 * inferno.txt: the whole Inferno (the `inferno` task) from the waves of [WAVES], played by [InfernoPlan]: its R lines end
 * with the start wave and whether each monster of the waves before Zuk's is set to 1 hitpoint after the step on which it
 * first stands (so a fight clears wave after wave: wave 66's collapse, Zuk's coming), its Z lines with the run's wave and the
 * supports' hitpoints. inferno_data.txt: the arena's ground with the three supports standing, their south-west tiles,
 * the waves' npc lines and their rolls at the player (infernoData).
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
        /** inferno.txt's fights: seed, noise, step cap, start wave, weak (each monster before Zuk's wave back at 1 hitpoint after each step).
         *  Waves 1 on (bats, the first Nibs' chewing), the nibbler wave 8, an ImKot's dig (9-16), the Xil's (18-33), the
         *  Zek's raises (35-65), the nibbler wave 3's Nibs left to chew their support down, wave 66 cleared on through 67 and 68 into Zuk's wave,
         *  67's five healers, 68's three Jads. */
        private val WAVES = listOf(Start(11L, 0.0, 1500, 1), Start(12L, 0.0, 400, 8), Start(13L, 0.1, 600, 12), Start(14L, 0.0, 600, 16),
            Start(15L, 0.0, 600, 24), Start(16L, 0.2, 500, 31), Start(17L, 0.0, 600, 42), Start(18L, 0.0, 600, 57), Start(19L, 0.0, 400, 3, nibs = true),
            Start(20L, 0.0, 300, 66, weak = true), Start(21L, 0.0, 500, 67, weak = true), Start(27L, 0.0, 600, 68, weak = true))
    }

    /** An inferno.txt fight's start; [nibs]: the plan leaves the Nibs to chew their support down. */
    data class Start(val seed: Long, val noise: Double, val cap: Int, val wave: Int, val weak: Boolean = false, val nibs: Boolean = false)

    private val g = KernelGoldenTest()
    /** A loadouts' file's whole rows, then the player's two generators, written with a regen alone. */
    internal val full = StringBuilder()

    private fun worn(q: Player) = (0 until 14).joinToString(",") { s -> q.equipment[s]?.let { "${it.id}x${it.amount}" } ?: "0" }
    private fun carried(q: Player) = (0 until 28).joinToString(",") { s -> q.inventory[s]?.let { "${it.id}x${it.amount}" } ?: "0" }

    /** The plan's act, each head now and then a legal draw instead, at [noise]. */
    private fun act(r: Map<String, Any?>, rng: java.util.Random, noise: Double, plan: List<Int> = ZukPlan.act(r, true), kits: Boolean = false): List<Int> {
        val m = r["mask"] as Map<String, List<Int>>
        val self = (r["obs"] as Map<String, List<Double>>)["self"]!!; val cols = InfernoRl.OBS.first { it.name == "self" }.columns
        val own = if (kits) KernelCavesGoldenTest().loadout(m, rng, self[cols.indexOf("hitpoints")], self[cols.indexOf("prayer")]) else emptyMap()
        val heads = platform.rl.LoadoutHeads.HEADS.keys.map { own[it] ?: 0 }
        return InfernoRl.HEADS.keys.zip(if (kits) plan.take(9) + heads else plan.take(9)).map { (h, v) ->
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

    /** inferno.txt: [WAVES] on the `inferno` task, each from its wave; inferno_data.txt with the first fight's arena. With
     *  [kits], a loadout a fight of [fights] (env_reset's kits; "own" the fixture's own) at the Bench's dials, every head open to the plan. */
    internal fun waves(data: Boolean = false, fights: List<Start> = WAVES, kits: List<String> = emptyList()): String {
        val out = StringBuilder("inferno rolls $ROLLS fights ${fights.size}${if (kits.isNotEmpty()) " kits" else ""}\n")
        val dials = arrayOf<Pair<String, Any>>("attack_speed" to 2.0, "bolt_effects" to 2.0, "rune_saving" to 0.5, "xp" to 1.0, "close_in" to true)
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        PlayArea.forced = emptyList()
        try {
            LockstepTest.lockstep {
                for ((n, f) in fights.withIndex()) {
                    val kit = kits.getOrNull(n)
                    var r = g.tool("env_reset", *(arrayOf<Pair<String, Any>>("player" to NAME, "task" to InfernoRl.RUN_TASK, "seed" to f.seed, "wave" to f.wave) +
                        (if (kit != null) arrayOf<Pair<String, Any>>("kits" to listOf(kit.takeIf { it != "own" })) + dials else emptyArray())))
                    try {
                        val rng = java.util.Random(4747L + f.seed)
                        Lockstep.onGame {
                            val q = g.p(NAME); val run = Inferno.run(q)!!
                            q.settings.isRunToggled = true
                            Rolls.pair(q, q, ROLLS + f.seed, 0)
                            Rolls.area(run.regionIds, q)
                            out.append("R ${f.seed} ${q.location.x - run.base.x} ${q.location.y - run.base.y} ${S.joinToString(",") { q.skills.getLevel(it).toString() }} ${q.skills.prayerPoints} ")
                                .append("${worn(q)} ${carried(q)} ${q.properties.attackStyle.style} ${Rolls.counters(q)[0]} ${f.wave} ${if (f.weak) 1 else 0}${if (kit != null) " $kit" else ""}\n")
                            if (data && f == WAVES.first()) infernoData(q)
                        }.get()
                        for (i in 0 until f.cap) {
                            val a = act(r, rng, f.noise, InfernoPlan.act(r, f.nibs), kit != null)
                            r = g.tool("env_step", "player" to NAME, "act" to a, "ticks" to 1)
                            Lockstep.onGame {
                                val q = g.p(NAME)
                                out.append(line(q, a, r, whole = true, kits = kit != null)).append('\n')
                                val run = Inferno.run(q)
                                if (f.weak && run != null && run.wave < 69) for (n in run.monsters) if (n.isActive && n.skills.lifepoints > 1) n.skills.lifepoints = 1
                            }.get()
                            if (r["terminated"] == true || r["truncated"] == true) break
                        }
                    } finally { g.tool("env_logout", "players" to listOf(NAME)); Lockstep.step(15) }
                }
            }
        } finally { platform.rl.Lean.forced = null }
        return out.toString()
    }

    private fun line(q: Player, a: List<Int>, r: Map<String, Any?>, whole: Boolean = false, kits: Boolean = false): String {
        val info = r["info"] as Map<String, Any?>
        val run = Inferno.run(q); val base = run?.base ?: q.location
        val t = GameWorld.ticks
        val f = run?.zuk; val z = f?.zuk
        val glyph = f?.glyph
        fun victim(n: NPC) = when (val v = n.properties.combatPulse.getVictim()) { null -> "-"; q -> "p"; glyph -> "g"; else -> v.id.toString() }
        val npcs = run?.let { (it.monsters + (f?.minions?.filter { n -> f.alive(n) } ?: emptyList()) + listOfNotNull(z)).distinct().filter { n -> n.isActive } }
            ?.joinToString(";") { n -> "${n.id}:${n.skills.lifepoints}:${n.location.x - base.x}:${n.location.y - base.y}:${victim(n)}" }?.ifEmpty { "-" } ?: "-"
        val fight = if (f == null) "-" else listOf(z?.skills?.lifepoints ?: 0, f.nextAttack - t, glyph?.let { it.location.x - base.x } ?: -1, f.glyphDir, f.glyphPause,
            f.setAt - t, if (f.setPaused) 1 else 0, if (f.jadCalled) 1 else 0, if (f.enraged) 1 else 0).joinToString(",")
        // the task's own kit as its files hold it: no loadout and build entries, no head after the tile head
        val left = if (kits) emptySet() else platform.rl.LoadoutHeads.HEADS.keys + setOf(platform.rl.LoadoutHeads.ENTRY, platform.rl.BuildView.ENTRY)
        val obs = (r["obs"] as Map<String, List<Double>>).filterKeys { it !in left }.values.flatten() + (r["privileged"] as List<Double>)
        if (kits && KernelGoldenTest.regen) full.append(obs.joinToString(" ") { it.toFloat().toString() }).append(" ${platform.rl.Rolls.of(q)?.r?.s} ${platform.rl.Rolls.of(q)?.m?.s}").append('\n')
        val masks = (r["mask"] as Map<String, List<Int>>).filterKeys { it !in left }.values.joinToString(",") { it.joinToString("") }
        val cols = listOf("Z", a.joinToString(","), r["reward"], r["terminated"], r["truncated"], info["dealt"] ?: 0, info["taken"] ?: 0, info["success"],
            q.skills.lifepoints, q.skills.prayerPoints, q.location.x - base.x, q.location.y - base.y, npcs, fight, g.hash(obs), masks)
        if (!whole) return cols.joinToString(" ")
        val supports = run?.supports?.joinToString(",") { it.npc.skills.lifepoints.toString() }?.ifEmpty { "-" } ?: "-"
        return (cols + listOf(run?.wave ?: "-", supports)).joinToString(" ")
    }

    /** inferno_data.txt: the arena's ground with the supports standing (zuk_data.txt's arena lines, as `pillars` lines),
     *  the supports' south-west tiles from the copy's corner, the waves' npc lines (npc_data.txt's), their death sequences (caves_data.txt's death lines) and their rolls at the
     *  player in the kit at drawn levels and prayers (zuk_data.txt's F lines). */
    private fun infernoData(q: Player) {
        val out = StringBuilder()
        val run = Inferno.run(q)!!; val b = run.base
        for (x in -1 until 66) {
            var y = -1
            while (y < 66) {
                val cf = core.game.world.map.RegionManager.getClippingFlag(0, b.x + x, b.y + y); val pf = core.game.world.map.RegionManager.getProjectileFlag(0, b.x + x, b.y + y)
                var end = y
                while (end < 65 && core.game.world.map.RegionManager.getClippingFlag(0, b.x + x, b.y + end + 1) == cf && core.game.world.map.RegionManager.getProjectileFlag(0, b.x + x, b.y + end + 1) == pf) end++
                if (cf != 0 || pf != 0) out.append("pillars $x $y $end ${Integer.toHexString(cf)} ${Integer.toHexString(pf)}\n")
                y = end + 1
            }
        }
        for (s in run.supports) out.append("support ${s.sw.x - b.x} ${s.sw.y - b.y}\n")
        val all = listOf(Inferno.NIB, Inferno.MEJRAH, Inferno.AK, Inferno.AK_MEJ, Inferno.AK_XIL, Inferno.AK_KET, Inferno.IMKOT, Inferno.XIL, Inferno.ZEK,
            Inferno.JAD, Inferno.HURKOT, Inferno.SUPPORT).map { g.monster(it) }
        for (n in all) out.append(g.npcData(n))
        for (n in all + listOf(Inferno.ZUK_XIL, Inferno.ZUK_ZEK, Inferno.ZUK_JAD, Inferno.ZUK_HURKOT, Inferno.MEJJAK).map { g.monster(it) }) out.append("death ${n.id} ${n.properties.deathAnimation.duration.let { if (it < 1 || it > 30) 6 else it }}\n")
        val rng = java.util.Random(107L)
        val range = core.game.node.entity.combat.CombatStyle.RANGE.swingHandler; val melee = core.game.node.entity.combat.CombatStyle.MELEE.swingHandler
        val magic = core.game.node.entity.combat.CombatStyle.MAGIC.swingHandler
        val (rl, dl) = q.skills.getLevel(Skills.RANGE) to q.skills.getLevel(Skills.DEFENCE)
        repeat(4 * all.size) { k ->
            val n = all[k % all.size]
            q.prayer.reset()
            q.skills.setLevel(Skills.RANGE, 99 + rng.nextInt(14)); q.skills.setLevel(Skills.DEFENCE, 80 + rng.nextInt(20))
            for (pr in listOf(core.game.node.entity.player.link.prayer.PrayerType.RIGOR, core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE,
                    core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MISSILES, core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MAGIC)) if (rng.nextInt(2) == 0) pr.toggle(q, true)
            out.append("F ${n.id} ${q.skills.getLevel(Skills.RANGE)} ${q.skills.getLevel(Skills.DEFENCE)} ${q.prayer.active.joinToString(",") { it.ordinal.toString() }.ifEmpty { "-" }} | ")
                .append(listOf(range.calculateAccuracy(q), range.calculateDefence(n, q), range.calculateHit(q, n, 1.0), range.calculateHit(q, n, 1.15),
                    melee.calculateAccuracy(n), range.calculateAccuracy(n), magic.calculateAccuracy(n), melee.calculateDefence(q, n), range.calculateDefence(q, n), magic.calculateDefence(q, n)).joinToString(" ")).append('\n')
        }
        q.prayer.reset(); q.skills.setLevel(Skills.RANGE, rl); q.skills.setLevel(Skills.DEFENCE, dl)
        g.hold("inferno_data.txt", out.toString())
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

    @Test fun theWholeInfernoReplaysFromItsSeedAndIsTheGoldenFile() {
        val first = waves(data = true)
        val again = waves().lines()
        val lines = first.lines()
        val at = lines.indices.firstOrNull { lines[it] != again.getOrNull(it) }
        assertEquals(lines.getOrNull(at ?: 0), again.getOrNull(at ?: 0), "the second play's line ${(at ?: 0) + 1} differs: the run does not replay from its seed")
        g.hold("inferno.txt", first)
        // the waves' mechanics it reaches: a wave cleared into the next, a support down, Zuk's wave
        val waves = first.lines().filter { it.startsWith("Z ") }.map { it.split(" ")[16] }
        assertTrue(waves.zipWithNext().any { (a, b) -> a != "-" && b != "-" && b.toInt() > a.toInt() }, "no wave cleared")
        assertTrue(waves.contains("69"), "Zuk's wave never came")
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

/**
 * The scripted wave plan (eval only), from the observation alone: Zuk's wave as [ZukPlan]'s, else the overhead against the
 * strongest kind up (a Jad's last swing, magic for a Zek or an Ak, missiles for a Xil or a MejRah, melee for the rest),
 * Rigour on, the nearest monster attacked, the Nibs only when nothing else stands (never with [nibs]), a brew under half
 * hitpoints, a restore under a third of prayer, a ranging dose under 99.
 */
@Suppress("UNCHECKED_CAST")
internal object InfernoPlan {
    private val AGAINST = listOf("jad" to 3, "zek" to 3, "xil" to 2, "imkot" to 1, "ak" to 3, "mejrah" to 2, "akrek_mej" to 3, "akrek_xil" to 2, "akrek_ket" to 1, "hurkot" to 1)

    fun act(r: Map<String, Any?>, nibs: Boolean): List<Int> {
        val obs = r["obs"] as Map<String, List<Double>>
        if (obs["zuk"]!![0] == 1.0) return ZukPlan.act(r, true)
        fun cols(e: String) = InfernoRl.OBS.first { it.name == e }.columns.withIndex().associate { (i, n) -> n to obs[e]!![i] }
        val s = cols("self"); val n = cols("npcs"); val m = r["mask"] as Map<String, List<Int>>
        val a = HashMap<String, Int>()
        a["consume"] = listOf(1 to (s["hitpoints"]!! < 0.5), 2 to (s["prayer"]!! < 0.33), 3 to (s["ranged"]!! < 1.0)).firstOrNull { (k, w) -> w && m["consume"]!![k] == 1 }?.first ?: 0
        if (s["rigour_on"] == 0.0 && m["boost"]!![1] == 1) a["boost"] = 1
        val up = (1..InfernoRl.SLOTS).filter { n["npc${it}_present"] == 1.0 }
        val pray = AGAINST.firstNotNullOfOrNull { (kind, pr) ->
            up.firstOrNull { n["npc${it}_$kind"] == 1.0 }?.let { k ->
                if (kind == "jad") listOf("swing_melee" to 1, "swing_ranged" to 2, "swing_magic" to 3).firstOrNull { n["npc${k}_${it.first}"] == 1.0 }?.second ?: pr else pr
            }
        }
        if (pray != null && s[listOf("", "protect_melee", "protect_missiles", "protect_magic")[pray]] == 0.0 && m["prayer"]!![pray] == 1) a["prayer"] = pray
        val target = up.filter { n["npc${it}_nib"] != 1.0 }.minByOrNull { n["npc${it}_distance"]!! } ?: if (nibs) null else up.minByOrNull { n["npc${it}_distance"]!! }
        if (target != null && m["attack"]!![target] == 1) a["attack"] = target
        return InfernoRl.HEADS.keys.map { a[it] ?: 0 }
    }
}
