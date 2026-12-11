package core.rl

import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.equipment.RangeWeapon
import core.game.node.entity.combat.SwingHandlerFlag
import org.junit.jupiter.api.Test
import platform.rl.Boss
import java.io.File

/**
 * The boss specials and ranged player in the kernel's lairs (research/rl/kernel/src/pvm.rs) against the engine. Tier 1,
 * boss_specials_formulas.txt: every lair tier kit whose special is not the Bandos godsword's or whose main set is ranged,
 * the Queen's own kit with each special (Boss.withSpecial), and a ranged budget in the Void set, each in its main and
 * special sets, its boost on, at each lair boss (each form and king): the player's accuracy, the boss's defence, the top
 * hits each special handler takes (calculateHit at 1.0, 1.1, 1.15; Warstrike's 1.1 x 1.1; Judgement's 1.1 x 1.25; the
 * crossbow's, a diamond bolt's pierce, Descent of Darkness's 1.3 and 1.5), the Void effect; and the bar each handler
 * drains. Tier 2, seat_specials.txt: trips and hours on forced rolls in those kits (the dragon dagger at the Queen,
 * the claws at the Mole, the Saradomin godsword at the Kings, the ranged budgets at KBD and the Chaos Elemental) and the
 * Queen's trips with Zamorak's and Armadyl's godswords, which no source carries to a boss (Boss.forcedSpecial). Its own
 * JVM: its logins and room copies would move the lines the other golden classes record.
 */
class KernelBossSpecialsGoldenTest {
    companion object {
        init { KernelGoldenTest } // its setup: the agent layer, the listeners and handlers the fights reach
        @org.junit.jupiter.api.AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val STEPS = 400
        private const val ROLLS = 20261204L
        /** The lairs' bosses: the Queen's two forms, KBD, the Chaos Elemental, the Mole, the three kings, Corp. */
        private val VICTIMS = listOf(1158, 1160, 50, 3200, 3340, 2881, 2882, 2883, 8133)
        private const val ZGS = 11700
        private const val AGS = 11694
        /** The Void ranger set (helm, top, robe, gloves). */
        private val VOID = listOf(11664, 8839, 8840, 8842)
    }

    private val e = KernelEpisodeGoldenTest()
    private val g = KernelGoldenTest()
    private val kits = KernelBossKitsGoldenTest()

