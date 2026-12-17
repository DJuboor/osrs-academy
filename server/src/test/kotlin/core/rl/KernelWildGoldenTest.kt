package core.rl

import core.cache.def.impl.ItemDefinition
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.impl.WildernessZone
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import platform.rl.Duel
import platform.rl.Wild
import java.io.File

/**
 * The wilderness task's golden files: server/src/test/kernel-golden/wild.txt (forced-roll episodes in the `wild` space, each
 * tick's state of each side) and wild_data.txt (the stretch's ground with the margin a pathfinder's scene reaches, the
 * kits' items with their alchemy and guide values, and the engine's own answers for the first tier: Wilderness levels by
 * row, the combat range, the teleports a level and a teleblock allow), in a JVM of their own; and the drills' episodes
 * (wild_catch.txt, wild_escape.txt: the same pairs and plan from each drill's start). -Dkernel.regen=1 writes them.
 */
class KernelWildGoldenTest {
    companion object {
        init {
            KernelGoldenTest
            // what a world's startup registers and a lean one does not: the timers, the spell and the tablets the task's rules use
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.Teleblock())
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.Skulled())
            content.skill.magic.TeleblockSpell().newInstance(null)
            content.item.TeleTabsListener().defineListeners()
        }
        @AfterAll @JvmStatic fun restore() { GameWorld.settings!!.wild_pvp_enabled = false; ReplayTest.restore() }
        /** Each pair's two kits (null: drawn) and its share of heads drawn at random (the rest by [plan]). */
        private val PAIRS = listOf(Triple("main", "main", 0.0), Triple("nh", "tribrid", 0.15), Triple(null, null, 0.3))
        private const val STEPS = 1100
        /** A drill's file: its episodes are shorter (a runner's end comes early), so fewer steps hold as many. */
        private const val DRILL_STEPS = 600
        private const val ROLLS = 20261208L
        /** The ground written: the stretch and 64 tiles about it (the smart pathfinder's scene). */
        const val MARGIN = 64
    }

    private val k = KernelGoldenTest()

    /** A step's acts for one side: walk at the opponent, fight in a style held a while, Teleblock now and then, eat and
     *  drink when hurt, Protect Item on; a fleer makes for safety when low (a teleport where open, a log out, else south);
     *  [noise] of the time every head drawn from what is open. */
    private fun plan(r: Map<String, Any?>, rng: java.util.Random, noise: Double, style: Int, fleer: Boolean): List<Int> {
        @Suppress("UNCHECKED_CAST") val m = r["mask"] as Map<String, List<Int>>
        @Suppress("UNCHECKED_CAST") val obs = r["obs"] as Map<String, List<Double>>
        fun c(col: String) = obs["wild"]!![Wild.WILD_COLS.indexOf(col)]
        fun ok(h: String, i: Int) = m[h]!![i] == 1
        fun open(h: String) = m[h]!!.withIndex().filter { it.index > 0 && it.value == 1 }.map { it.index }
        val a = HashMap<String, Int>()
        if (rng.nextDouble() < noise) {
            for (h in Wild.HEADS.keys) open(h).takeIf { it.isNotEmpty() && rng.nextInt(3) > 0 }?.let { a[h] = it[rng.nextInt(it.size)] }
        } else {
            val hp = obs["self"]!![0]
            if (ok("wild", 4)) a["wild"] = 4 else if (ok("wild", 5)) a["wild"] = 5
            if (fleer && hp < 0.4) {
                when { ok("wild", 1) -> a["wild"] = 1; ok("wild", 2) -> a["wild"] = 2; ok("wild", 6) -> a["wild"] = 6; ok("walk", 10) -> a["walk"] = 10 }
            } else if (c("opp_distance") > 7 / 96.0 && ok("walk", 9)) a["walk"] = 9
            else if (ok("wild", 3) && rng.nextInt(6) == 0) a["wild"] = 3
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
        return Wild.HEADS.keys.map { a[it] ?: 0 }
    }

    private fun line(i: Int, r: Map<String, Any?>, act: List<Int>?, q: Player): String {
        @Suppress("UNCHECKED_CAST") val info = r["info"] as? Map<String, Any?> ?: emptyMap()
        @Suppress("UNCHECKED_CAST") val obs = r["obs"] as Map<String, List<Double>>
        @Suppress("UNCHECKED_CAST") val mask = r["mask"] as Map<String, List<Int>>
        val state = listOf(Wild.level(q), if (q.skullManager.isSkulled) 1 else 0, Wild.teleblocked(q), Wild.combatTicks(q), q.spellBookManager.spellBook, if (info["below_reach"] == true) 1 else 0).joinToString(",")
        return listOf("A", i, act?.joinToString(",") ?: "-", r["reward"] ?: 0.0, r["terminated"] ?: false, r["truncated"] ?: false,
            info["dealt"] ?: 0, info["taken"] ?: 0, q.skills.lifepoints, q.skills.prayerPoints, q.settings.specialEnergy, q.settings.runEnergy,
            q.location.x, q.location.y, q.equipment[3]?.id ?: 0, state,
            k.hash(obs.values.flatten() + (r["privileged"] as List<Double>)), mask.values.flatten().joinToString(""),
            // where each item lies (inventory's 28 slots, then what is worn): DeathTask's kept item breaks its ties by slot
            k.hash((q.inventory.toArray().toList() + q.equipment.toArray().toList()).flatMap { listOf((it?.id ?: 0).toDouble(), (it?.amount ?: 0).toDouble()) })).joinToString(" ")
    }

    @Test fun theWildContractIsJson() {
        val text = org.json.simple.JSONValue.toJSONString(Wild.contract())
        org.json.simple.parser.JSONParser().parse(text)
        // research/rl/contract.json's wild task and space (env_contract's), for the trainers that read the contract file
        @Suppress("UNCHECKED_CAST") val task = (platform.rl.Space.contract()["tasks"] as List<Map<String, Any?>>).first { it["name"] == "wild" }
        if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "wild_contract.json").writeText(org.json.simple.JSONValue.toJSONString(mapOf("task" to task, "space" to Wild.contract()))) }
    }

    @Test fun theWildernessTicksAreTheGoldenFiles() = play("wild.txt", null, STEPS, true)

    /** Each drill's episodes from its start (Wild.DRILLS), the match's pairs, rolls and plan. */
    @Test fun theDrillsTicksAreTheGoldenFiles() {
        for (d in Wild.DRILLS.drop(1)) play("wild_$d.txt", d, DRILL_STEPS, false)
    }

    private fun play(file: String, drill: String?, steps: Int, withData: Boolean) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        GameWorld.settings!!.wild_pvp_enabled = true
        LockstepTest.lockstep {
            GameWorld.settings!!.wild_pvp_enabled = true
            val names = PAIRS.indices.flatMap { listOf("kw${it}a", "kw${it}b") }
            val kits = PAIRS.flatMap { listOf(it.first, it.second) }
            @Suppress("UNCHECKED_CAST")
            var rs = k.tool("env_reset", *listOfNotNull("players" to names, "task" to "wild", "seed" to 11L, "rolls" to ROLLS, "kits" to kits, drill?.let { "drill" to it }).toTypedArray())["agents"] as List<Map<String, Any?>>
            val out = StringBuilder(); val full = StringBuilder()
            val rng = java.util.Random(5252L)
            out.append("wild pairs ${PAIRS.size} steps $steps rolls $ROLLS kits ${kits.joinToString(",") { it ?: "-" }}${drill?.let { " drill $it" } ?: ""}\n")
            @Suppress("UNCHECKED_CAST")
            for ((i, r) in rs.withIndex()) out.append("I $i ${((r["info"] as Map<String, Any?>)["rolls"] as List<Int>).joinToString(" ")} ${k.p(names[i]).index}\n")
            fun emit(acts: List<List<Int>?>) { for ((i, n) in names.withIndex()) { out.append(line(i, rs[i], acts[i], k.p(n))).append('\n')
                @Suppress("UNCHECKED_CAST") full.append((rs[i]["obs"] as Map<String, List<Double>>).values.flatten().plus(rs[i]["privileged"] as List<Double>).joinToString(" ") { it.toFloat().toString() }).append('\n') } }
            emit(names.map { null })
            var done = BooleanArray(names.size)
            val styles = IntArray(names.size) { 1 + rng.nextInt(3) }
            try {
                repeat(steps) { step ->
                    if (step % 40 == 0) for (i in names.indices) styles[i] = 1 + rng.nextInt(3)
                    val acts = names.indices.map { i -> if (done[i]) null else plan(rs[i], rng, PAIRS[i / 2].third, styles[i], i % 4 == 1) }
                    @Suppress("UNCHECKED_CAST")
                    rs = k.tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                    val ended = BooleanArray(names.size) { i -> rs[i]["terminated"] == true || rs[i]["truncated"] == true }
                    done = BooleanArray(names.size) { i -> ended[i] || ended[i xor 1] }
                    emit(acts)
                }
                if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, file.replace(".txt", "_full.txt")).writeText(full.toString()) } // not committed
                k.hold(file, out.toString())
                if (withData) k.hold("wild_data.txt", data(k.p(names[0]), k.p(names[1])))
            } finally { k.tool("env_logout", "players" to names) }
        }
    }

    /** The ground (absolute tiles), the kits' items (alchemy and guide values), where a death wakes, and the engine's
     *  answers for the first tier, asked of [a] and [b] once their episodes are over. */
    private fun data(a: Player, b: Player): String {
        val out = StringBuilder()
        val (x0, x1, y0, y1) = listOf(Wild.X0 - MARGIN, Wild.X0 + Wild.W + MARGIN, Wild.Y0 - MARGIN, Wild.Y0 + Wild.H + MARGIN)
        for (x in x0 until x1) {
            var y = y0
            while (y < y1) {
                val cf = RegionManager.getClippingFlag(0, x, y); val pf = RegionManager.getProjectileFlag(0, x, y)
                var end = y
                while (end < y1 - 1 && RegionManager.getClippingFlag(0, x, end + 1) == cf && RegionManager.getProjectileFlag(0, x, end + 1) == pf) end++
                if (cf != 0 || pf != 0) out.append("g $x $y $end ${Integer.toHexString(cf)} ${Integer.toHexString(pf)}\n")
                y = end + 1
            }
        }
        out.append("spawn ${a.properties.spawnLocation.x} ${a.properties.spawnLocation.y}\n")
        // every piece a draw can carry: the kits, their tier down, the vial a last dose leaves, and what the task adds
        val ids = (Duel.MIXED.flatMap { b -> b.sets.flatten() + b.items + listOf(b.food, b.combo) + b.potions.flatMap { it.first } + b.runes.map { it.first } + listOfNotNull(b.ammo?.first) } +
            Duel.TIER_DOWN.values + listOf(229, Wild.TAB, Wild.LAW, Wild.CHAOS) + Wild.GLORIES + 1704).filter { it > 0 }.toSortedSet()
        for (id in ids) out.append("V $id ${ItemDefinition.forId(id).getAlchemyValue(true)} ${platform.rl.Boss.guide(id)}\n")
        // the kernel's item table has the duel's kits; the task's own pieces join it from here
        for (id in listOf(Wild.TAB, Wild.LAW, Wild.CHAOS, 1704) + Wild.GLORIES) out.append(k.itemLine(id)).append('\n')
        // the first tier's answers: the level by row, the combat range at a level, the teleports a level and a teleblock allow
        val home = a.location
        for (y in listOf(3519, 3520, 3527, 3528, 3535, 3599, 3600, 3672, 3679, 3680, 3687, 3688, 3759, 3760, 3767, 3919, 3975, 3976)) {
            a.location = Location.create(Wild.X0 + 5, y, 0)
            out.append("W $y ${if (WildernessZone.isInZone(a)) WildernessZone.getWilderness(a) else 0}\n")
        }
        a.location = home
        val (ca, cb) = a.properties.combatLevel to b.properties.combatLevel
        for ((pa, pb) in listOf(85 to 85, 85 to 126, 126 to 85, 70 to 85, 85 to 100, 100 to 85, 3 to 138))
            for ((la, lb) in listOf(1 to 1, 10 to 20, 15 to 15, 20 to 10, 30 to 41, 41 to 41, 41 to 50, 50 to 50)) {
                a.properties.combatLevel = pa; b.properties.combatLevel = pb
                a.skullManager.level = la; b.skullManager.level = lb
                out.append("R $pa $pb $la $lb ${if (WildernessZone.getInstance().continueAttack(a, b, CombatStyle.MELEE, false)) 1 else 0}\n")
            }
        a.properties.combatLevel = ca; b.properties.combatLevel = cb
        for (tb in listOf(false, true)) for (level in listOf(0, 1, 19, 20, 21, 29, 30, 31, 45)) {
            if (tb) core.api.registerTimer(a, core.api.spawnTimer("teleblock", 500)) else core.api.removeTimer(a, "teleblock")
            a.skullManager.level = level
            val tab = !a.isTeleBlocked && a.zoneMonitor.teleport(0, null)
            val glory = a.zoneMonitor.teleport(1, Item(1710))
            out.append("T $level ${if (tb) 1 else 0} ${if (tab) 1 else 0} ${if (glory) 1 else 0}\n")
        }
        core.api.removeTimer(a, "teleblock"); a.skullManager.level = 0
        // the league's values (what the pool and live worlds price with, and what the kernel trains with), as bounty_data.txt's
        if (platform.market.Values.version == null) platform.market.Values.apply()
        for (id in ids) {
            val def = ItemDefinition.forId(id); val u = if (def.isUnnoted) id else def.noteId
            val d = ItemDefinition.forId(u)
            out.append("L $id ${def.getAlchemyValue(true)} ${if (d.isTradeable && d.value >= 1) d.value.toLong() else 0L}\n")
        }
        return out.toString()
    }
}
