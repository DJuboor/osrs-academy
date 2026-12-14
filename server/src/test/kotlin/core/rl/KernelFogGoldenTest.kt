package core.rl

import content.minigame.fistofguthix.FistOfGuthix as FoG
import content.minigame.fistofguthix.FogMatch
import content.minigame.fistofguthix.FogRules
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.system.config.ItemConfigParser
import core.game.system.config.ServerConfigParser
import core.game.world.map.RegionManager
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import platform.rl.Fog
import java.io.File

/**
 * Fist of Guthix's golden files: server/src/test/kernel-golden/fog.txt (forced-roll matches in the `fog` space, each tick's
 * state of each side), fog_shape.txt (each side's protected column where it is not 0: its step, its agent, the value)
 * and fog_data.txt (the arena's ground, the game's items, the game's numbers), in a JVM of their own
 * (the test-order trap: a class's logins and zones beside the duel's files would move them). -Dkernel.regen=1 writes them.
 */
class KernelFogGoldenTest {
    companion object {
        init { KernelGoldenTest } // its setup: ReplayTest's accounts and listeners, the specials, the spells, the equip handler
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        /** Each pair's two kits (null: drawn) and its share of heads drawn at random (the rest by [plan]). */
        private val PAIRS = listOf(Triple("main", "tribrid", 0.0), Triple("nh", "pure", 0.15), Triple(null, null, 0.4))
        private const val STEPS = 1100 // these plans' matches last about 230 steps: each pair plays several, and starts over between them
        private const val ROLLS = 20261205L
        /** The arena's ground the kernel reads, from the Fist: [-56, 58) x [-56, 56). */
        val GROUND = intArrayOf(-56, 58, -56, 56)
    }

    private val k = KernelGoldenTest()

    /** A step's acts for one side: mostly the game's way (the hunted takes and wields a stone, gathers by the Fist, shelters
     *  when hurt; the hunter fights in a style held a while), [noise] of the time every head drawn from what is open. */
    private fun plan(r: Map<String, Any?>, rng: java.util.Random, noise: Double, style: Int): List<Int> {
        @Suppress("UNCHECKED_CAST") val m = r["mask"] as Map<String, List<Int>>
        @Suppress("UNCHECKED_CAST") val obs = r["obs"] as Map<String, List<Double>>
        fun c(e: String, col: String) = obs[e]!![Fog.OBS.first { it.name == e }.columns.indexOf(col)]
        fun ok(h: String, i: Int) = m[h]!![i] == 1
        fun open(h: String) = m[h]!!.withIndex().filter { it.index > 0 && it.value == 1 }.map { it.index }
        val a = HashMap<String, Int>()
        if (rng.nextDouble() < noise) {
            for (h in Fog.HEADS.keys) open(h).takeIf { it.isNotEmpty() && rng.nextInt(3) > 0 }?.let { a[h] = it[rng.nextInt(it.size)] }
        } else {
            val hp = c("self", "hitpoints")
            if (c("game", "hunted") == 1.0) {
                when {
                    hp < 0.25 && ok("fog", 5) -> a["fog"] = 5
                    c("game", "in_house") == 1.0 -> a["fog"] = if (rng.nextInt(4) == 0) 4 else if (rng.nextInt(3) == 0) 3 else 0
                    c("self", "stone_worn") == 1.0 -> when {
                        hp < 0.4 && ok("fog", 3) -> a["fog"] = 3
                        hp < 0.4 && ok("move", 10) && rng.nextInt(2) == 0 -> a["move"] = 10
                        ok("fog", 6) && rng.nextInt(80) == 0 -> a["fog"] = 6
                        c("game", "fist_distance") > 2 / 48.0 && ok("move", 9) -> a["move"] = 9
                        ok("move", 1) && rng.nextInt(6) == 0 -> a["move"] = 1 + rng.nextInt(8)
                    }
                    ok("fog", 2) -> a["fog"] = 2
                    ok("fog", 1) -> a["fog"] = 1
                    ok("move", 11) -> a["move"] = 11
                }
                if (c("self", "stone_worn") == 0.0 && c("game", "in_house") == 0.0 && c("opponent", "distance") in 0.001..0.05 && ok("attack", 3) && rng.nextInt(4) == 0) { a["attack"] = 3; a["melee"] = 1 }
            } else {
                if (hp < 0.4 && ok("fog", 5)) a["fog"] = 5
                val s = if (ok("attack", style)) style else open("attack").firstOrNull() ?: 0
                if (s > 0) { a["attack"] = s; if (s == 3) a["melee"] = open("melee").let { if (it.size > 1 && rng.nextInt(5) == 0) it[rng.nextInt(it.size)] else it.first() }; if (s == 1) a["mage"] = open("mage").let { it[rng.nextInt(it.size)] } }
                else if (c("opponent", "visible") == 0.0 && ok("move", 9) && rng.nextInt(3) == 0) a["move"] = 9
                if (ok("fog", 6) && rng.nextInt(300) == 0) a["fog"] = 6
            }
            if (rng.nextInt(15) == 0) open("prayer").takeIf { it.isNotEmpty() }?.let { a["prayer"] = it[rng.nextInt(it.size)] }
            if (ok("fog", 7) && a["fog"] == null) a["fog"] = 7
        }
        if (a["attack"] != 3) a.remove("melee") else if (a["melee"] == null) a["melee"] = open("melee").firstOrNull() ?: 1
        if (a["attack"] != 1) a.remove("mage") else if (a["mage"] == null) a["mage"] = open("mage").firstOrNull() ?: 1
        return Fog.HEADS.keys.map { a[it] ?: 0 }
    }

