package content.area.wilderness

import content.skill.fishing.FishingOption
import core.api.*
import core.game.event.ResourceProducedEvent
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager

/**
 * The Lava Maze's two lava eel spots (Heroes' Quest): scenery 14428, not the fishing-spot NPCs every other spot is, so
 * the NPC fishing listener never saw them. Bait with an oily fishing rod and fishing bait, 53 Fishing, as at the
 * Taverley spot. The spot at 3071,3839 touches walkable ground only at a corner: the player stands there and faces it.
 */
class LavaMazeFishing : InteractionListener {
    override fun defineListeners() {
        on(SPOT, IntType.SCENERY, "bait") { player, node ->
            val spot = node as Scenery
            face(player, spot)
            if (!ready(player, true)) return@on true
            sendMessage(player, "You cast out your line...")
            sendMessage(player, "You attempt to catch a fish.")
            submitIndividualPulse(player, object : Pulse(1, player, spot) {
                var ticks = 0
                override fun pulse(): Boolean {
                    if (!spot.isActive || !ready(player, false)) return true
                    if (ticks++ % 4 == 0) animate(player, OPTION.animation)
                    if (ticks % 5 != 0) return false
                    val fish = OPTION.rollFish(player) ?: return false
                    if (!OPTION.removeBait(player)) return true
                    player.dispatch(ResourceProducedEvent(fish.id, 1, spot))
                    content.skill.SkillingTasks.gathered(player, content.skill.Kind.FISH, fish.id, 1, spot) // the Skilling master's task, as at any spot
                    sendMessage(player, "You catch a lava eel.")
                    val rest = content.skill.Satchel.collect(player, fish.id, 1)
                    if (rest > 0) addItemOrDrop(player, fish.id, rest)
                    rewardXP(player, Skills.FISHING, fish.experience)
                    return !ready(player, true)
                }

                override fun stop() {
                    super.stop()
                    animate(player, -1)
                }
            })
            return@on true
        }
    }

    override fun defineDestinationOverrides() {
        setDest(IntType.SCENERY, SPOT) { _, node -> stand(node.location) }
    }

    companion object {
        const val SPOT = 14428
        val OPTION = FishingOption.OILY_FISHING_ROD

        /** Where a player fishes [spot] from: a walkable side of it, or failing that a walkable corner. */
        fun stand(spot: Location): Location {
            val sides = listOf(Direction.SOUTH, Direction.NORTH, Direction.WEST, Direction.EAST)
            val corners = listOf(Direction.SOUTH_WEST, Direction.SOUTH_EAST, Direction.NORTH_WEST, Direction.NORTH_EAST)
            return (sides + corners).map { spot.transform(it) }.firstOrNull { !RegionManager.isClipped(it) } ?: spot
        }

        /** The Fishing spot's own checks and messages; [say] false checks quietly between catches. */
        fun ready(player: Player, say: Boolean): Boolean {
            val why = when {
                !inInventory(player, OPTION.tool) -> "You need an oily fishing rod to bait these fish."
                !OPTION.hasBait(player) -> "You don't have any fishing bait left."
                !hasLevelDyn(player, Skills.FISHING, OPTION.level) -> "You need a Fishing level of at least ${OPTION.level} to bait these fish."
                freeSlots(player) == 0 -> "You can't carry any more fish."
                else -> return true
            }
            if (say) sendDialogue(player, why)
            return false
        }
    }
}
