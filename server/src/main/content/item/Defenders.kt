package content.item

import core.cache.def.impl.ItemDefinition
import core.game.container.impl.EquipmentContainer
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.system.config.ItemConfigParser
import org.rs09.consts.Items

/**
 * OSRS's dragon and avernic defenders (objs 14670 and 14671, new in server/tools/cache Edits.kt with OSRS's models) on
 * the end of the Warriors' Guild chain (CyclopesRoom): a player showing a rune defender gets the dragon from the
 * cyclopes at OSRS's basement rate, 1 in 100, boosted by the preset's drop dials as every rare is (platform.scaling.Drops);
 * the cyclopes go no higher. The avernic (OSRS's comes from the Theatre of Blood, which 530 hasn't got) comes only from
 * the Cyclops warlords in their pen, to a player showing the dragon ([Warlords]).
 * Their stats, requirements, weight and examine are OSRS's; summoning defence, which OSRS hasn't got, carries on the
 * 530 chain's rise (rune's 8). Untradeable, like the other defenders.
 *
 * Where the preset's power is off (platform.scaling.Power) rune is the top, as 2009's: the cyclopes drop no dragon ([next]),
 * the warlords no avernic (Warlords.rollAvernic), and one already held has a rune defender's bonuses and requirements.
 */
object Defenders {
    const val DRAGON = 14670
    const val AVERNIC = 14671

    /** The chain in order: 530's bronze to rune, then dragon and avernic. */
    @JvmField val CHAIN = intArrayOf(
        Items.BRONZE_DEFENDER_8844, Items.IRON_DEFENDER_8845, Items.STEEL_DEFENDER_8846, Items.BLACK_DEFENDER_8847,
        Items.MITHRIL_DEFENDER_8848, Items.ADAMANT_DEFENDER_8849, Items.RUNE_DEFENDER_8850, DRAGON, AVERNIC,
    )

    /** The dragon's place in [CHAIN]: the cyclopes' last defender, and what the warlords' pen asks to see. */
    @JvmField val DRAGON_INDEX = CHAIN.indexOf(DRAGON)

    /** The defender a cyclops can drop for a player whose best defender shown is at [index] in [CHAIN] (-1 for none): the next, or the dragon again. */
    @JvmStatic fun next(index: Int): Int = CHAIN[minOf(index + 1, if (platform.scaling.Power.on) DRAGON_INDEX else DRAGON_INDEX - 1)]

    /** The place in [CHAIN] of the best defender [player] wears or carries, -1 for none (CyclopesRoom's test). */
    @JvmStatic fun shown(player: Player): Int = CHAIN.indices.lastOrNull { i ->
        player.equipment.getNew(EquipmentContainer.SLOT_SHIELD).id == CHAIN[i] || player.inventory.contains(CHAIN[i], 1)
    } ?: -1

    /** [defender]'s drop rate, 1 in this many kills, before the preset's boost. */
    @JvmStatic fun oneIn(defender: Int): Int = when (defender) {
        DRAGON -> 100
        else -> 50 // 530's rate for bronze to rune
    }

    /**
     * Their data (OSRS's stats and requirements, a rune defender's block animation and sound) is item_configs.json's.
     * Where the preset's power is off, a rune defender's bonuses and requirements instead.
     */
    fun configure() {
        if (platform.scaling.Power.on) return
        val rune = ItemDefinition.forId(Items.RUNE_DEFENDER_8850).handlers
        for (id in listOf(DRAGON, AVERNIC)) ItemDefinition.forId(id).handlers.apply {
            this[ItemConfigParser.BONUS] = rune[ItemConfigParser.BONUS]
            this[ItemConfigParser.REQUIREMENTS] = rune[ItemConfigParser.REQUIREMENTS]
            this[ItemConfigParser.EXAMINE] = "A defensive weapon. Here it is no better than a rune defender."
        }
    }

    class Listener : InteractionListener {
        override fun defineListeners() = configure()
    }
}
