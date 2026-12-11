package core.rl

import core.game.node.entity.player.Player
import core.game.system.config.ServerConfigParser
import core.game.world.map.RegionManager
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import platform.rl.Duel
import platform.rl.Pit
import java.io.File

/**
 * The TzHaar Fight Pit's golden files: server/src/test/kernel-golden/pit.txt (forced-roll rounds in the `pit` space, each
 * tick's state of each player) and pit_data.txt (the pit's ground), in a JVM of their own. -Dkernel.regen=1 writes them.
 */
class KernelPitGoldenTest {
    companion object {
        init { KernelGoldenTest }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        /** Each round's players' kits (null: drawn) and the share of heads drawn at random (the rest by [plan]). */
        private val ROUNDS = listOf(listOf("main", "nh", "tribrid", "pure") to 0.1, listOf(null, null, null) to 0.3, listOf("tribrid", "nh", null, "main", null, "nh") to 0.15)
        private const val STEPS = 900
        private const val ROLLS = 20261208L
    }

    private val k = KernelGoldenTest()

    /** A step's acts for one player: now and then a new focus among those open, walk at it, fight in a style held a
     *  while, eat and drink when hurt; [noise] of the time every head drawn from what is open. */
    private fun plan(r: Map<String, Any?>, rng: java.util.Random, noise: Double, style: Int): List<Int> {
        @Suppress("UNCHECKED_CAST") val m = r["mask"] as Map<String, List<Int>>
        @Suppress("UNCHECKED_CAST") val obs = r["obs"] as Map<String, List<Double>>
        fun ok(h: String, i: Int) = m[h]!![i] == 1
        fun open(h: String) = m[h]!!.withIndex().filter { it.index > 0 && it.value == 1 }.map { it.index }
        val a = HashMap<String, Int>()
        if (rng.nextDouble() < noise) {
            for (h in Pit.HEADS.keys) open(h).takeIf { it.isNotEmpty() && rng.nextInt(3) > 0 }?.let { a[h] = it[rng.nextInt(it.size)] }
        } else {
            val hp = obs["self"]!![0]
            if (rng.nextInt(25) == 0) open("target").takeIf { it.isNotEmpty() }?.let { a["target"] = it[rng.nextInt(it.size)] }
            val dist = obs["opponent"]!![11] // the focus's distance / 10
            if (dist > 0.7 && ok("walk", 9)) a["walk"] = 9
            else {
                val s = if (ok("attack", style)) style else open("attack").firstOrNull() ?: 0
                if (s > 0) { a["attack"] = s; if (s == 3) a["melee"] = open("melee").let { if (it.size > 1 && rng.nextInt(5) == 0) it[rng.nextInt(it.size)] else it.first() }; if (s == 1) a["mage"] = open("mage").let { it[rng.nextInt(it.size)] } }
                if (ok("walk", 1) && rng.nextInt(12) == 0) a["walk"] = 1 + rng.nextInt(11)
            }
            if (hp < 0.5 && ok("food", 1)) a["food"] = 1
            if (hp < 0.35 && ok("karambwan", 1)) a["karambwan"] = 1
            if (rng.nextInt(10) == 0) open("potion").takeIf { it.isNotEmpty() }?.let { a["potion"] = it[rng.nextInt(it.size)] }
            if (rng.nextInt(15) == 0) open("prayer").takeIf { it.isNotEmpty() }?.let { a["prayer"] = it[rng.nextInt(it.size)] }
        }
        if (a["attack"] != 3) a.remove("melee") else if (a["melee"] == null) a["melee"] = open("melee").firstOrNull() ?: 1
        if (a["attack"] != 1) a.remove("mage") else if (a["mage"] == null) a["mage"] = open("mage").firstOrNull() ?: 1
        return Pit.HEADS.keys.map { a[it] ?: 0 }
    }

    private fun line(i: Int, r: Map<String, Any?>, act: List<Int>?, q: Player, seats: List<Player>): String {
        @Suppress("UNCHECKED_CAST") val info = r["info"] as? Map<String, Any?> ?: emptyMap()
        @Suppress("UNCHECKED_CAST") val obs = r["obs"] as Map<String, List<Double>>
        @Suppress("UNCHECKED_CAST") val mask = r["mask"] as Map<String, List<Int>>
        val pc = q.properties.combatPulse
        return listOf("A", i, act?.joinToString(",") ?: "-", r["reward"] ?: 0.0, r["terminated"] ?: false, r["truncated"] ?: false,
            info["dealt"] ?: 0, info["taken"] ?: 0, q.skills.lifepoints, q.skills.prayerPoints, q.settings.specialEnergy, q.settings.runEnergy,
            q.location.x, q.location.y, q.equipment[3]?.id ?: 0, seats.indexOf(Duel.partner(q)), if (pc.isAttacking) seats.indexOf(pc.getVictim()) else -1,
            if (Pit.inRound(q)) 1 else 0, k.hash(obs.values.flatten() + (r["privileged"] as List<Double>)), mask.values.flatten().joinToString(""),
            k.hash((q.inventory.toArray().toList() + q.equipment.toArray().toList()).flatMap { listOf((it?.id ?: 0).toDouble(), (it?.amount ?: 0).toDouble()) })).joinToString(" ")
    }

