package content.item

import core.cache.def.impl.ItemDefinition
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.MeleeSwingHandler
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.config.ItemConfigParser
import core.game.world.update.flag.context.Animation
import core.plugin.Initializable
import core.plugin.Plugin
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * OSRS's dragon pickaxe (obj 14680, new in server/tools/cache Edits.kt with OSRS's models), which 530 hasn't got: the
 * Kalphite Queen drops it, 1 in 400 as OSRS's, on her tertiary table in drop_tables.json, so the preset's drop dials
 * boost it as every rare (platform.scaling.Drops). It mines from 61 Mining as the best pickaxe (SkillingTool.DRAGON_PICKAXE)
 * and wields from 60 Attack with OSRS's stats, weight, price and examine; it fights as a rune pickaxe.
 *
 * Its speed is OSRS's over rune: OSRS's rune pickaxe rolls for ore every 3 ticks and the dragon's, one roll in 6, after
 * 2, so it mines 18/17 as fast (5.9%). 530 rolls every 4 ticks with any pickaxe (2 for rune on essence) and tells the
 * tiers apart by their success, so the dragon keeps rune's success and brings 1 roll in 18/[base] a tick early.
 *
 * Its special is OSRS's, Rock Knocker ([RockKnocker]).
 */
object DragonPickaxe {
    const val ID = 14680

    /** The rune pickaxe's mining swing holding the dragon pickaxe (seq 11155, new in Edits.kt). */
    const val MINING_ANIMATION = 11155

    /** The ticks to the next roll where rune's would take [base]: [base] ticks on average x 17/18. */
    @JvmStatic fun delay(base: Int): Int = if (RandomFunction.RANDOM.nextInt(18) < base) base - 1 else base

    /** The server's half of the item: its data (OSRS's stats and requirement, a rune pickaxe's wielding) is item_configs.json's; the rune pickaxe's other handlers. */
    fun configure() {
        val handlers = ItemDefinition.forId(ID).handlers
        for ((k, v) in ItemDefinition.forId(Items.RUNE_PICKAXE_1275).handlers) if (k !in ItemConfigParser.DATA) handlers[k] = v
    }

    /** Rock Knocker: the whole bar at the bar's click, no target needed, for 3 Mining levels over the player's own; they wear off as any boost. */
    @Initializable
    class RockKnocker : MeleeSwingHandler(), Plugin<Any> {
        override fun newInstance(arg: Any?): Plugin<Any> {
            CombatStyle.MELEE.swingHandler.register(ID, this)
            return this
        }

        override fun fireEvent(identifier: String, vararg args: Any): Any = if (identifier == "instant_spec") true else Unit

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val player = entity as? Player ?: return -1
            if (!player.settings.drainSpecial(100)) return -1
            player.sendChat("Smashing!")
            player.animate(KNOCK)
            player.skills.updateLevel(Skills.MINING, 3, player.skills.getStaticLevel(Skills.MINING) + 3)
            return -1
        }

        private companion object {
            /** OSRS's seq 7138, new in Edits.kt. */
            val KNOCK = Animation(11159, Priority.HIGH)
        }
    }

    class Listener : InteractionListener {
        override fun defineListeners() = configure()
    }
}
