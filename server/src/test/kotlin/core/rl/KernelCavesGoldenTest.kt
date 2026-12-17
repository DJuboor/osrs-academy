package core.rl

import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The engine's side of the kernel's whole Fight Cave (research/rl/kernel/src/caves.rs): pvm_survival's `caves` task on
 * forced rolls, every wave's monsters, held against server/src/test/kernel-golden/caves.txt and caves_data.txt as KernelGoldenTest
 * holds Jad's (its helpers, its regen and golden folder). Its own class, so its own JVM on the host's test runs: the caves
 * and logins it makes would shift the lines KernelGoldenTest's other fights record.
 *
 * caves.txt: per phase a P line (its start wave, players, steps, plans); per episode an R line as jad.txt's (the spawn
 * cycle's place, the player as the episode starts, its restore counter) and the start wave; per step and player a C line as
 * jad.txt's J (the act, reward, ends, dealt, taken, success, hitpoints, prayer, the player's tile from the cave's corner,
 * the cave's monsters in its list's order id:hp:x:y:distracted, the row's hash, the masks). caves_data.txt: the cave
 * monsters' npc lines, their death sequences' ticks, the wave table, the spawn places and cycle, and the kit's rolls at
 * each monster and theirs at the player (jad_data.txt's F lines).
 */
@Suppress("UNCHECKED_CAST")
class KernelCavesGoldenTest {
    companion object {
        init { KernelGoldenTest } // its setup: the agent layer, the listeners and handlers the fights reach
        @org.junit.jupiter.api.AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val ROLLS = 20261203L
        /** The cave's monsters (TzhaarFightCaveNPC's ids). */
        private val IDS = listOf(2734, 2735, 2736, 2737, 2738, 2739, 2740, 2741, 2742, 2743, 2744, 2745, 2746, content.area.tzhaar.TzhaarFightCavesPlugin.PALE_KET_ZEK)
        private val S = intArrayOf(Skills.ATTACK, Skills.DEFENCE, Skills.STRENGTH, Skills.HITPOINTS, Skills.RANGE, Skills.PRAYER, Skills.MAGIC)
        /** The overhead held against the strongest kind up (rs_rl.caves' AGAINST): 1 melee, 2 missiles, 3 magic. */
        /** The Italy rock's west wall from the copy's corner: the 2009 wiki's safespot, where Tz-Kek and Yt-MejKot stick on its corners. */
        private val ITALY = 45 to 38
        private val AGAINST = linkedMapOf("ket_zek" to 3, "tok_xil" to 2, "yt_mejkot" to 1, "tz_kek" to 1, "tz_kek_small" to 1, "tz_kih" to 1, "yt_hurkot" to 1)
    }

    /** A phase: the wave its episodes start at, each player's noise (the share of heads drawn instead), its steps; [until]
     *  ends it early once player 0's first episode has ended (a whole run's length is the run's own); a player in [hold]
     *  never attacks (caves-fast-4's wave clock to its cap): it paces a tile north and south of the cave's middle; [kits]: each
     *  player's loadout (env_reset's kits; "own" the cave's own), every head open to the plan. */
    class Phase(val wave: Int, val noise: List<Double>, val steps: Int, val until: Boolean = false, val italy: List<Boolean> = emptyList(),
        val hold: List<Boolean> = emptyList(), val kits: List<String> = emptyList())

    private val g = KernelGoldenTest()

    /** What a loadouts' file is played at: the Bench's attack speed and bolt effects, half the casts free, a world's XP, a
     *  monster stuck on its way walked to. */
    private val KIT_ARGS = arrayOf<Pair<String, Any>>("attack_speed" to 2.0, "bolt_effects" to 2.0, "rune_saving" to 0.5, "xp" to 1.0, "close_in" to true)

    private fun cave(q: Player): content.area.tzhaar.TzhaarFightCavesPlugin? = q.getAttribute(content.area.tzhaar.TzhaarFightCavesPlugin.CAVE, null)
    private fun worn(q: Player) = (0 until 14).joinToString(",") { s -> q.equipment[s]?.let { "${it.id}x${it.amount}" } ?: "0" }
    private fun carried(q: Player) = (0 until 28).joinToString(",") { s -> q.inventory[s]?.let { "${it.id}x${it.amount}" } ?: "0" }

    /** The safespot plan's walk (research/rl/kernel/tests/caves.rs cave_plan): with no monster up, to the Italy rock's west wall
     *  ([ITALY], two-tile moves then one-tile steps); with one, when the terrain view says the foe would melee the player
     *  where it stands, a step to the first tile next to it where it would not and its chase would not end beside the
     *  player, the player's attack still reaching. The head and option, or null (the plan's attack). */
    private fun italyStep(obs: Map<String, List<Double>>, m: Map<String, List<Int>>, empty: Boolean): Pair<String, Int>? {
        val self = platform.rl.Caves.OBS.first { it.name == "self" }.columns
        val me = Math.round(obs["self"]!![self.indexOf("dx")] * 32).toInt() + 32 to Math.round(obs["self"]!![self.indexOf("dy")] * 32).toInt() + 32
        fun t(k: Int, b: Int) = obs["terrain"]!![5 * k + b] > 0.5
        val far = maxOf(Math.abs(ITALY.first - me.first), Math.abs(ITALY.second - me.second))
        val dir = platform.rl.Terrain.COMPASS.indexOf(Integer.signum(ITALY.first - me.first) to Integer.signum(ITALY.second - me.second)) + 1
        if (empty) return if (far > 2 && dir > 0 && m["move"]!![dir] == 1) "move" to dir else if (far > 0 && dir > 0 && m["tile"]!![dir] == 1) "tile" to dir else ("attack" to 0)
        if (t(0, 1)) (1..8).firstOrNull { k -> m["tile"]!![k] == 1 && t(k, 0) && !t(k, 1) && !t(k, 3) && t(k, 4) }?.let { return "tile" to it }
        return null
    }

    /** A loadout's own heads: food under half hitpoints, a restore or prayer dose under 30% prayer, a boost potion now and then,
     *  and a spell that would go out at the plan's target most ticks. */
    internal fun loadout(m: Map<String, List<Int>>, rng: java.util.Random, hp: Double, prayer: Double): Map<String, Int> {
        fun open(h: String, ks: IntRange) = ks.filter { m[h]!![it] == 1 }
        val a = HashMap<String, Int>()
        if (hp < 0.5) { open("food", 1..1).forEach { a["food"] = it }; if (hp < 0.3) open("karambwan", 1..1).forEach { a["karambwan"] = it }; if (a.isEmpty()) open("potion", 1..1).forEach { a["potion"] = it } }
        if (prayer < 0.3 && "potion" !in a) open("potion", 2..6).filter { it == 2 || it == 6 }.firstOrNull()?.let { a["potion"] = it }
        val boosts = open("potion", 3..5)
        if ("potion" !in a && boosts.isNotEmpty() && rng.nextInt(25) == 0) a["potion"] = boosts[rng.nextInt(boosts.size)]
        val spells = open("cast", 1..15)
        if (spells.isNotEmpty() && rng.nextInt(10) < 7) a["cast"] = spells[rng.nextInt(spells.size)]
        return a
    }

    /** A cave act: rs_rl.caves.SurvivalBaseline's plan (against Jad the overhead his swing names, each healer hit once, then
     *  Jad; before him the overhead against the strongest kind up and the nearest monster; Eagle Eye on; a brew under half
     *  hitpoints, a restore under 30% prayer or with Ranged drained, the ranging potion while it raises Ranged), each head
     *  now and then a legal draw instead, at [noise] (the tile head's too when [tiles] opens it). */
    private fun cavesAct(r: Map<String, Any?>, rng: java.util.Random, noise: Double, tiles: Boolean, italy: Boolean = false, hold: Boolean = false, kits: Boolean = false): List<Int> {
        val obs = r["obs"] as Map<String, List<Double>>; val m = r["mask"] as Map<String, List<Int>>
        fun col(e: String, c: String) = obs[e]!![platform.rl.Caves.OBS.first { it.name == e }.columns.indexOf(c)]
        val a = HashMap<String, Int>()
        val slots = platform.rl.Caves.SLOTS
        val up = (1..slots).filter { col("npcs", "npc${it}_present") == 1.0 }
        fun kind(k: Int) = (AGAINST.keys + listOf("jad")).firstOrNull { col("npcs", "npc${k}_$it") == 1.0 }
        val overhead: Int; val target: Int
        if (col("telegraph", "jad_present") == 1.0) {
            overhead = if (col("telegraph", "jad_ranged") == 1.0) 2 else if (col("telegraph", "jad_magic") == 1.0) 3 else if (col("telegraph", "jad_melee") == 1.0) 1 else 0
            target = up.firstOrNull { kind(it) == "yt_hurkot" && col("npcs", "npc${it}_distracted") == 0.0 } ?: up.firstOrNull { kind(it) == "jad" } ?: 0
        } else {
            overhead = up.mapNotNull { AGAINST[kind(it)] }.firstOrNull() ?: 0
            target = up.minByOrNull { col("npcs", "npc${it}_distance") } ?: 0
        }
        val cols = listOf("", "protect_melee", "protect_missiles", "protect_magic")
        if (overhead > 0 && col("self", cols[overhead]) == 0.0 && m["prayer"]!![overhead] == 1) a["prayer"] = overhead
        if (col("self", "boost_on") == 0.0 && m["boost"]!![1] == 1) a["boost"] = 1
        val hp = col("self", "hitpoints")
        a["consume"] = listOf(2 to (hp < 0.5), 1 to (hp < 0.5), 3 to (col("self", "prayer") < 0.3 || col("self", "ranged") < 0.95), 4 to (col("self", "ranged") * 99 < 100))
            .firstOrNull { (k, w) -> w && m["consume"]!![k] == 1 }?.first ?: 0
        val step = if (italy) italyStep(obs, m, up.isEmpty()) else null
        val pace = if (col("self", "dy") < 0) 1 else 5 // north below the middle, else south: its walk never ends, so it never retaliates
        if (hold) { if (m["move"]!![pace] == 1) a["move"] = pace }
        else if (step != null) a[step.first] = step.second
        else if (target > 0 && m["attack"]!![target] == 1) a["attack"] = target
        if (kits) a += loadout(m, rng, hp, col("self", "prayer"))
        return g.survivalHeads(tiles, kits).map { h ->
            val open = m[h]!!.withIndex().filter { it.value == 1 }.map { it.index }
            if (rng.nextDouble() < noise) (if (rng.nextInt(2) == 0) 0 else open[rng.nextInt(open.size)]) else a[h] ?: 0
        }
    }

    /** Forced-roll Fight Cave runs (each player its own cave and generators: Rolls.pair, which its monsters' swings draw from
     *  too): a whole run from wave 1 until player 0's first ends, its noisier and random neighbours dying and starting over,
     *  then runs from Ket-Zek's first wave, then from wave 55 through Jad. */
    @Test fun theWholeCavesTicksAreTheGoldenFiles() {
        // the plan's whole runs end in deaths at waves 51-59 (no brews left: 400 seeds in the kernel, none reached Jad), so
        // the last waves and Jad's coming are a phase of their own from wave 55
        val phases = listOf(Phase(1, listOf(0.0, 0.03, 1.0), 12000, until = true), Phase(31, listOf(0.0, 0.2), 1500), Phase(55, listOf(0.0, 0.1), 2500))
        play(phases, "caves", false)
    }

    /** [phases] of forced-roll caves runs into [file].txt (and its _dbg and _full regen files), the tile head open with
     *  [tiles] (its file's header says so, and each step's whole row and masks are hashed), fight's wave_ticks hashed
     *  with [clock] (caves-fast-4: its header says so); caves_data.txt with the first phase of a run with neither. Each
     *  phase's players' damage taken and kills, summed over its steps. */
    internal fun play(phases: List<Phase>, file: String, tiles: Boolean, clock: Boolean = false): List<List<LongArray>> {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        core.game.activity.ActivityManager.register(content.area.tzhaar.TzhaarFightCavesPlugin())
        val out = StringBuilder(); val dbg = StringBuilder(); val full = StringBuilder()
        val tally = phases.map { p -> List(p.noise.size) { LongArray(2) } }
        val kits = phases.any { it.kits.isNotEmpty() }
        out.append("caves rolls $ROLLS phases ${phases.size}${if (tiles) " tiles" else ""}${if (clock) " clock" else ""}${if (kits) " kits" else ""}\n")
        for ((ph, phase) in phases.withIndex()) {
            val names = phase.noise.indices.map { "kc${ph}x$it" }
            LockstepTest.lockstep {
                repeat(200) { if (!core.game.world.repository.Repository.players.isEmpty()) platform.rl.Lockstep.step(1) }
                var rs = g.tool("env_reset", *(arrayOf<Pair<String, Any>>("players" to names, "task" to platform.rl.Caves.RUN_TASK, "seed" to 7L, "wave" to phase.wave) +
                    (if (tiles) arrayOf<Pair<String, Any>>("tiles" to true) else emptyArray()) + (if (kits) arrayOf<Pair<String, Any>>("kits" to phase.kits.map { k -> k.takeIf { it != "own" } }) + KIT_ARGS else emptyArray())))["agents"] as List<Map<String, Any?>>
                try {
                    val rngs = names.indices.map { java.util.Random(4646L + 100L * ph + it) }
                    val episode = IntArray(names.size)
                    // an episode's start: its generators, its place in the spawn cycle (drawn here: the cave draws it off any pair's rolls), what it starts with
                    fun start(i: Int) = platform.rl.Lockstep.onGame {
                        val q = g.p(names[i]); val seed = ROLLS + 1000L * (ph * 16 + i) + episode[i]++
                        platform.rl.Rolls.pair(q, q, seed, 0)
                        val rot = rngs[i].nextInt(15); q.setAttribute("/save:fc_rotation", rot)
                        val c = cave(q) ?: error("phase $ph player $i stands in no cave (${q.location}); its last ticks:\n${dbg.lines().filter { it.startsWith("$ph $i ") }.takeLast(12).joinToString("\n")}")
                        out.append("R $i $rot ${q.location.x - c.base.x} ${q.location.y - c.base.y} ${S.joinToString(",") { q.skills.getLevel(it).toString() }} ${q.skills.prayerPoints} ${worn(q)} ${carried(q)} ")
                            .append("${q.properties.attackStyle.style} ${if (q.properties.isRetaliating) 1 else 0} ${if (q.settings.isRunToggled) 1 else 0} ${q.settings.runEnergy} ")
                            .append("${KernelGoldenTest.steps(q, c.base)} ${q.locks.isMovementLocked} ${q.locks.isInteractionLocked} ${core.game.world.GameWorld.ticks} ")
                            .append("${q.properties.bonuses.joinToString(",")} ${platform.rl.Rolls.counters(q)[0]} $seed ${q.getAttribute("fc_wave", 0)}${if (kits) " ${phase.kits[i]}" else ""}\n")
                    }.get()
                    fun emit(acts: List<List<Int>?>) = platform.rl.Lockstep.onGame { for ((i, n) in names.withIndex()) {
                        val q = g.p(n); val r = rs[i]; val c = cave(q); val base = c?.base ?: q.location
                        val info = r["info"] as? Map<String, Any?> ?: emptyMap()
                        if (acts[i] != null) {
                            tally[ph][i][0] += (info["taken"] as? Number)?.toLong() ?: 0L
                            tally[ph][i][1] += ((info["events"] as? List<*>)?.count { it == "kill" } ?: 0).toLong()
                        }
                        // a cave monster left idle (the player died that tick) may take a random walk off the world's generator, which no
                        // pair's rolls reach and the kernel does not play: here they stay put
                        c?.activeNPCs?.forEach { it.isWalks = false }
                        val npcs = c?.activeNPCs?.joinToString(";") { x -> "${x.id}:${x.skills.lifepoints}:${x.location.x - base.x}:${x.location.y - base.y}:${if ((x as? content.area.tzhaar.TzhaarFightCaveNPC)?.distracted() == true) 1 else 0}" }?.ifEmpty { "-" } ?: "-"
                        out.append(listOf("C", i, acts[i]?.joinToString(",") ?: "-", r["reward"] ?: 0.0, r["terminated"] ?: false, r["truncated"] ?: false, info["dealt"] ?: 0, info["taken"] ?: 0,
                            info["success"] ?: false, q.skills.lifepoints, q.skills.prayerPoints, q.location.x - base.x, q.location.y - base.y, npcs,
                            *g.survival(r, tiles, clock, kits).toTypedArray()).joinToString(" ")).append('\n')
                        full.append((r["obs"] as Map<String, List<Double>>).values.flatten().plus(r["privileged"] as List<Double>).joinToString(" ") { it.toFloat().toString() }).append('\n')
                        val t = core.game.world.GameWorld.ticks
                        dbg.append("$ph $i t$t ${g.more(q)} q${q.walkingQueue.queue.joinToString(";") { "${it.x - base.x},${it.y - base.y}" }} did:${info["did"].toString().replace(' ', '_')} w${q.getAttribute("fc_wave", -1)} |")
                        for (npc in c?.activeNPCs ?: emptyList()) { val np = npc.properties.combatPulse
                            dbg.append(" ${npc.id}#${npc.index}@${npc.location.x - base.x},${npc.location.y - base.y} hp${npc.skills.lifepoints} v${np.getVictim()?.let { v -> if (v === q) "me" else "${v.id}" } ?: "-"} run${if (np.isRunning) 1 else 0} na${np.getNextAttack() - t} ")
                                .append("dead${if (core.game.node.entity.combat.DeathTask.isDead(npc)) 1 else 0} q${npc.walkingQueue.queue.joinToString(";") { "${it.x - base.x},${it.y - base.y}" }}") }
                        dbg.append(" pv${q.properties.combatPulse.getVictim()?.id ?: -1} gr${platform.rl.Rolls.of(q)?.r?.s} gm${platform.rl.Rolls.of(q)?.m?.s}\n")
                    } }.get()
                    for (i in names.indices) start(i)
                    emit(names.map { null })
                    var done = BooleanArray(names.size)
                    var steps = 0
                    while (steps < phase.steps && !(phase.until && episode[0] > 1)) {
                        val acts = names.indices.map { i -> if (done[i]) null else cavesAct(rs[i], rngs[i], phase.noise[i], tiles, phase.italy.getOrElse(i) { false }, phase.hold.getOrElse(i) { false }, kits) }
                        rs = g.tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                        for (i in names.indices) if (done[i]) start(i)
                        emit(acts)
                        done = BooleanArray(names.size) { i -> rs[i]["terminated"] == true || rs[i]["truncated"] == true }
                        steps++
                    }
                    out.append("P $ph wave ${phase.wave} players ${names.size} steps $steps noise ${phase.noise.joinToString(",")}\n")
                    if (ph == 0 && !tiles && !clock && !kits) platform.rl.Lockstep.onGame { cavesData(g.p(names[0])) }.get()
                } finally { g.tool("env_logout", "players" to names) } // a failure here must not leave players for the next test
            }
        }
        if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "${file}_dbg.txt").writeText(dbg.toString()); File(KernelGoldenTest.dir, "${file}_full.txt").writeText(full.toString()) } // not committed
        g.hold("$file.txt", out.toString())
        return tally
    }

    /** caves_data.txt: the cave monsters' npc lines (npc_data.txt's), each one's death sequence in ticks (DeathTask: its
     *  death animation's, 6 outside 1-30), the wave table (TzhaarFightCavesPlugin.waveNpcs, waves 0-62), the spawn places
     *  and the cycle, and the kit's rolls at each monster and theirs at the player at drawn boosts and prayers. */
    private fun cavesData(q: Player) {
        val out = StringBuilder()
        val all = IDS.map { g.monster(it) }
        for (n in all) out.append("npc ${n.id} ${n.size()} ${n.skills.maximumLifepoints} ${S.joinToString(" ") { n.skills.getLevel(it).toString() }} ${(0 until 15).joinToString(" ") { n.properties.bonuses.getOrElse(it) { 0 }.toString() }} " +
            "${n.properties.attackSpeed} ${n.properties.attackStyle.style} ${n.properties.attackStyle.bonusType} ${n.properties.combatPulse.style.ordinal} ${content.area.tzhaar.TzhaarFightCaveNPC.maxHit(n.id)} " +
            "${if (n.isAggressive) 1 else 0} ${if (n.isPoisonous) 1 else 0} ${n.name.replace(' ', '_')}\n")
        for (n in all) out.append("death ${n.id} ${n.properties.deathAnimation.duration.let { if (it < 1 || it > 30) 6 else it }}\n")
        for (w in 0 until 63) out.append("wave $w ${content.area.tzhaar.TzhaarFightCavesPlugin.waveNpcs(w).joinToString(" ")}\n")
        out.append("spots ${(0 until 5).joinToString(" ") { val l = content.area.tzhaar.TzhaarFightCavesPlugin.SPAWN_LOCATIONS[it]; "${l.x},${l.y}" }}\n")
        out.append("cycle ${(0 until 15).joinToString(" ") { content.area.tzhaar.TzhaarFightCavesPlugin.spawnSpot(it, 0, 0).toString() }}\n")
        val rng = java.util.Random(109L)
        val range = CombatStyle.RANGE.swingHandler; val melee = CombatStyle.MELEE.swingHandler; val magic = CombatStyle.MAGIC.swingHandler
        repeat(6 * all.size) { k ->
            val n = all[k % all.size]
            q.prayer.reset()
            q.skills.setLevel(Skills.RANGE, 99 + rng.nextInt(14)); q.skills.setLevel(Skills.DEFENCE, 80 + rng.nextInt(20))
            for (pr in listOf(PrayerType.EAGLE_EYE, PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MAGIC)) if (rng.nextInt(2) == 0) pr.toggle(q, true)
            out.append("F ${n.id} ${q.skills.getLevel(Skills.RANGE)} ${q.skills.getLevel(Skills.DEFENCE)} ${q.prayer.active.joinToString(",") { it.ordinal.toString() }.ifEmpty { "-" }} | ")
                .append(listOf(range.calculateAccuracy(q), range.calculateDefence(n, q), range.calculateHit(q, n, 1.0), range.calculateHit(q, n, 1.15),
                    melee.calculateAccuracy(n), range.calculateAccuracy(n), magic.calculateAccuracy(n), melee.calculateDefence(q, n), range.calculateDefence(q, n), magic.calculateDefence(q, n)).joinToString(" ")).append('\n')
        }
        q.prayer.reset()
        g.hold("caves_data.txt", out.toString())
    }
}
