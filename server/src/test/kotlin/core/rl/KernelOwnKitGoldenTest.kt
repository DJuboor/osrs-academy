package core.rl

import core.cache.def.impl.ItemDefinition
import core.game.node.entity.skill.Skills
import core.game.system.config.ItemConfigParser
import org.junit.jupiter.api.Test
import platform.rl.Boss
import java.io.File

/**
 * A character's own kit (Boss.own: what it wears and carries, read as a kit) against the kernel. The owner's league
 * account (research/rl/league/accounts/owner.json) wears an Avernic defender where the KBD kit has its anti-dragon shield,
 * which is what the PvM champion's KBD hours die of (research/rl/experiments.jsonl r10-kbd-gear-read), and the kernel's seat
 * played no account's gear. The league's KBD cell plays owner-kbd.json, that kit with the anti-dragon shield.
 * own_kits.txt: each account, the kit Boss.own reads off its fixture, the pack as laid out, the potions each
 * head drinks, its items' item lines and prices; seat_own.txt: hours at the King Black Dragon and the Chaos Elemental in
 * owner.json, then KBD in owner-kbd.json, on forced rolls (KernelEpisodeGoldenTest's files, an `own` token naming the
 * account); seat_floor_food.txt: the Chaos Elemental's hour on [FLOOR]'s pack of the bosses' floor food;
 * seat_variants.txt: KBD's hour on [VARIANTS]' weaker potions and manta rays; seat_own_gwd.txt: hours at Commander Zilyana
 * and K'ril Tsutsaroth, then General Graardor, in owner.json (the God Wars generals in an own kit). Its own JVM.
 */
@Suppress("UNCHECKED_CAST")
class KernelOwnKitGoldenTest {
    companion object {
        init { KernelGoldenTest } // its setup: the agent layer, the listeners and handlers the fights reach
        @org.junit.jupiter.api.AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val STEPS = 1500
        private const val ROLLS = 20261203L
        /** The kernel's level order (data::ATT..MAG). */
        private val S = intArrayOf(Skills.ATTACK, Skills.DEFENCE, Skills.STRENGTH, Skills.HITPOINTS, Skills.RANGE, Skills.PRAYER, Skills.MAGIC)
        /** research/rl/league/accounts/owner.json, as env_reset's account takes it. */
        val OWNER: Map<String, Any> = mapOf(
            "worn" to listOf(14693, 14692, 14666, 4151, 4964, 14671, 4970, 7462, 11732, 15663).map { mapOf("id" to it) },
            "inventory" to listOf(11696 to 1, 14713 to 1, 6685 to 4, 3024 to 1, 3026 to 1, 2434 to 2, 385 to 15, 563 to 10, 556 to 30, 554 to 10)
                .map { mapOf("id" to it.first, "count" to it.second) })
        /** research/rl/league/accounts/owner-kbd.json: the owner's league kit at KBD, the anti-dragon shield in the defender's place. */
        val OWNER_KBD: Map<String, Any> = OWNER + ("worn" to (OWNER["worn"] as List<Map<String, Any>>).map { if (it["id"] == 14671) mapOf("id" to 1540) else it })
        /** The seat eats what a player eats there: the Bandos kit's gear (no Max cape: its tenth more is
         *  the world's own roll) and a pack of the bosses' floor food and a combat potion, which the food and super
         *  attack heads eat and drink (Boss.FLOOR_EATS, Boss.drinks). */
        val FLOOR: Map<String, Any> = mapOf(
            "worn" to listOf(4151, 8850, 10828, 6585, 6570, 11724, 11726, 7462, 11732, 6737).map { mapOf("id" to it) },
            "inventory" to listOf(11696 to 1, 2434 to 2, 6685 to 2, 3024 to 1, 9739 to 2, 9743 to 1, 7060 to 2, 7058 to 2, 7946 to 2, 7054 to 2, 373 to 1,
                365 to 1, 379 to 1, 7218 to 3, 7056 to 2, 385 to 2).map { mapOf("id" to it.first, "count" to it.second) })
        /** The owner's KBD gear with a pack of the weaker variants an own kit drinks (Boss.VARIANTS: attack, strength, defence
         *  and restore potions, the three antipoisons) and manta rays, which the potion and food heads take. */
        val VARIANTS: Map<String, Any> = OWNER_KBD + ("inventory" to listOf(11696 to 1, 2428 to 2, 113 to 1, 2432 to 1, 2430 to 2, 6685 to 2, 2434 to 2,
            2446 to 1, 5943 to 1, 5952 to 1, 391 to 10, 385 to 2).map { mapOf("id" to it.first, "count" to it.second) })
        val ACCOUNTS = mapOf("owner" to OWNER, "owner-kbd" to OWNER_KBD, "floor" to FLOOR, "variants" to VARIANTS)
    }