    @Test fun thePitContractIsJson() {
        val text = org.json.simple.JSONValue.toJSONString(Pit.contract())
        org.json.simple.parser.JSONParser().parse(text)
        // research/rl/contract.json's pit task and space (env_contract's), for the trainers that read the contract file
        @Suppress("UNCHECKED_CAST") val task = (platform.rl.Space.contract()["tasks"] as List<Map<String, Any?>>).first { it["name"] == "pit" }
        if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "pit_contract.json").writeText(org.json.simple.JSONValue.toJSONString(mapOf("task" to task, "space" to Pit.contract()))) }
    }

    @Test fun theFightPitTicksAreTheGoldenFiles() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        val out = StringBuilder(); val full = StringBuilder()
        LockstepTest.lockstep { for ((n, round) in ROUNDS.withIndex()) {
            val (kits, noise) = round
            val names = kits.indices.map { "kp$n$it" }
            @Suppress("UNCHECKED_CAST")
            var rs = k.tool("env_reset", "players" to names, "task" to "pit", "seed" to 11L, "rolls" to ROLLS + n, "kits" to kits)["agents"] as List<Map<String, Any?>>
            val rng = java.util.Random(5252L + n)
            out.append("pit round $n players ${names.size} steps $STEPS rolls ${ROLLS + n} kits ${kits.joinToString(",") { it ?: "-" }}\n")
            @Suppress("UNCHECKED_CAST")
            for ((i, r) in rs.withIndex()) out.append("I $i ${((r["info"] as Map<String, Any?>)["rolls"] as List<Int>).joinToString(" ")} ${k.p(names[i]).index}\n")
            val seats = names.map { k.p(it) }
            fun emit(acts: List<List<Int>?>) { for ((i, nm) in names.withIndex()) { out.append(line(i, rs[i], acts[i], k.p(nm), seats)).append('\n')
                @Suppress("UNCHECKED_CAST") full.append((rs[i]["obs"] as Map<String, List<Double>>).values.flatten().plus(rs[i]["privileged"] as List<Double>).joinToString(" ") { it.toFloat().toString() }).append('\n') } }
            emit(names.map { null })
            var done = false
            val styles = IntArray(names.size) { 1 + rng.nextInt(3) }
            try {
                repeat(STEPS) { step ->
                    if (step % 40 == 0) for (i in names.indices) styles[i] = 1 + rng.nextInt(3)
                    val acts = names.indices.map { i -> if (done) null else plan(rs[i], rng, noise, styles[i]) }
                    @Suppress("UNCHECKED_CAST")
                    rs = k.tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                    done = rs.any { it["terminated"] == true || it["truncated"] == true }
                    emit(acts)
                }
            } finally { k.tool("env_logout", "players" to names) }
        } }
        if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "pit_full.txt").writeText(full.toString()) } // not committed
        k.hold("pit.txt", out.toString())
        k.hold("pit_data.txt", data())
    }

    /** The pit's ground (region 9552, the war zone and the lobby) from its south-west corner, and Tokkul (the victor's). */
    private fun data(): String {
        val out = StringBuilder()
        out.append(k.itemLine(6529)).append('\n')
        val (x0, y0) = 2368 to 5120
        for (x in 0 until 64) {
            var y = 0
            while (y < 64) {
                val cf = RegionManager.getClippingFlag(0, x0 + x, y0 + y); val pf = RegionManager.getProjectileFlag(0, x0 + x, y0 + y)
                var end = y
                while (end < 63 && RegionManager.getClippingFlag(0, x0 + x, y0 + end + 1) == cf && RegionManager.getProjectileFlag(0, x0 + x, y0 + end + 1) == pf) end++
                if (cf != 0 || pf != 0) out.append("g $x $y $end ${Integer.toHexString(cf)} ${Integer.toHexString(pf)}\n")
                y = end + 1
            }
        }
        return out.toString()
    }
}
