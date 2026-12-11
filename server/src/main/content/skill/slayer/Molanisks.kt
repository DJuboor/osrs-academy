package content.skill.slayer

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery as Objects

/**
 * Molanisks cling to the walls of the Dorgesh-Kaan South Dungeon (2009). Ringing a slayer bell within three tiles of
 * one, at 39 Slayer, makes it drop off the wall and attack the ringer. The wall is bare until the molanisk dies or
 * loses interest, and the creature is back on it a minute later.
 */
class Molanisks : NPCBehavior(NPCs.MOLANISK_5751), InteractionListener {

    override fun defineListeners() {
        on(Items.SLAYER_BELL_10952, IntType.ITEM, "ring") { player, _ ->
            ring(player)
            return@on true
        }
    }

    private fun ring(player: Player) {
        lock(player, 2)
        player.animate(Animation(RING_ANIM))
        sendMessage(player, "The bell resounds loudly throughout the cavern.")
        val wall = WALLS.filter { it.z == player.location.z && reach(it, player.location) }
            .mapNotNull { RegionManager.getObject(it.x, it.y, it.z, Objects.MOLANISK_22545, -1) }
            .minByOrNull { it.location.getDistance(player.location) } ?: return
        if (getStatLevel(player, Skills.SLAYER) < 39) {
            sendMessage(player, "The molanisk ignores the bell. You need a Slayer level of 39 to fight it.")
            return
        }
        animateScenery(wall, jumpAnim(wall.rotation))
        val at = wall.location
        val rotation = wall.rotation
        runTask(player, 1) {
            if (!wall.isActive) return@runTask
            SceneryBuilder.remove(wall)
            val molanisk = core.game.node.entity.npc.NPC.create(NPCs.MOLANISK_5751, at) // qualified: a listener's own NPC is the interaction type
            molanisk.isRespawn = false
            setAttribute(molanisk, ATTR_WALL, at)
            setAttribute(molanisk, ATTR_ROTATION, rotation)
            setAttribute(molanisk, ATTR_SPAWNED, getWorldTicks())
            molanisk.init()
            molanisk.attack(player)
        }
    }

    override fun tick(self: NPC): Boolean {
        if (!self.inCombat() && getWorldTicks() - getAttribute(self, ATTR_SPAWNED, getWorldTicks()) > IDLE_TICKS) {
            restoreWall(self)
            self.clear()
        }
        return true
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        restoreWall(self)
    }

    private fun restoreWall(self: NPC) {
        val at = getAttribute<Location?>(self, ATTR_WALL, null) ?: return
        val rotation = getAttribute(self, ATTR_ROTATION, 0)
        removeAttribute(self, ATTR_WALL)
        GameWorld.Pulser.submit(object : Pulse(platform.scaling.Scaling.respawn(RESPAWN_TICKS)) {
            override fun pulse(): Boolean {
                if (RegionManager.getObject(at.x, at.y, at.z, Objects.MOLANISK_22545, -1) == null) {
                    SceneryBuilder.add(Scenery(Objects.MOLANISK_22545, at, 4, rotation))
                }
                return true
            }
        })
    }

    companion object {
        /** The ten molanisk walls (cache map, wall decorations). */
        val WALLS = listOf(
            Location(2703, 5227, 0), Location(2704, 5215, 0), Location(2712, 5193, 0), Location(2713, 5213, 0),
            Location(2727, 5234, 0), Location(2730, 5205, 0), Location(2732, 5221, 0), Location(2740, 5209, 0),
            Location(2742, 5231, 0), Location(2747, 5206, 0)
        )
        private const val RING_ANIM = 6083
        private const val IDLE_TICKS = 100
        private const val RESPAWN_TICKS = 100
        private const val ATTR_WALL = "academy:molanisk-wall"
        private const val ATTR_ROTATION = "academy:molanisk-rotation"
        private const val ATTR_SPAWNED = "academy:molanisk-spawned"

        /** The bell works within three tiles of the wall. */
        fun reach(wall: Location, player: Location): Boolean =
            Math.abs(wall.x - player.x) <= 3 && Math.abs(wall.y - player.y) <= 3

        /** The molanisk leaps off its wall into the tile: a west wall (rotation 0) sends it east, and so on round. */
        fun jumpAnim(rotation: Int): Int = when (rotation and 3) {
            0 -> 6019 // east
            1 -> 6022 // south
            2 -> 6020 // west
            else -> 6021 // north
        }
    }
}
