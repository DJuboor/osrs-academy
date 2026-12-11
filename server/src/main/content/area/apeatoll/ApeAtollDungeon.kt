package content.area.apeatoll

import content.quest.undergroundpass.UndergroundPassListeners
import core.api.*
import core.api.utils.PlayerCamera
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import core.tools.RandomFunction

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Zombie mapping OSRS level -> 530 id from the knowledge store (1467=82, 1465=98, 1466=129); spider 1473; enclave
 *   skeleton 90.
 * - Spider poison 25 (wiki: starts at 48 LP); spike 7.5% and rock-trap 7.5-13% of current HP (RS wiki formulas; OSRS
 *   says spikes hit 4).
 * - Shelter from falling rocks = any of the 9 tiles around the player has a wall/blocking clip flag (no source lists
 *   the ledge tiles).
 * - Running past a rock trap: 50%. Hit messages for spikes/rocks/shaking are written, not sourced.
 * - Gnome Waiter's "has gnome food" check by item name list.
 */

/**
 * Zooknock's tunnel under Ape Atoll (and the trapped passage of the temple dungeon beside it): the floor spikes that
 * show as dots, the trapped rocks a plank crosses, and the rocks that fall whenever the cave shakes on anyone not
 * sheltering under a ledge, monkey or not (RuneScape and OSRS wiki "Ape Atoll Dungeon", archive/online, osrs and rs pages).
 */
class ApeAtollDungeon : MapArea {
    companion object {
        val BORDERS = arrayOf(ZoneBorders(2688, 9088, 2815, 9150, 0, true), ZoneBorders(2776, 9185, 2795, 9210, 0, true))

        /** The floor spikes (scenery 36712) as placed by the cache: x, y pairs on plane 0. */
        private val SPIKE_TILES = intArrayOf(
            2691, 9115, 2701, 9142, 2703, 9106, 2703, 9108, 2704, 9113, 2705, 9102, 2706, 9106, 2706, 9109, 2707, 9103,
            2707, 9113, 2708, 9132, 2708, 9136, 2709, 9110, 2709, 9134, 2710, 9106, 2710, 9114, 2711, 9104, 2711, 9111,
            2711, 9131, 2712, 9133, 2712, 9136, 2713, 9107, 2713, 9109, 2713, 9130, 2715, 9119, 2715, 9134, 2715, 9137,
            2716, 9131, 2717, 9133, 2719, 9130, 2725, 9097, 2733, 9105, 2735, 9122, 2736, 9120, 2737, 9123, 2738, 9117,
            2739, 9119, 2739, 9127, 2740, 9098, 2740, 9105, 2740, 9122, 2740, 9135, 2741, 9125, 2742, 9097, 2742, 9103,
            2742, 9107, 2742, 9121, 2743, 9100, 2743, 9123, 2744, 9098, 2745, 9104, 2745, 9106, 2746, 9099, 2746, 9101,
            2793, 9115, 2796, 9112, 2809, 9111, 2783, 9191, 2784, 9200, 2785, 9204, 2790, 9193
        )
        val SPIKES: Set<Location> = (SPIKE_TILES.indices step 2).map { Location(SPIKE_TILES[it], SPIKE_TILES[it + 1], 0) }.toSet()

        /** The two trapped rocks ("A rock", 4883) beside their stalagmites. */
        const val TRAPPED_ROCK = 4883
        val ROCK_TILES = setOf(Location(2693, 9109, 0), Location(2743, 9146, 0))
        const val PLANK = 960

        private const val ATTR_SHAKING = "apeatoll:dungeon-shaking"
        private const val ATTR_TRAP = "apeatoll:dungeon-trap"

        fun inside(loc: Location) = BORDERS.any { it.insideBorder(loc) }

        /** A share of the player's current hitpoints, never less than one. */
        fun share(player: Player, percent: Double) = maxOf(1, Math.ceil(getDynLevel(player, Skills.HITPOINTS) * percent / 100.0).toInt())

        /** Under a ledge: the tile touches rock (a wall or a blocking object on it or beside it). */
        fun sheltered(loc: Location): Boolean {
            for (dx in -1..1) for (dy in -1..1) {
                val flag = RegionManager.getClippingFlag(loc.z, loc.x + dx, loc.y + dy)
                if (flag == -1 || flag and 0x2001FF != 0) return true
            }
            return false
        }

        /** The cave shakes every so often; anyone in the open takes 4% plus 1-10% of their current hitpoints. */
        fun startShaking(player: Player) {
            if (getAttribute(player, ATTR_SHAKING, false)) return
            setAttribute(player, ATTR_SHAKING, true)
            GameWorld.Pulser.submit(object : Pulse(RandomFunction.random(20, 40), player) {
                override fun pulse(): Boolean {
                    if (!player.isActive || !inside(player.location)) {
                        removeAttribute(player, ATTR_SHAKING)
                        PlayerCamera(player).reset()
                        return true
                    }
                    PlayerCamera(player).shake(0, 2, 1, 10, 120)
                    sendMessage(player, "The cave starts to shake...")
                    GameWorld.Pulser.submit(object : Pulse(2, player) {
                        override fun pulse(): Boolean {
                            PlayerCamera(player).reset()
                            if (player.isActive && inside(player.location) && !sheltered(player.location)) {
                                sendMessage(player, "Some rocks fall from the ceiling and hit you.")
                                impact(player, share(player, 4.0 + RandomFunction.random(1, 11)))
                            }
                            return true
                        }
                    })
                    delay = RandomFunction.random(20, 40)
                    return false
                }
            })
        }
    }

    override fun defineAreaBorders() = BORDERS

    override fun areaEnter(entity: Entity) {
        if (entity is Player) startShaking(entity)
    }

    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        val player = entity as? Player ?: return
        if (location in SPIKES) {
            sendMessage(player, "You step on some spikes!")
            sendChat(player, "Ouch!")
            impact(player, share(player, 7.5))
        } else if (location in ROCK_TILES && getAttribute(player, ATTR_TRAP, 0) < getWorldTicks()) {
            setAttribute(player, ATTR_TRAP, getWorldTicks() + 2)
            // a quick run across can get past it before it springs
            if (player.walkingQueue.isRunning && RandomFunction.random(2) == 0) return
            sendMessage(player, "You trigger a trap and rocks fall on you!")
            impact(player, share(player, 7.5 + RandomFunction.random(0, 6)))
        }
    }
}

/** The trapped rocks: searched, they give themselves away; a plank laid across lets you walk over and keep it. */
class ApeAtollDungeonListeners : InteractionListener {
    override fun defineListeners() {
        on(ApeAtollDungeon.TRAPPED_ROCK, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "The rock appears to move slightly... It's a trap!")
            sendMessage(player, "Maybe you can find a way to cross over it...")
            return@on true
        }
        onUseWith(IntType.SCENERY, ApeAtollDungeon.PLANK, ApeAtollDungeon.TRAPPED_ROCK) { player, _, rock ->
            sendMessage(player, "You place the plank across the rock and walk over it, taking the plank with you.")
            UndergroundPassListeners.stepOver(player, rock as Scenery, 819, 45)
            return@onUseWith true
        }
    }
}
