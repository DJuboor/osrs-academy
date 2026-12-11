package core.rl

import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import org.junit.jupiter.api.Test
import platform.rl.Boss
import platform.rl.Duel
import java.io.File

/**
 * The per-boss kits (Boss.KITS: budget, mid and best in slot at each boss) against the kernel, one table for
 * both: boss_kits.txt (each kit line, its items' item lines and prices), which research/rl/kernel/src/kits.rs and the seat read;
 * tier 1, each kit's rolls in its main and special sets with its boost (boss_kits_formulas.txt, as kits_formulas.txt);
 * tier 2, the seat's trips (the hour's for the bosses boss_seat does not name) in every tier kit that is not a boss's
 * own, on forced rolls (seat_kits.txt, as KernelEpisodeGoldenTest's files). Its own JVM: its logins and room copies
 * would move the lines the other golden classes record.
 */
@Suppress("UNCHECKED_CAST")
class KernelBossKitsGoldenTest {
    companion object {
        init { KernelGoldenTest } // its setup: the agent layer, the listeners and handlers the fights reach
        @org.junit.jupiter.api.AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val STEPS = 300
        private const val ROLLS = 20261202L
        /** The kernel's level order (data::ATT..MAG). */
        private val S = intArrayOf(Skills.ATTACK, Skills.DEFENCE, Skills.STRENGTH, Skills.HITPOINTS, Skills.RANGE, Skills.PRAYER, Skills.MAGIC)
    }

    private val e = KernelEpisodeGoldenTest()
    private val g = KernelGoldenTest()

    /** Every boss's tiers and their kits, Boss.ALL's order. */
    private val tiered = Boss.ALL.flatMap { b -> Boss.TIERS.map { t -> Triple(b, t, Boss.KITS.getValue(b.key).getValue(t)) } }
    private fun level(k: Boss.Kit, s: Int) = k.stats.entries.first { it.key.equals(Skills.SKILL_NAME[s], true) }.value

