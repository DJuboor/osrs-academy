package core.rl

import content.minigame.clanwars.ClanWarSettings
import content.minigame.clanwars.ClanWarsActivityPlugin
import core.game.node.entity.player.Player
import core.game.system.config.ServerConfigParser
import core.game.world.map.RegionManager
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import platform.rl.ClanWarsRl
import platform.rl.Duel
import java.io.File

/**
 * Clan Wars' golden files: server/src/test/kernel-golden/clanwars.txt (forced-roll wars in the `clanwars` space, each
 * tick's state of each player in the war, a knocked-out one's place) and clanwars_data.txt (the arena's ground, Plateau's,
 * from its original map's south-west corner), in a JVM of their own. -Dkernel.regen=1 writes them.
 */
class KernelClanWarsGoldenTest {
    companion object {
        init {
            KernelGoldenTest
            core.game.world.map.zone.ZoneBuilder.configure(core.game.world.map.zone.impl.MultiwayCombatZone.getInstance()) // the field is multi-combat
        }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        /** Each war's kits (null: drawn), the share of heads drawn at random (the rest by [plan]) and its steps. */
        private data class W(val kits: List<String?>, val noise: Double, val steps: Int)
        private val WARS = listOf(W(listOf("main", "nh"), 0.1, 400), W(List(6) { null }, 0.2, 500),
            W(List(40) { null }, 0.1, 600)) // 20 a side, the Bench's war
        private const val ROLLS = 20261301L
    }

    private val k = KernelGoldenTest()