    private fun line(i: Int, r: Map<String, Any?>, act: List<Int>?, q: Player): String {
        @Suppress("UNCHECKED_CAST") val info = r["info"] as? Map<String, Any?> ?: emptyMap()
        @Suppress("UNCHECKED_CAST") val obs = r["obs"] as Map<String, List<Double>>
        @Suppress("UNCHECKED_CAST") val mask = r["mask"] as Map<String, List<Int>>
        val m = FogMatch.of(q)
        return listOf("A", i, act?.joinToString(",") ?: "-", r["reward"] ?: 0.0, r["terminated"] ?: false, r["truncated"] ?: false,
            info["dealt"] ?: 0, info["taken"] ?: 0, q.skills.lifepoints, q.skills.prayerPoints, q.settings.specialEnergy, q.settings.runEnergy,
            q.location.x - FoG.FIST.x, q.location.y - FoG.FIST.y, q.equipment[3]?.id ?: 0, m?.let { "${it.phase.ordinal},${it.round},${it.ticks},${it.charges(q)}" } ?: "-",
            k.hash(obs.values.flatten() + (r["privileged"] as List<Double>)), mask.values.flatten().joinToString("")).joinToString(" ")
    }

    /** What a line leaves out, for finding where a port parts (fog_dbg.txt, not committed): the walking queue, the pulses, the locks. */
    private fun debug(i: Int, q: Player): String {
        val wq = q.walkingQueue
        val dq = core.game.node.entity.impl.WalkingQueue::class.java.getDeclaredField("walkingQueue").apply { isAccessible = true }.get(wq) as java.util.Deque<*>
        val pm = core.game.node.entity.impl.PulseManager::class.java.getDeclaredField("currentPulses").apply { isAccessible = true }.get(q.pulseManager) as Map<*, *>
        val fist = FoG.FIST
        return "D $i t${core.game.world.GameWorld.ticks} at${q.location.x - fist.x},${q.location.y - fist.y} q[${dq.joinToString(";") { (it as core.game.world.map.Point).let { pt -> "${pt.x - fist.x},${pt.y - fist.y},${pt.direction?.ordinal ?: -1}" } }}] mv${wq.isMoving} lk${q.locks.isMovementLocked} " +
            "op${q.interfaceManager.opened?.id ?: -1} pulses ${pm.values.joinToString(",") { it?.javaClass?.name?.substringAfterLast('.') ?: "-" }} fz${platform.rl.Duel.frozen(q)} na${q.properties.combatPulse.getNextAttack() - core.game.world.GameWorld.ticks} sent${q.properties.combatPulse.lastSentAttack} att${q.properties.combatPulse.isAttacking} sp${q.settings.isSpecialToggled}"
    }

