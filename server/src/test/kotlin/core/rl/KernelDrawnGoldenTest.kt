package core.rl

import core.game.global.action.EquipHandler
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import platform.rl.Duel
import platform.rl.DuelMacro
import java.io.File

/**
 * The kernel's wide gear draw (research/rl/kernel duel::gear) against the engine: drawn_kits.txt's loadouts (the kernel's
 * sample of its draw: swapped kits, bots' dresses, held-out pieces) fought in the macro space with forced rolls, each
 * side fixed to one by its text (env_reset kits: Duel.loadout), the gear entry in every row (duel_drawn.txt, which the
 * kernel's the_drawn_loadouts_ticks_are_the_engines replays whole); and every piece of every loadout put on through the
 * engine's own equip handler at the loadout's levels, quests and book. In a JVM of its own, as KernelKitsGoldenTest.
 * The curses: curses_kits.txt's loadouts on the Ancient Curses (duel_curses.txt, the kernel's the_curses_ticks_are_the_engines).
 * The arms: arms_kits.txt's loadouts (standard and Ancient casters at every tier of the mage head, every special of
 * the melee head's new options, the magic shortbow's and the dark bow's, a bot's godsword in hand) fought with the arms'
 * options open (duel_arms.txt, the kernel's the_arms_ticks_are_the_engines), and the move head's tiles with and without
 * a seat's roaming zone (roam_moves.txt, the kernel's the_moves_tiles_are_the_engines).
 * Every special: specials_kits.txt's loadouts (every special weapon the engine has a handler for, each variant id, in
 * sets and as items, and the crossbows with every enchanted bolt) fought with the arms open, each loadout twice against
 * two others (duel_specials.txt, the kernel's the_specials_ticks_are_the_engines), and their items' lines for the
 * kernel's table (specials_data.txt).
 */
@Suppress("UNCHECKED_CAST")
class KernelDrawnGoldenTest {
    companion object {
        init { KernelGoldenTest } // its setup: ReplayTest's accounts and listeners, the specials, the equip handler and the quests' equip rules
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val STEPS = 200
        private const val ARMS_STEPS = 300
        private const val CURSE_STEPS = 400
        private const val MOVES = 600
    }

    private val k = KernelGoldenTest()
    private fun loadouts(file: String = "drawn_kits.txt"): List<String> = File(KernelGoldenTest.dir, file).also { assumeTrue(it.exists(), "no $it in this copy of the server") }.readLines().filter { it.isNotBlank() }

    @Test fun theDrawnLoadoutsTicksAreTheGoldenFiles() = fights("drawn_kits.txt", "duel_drawn.txt", "kd", '#', STEPS, arms = false)

    /** The arms: arms_kits.txt's loadouts with the arms' options open (env_reset's `arms`), the masks whole. */
    @Test fun theArmsTicksAreTheGoldenFiles() = fights("arms_kits.txt", "duel_arms.txt", "ka", '@', ARMS_STEPS, arms = true)

    /** The Ancient Curses: curses_kits.txt's loadouts (curses=1: Turmoil, the saps and leeches, Leech Ranged and Magic,
     *  the Deflects and Soul Split; one side on Piety), each side's hitpoints and prayer in every row. */
    @Test fun theCursesTicksAreTheGoldenFiles() = fights("curses_kits.txt", "duel_curses.txt", "kc", '%', CURSE_STEPS, arms = false)

    /** Every special: specials_kits.txt's loadouts, the arms open, each loadout in two pairs (the file, then the file
     *  turned by one: each against the one before and the one after it). */
    @Test fun theSpecialsTicksAreTheGoldenFiles() = fights("specials_kits.txt", "duel_specials.txt", "ks", '&', ARMS_STEPS, arms = true, turned = true, draws = 5L) // draws that pick every special

