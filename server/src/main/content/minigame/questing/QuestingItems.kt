package content.minigame.questing

import core.api.sendMessage
import core.cache.def.impl.ItemDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.system.config.ItemConfigParser

/**
 * The server's half of the Questing Reward Shop's objs (server/tools/cache Edits.kt QUESTING_OBJS, 16200-16222): each
 * takes the slot and look rules of a 530 item of its kind (a hood, a robe top, chaps, boots, vambraces, a cape, the
 * scythe's two-handed hold for the giant stopwatch, the rubber chicken's harmless one-handed hold for the trophies),
 * with no bonuses, untradeable and kept by Diango (content.event.holiday.Holiday.QUESTING). Nothing here changes
 * combat or skills (notes.md, the shop). The Questing cape's emote is the quest point cape's (content.skill.skillcapes.CapeEmote).
 */
object QuestingItems {
    const val CAPE = 16216
    const val HOOD = 16217
    const val SCROLL = 16215
    /** The speedy home teleport (server/tools/cache Edits.kt SPEEDY_ANIMS): the player's seq and spot, then the arrival's. */
    const val SPEEDY_SEQ = 11348
    const val SPEEDY_SPOT = 2109
    const val SPEEDY_ARRIVE_SEQ = 11350
    const val SPEEDY_ARRIVE_SPOT = 2110
    /** Reading the scroll turns it on for the character, and again off (it is kept: Diango holds it like the rest). */
    const val SPEEDY = "/save:questing:speedy-teleport"

    fun speedy(p: core.game.node.entity.player.Player): Boolean = p.getAttribute(SPEEDY, false)

    /** Each obj and the item whose handlers it takes beside its own data (item_configs.json's: the template's look, no stats, untradeable). */
    private val TEMPLATES: Map<Int, Int> = (0..2).flatMap { t -> listOf(16200 + 4 * t to 9814, 16201 + 4 * t to 544, 16202 + 4 * t to 1095, 16203 + 4 * t to 3105) }.toMap() +
        mapOf(16212 to 1063, 16213 to 9813, 16214 to 1419, SCROLL to 9721, CAPE to 9813, HOOD to 9814) + (0..4).associate { 16218 + it to 4566 }

    fun configure() {
        for ((id, template) in TEMPLATES) for ((k, v) in ItemDefinition.forId(template).handlers) if (k !in ItemConfigParser.DATA) ItemDefinition.forId(id).handlers[k] = v
    }

    class Listeners : InteractionListener {
        override fun defineListeners() {
            configure()
            on(SCROLL, IntType.ITEM, "read") { player, _ ->
                val on = !speedy(player)
                player.setAttribute(SPEEDY, on)
                sendMessage(player, if (on) "You learn the speedy home teleport: your home teleport now uses it." else "Your home teleport goes back to the standard one. Read the scroll again to use the speedy one.")
                true
            }
        }
    }
}
