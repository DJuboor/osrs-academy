package content.skill.agility

import content.skill.agility.AgilityHandler
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Scenery

/**
 * Oo'glog's rock passage (2009, 29 Agility): the squeeze through the rocks at the north entrance of the town. The
 * passage is three tiles wide and one deep (cache map, 2595-2597,2870); the player squeezes through its middle.
 */
class RockPassageShortcut : InteractionListener {
    override fun defineListeners() {
        on(Scenery.ROCK_PASSAGE_29099, IntType.SCENERY, "squeeze-through") { player, _ ->
            if (getStatLevel(player, Skills.AGILITY) < LEVEL) {
                sendMessage(player, "You need an Agility level of $LEVEL to squeeze through the rocks.")
                return@on true
            }
            AgilityHandler.forceWalk(player, -1, player.location, across(player.location), Animation(SQUEEZE_ANIM), 8, 0.0, "You squeeze through the rocks.")
            return@on true
        }
    }

    companion object {
        const val LEVEL = 29
        private const val SQUEEZE_ANIM = 2240
        val NORTH: Location = Location.create(2596, 2871, 0)
        val SOUTH: Location = Location.create(2596, 2869, 0)

        /** The tile on the far side of the passage, straight across from [at] (the passage spans x 2595-2597). */
        fun across(at: Location): Location =
            Location.create(at.x.coerceIn(2595, 2597), if (at.y >= NORTH.y) SOUTH.y else NORTH.y, 0)
    }
}
