package core.rl

import core.cache.def.impl.ItemDefinition
import core.game.node.entity.combat.equipment.RangeWeapon
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import platform.rl.Duel
import java.io.File

/**
 * Any gear against the kernel: a bring-your-own kit may wear any equippable item (item_configs.json's equipment slot), so
 * the kernel's table holds every one (gear_data.txt: each item's item line, its weight, ammunition, interface and worn model, and its
 * high alchemy, store and stat-equivalent values, the byok price of an item the exchange does not list), and gear_kits.txt's loadouts, each piece
 * drawn from every item a slot takes, fight in the macro space with the arms open on forced rolls (duel_gear.txt, the
 * kernel's the_any_gear_ticks_are_the_engines). In a JVM of its own, as KernelDrawnGoldenTest.
 */
class KernelAnyGearGoldenTest {
    companion object {
        init { KernelGoldenTest } // its setup: ReplayTest's accounts and listeners, the specials, the equip handler and the quests' equip rules
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val STEPS = 300
        private const val LOADOUTS = 64
        /** The slots a loadout draws a piece for, the weapon's first; the ammunition goes with a ranged weapon. */
        private val SLOTS = listOf(3, 0, 1, 2, 4, 5, 7, 9, 10, 12)
        /** The kit table's quests (rs_rl.byok.QUESTS, Ladder's): a bracket's kit has them done. */
        private const val QUESTS = "LOST_CITY,DEATH_PLATEAU,MONKEY_MADNESS,DESERT_TREASURE,THE_FREMENNIK_ISLES,RECIPE_FOR_DISASTER,THE_FREMENNIK_TRIALS,SUMMERS_END,DRAGON_SLAYER,ANIMAL_MAGNETISM"

        /** What a kit may carry beside its gear that no kit of the tables holds (rs_rl.byok): trout, swordfish, lobster, earth and astral runes. */
        private val SUPPLIES = listOf(333, 373, 379, 557, 9075)

        /** Every item a kit may wear: an equipment slot of 0-13. */
        fun equippable(): List<Int> = ItemDefinition.getDefinitions().keys.filter { Duel.slot(it) in 0..13 }.sorted()
    }

    private val k = KernelGoldenTest()

    /** The kernel's table of every equippable item, then each one's high alchemy value. */
    @Test fun theGearTableIsTheGoldenFile() {
        val ids = equippable()
        val out = StringBuilder()
        for (id in ids) out.append(k.itemLine(id)).append('\n')
        for (id in ids) { val rw = RangeWeapon.get(id)
            out.append("more $id ${ItemDefinition.forId(id).getConfiguration(core.game.system.config.ItemConfigParser.WEIGHT, 0.0)} ${rw?.ammunition?.joinToString(",")?.ifEmpty { "-" } ?: "-"} " +
                "${core.game.node.entity.combat.equipment.WeaponInterface.getWeaponInterface(core.game.node.item.Item(id)).interfaceId} " +
                "${if (ItemDefinition.forId(id).getConfiguration(core.game.system.config.ItemConfigParser.HAS_SPECIAL, false)) 1 else 0} ${ItemDefinition.forId(id).maleWornModelId1}\n") }
        if (platform.market.Values.version == null) platform.market.Values.apply() // the guides statPrice reads
        for (id in ids + SUPPLIES) out.append("alch $id ${platform.live.Ladder.alch(id)} ${platform.live.Ladder.store(id)} ${platform.live.Ladder.statPrice(id)}\n")
        k.hold("gear_data.txt", out.toString())
    }

    /** The pieces a bring-your-own kit of a budget in coins may hold (Ladder.budgeted), an id a line: rs_rl.byok's table
     *  takes them from here, so the Bench and the Ladder refuse alike. */
    @Test fun theBudgetsListIsTheGoldenFile() =
        k.hold("byok_list.txt", equippable().filter { platform.live.Ladder.budgeted(it) }.joinToString("\n", postfix = "\n"))

    /** gear_kits.txt: [LOADOUTS] loadouts at 99s, a piece drawn for each slot from every item it takes (no shield beside a
     *  two-handed weapon), a ranged weapon's ammunition from its own list. */
    private fun kits(): List<String> {
        // the early bosses' (objs 16720-16751) are in the table, not in the draw: the fights stay those the kernel was held to
        val bySlot = equippable().filter { it !in 16720..16751 }.groupBy { Duel.slot(it) }
        val rng = java.util.Random(1213L)
        return List(LOADOUTS) {
            val set = ArrayList<Int>()
            var ammo = "0x0"
            for (slot in SLOTS) {
                if (slot == 5 && set.isNotEmpty() && Duel.def(set[0]).getConfiguration(core.game.system.config.ItemConfigParser.TWO_HANDED, false)) continue
                val pool = bySlot[slot] ?: continue
                val id = pool[rng.nextInt(pool.size)]
                set.add(id)
                if (slot == 3) RangeWeapon.get(id)?.ammunition?.takeIf { it.isNotEmpty() }?.let { ammo = "${it[rng.nextInt(it.size)]}x500" }
            }
            "stats=99,99,99,99,99,99,99;sets=${set.joinToString(",")};items=;food=385x10;combo=3144x2;pots=0,0,0,0,0,0;boosts=;eagle=0;mystic=0;smite=0;" +
                "ammo=$ammo;runes=0;book=modern;quests=$QUESTS"
        }
    }

    @Test fun theAnyGearTicksAreTheGoldenFiles() {
        val text = kits().joinToString("\n", postfix = "\n")
        k.hold("gear_kits.txt", text)
        KernelDrawnGoldenTest().fights("gear_kits.txt", "duel_gear.txt", "kg", '^', STEPS, arms = true)
    }
}
