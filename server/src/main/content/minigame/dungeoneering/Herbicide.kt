package content.minigame.dungeoneering

import content.skill.herblore.Herbs
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item

/**
 * The herbicide (the 2011 wiki): carried, a grimy herb a monster drops that its owner has chosen is burnt for twice
 * the experience of cleaning it, if they could clean it (NPCDropTables). The choice is made from its Inspect by a
 * dialogue, four herbs a page (2011's was its own interface, which 530's cache hasn't got); none are chosen at first.
 */
object Herbicide {
    val HERBS = Herbs.values().take(15)
    private const val CHOSEN = "/save:dg:herbicide"

    fun chosen(p: Player, herb: Herbs) = p.getAttribute(CHOSEN, 0) and (1 shl herb.ordinal) != 0
    fun toggle(p: Player, herb: Herbs) = setAttribute(p, CHOSEN, p.getAttribute(CHOSEN, 0) xor (1 shl herb.ordinal))

    /** A drop for [p]: burnt, and true, when the herbicide is carried and the herb chosen and cleanable. */
    @JvmStatic fun burn(p: Player, item: Item): Boolean {
        val herb = Herbs.forItem(item) ?: return false
        if (herb !in HERBS || !chosen(p, herb) || !inInventory(p, RewardItems.HERBICIDE) || getStatLevel(p, Skills.HERBLORE) < herb.level) return false
        rewardXP(p, Skills.HERBLORE, herb.experience * 2 * item.amount)
        sendMessage(p, "Your herbicide burns the ${item.name.lowercase()}.")
        DaemonheimTasks.complete(p, DaemonheimTasks.Task.MARMS_ARMOURY)
        return true
    }

    private const val PAGE = 4

    fun choose(p: Player, page: Int) {
        val herbs = HERBS.drop(page * PAGE).take(PAGE)
        val last = (page + 1) * PAGE >= HERBS.size
        val opts = herbs.map { "${it.product.name.removePrefix("Clean ")} (${if (chosen(p, it)) "burn" else "keep"})" } + (if (last) "Done." else "More...")
        sendDialogueOptions(p, "Which herbs should the herbicide burn?", *opts.toTypedArray())
        addDialogueAction(p) { player, button ->
            val i = button - 2
            when {
                i in herbs.indices -> { toggle(player, herbs[i]); choose(player, page) }
                i == herbs.size && !last -> choose(player, page + 1)
            }
        }
    }

    class Listeners : InteractionListener {
        override fun defineListeners() {
            on(RewardItems.HERBICIDE, IntType.ITEM, "inspect") { player, _ -> choose(player, 0); true }
        }
    }
}