    /** A step's acts for one seat: now and then a new focus among those open, walk at it, fight in a style held a while,
     *  eat and drink when hurt; [noise] of the time every head drawn from what is open. */
    private fun plan(r: Map<String, Any?>, rng: java.util.Random, noise: Double, style: Int): List<Int> {
        @Suppress("UNCHECKED_CAST") val m = r["mask"] as Map<String, List<Int>>
        @Suppress("UNCHECKED_CAST") val obs = r["obs"] as Map<String, List<Double>>
        fun ok(h: String, i: Int) = m[h]!![i] == 1
        fun open(h: String) = m[h]!!.withIndex().filter { it.index > 0 && it.value == 1 }.map { it.index }
        val a = HashMap<String, Int>()
        if (rng.nextDouble() < noise) {
            for (h in ClanWarsRl.HEADS.keys) open(h).takeIf { it.isNotEmpty() && rng.nextInt(3) > 0 }?.let { a[h] = it[rng.nextInt(it.size)] }
        } else {
            val hp = obs["self"]!![0]
            if (rng.nextInt(20) == 0) open("target").takeIf { it.isNotEmpty() }?.let { a["target"] = it[rng.nextInt(it.size)] }
            val dist = obs["opponent"]!![11] // the focus's distance / 10
            if (dist > 0.7 && ok("walk", 9)) a["walk"] = 9
            else if (!ok("walk", 9) && ok("walk", 10)) a["walk"] = 10 // the focus out of view: to the field's middle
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
        return ClanWarsRl.HEADS.keys.map { a[it] ?: 0 }
    }

    /** A seat's line: a fighter's state with its tile on the original map, or a knocked-out seat's place. */
    private fun line(i: Int, r: Map<String, Any?>, act: List<Int>?, q: Player, seats: List<Player>): String {
        @Suppress("UNCHECKED_CAST") val info = r["info"] as? Map<String, Any?> ?: emptyMap()
        @Suppress("UNCHECKED_CAST") val obs = r["obs"] as Map<String, List<Double>>
        @Suppress("UNCHECKED_CAST") val mask = r["mask"] as Map<String, List<Int>>
        val head = listOf("A", i, act?.joinToString(",") ?: "-", r["reward"] ?: 0.0, r["terminated"] ?: false, r["truncated"] ?: false, info["dealt"] ?: 0, info["taken"] ?: 0)
        val out = (info["out"] as? Number)?.toInt() ?: -1
        if (out >= 0 || r["terminated"] == true) return (head + listOf("O", out, (info["success"] ?: false))).joinToString(" ")
        val pc = q.properties.combatPulse
        val w = seats.firstNotNullOfOrNull { s -> s.communication.clan?.clanWar as? ClanWarsActivityPlugin }
        val at = w?.box(ClanWarsRl.ARENA.copy)?.takeIf { it.insideBorder(q.location) }?.let { q.location.transform(ClanWarsRl.ARENA.copy.southWestX - it.southWestX, ClanWarsRl.ARENA.copy.southWestY - it.southWestY, 0) } ?: q.location
        return (head + listOf(q.skills.lifepoints, q.skills.prayerPoints, q.settings.specialEnergy, q.settings.runEnergy, at.x, at.y, q.equipment[3]?.id ?: 0,
            seats.indexOf(Duel.partner(q)), if (pc.isAttacking) seats.indexOf(pc.getVictim()) else -1,
            k.hash(obs.values.flatten() + (r["privileged"] as List<Double>)), mask.values.flatten().joinToString(""),
            k.hash((q.inventory.toArray().toList() + q.equipment.toArray().toList()).flatMap { listOf((it?.id ?: 0).toDouble(), (it?.amount ?: 0).toDouble()) }))).joinToString(" ")
    }

    @Test fun theClanWarsContractIsJson() {
        val text = org.json.simple.JSONValue.toJSONString(ClanWarsRl.contract())
        org.json.simple.parser.JSONParser().parse(text)
        // research/rl/contract.json's clanwars task and space (env_contract's), for the trainers that read the contract file
        @Suppress("UNCHECKED_CAST") val task = (platform.rl.Space.contract()["tasks"] as List<Map<String, Any?>>).first { it["name"] == "clanwars" }
        if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "clanwars_contract.json").writeText(org.json.simple.JSONValue.toJSONString(mapOf("task" to task, "space" to ClanWarsRl.contract()))) }
    }

    @Test fun theWarsTicksAreTheGoldenFiles() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        val out = StringBuilder(); val full = StringBuilder()
        val draws = if (System.getProperty("kernel.draws") != null) StringBuilder() else null // each step's draws (platform.rl.Rolls.draws), for the kernel's KERNEL_DRAWS
        platform.rl.Rolls.draws = draws
        LockstepTest.lockstep { for ((n, war) in WARS.withIndex()) {
            val names = war.kits.indices.map { "kc$n$it" }
            draws?.append("g $n 0\n")
            @Suppress("UNCHECKED_CAST")
            var rs = k.tool("env_reset", "players" to names, "task" to "clanwars", "seed" to 11L, "rolls" to ROLLS + n, "kits" to war.kits)["agents"] as List<Map<String, Any?>>
            val rng = java.util.Random(6262L + n)
            out.append("clanwars war $n players ${names.size} steps ${war.steps} rolls ${ROLLS + n} kits ${war.kits.joinToString(",") { it ?: "-" }}\n")
            @Suppress("UNCHECKED_CAST")
            for ((i, r) in rs.withIndex()) out.append("I $i ${((r["info"] as Map<String, Any?>)["rolls"] as List<Int>).joinToString(" ")} ${k.p(names[i]).index}\n")
            val seats = names.map { k.p(it) }
            fun emit(acts: List<List<Int>?>) { for ((i, nm) in names.withIndex()) { out.append(line(i, rs[i], acts[i], k.p(nm), seats)).append('\n')
                @Suppress("UNCHECKED_CAST") full.append((rs[i]["obs"] as Map<String, List<Double>>).values.flatten().plus(rs[i]["privileged"] as List<Double>).joinToString(" ") { it.toFloat().toString() }).append('\n') } }
            emit(names.map { null })
            var done = false
            val styles = IntArray(names.size) { 1 + rng.nextInt(3) }
            try {
                repeat(war.steps) { step ->
                    if (done) return@repeat
                    if (step % 40 == 0) for (i in names.indices) styles[i] = 1 + rng.nextInt(3)
                    val acts = names.indices.map { i -> plan(rs[i], rng, war.noise, styles[i]) }
                    draws?.append("g $n ${step + 1}\n")
                    @Suppress("UNCHECKED_CAST")
                    rs = k.tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                    done = rs.any { it["terminated"] == true || it["truncated"] == true }
                    emit(acts)
                }
            } finally { k.tool("env_logout", "players" to names); platform.rl.Lockstep.step(2) } // the logouts land before the next war logs in: its seats take the freed indices in seat order, the kernel's tick order
        } }
        if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "clanwars_full.txt").writeText(full.toString()) } // not committed
        platform.rl.Rolls.draws = null
        draws?.let { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "clanwars_draws.txt").writeText(it.toString()) } // not committed
        k.hold("clanwars.txt", out.toString())
        k.hold("clanwars_data.txt", data())
    }

    /** Plateau's ground on a war's copy (its 128 x 64 tiles), from the original map's south-west corner. */
    private fun data(): String {
        val out = StringBuilder()
        val war = ClanWarsActivityPlugin(ClanWarSettings(ClanWarsRl.ARENA, ClanWarsRl.VICTORY)).also { it.configure() }
        val b = war.box(ClanWarsRl.ARENA.copy)
        val (w, h) = (ClanWarsRl.ARENA.copy.northEastX - ClanWarsRl.ARENA.copy.southWestX) to (ClanWarsRl.ARENA.copy.northEastY - ClanWarsRl.ARENA.copy.southWestY)
        for (x in 0 until w) {
            var y = 0
            while (y < h) {
                val cf = RegionManager.getClippingFlag(0, b.southWestX + x, b.southWestY + y); val pf = RegionManager.getProjectileFlag(0, b.southWestX + x, b.southWestY + y)
                var end = y
                while (end < h - 1 && RegionManager.getClippingFlag(0, b.southWestX + x, b.southWestY + end + 1) == cf && RegionManager.getProjectileFlag(0, b.southWestX + x, b.southWestY + end + 1) == pf) end++
                if (cf != 0 || pf != 0) out.append("g $x $y $end ${Integer.toHexString(cf)} ${Integer.toHexString(pf)}\n")
                y = end + 1
            }
        }
        return out.toString()
    }
}