    @Test fun theBossSpecialsAreTheGoldenFiles() {
        e.setup()
        content.item.IceCleaveSpecialHandler().newInstance(null) // a lean world's class scan does not find it (KernelGoldenTest's setup has the others)
        val out = LinkedHashMap<String, StringBuilder>(); val full = StringBuilder(); val dbg = StringBuilder()
        val trip = Triple(Boss.SEAT_TASK, mapOf<String, Any>("trip" to true), listOf("" to 0.0, "" to 0.3))
        val hour = Triple(Boss.SEAT_HOUR_TASK, mapOf<String, Any>("legs" to e.legs), listOf("" to 0.0, "leave" to 0.1))
        // a ranged player at the Kings (the Chaos Elemental's ranged budget: no tier of theirs is ranged), Rex first and the
        // walk to his spot (KernelEpisodeGoldenTest.SPOTS): kings chased past their leash and walking back while the player steps
        val walk = Triple(Boss.SEAT_HOUR_TASK, mapOf<String, Any>("legs" to e.legs, "tiles" to true), List(3) { "spot" to 0.0 })
        // the Queen's trips with the set head open, her phase-2 crossbow taken once she rises (the noisy player's
        // set draws at random)
        val switch = Triple(Boss.SEAT_TASK, mapOf<String, Any>("trip" to true, "switch" to true), listOf("" to 0.0, "" to 0.3))
        val f = "seat_specials.txt"
        val runs = listOf(KernelEpisodeGoldenTest.Run("kq", trip, f, "budget"), KernelEpisodeGoldenTest.Run("mole", hour, f, "mid"),
            KernelEpisodeGoldenTest.Run("dks", hour, f, "mid"), KernelEpisodeGoldenTest.Run("kbd", hour, f, "budget"),
            KernelEpisodeGoldenTest.Run("chaos", hour, f, "budget"), KernelEpisodeGoldenTest.Run("kq", trip, f, special = ZGS),
            KernelEpisodeGoldenTest.Run("kq", trip, f, special = AGS), KernelEpisodeGoldenTest.Run("dks", walk, f, "budget", kitOf = "chaos"),
            KernelEpisodeGoldenTest.Run("kq", switch, f, "mid"))
        try { LockstepTest.lockstep {
            formulas()
            e.play(runs, STEPS, ROLLS, out, full, dbg)
            if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "seat_specials_full.txt").writeText(full.toString()); File(KernelGoldenTest.dir, "seat_specials_dbg.txt").writeText(dbg.toString()) } // every row whole (not committed)
            g.hold(f, out.getValue(f).toString())
        } } finally { Boss.forcedSpecial = null; platform.rl.Lean.forced = null; platform.rl.PlayArea.forced = null }
    }

    /** Tier 1 (boss_specials_formulas.txt). */
    private fun formulas() {
        val names = listOf("sf0")
        g.tool("env_reset", "players" to names, "task" to Boss.SEAT_TASK, "seed" to 7L, "general" to "graardor", "familiar" to "none")
        try {
            val lairs = setOf("kq", "kbd", "chaos", "mole", "dks", "corp")
            val tiered = Boss.ALL.filter { it.key in lairs }.flatMap { b -> Boss.TIERS.map { Boss.KITS.getValue(b.key).getValue(it) } }.distinct()
                .filter { (it.ranged || it.special[0] != 11696) && it.spell < 0 } // the barrage kit: its own lines at the end
            val queen = Boss.ALL.first { it.key == "kq" }.kit
            val dressed = tiered.flatMap { k -> listOf(k to k.main, k to k.special) } +
                Boss.SPECIAL_COST.keys.filter { it != 11235 }.map { queen.withSpecial(it).let { k -> k to k.special } } +
                tiered.filter { it.ranged }.take(1).map { it to it.main + VOID } +
                Boss.TIERS.filter { it != "max" }.map { Boss.KITS.getValue("kq").getValue(it) }.map { it to it.secondIds } // the Queen's second set (the kits' tiers)
            val text = platform.rl.Lockstep.onGame {
                val a = g.p(names[0])
                val melee = CombatStyle.MELEE.swingHandler; val range = CombatStyle.RANGE.swingHandler
                val out = StringBuilder()
                for ((id, cost) in Boss.SPECIAL_COST) out.append("cost $id $cost\n")
                for ((k, set) in dressed) {
                    val spec = kits.dress(a, k, set, true)
                    val st = a.properties.attackStyle
                    val ranged = RangeWeapon.get(a.equipment[3].id) != null
                    for (id in VICTIMS) {
                        val n = g.monster(id)
                        fun rmax(m: Double) = if (ranged) range.calculateHit(a, n, m) else 0
                        range.flags.add(SwingHandlerFlag.IGNORE_STAT_REDUCTION) // a diamond bolt's piercing shot
                        val pierce = if (ranged) (range.calculateHit(a, n, 1.0) * 1.15).toInt() else 0
                        range.flags.remove(SwingHandlerFlag.IGNORE_STAT_REDUCTION)
                        out.append("$id | $spec | ${st.style} ${st.bonusType} ${a.properties.attackSpeed} | ").append(listOf(
                            melee.calculateAccuracy(a), melee.calculateDefence(n, a), melee.calculateHit(a, n, 1.0), melee.calculateHit(a, n, 1.1), melee.calculateHit(a, n, 1.15),
                            (melee.calculateHit(a, n, 1.1) * 1.1).toInt(), (melee.calculateHit(a, n, 1.1) * 1.25).toInt(),
                            range.calculateAccuracy(a), range.calculateDefence(n, a), rmax(1.0), pierce, rmax(1.3), rmax(1.5), if (a.isWearingVoid(CombatStyle.RANGE)) 1 else 0
                        ).joinToString(" ")).append('\n')
                    }
                }
                // the magic player: each spell kit's autocast spell from its main set, its boost on, at each lair boss: the
                // player's magic accuracy, the boss's magic defence (the kings' academy:magic_defence_level), the spell's top hit
                val magic = CombatStyle.MAGIC.swingHandler
                for (k in Boss.ALL.filter { it.key in lairs }.flatMap { b -> Boss.TIERS.map { Boss.KITS.getValue(b.key).getValue(it) } }.distinct().filter { it.spell >= 0 }) {
                    val spec = kits.dress(a, k, k.main, true)
                    val spell = core.game.node.entity.player.link.SpellBookManager.SpellBook.ANCIENT.getSpell(k.spell) as core.game.node.entity.combat.spell.CombatSpell
                    for (id in VICTIMS) {
                        val n = g.monster(id)
                        val king = n is content.area.waterbirth.DagannothKingNPC
                        if (king) n.init() // its init sets the magic defence level every style meets (DagannothKingNPC)
                        out.append("magic $id | $spec | ${k.spell} | ").append(listOf(magic.calculateAccuracy(a), magic.calculateDefence(n, a),
                            magic.calculateHit(a, n, spell.getMaximumImpact(a, n, core.game.node.entity.combat.BattleState(a, n)).toDouble())).joinToString(" ")).append('\n')
                        if (king) n.clear()
                    }
                }
                out.toString()
            }.get()
            g.hold("boss_specials_formulas.txt", text)
        } finally { g.tool("env_logout", "players" to names) }
    }
}
