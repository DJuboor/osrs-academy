package core.rl

import content.minigame.bountyhunter.CraterType
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.system.config.ServerConfigParser
import core.game.world.map.RegionManager
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import platform.rl.Bounty
import platform.rl.Duel
import java.io.File

/**
 * Bounty Hunter's golden files: server/src/test/kernel-golden/bounty.txt (forced-roll episodes in the `bounty` space, each
 * tick's state of each side) and bounty_data.txt (the three craters' ground and portals, the kits' items with their
 * alchemy and guide values, combat levels and craters, the weapon rule), in a JVM of their own. -Dkernel.regen=1 writes them.
 */
class KernelBountyGoldenTest {
    companion object {
        init { KernelGoldenTest }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        /** Each pair's two kits (null: drawn) and its share of heads drawn at random (the rest by [plan]). */
        private val PAIRS = listOf(Triple("main", "main", 0.0), Triple("nh", "tribrid", 0.15), Triple(null, null, 0.3))
        private const val STEPS = 1100
        private const val ROLLS = 20261207L
    }

    private val k = KernelGoldenTest()

    /** A step's acts for one side: walk at the opponent, fight in a style held a while, eat and drink when hurt, Protect
     *  Item on, now and then make for a portal and leave; [noise] of the time every head drawn from what is open. */
    private fun plan(r: Map<String, Any?>, rng: java.util.Random, noise: Double, style: Int, leaver: Boolean): List<Int> {
        @Suppress("UNCHECKED_CAST") val m = r["mask"] as Map<String, List<Int>>
        @Suppress("UNCHECKED_CAST") val obs = r["obs"] as Map<String, List<Double>>
        fun c(col: String) = obs["bounty"]!![Bounty.BOUNTY_COLS.indexOf(col)]
        fun ok(h: String, i: Int) = m[h]!![i] == 1
        fun open(h: String) = m[h]!!.withIndex().filter { it.index > 0 && it.value == 1 }.map { it.index }
        val a = HashMap<String, Int>()
        if (rng.nextDouble() < noise) {
            for (h in Bounty.HEADS.keys) open(h).takeIf { it.isNotEmpty() && rng.nextInt(3) > 0 }?.let { a[h] = it[rng.nextInt(it.size)] }
        } else {
            val hp = obs["self"]!![0]
            if (ok("bounty", 2)) a["bounty"] = 2 else if (ok("bounty", 3)) a["bounty"] = 3
            if (leaver && hp < 0.3) { if (ok("bounty", 1)) a["bounty"] = 1 else if (ok("walk", 10)) a["walk"] = 10 }
            else if (c("opp_distance") > 7 / 96.0 && ok("walk", 9)) a["walk"] = 9
            else {
                val s = if (ok("attack", style)) style else open("attack").firstOrNull() ?: 0
                if (s > 0) { a["attack"] = s; if (s == 3) a["melee"] = open("melee").let { if (it.size > 1 && rng.nextInt(5) == 0) it[rng.nextInt(it.size)] else it.first() }; if (s == 1) a["mage"] = open("mage").let { it[rng.nextInt(it.size)] } }
                if (ok("walk", 1) && rng.nextInt(12) == 0) a["walk"] = 1 + rng.nextInt(8)
            }
            if (hp < 0.5 && ok("food", 1)) a["food"] = 1
            if (hp < 0.35 && ok("karambwan", 1)) a["karambwan"] = 1
            if (rng.nextInt(10) == 0) open("potion").takeIf { it.isNotEmpty() }?.let { a["potion"] = it[rng.nextInt(it.size)] }
            if (rng.nextInt(15) == 0) open("prayer").takeIf { it.isNotEmpty() }?.let { a["prayer"] = it[rng.nextInt(it.size)] }
        }
        if (a["attack"] != 3) a.remove("melee") else if (a["melee"] == null) a["melee"] = open("melee").firstOrNull() ?: 1
        if (a["attack"] != 1) a.remove("mage") else if (a["mage"] == null) a["mage"] = open("mage").firstOrNull() ?: 1
        return Bounty.HEADS.keys.map { a[it] ?: 0 }
    }

    private fun line(i: Int, r: Map<String, Any?>, act: List<Int>?, q: Player): String {
        @Suppress("UNCHECKED_CAST") val info = r["info"] as? Map<String, Any?> ?: emptyMap()
        @Suppress("UNCHECKED_CAST") val obs = r["obs"] as Map<String, List<Double>>
        @Suppress("UNCHECKED_CAST") val mask = r["mask"] as Map<String, List<Int>>
        val pen = listOf("bh_joined", "pickup_penalty", "exit_penalty").joinToString(",") { Bounty.penalty(q, it).toString() }
        return listOf("A", i, act?.joinToString(",") ?: "-", r["reward"] ?: 0.0, r["terminated"] ?: false, r["truncated"] ?: false,
            info["dealt"] ?: 0, info["taken"] ?: 0, q.skills.lifepoints, q.skills.prayerPoints, q.settings.specialEnergy, q.settings.runEnergy,
            q.location.x, q.location.y, q.equipment[3]?.id ?: 0, pen,
            k.hash(obs.values.flatten() + (r["privileged"] as List<Double>)), mask.values.flatten().joinToString(""),
            // where each item lies (inventory's 28 slots, then what is worn): DeathTask's kept item breaks its ties by slot
            k.hash((q.inventory.toArray().toList() + q.equipment.toArray().toList()).flatMap { listOf((it?.id ?: 0).toDouble(), (it?.amount ?: 0).toDouble()) })).joinToString(" ")
    }

