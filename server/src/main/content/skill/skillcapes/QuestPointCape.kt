package content.skill.skillcapes

import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.world.map.Location
import org.rs09.consts.Items

/**
 * OSRS's Quest point cape teleport: Teleport in the inventory and worn (obj edits in server/tools/cache Edits.kt; worn,
 * in place of 530's Operate) takes the wearer to the Legends' Guild gates, by the normal teleport rules. OSRS's hood
 * has no teleport.
 */
object QuestPointCape {
    val LEGENDS_GUILD: Location = Location.create(2729, 3348, 0) // just south of the guild's gates

    class Listener : InteractionListener {
        override fun defineListeners() {
            on(Items.QUEST_POINT_CAPE_9813, IntType.ITEM, "teleport", "operate") { player, _ ->
                SkillcapeFunctions.teleport(player, LEGENDS_GUILD)
                true
            }
        }
    }
}