    @Test fun theBossKitsAreTheGoldenFiles() {
        e.setup()
        val out = LinkedHashMap<String, StringBuilder>(); val full = StringBuilder(); val dbg = StringBuilder()
        // each kit that is not its boss's own once, at its first tier: a trip of two (one by the plan, one noisy), the
        // hour's later bosses in an hour (a refit lays the tier kit out again; a death costs its gear's spares)
        val trip = Triple(Boss.SEAT_TASK, mapOf<String, Any>("trip" to true), listOf("" to 0.0, "" to 0.3))
        val hour = Triple(Boss.SEAT_HOUR_TASK, mapOf<String, Any>("legs" to e.legs), listOf("" to 0.0, "leave" to 0.1))
        // the barrage kit (a spell's) after the rest, then the max tier's: a run added later goes at the file's end, the earlier ones as they were
        val runs = tiered.filter { (b, _, k) -> k !== b.kit }.distinctBy { it.third }.sortedBy { if (it.second == "max") 2 else if (it.third.spell >= 0) 1 else 0 }
            .map { (b, t, _) -> KernelEpisodeGoldenTest.Run(b.key, if (b in Boss.HOUR_MORE) hour else trip, "seat_kits.txt", t) }
        try { LockstepTest.lockstep {
            val table = table() // the test world's prices, before any run (the league's are applied after)
            e.play(runs, STEPS, ROLLS, out, full, dbg)
            if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "seat_kits_full.txt").writeText(full.toString()); File(KernelGoldenTest.dir, "seat_kits_dbg.txt").writeText(dbg.toString()) } // every row whole (not committed)
            g.hold("seat_kits.txt", out.getValue("seat_kits.txt").toString())
            formulas()
            g.hold("boss_kits.txt", table + league())
        } } finally { platform.rl.Lean.forced = null; platform.rl.PlayArea.forced = null }
    }

    /** The table: each kit's items' item lines, each (boss, tier)'s kit line (kits.rs's format), the items' high
     *  alchemy and guide price (the test world's: the golden files') and the ones always kept. */
    private fun table(): String {
        val out = StringBuilder()
        val ids = ids()
        for (id in ids) out.append(g.itemLine(id)).append('\n')
        for ((b, t, k) in tiered) out.append(listOf("kit", b.key, t, k.key, if (k.ranged) 1 else 0, k.boost.ordinal, k.specCost, S.joinToString(",") { level(k, it).toString() },
            k.main.joinToString(","), k.special.joinToString(","), k.worn.joinToString(","), k.ammo?.let { "${it.first}:${it.second}" } ?: "-",
            k.packed.joinToString(",") { "${it.first}:${it.second}" }.ifEmpty { "-" }, k.potions.joinToString(","), k.foods, k.combos,
            (k.worn + k.main + k.special).toSet().joinToString(","), // Boss.gear's order
            k.second.joinToString(",") { "${it.first}:${it.second}" }.ifEmpty { "-" }) // the second set
            .plus(if (k.spell >= 0) listOf(k.spell) else emptyList()).joinToString(" ")).append('\n') // the spell its staff autocasts
        for (id in ids) out.append("I $id ${ItemDefinition.forId(id).getAlchemyValue(true)} ${Boss.guide(id)}\n")
        for (id in ids) if (content.item.KeptOnDeath.isAlwaysKept(id)) out.append("K $id\n")
        return out.toString()
    }

    /** The kits' items and every special weapon a kit may take (Boss.SPECIAL_COST, KernelBossSpecialsGoldenTest's). */
    private fun ids() = (tiered.map { it.third }.distinct().flatMap { k -> k.worn + k.main + k.special + listOfNotNull(k.ammo?.first) + k.packed.map { it.first } + k.secondIds } +
        Boss.SPECIAL_COST.keys).distinct().sorted()

    /** The league's prices of the kits' items (seat_data.txt's V lines: a pool world's exchange), applied last. */
    private fun league(): String {
        if (platform.market.Values.version == null) platform.market.Values.apply()
        return ids().joinToString("") { id ->
            val def = ItemDefinition.forId(id); val u = if (def.isUnnoted) id else def.noteId
            val d = ItemDefinition.forId(u)
            "V $id ${def.getAlchemyValue(true)} ${if (u == 995) 1L else if (d.isTradeable && d.value >= 1) d.value.toLong() else 0L}\n"
        }
    }

    /** [q] in kit [k] wearing [set] over its worn gear (a two-handed weapon taking the shield off; ammunition 100), at its
     *  levels, its boost on where [boost] and its levels reach it. */
    internal fun dress(q: Player, k: Boss.Kit, set: List<Int>, boost: Boolean): String {
        q.prayer.reset(); q.equipment.clear()
        val levels = S.map { level(k, it) }
        for ((i, s) in S.withIndex()) { q.skills.setStaticLevel(s, levels[i]); q.skills.setLevel(s, levels[i]) }
        q.skills.lifepoints = levels[3]
        q.skills.setPrayerPoints(99.0)
        q.setAttribute(content.quest.kingsransom.KnightWaves.ATTR_DONE, true)
        val w = java.util.TreeMap<Int, Int>()
        for (id in k.worn + listOfNotNull(k.ammo?.first) + set) {
            val sl = Duel.slot(id); if (sl < 0) continue
            w[sl] = id
            if (sl == 3 && Duel.def(id).getConfiguration(ItemConfigParser.TWO_HANDED, false) == true) w.remove(5)
        }
        for ((sl, id) in w) q.equipment.replace(Item(id, if (sl == 13) 100 else 1), sl)
        if (boost && levels[5] >= k.boost.level && levels[1] >= k.boost.defenceReq) k.boost.toggle(q, true)
        return "${levels.joinToString(",") { "$it/$it" }} ${w.values.joinToString(",")} ${q.prayer.active.joinToString(",") { it.ordinal.toString() }.ifEmpty { "-" }}"
    }

    /** Tier 1: each distinct kit's rolls in its main set and in its special's, its boost on, against the next kit in
     *  its main set (boss_kits_formulas.txt). */
    private fun formulas() {
        val names = listOf("kf0", "kf1")
        g.tool("env_reset", "players" to names, "task" to Boss.SEAT_TASK, "seed" to 7L, "general" to "graardor", "familiar" to "none")
        try {
            // the barrage kit (a spell's) after the rest, against the first, and the Kings' own kit where it was, then the
            // max tier's, against the first too: the earlier lines as they were
            val base = tiered.filter { it.second != "max" }
            val old = base.map { (b, _, k) -> if (k.spell >= 0) b.kit else k }.distinct()
            val spells = base.map { it.third }.filter { it.spell >= 0 }.distinct()
            val kits = old + spells + tiered.filter { it.second == "max" }.map { it.third }.distinct().filter { it !in old && it !in spells }
            val text = platform.rl.Lockstep.onGame {
                val (a, b) = names.map { g.p(it) }
                val out = StringBuilder()
                for ((j, k) in kits.withIndex()) for (set in listOf(k.main, k.special)) {
                    val sa = dress(a, k, set, true); val sb = dress(b, if (j < old.size) old[(j + 1) % old.size] else old[0], emptyList(), false)
                    out.append(g.rolls(a, b, sa, sb))
                }
                out.toString()
            }.get()
            g.hold("boss_kits_formulas.txt", text)
        } finally { g.tool("env_logout", "players" to names) }
    }
}