    @Test fun theBountyContractIsJson() {
        val text = org.json.simple.JSONValue.toJSONString(Bounty.contract())
        org.json.simple.parser.JSONParser().parse(text)
    }

    @Test fun theBountyHunterTicksAreTheGoldenFiles() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep {
            val names = PAIRS.indices.flatMap { listOf("kb${it}a", "kb${it}b") }
            val kits = PAIRS.flatMap { listOf(it.first, it.second) }
            @Suppress("UNCHECKED_CAST")
            var rs = k.tool("env_reset", "players" to names, "task" to "bounty", "seed" to 11L, "rolls" to ROLLS, "kits" to kits)["agents"] as List<Map<String, Any?>>
            val out = StringBuilder(); val full = StringBuilder()
            val rng = java.util.Random(5151L)
            out.append("bounty pairs ${PAIRS.size} steps $STEPS rolls $ROLLS kits ${kits.joinToString(",") { it ?: "-" }}\n")
            @Suppress("UNCHECKED_CAST")
            for ((i, r) in rs.withIndex()) out.append("I $i ${((r["info"] as Map<String, Any?>)["rolls"] as List<Int>).joinToString(" ")} ${k.p(names[i]).index}\n")
            fun emit(acts: List<List<Int>?>) { for ((i, n) in names.withIndex()) { out.append(line(i, rs[i], acts[i], k.p(n))).append('\n')
                @Suppress("UNCHECKED_CAST") full.append((rs[i]["obs"] as Map<String, List<Double>>).values.flatten().plus(rs[i]["privileged"] as List<Double>).joinToString(" ") { it.toFloat().toString() }).append('\n') } }
            emit(names.map { null })
            var done = BooleanArray(names.size)
            val styles = IntArray(names.size) { 1 + rng.nextInt(3) }
            try {
                repeat(STEPS) { step ->
                    if (step % 40 == 0) for (i in names.indices) styles[i] = 1 + rng.nextInt(3)
                    val acts = names.indices.map { i -> if (done[i]) null else plan(rs[i], rng, PAIRS[i / 2].third, styles[i], i % 4 == 1) }
                    @Suppress("UNCHECKED_CAST")
                    rs = k.tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                    val ended = BooleanArray(names.size) { i -> rs[i]["terminated"] == true || rs[i]["truncated"] == true }
                    done = BooleanArray(names.size) { i -> ended[i] || ended[i xor 1] }
                    emit(acts)
                }
                if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "bounty_full.txt").writeText(full.toString()) } // not committed
                k.hold("bounty.txt", out.toString())
                k.hold("bounty_data.txt", data())
            } finally { k.tool("env_logout", "players" to names) }
        }
    }

    /** The craters' ground from each one's south-west corner and their portals, the kits' items (alchemy and guide
     *  values, weapons), combat levels and the crater each picks. */
    private fun data(): String {
        val out = StringBuilder()
        for (c in CraterType.values()) {
            val z = c.zone; val name = c.name.lowercase().substringBefore('_')
            for (x in 0 until 192) {
                var y = 0
                while (y < 192) {
                    val ax = z.southWestX + x; val ay = z.southWestY
                    val cf = RegionManager.getClippingFlag(0, ax, ay + y); val pf = RegionManager.getProjectileFlag(0, ax, ay + y)
                    var end = y
                    while (end < 191 && RegionManager.getClippingFlag(0, ax, ay + end + 1) == cf && RegionManager.getProjectileFlag(0, ax, ay + end + 1) == pf) end++
                    if (cf != 0 || pf != 0) out.append("$name $x $y $end ${Integer.toHexString(cf)} ${Integer.toHexString(pf)}\n")
                    y = end + 1
                }
            }
            for (l in Bounty.portals[c]!!) out.append("portal $name ${l.x - z.southWestX} ${l.y - z.southWestY} ${Bounty.portalSize.getValue(l).first} ${Bounty.portalSize.getValue(l).second}\n")
        }
        // every piece a draw can carry: the kits, their tier down, and the vial a last dose leaves
        val ids = (Duel.MIXED.flatMap { b -> b.sets.flatten() + b.items + listOf(b.food, b.combo) + b.potions.flatMap { it.first } + b.runes.map { it.first } + listOfNotNull(b.ammo?.first) } +
            Duel.TIER_DOWN.values + 229).filter { it > 0 }.toSortedSet()
        for (id in ids) out.append("V $id ${ItemDefinition.forId(id).getAlchemyValue(true)} ${platform.rl.Boss.guide(id)} ${if (Bounty.isWeapon(id)) 1 else 0}\n")
        for (lv in listOf(3, 49, 50, 55, 56, 94, 95, 100, 101, 126, 138)) out.append("C $lv ${Bounty.crater(lv).ordinal}\n")
        // the league's values (what the pool and live worlds price with, and what the kernel trains with): a world with
        // its Grand Exchange applies the remapped item values (Values.apply) and prices a tradeable item's guide at its
        // value, its alchemy (DeathTask's order of what is kept) following them; the test world has no exchange, so the V
        // lines are the golden files' (guide = high alchemy). Applied here, after every run was recorded.
        if (platform.market.Values.version == null) platform.market.Values.apply()
        for (id in ids) {
            val def = ItemDefinition.forId(id); val u = if (def.isUnnoted) id else def.noteId
            val d = ItemDefinition.forId(u)
            out.append("L $id ${def.getAlchemyValue(true)} ${if (d.isTradeable && d.value >= 1) d.value.toLong() else 0L}\n")
        }
        return out.toString()
    }
}