    /** The kernel's item lines for specials_kits.txt's pieces and ammunition (data.rs takes the ones its tables lack). */
    @Test fun theSpecialsItemsAreTheGoldenFile() {
        val ids = loadouts("specials_kits.txt").flatMap { l -> Duel.loadout(l)!!.let { b -> b.sets.flatten() + b.items + listOfNotNull(b.ammo?.first) } }.distinct().sorted()
        val out = StringBuilder()
        for (id in ids) out.append(k.itemLine(id)).append('\n')
        for (id in ids) {
            val rw = core.game.node.entity.combat.equipment.RangeWeapon.get(id)
            out.append("more $id ${core.cache.def.impl.ItemDefinition.forId(id).getConfiguration(core.game.system.config.ItemConfigParser.WEIGHT, 0.0)} ${rw?.ammunition?.joinToString(",")?.ifEmpty { "-" } ?: "-"} " +
                "${core.game.node.entity.combat.equipment.WeaponInterface.getWeaponInterface(core.game.node.item.Item(id)).interfaceId}\n")
        }
        k.hold("specials_data.txt", out.toString())
    }

    internal fun fights(file: String, golden: String, prefix: String, mark: Char, steps: Int, arms: Boolean, turned: Boolean = false, draws: Long = 4545L) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        val book = loadouts(file)
        val at = book.indices.toList().let { if (turned) it + (it.drop(1) + it.take(1)) else it }
        val kits = at.map { book[it] }
        LockstepTest.lockstep {
            val names = kits.indices.map { "$prefix${it / 2}${if (it % 2 == 0) "a" else "b"}" }
            var rs = k.tool("env_reset", "players" to names, "task" to "duel_macro_mixed", "seed" to 7L, "engage" to true, "attack_speed" to 2.0,
                "rolls" to KernelGoldenTest.ROLLS, "kits" to kits, "arms" to arms)["agents"] as List<Map<String, Any?>>
            try {
                val out = StringBuilder(); val full = StringBuilder()
                val rng = java.util.Random(draws)
                val anchors = names.map { n -> k.p(n).getAttribute("rl:duel-anchor", Duel.ANCHOR) }
                out.append("duel_macro_mixed pairs ${names.size / 2} steps $steps rolls ${KernelGoldenTest.ROLLS} attack_speed 2 engage 1 kits ${at.joinToString(",") { "$mark$it" }} gear 1${if (arms) " arms 1" else ""}\n")
                for ((i, r) in rs.withIndex()) out.append("I $i ${((r["info"] as Map<String, Any?>)["rolls"] as List<Int>).joinToString(" ")} ${k.p(names[i]).index}\n")
                fun emit(acts: List<List<Int>?>) { for ((i, n) in names.withIndex()) { out.append(k.line(i, rs[i], acts[i], k.p(n), anchors[i], gear = true, arms = arms)).append('\n')
                    full.append((rs[i]["obs"] as Map<String, List<Double>>).values.flatten().plus(rs[i]["privileged"] as List<Double>).joinToString(" ") { it.toFloat().toString() }).append('\n') } }
                emit(names.map { null })
                var done = BooleanArray(names.size)
                repeat(steps) {
                    val acts = names.indices.map { i -> if (done[i]) null else k.draw(rs[i]["mask"] as Map<String, List<Int>>, rng) }
                    rs = k.tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                    val ended = BooleanArray(names.size) { i -> rs[i]["terminated"] == true || rs[i]["truncated"] == true }
                    done = BooleanArray(names.size) { i -> ended[i] || ended[i xor 1] }
                    emit(acts)
                }
                if (KernelGoldenTest.regen) File(KernelGoldenTest.dir, golden.replace(".txt", "_full.txt")).writeText(full.toString()) // every row whole (not committed)
                k.hold(golden, out.toString())
            } finally { k.tool("env_logout", "players" to names) }
        }
    }

    /** Each loadout as a fixture leaves it (its levels, quests, book and Knight Waves), then every piece put on through
     *  EquipHandler as a click would: the worn set's taken off and put back, each other set's from the pack. */
    @Test fun everyDrawnLoadoutIsWornThroughTheEquipHandler() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        val kits = loadouts() + loadouts("arms_kits.txt") + loadouts("curses_kits.txt") + loadouts("specials_kits.txt")
        LockstepTest.lockstep {
            val names = kits.indices.map { "kw${it / 2}${if (it % 2 == 0) "a" else "b"}" }
            k.tool("env_reset", "players" to names, "task" to "duel_macro_mixed", "seed" to 7L, "rolls" to KernelGoldenTest.ROLLS, "kits" to kits)
            try {
                val refused = platform.rl.Lockstep.onGame {
                    names.indices.flatMap { i ->
                        val q = k.p(names[i]); val b = Duel.loadout(kits[i])!!
                        fun wear(id: Int): Boolean {
                            val item = q.inventory.toArray().firstOrNull { it?.id == id } ?: return false
                            EquipHandler().handleEquip(q, item)
                            return q.equipment.toArray().any { it?.id == id }
                        }
                        val bad = ArrayList<String>()
                        for (id in b.sets[0]) {
                            val slot = Duel.slot(id)
                            val off = q.equipment[slot] ?: continue
                            q.equipment.replace(null, slot); q.inventory.add(off)
                            if (!wear(id)) bad.add("$i worn $id")
                        }
                        for ((s, set) in b.sets.withIndex().drop(1)) for (id in set) if (q.equipment.toArray().none { it?.id == id } && !wear(id)) bad.add("$i set $s $id")
                        bad
                    }
                }.get()
                assertTrue(refused.isEmpty(), "pieces the engine would not put on: $refused")
                assertEquals(kits.size, names.size)
            } finally { k.tool("env_logout", "players" to names) }
        }
    }

    /** Where the move head walks (DuelMacro.destination: next to the opponent, each farcast ring, diagonal to it)
     *  from drawn places, a side's fight zone fixed (the fight's middle) or roaming (Duel.ROAM, a duel seat's: about
     *  where it stands); the places reach well past the fixed zone. Each line: roam, the side's and the opponent's
     *  tiles, then each move's tile ("-": none), all from the fight zone's middle. */
    @Test fun theMovesTilesAreTheGoldenFiles() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep {
            val names = listOf("kr0a", "kr0b")
            k.tool("env_reset", "players" to names, "task" to "duel_macro_mixed", "seed" to 7L, "rolls" to KernelGoldenTest.ROLLS)
            try {
                val text = platform.rl.Lockstep.onGame {
                    val p = k.p(names[0]); val o = k.p(names[1])
                    val at = Duel.anchor(p); val (was, owas) = p.location to o.location
                    val rng = java.util.Random(1202L)
                    fun tile(l: core.game.world.map.Location?) = l?.let { "${it.x - at.x},${it.y - at.y}" } ?: "-"
                    val out = StringBuilder()
                    for (n in 0 until MOVES) {
                        val roam = n % 2 == 1
                        val (px, py) = (rng.nextInt(61) - 30) to (rng.nextInt(61) - 30)
                        var (ox, oy) = (px + rng.nextInt(31) - 15) to (py + rng.nextInt(31) - 15)
                        if (ox == px && oy == py) ox++
                        p.location = at.transform(px, py, 0); o.location = at.transform(ox, oy, 0)
                        if (roam) p.setAttribute(Duel.ROAM, true) else p.removeAttribute(Duel.ROAM)
                        out.append("${if (roam) 1 else 0} $px $py $ox $oy ${tile(DuelMacro.destination(p, o, 1, 0))} ${(1..6).joinToString(" ") { tile(DuelMacro.destination(p, o, 3, it)) }} ${tile(DuelMacro.destination(p, o, 4, 0))}\n")
                    }
                    p.removeAttribute(Duel.ROAM); p.location = was; o.location = owas
                    out.toString()
                }.get()
                k.hold("roam_moves.txt", text)
            } finally { k.tool("env_logout", "players" to names) }
        }
    }
}