    private val e = KernelEpisodeGoldenTest()
    private val g = KernelGoldenTest()

    @Test fun theOwnKitsAreTheGoldenFiles() {
        e.setup()
        // the account's items as a full world configures them (a lean test world's scan does not): their data is
        // item_configs.json's; the power-off overrides, the bonecrusher's options, the overload's Drink
        content.skill.skillcapes.MaxCape.configure(); content.item.Defenders.configure()
        content.system.CollectorListeners().defineListeners(); content.skill.herblore.Overload.Listener().defineListeners()
        val out = LinkedHashMap<String, StringBuilder>(); val full = StringBuilder(); val dbg = StringBuilder()
        val hour = Triple(Boss.SEAT_HOUR_TASK, mapOf("legs" to e.legs, "account" to OWNER), listOf("" to 0.0, "bare" to 0.0, "leave" to 0.1))
        val runs = listOf("kbd", "chaos").map { KernelEpisodeGoldenTest.Run(it, hour, "seat_own.txt", own = "owner") } +
            KernelEpisodeGoldenTest.Run("kbd", hour.copy(second = hour.second + ("account" to OWNER_KBD)), "seat_own.txt", own = "owner-kbd") +
            KernelEpisodeGoldenTest.Run("chaos", hour.copy(second = hour.second + ("account" to FLOOR)), "seat_floor_food.txt", own = "floor") +
            KernelEpisodeGoldenTest.Run("kbd", hour.copy(second = hour.second + ("account" to VARIANTS)), "seat_variants.txt", own = "variants") +
            listOf("zilyana", "kril", "graardor").map { KernelEpisodeGoldenTest.Run(it, hour, "seat_own_gwd.txt", own = "owner") }
        try { LockstepTest.lockstep {
            e.play(runs, STEPS, ROLLS, out, full, dbg)
            if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "seat_own_full.txt").writeText(full.toString()); File(KernelGoldenTest.dir, "seat_own_dbg.txt").writeText(dbg.toString()) } // every row whole (not committed)
            g.hold("seat_own.txt", out.getValue("seat_own.txt").toString())
            g.hold("seat_floor_food.txt", out.getValue("seat_floor_food.txt").toString())
            g.hold("seat_variants.txt", out.getValue("seat_variants.txt").toString())
            g.hold("seat_own_gwd.txt", out.getValue("seat_own_gwd.txt").toString())
            g.hold("own_kits.txt", table())
        } } finally { platform.rl.Lean.forced = null; platform.rl.PlayArea.forced = null }
    }

    /** Each account's lines: the account as given (`account <name> <worn> <inventory id:n>`), the kit Boss.own reads off
     *  its fixture (`own <name> <ranged> <boost> <spec_cost> <levels> <main> <special> <worn> <ammo> <packed> <potions>
     *  <foods> <combos> <gear> <eats>`), the pack by slot, each potion head's drinks (`drinks <name> <kind> <variant
     *  ids;...>`); then the items' item and more lines and prices (seat_data.txt's I, K and V lines). */
    private fun table(): String {
        val out = StringBuilder()
        val ids = sortedSetOf<Int>()
        for ((name, acct) in ACCOUNTS) {
            val worn = (acct["worn"] as List<Map<String, Any>>).map { it["id"] as Int }
            val inv = (acct["inventory"] as List<Map<String, Any>>).map { (it["id"] as Int) to ((it["count"] as? Int) ?: 1) }
            val who = "kown"
            g.tool("env_reset", "players" to listOf(who), "task" to Boss.SEAT_HOUR_TASK, "seed" to 7L, "general" to "kbd", "familiar" to "none", "legs" to e.legs, "account" to acct)
            try {
                val text = platform.rl.Lockstep.onGame {
                    val p = g.p(who); val k = g.bossFight(who)!!.kit
                    val o = StringBuilder()
                    o.append("account $name ${worn.joinToString(",")} ${inv.joinToString(",") { "${it.first}:${it.second}" }}\n")
                    o.append(listOf("own", name, if (k.ranged) 1 else 0, k.boost.ordinal, k.specCost, S.joinToString(",") { p.skills.getStaticLevel(it).toString() },
                        k.main.joinToString(","), k.special.joinToString(","), k.worn.joinToString(","), k.ammo?.let { "${it.first}:${it.second}" } ?: "-",
                        k.packed.joinToString(",") { "${it.first}:${it.second}" }.ifEmpty { "-" }, k.potions.joinToString(","), k.foods, k.combos,
                        (k.worn + k.main + k.special).toSet().joinToString(","), k.eats.joinToString(",")).joinToString(" ")).append('\n')
                    o.append("pack $name ${(0 until 28).joinToString(",") { s -> p.inventory[s]?.let { "${it.id}:${it.amount}" } ?: "-" }}\n")
                    for ((kind, groups) in k.drinks.withIndex()) o.append("drinks $name $kind ${groups.joinToString(";") { it.joinToString(",") }}\n")
                    ids += worn + inv.map { it.first } + k.main + k.special + k.eats + k.drinks.flatten().flatten()
                    o.toString()
                }.get()
                out.append(text)
            } finally { g.tool("env_logout", "players" to listOf(who)) }
        }
        ids += Items.VIAL
        ids += Boss.FLOOR_EATS + Items.PIE_DISH // the floor's food a seat eats, and the dish a pie leaves, priced as a death loses them
        for (id in ids) out.append(g.itemLine(id)).append('\n')
        for (id in ids) out.append("more $id ${ItemDefinition.forId(id).getConfiguration(ItemConfigParser.WEIGHT, 0.0)} - ${core.game.node.entity.combat.equipment.WeaponInterface.getWeaponInterface(core.game.node.item.Item(id)).interfaceId} " +
            "${if (ItemDefinition.forId(id).getConfiguration(ItemConfigParser.HAS_SPECIAL, false)) 1 else 0} ${ItemDefinition.forId(id).maleWornModelId1}\n")
        for (id in ids) out.append("I $id ${ItemDefinition.forId(id).getAlchemyValue(true)} ${Boss.guide(id)}\n")
        for (id in ids) if (content.item.KeptOnDeath.isAlwaysKept(id)) out.append("K $id\n")
        // the league's prices (seat_data.txt's V lines: a pool world's exchange), applied last
        if (platform.market.Values.version == null) platform.market.Values.apply()
        for (id in ids) {
            val def = ItemDefinition.forId(id); val u = if (def.isUnnoted) id else def.noteId
            val d = ItemDefinition.forId(u)
            out.append("V $id ${def.getAlchemyValue(true)} ${if (u == 995) 1L else if (d.isTradeable && d.value >= 1) d.value.toLong() else 0L}\n")
        }
        return out.toString()
    }

    private object Items { const val VIAL = 229; const val PIE_DISH = 2313 }
}