    /** The space's contract is JSON a client reads: its dependencies as lists, not Kotlin pairs ("(attack, 3)"). */
    @Test fun theFogContractIsJson() {
        val text = org.json.simple.JSONValue.toJSONString(Fog.contract())
        val back = org.json.simple.parser.JSONParser().parse(text) as Map<*, *>
        val melee = ((back["actions"] as Map<*, *>)["dependencies"] as Map<*, *>)["melee"] as Map<*, *>
        org.junit.jupiter.api.Assertions.assertEquals(listOf(listOf("attack", 3L)), (melee["1"] as Map<*, *>)["require_all"])
    }

    /** The arena is the world's one: a second set's reset while a set fights there is refused with the words
     *  rs_rl.confirm.start waits on, and goes through once that set has left. */
    @Test fun aSecondSetWaitsForTheArena() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep {
            val (a, b) = listOf("kfwa", "kfwb") to listOf("kfwc", "kfwd")
            fun start(names: List<String>) = k.tool("env_reset", "players" to names, "task" to "fog", "seed" to 11L, "rolls" to ROLLS, "kits" to listOf("main", "tribrid"))
            start(a)
            val refused = org.junit.jupiter.api.assertThrows<platform.agent.ToolError> { start(b) }
            org.junit.jupiter.api.Assertions.assertTrue("start the set once it ends" in refused.message!!, refused.message)
            k.tool("env_logout", "players" to a); platform.rl.Lockstep.step(5)
            start(b)
            k.tool("env_logout", "players" to b); platform.rl.Lockstep.step(5)
        }
    }

    @Test fun theFistOfGuthixTicksAreTheGoldenFiles() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep {
            val names = PAIRS.indices.flatMap { listOf("kf${it}a", "kf${it}b") }
            val kits = PAIRS.flatMap { listOf(it.first, it.second) }
            @Suppress("UNCHECKED_CAST")
            var rs = k.tool("env_reset", "players" to names, "task" to "fog", "seed" to 11L, "rolls" to ROLLS, "kits" to kits)["agents"] as List<Map<String, Any?>>
            val out = StringBuilder(); val full = StringBuilder()
            val rng = java.util.Random(5150L)
            out.append("fog pairs ${PAIRS.size} steps $STEPS rolls $ROLLS kits ${kits.joinToString(",") { it ?: "-" }}\n")
            @Suppress("UNCHECKED_CAST")
            for ((i, r) in rs.withIndex()) out.append("I $i ${((r["info"] as Map<String, Any?>)["rolls"] as List<Int>).joinToString(" ")} ${k.p(names[i]).index}\n")
            val dbg = StringBuilder(); val shape = StringBuilder(); var at = 0
            fun emit(acts: List<List<Int>?>) { for ((i, n) in names.withIndex()) { out.append(line(i, rs[i], acts[i], k.p(n))).append('\n')
                @Suppress("UNCHECKED_CAST") (((rs[i]["info"] as? Map<String, Any?>)?.get("shape") as? Map<String, Any?>)?.get("protected") as? Double)?.let { if (it != 0.0) shape.append("$at $i $it\n") }
                dbg.append(debug(i, k.p(n))).append('\n')
                @Suppress("UNCHECKED_CAST") full.append((rs[i]["obs"] as Map<String, List<Double>>).values.flatten().plus(rs[i]["privileged"] as List<Double>).joinToString(" ") { it.toFloat().toString() }).append('\n') }
                at++ }
            emit(names.map { null })
            var done = BooleanArray(names.size)
            val styles = IntArray(names.size) { 1 + rng.nextInt(3) }
            try {
                repeat(STEPS) { step ->
                    if (step % 40 == 0) for (i in names.indices) styles[i] = 1 + rng.nextInt(3)
                    val acts = names.indices.map { i -> if (done[i]) null else plan(rs[i], rng, PAIRS[i / 2].third, styles[i]) }
                    @Suppress("UNCHECKED_CAST")
                    rs = k.tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                    val ended = BooleanArray(names.size) { i -> rs[i]["terminated"] == true || rs[i]["truncated"] == true }
                    done = BooleanArray(names.size) { i -> ended[i] || ended[i xor 1] }
                    emit(acts)
                }
                if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "fog_full.txt").writeText(full.toString()); File(KernelGoldenTest.dir, "fog_dbg.txt").writeText(dbg.toString()) } // not committed
                k.hold("fog.txt", out.toString())
                k.hold("fog_shape.txt", shape.toString())
                k.hold("fog_data.txt", data())
            } finally { k.tool("env_logout", "players" to names) }
        }
    }

    /** The arena's ground from the Fist, the game's items, and its numbers (FogRules, the free tiles it lands players on). */
    private fun data(): String {
        val out = StringBuilder()
        val z = FoG.FIST.z
        for (x in GROUND[0] until GROUND[1]) {
            var y = GROUND[2]
            while (y < GROUND[3]) {
                val ax = FoG.FIST.x + x; val ay0 = FoG.FIST.y
                val cf = RegionManager.getClippingFlag(z, ax, ay0 + y); val pf = RegionManager.getProjectileFlag(z, ax, ay0 + y)
                var end = y
                while (end < GROUND[3] - 1 && RegionManager.getClippingFlag(z, ax, ay0 + end + 1) == cf && RegionManager.getProjectileFlag(z, ax, ay0 + end + 1) == pf) end++
                if (cf != 0 || pf != 0) out.append("fog $x $y $end ${Integer.toHexString(cf)} ${Integer.toHexString(pf)}\n")
                y = end + 1
            }
        }
        for (id in (FoG.STONES.toList() + listOf(FoG.BANDAGES, FoG.TELE_ORB, FoG.ELEMENTAL_RUNE, FoG.CATALYTIC_RUNE)).sorted()) {
            out.append(k.itemLine(id)).append('\n')
            out.append("more $id ${ItemDefinition.forId(id).getConfiguration(ItemConfigParser.WEIGHT, 0.0)} - 0\n")
        }
        // the numbers: a packet and its drain and hurt by distance, the tokens and ratings, the tiles the game lands players on
        for (d in 0..60) out.append("P $d ${FogRules.packet(d)} ${FogRules.drain(FogRules.packet(d))} ${FogRules.hurt(FogRules.packet(d))}\n")
        for (c in listOf(0, 1, 10, 216, 217, 999, 1000, 2500, 4999, 5000)) for (t in listOf(0, 500, 1188, 2376))
            out.append("T $c $t ${FogRules.winnerTokens(c, t)} ${FogRules.loserTokens(c)} ${FogRules.ratingWon(c)} ${FogRules.ratingLost(c)}\n")
        for ((a, b) in FoG.DISPENSERS) for (d in listOf(a, b)) out.append("S ${d.x - FoG.FIST.x} ${d.y - FoG.FIST.y} ${FoG.startBeside(d).let { "${it.x - FoG.FIST.x} ${it.y - FoG.FIST.y}" }}\n")
        for (dx in -6..6) for (dy in -6..6) for (r in listOf(3, 4)) FoG.freeNear(FoG.FIST.transform(dx, dy, 0), r).let { out.append("N $dx $dy $r ${it.x - FoG.FIST.x} ${it.y - FoG.FIST.y}\n") }
        return out.toString()
    }
}
