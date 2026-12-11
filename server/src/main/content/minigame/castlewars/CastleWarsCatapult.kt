package content.minigame.castlewars

import core.api.*
import core.game.interaction.InterfaceListener
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.impl.Projectile
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.net.packet.PacketRepository
import core.net.packet.context.ChildPositionContext
import core.net.packet.out.RepositionChild
import core.tools.RandomFunction
import org.rs09.consts.Components

/**
 * The catapult's aiming interface (54): a target pad with a cross you steer with four arrows, then Fire. The pad is the
 * arena, two tiles a step, (0, 0) at its bottom left and (30, 30) at its top right, with your own catapult near the
 * bottom right and the enemy's near the top left: north up for Saradomin, turned half round for Zamorak (the arena is
 * point-symmetric). The rock lands near the aimed tile and hurts everyone on the spot, friend or foe.
 */
class CastleWarsCatapult : InterfaceListener {
    companion object {
        private const val IFACE = Components.CASTLEWARS_CATAPULT_54
        // the cache's components (CastleWarsTest checks them): the Up and Down arrows sit in layer 49 with the Y digits,
        // Left and Right in layer 50 with the X digits
        const val FIRE = 51
        const val CLOSE = 56
        const val UP = 65
        const val DOWN = 66
        const val RIGHT = 67
        const val LEFT = 68
        private const val CROSS = 55
        val X_DIGITS = intArrayOf(63, 64)
        val Y_DIGITS = intArrayOf(61, 62)
        private val DIGIT_ITEMS = intArrayOf(4056, 4057, 4058, 4059, 4060, 4061, 4062, 4063, 4064, 4065)
        private const val ATTR_CATAPULT = "castlewars:catapult"
        private const val ATTR_X = "castlewars:catapult-x"
        private const val ATTR_Y = "castlewars:catapult-y"
        const val ROCK_GFX = 857
        const val IMPACT_GFX = 406

        fun open(player: Player, catapult: Scenery) {
            setAttribute(player, ATTR_CATAPULT, catapult.location)
            setAttribute(player, ATTR_X, 15)
            setAttribute(player, ATTR_Y, 15)
            openInterface(player, IFACE)
        }

        /** The pad's square on the interface (component 48) and the cross's size (55), in pixels. */
        private const val PAD_X = 39
        private const val PAD_Y = 69
        private const val PAD_W = 231
        private const val PAD_H = 229
        private const val CROSS_W = 21
        private const val CROSS_H = 23

        /** The tile a shot aimed at (x, y) is aimed at: (15, 15) is the middle of the arena for either side. */
        fun target(team: CastleWarsTeam, x: Int, y: Int): Location =
            if (team == CastleWarsTeam.SARADOMIN) Location(2369 + 2 * x, 3073 + 2 * y, 0)
            else Location(2430 - 2 * x, 3134 - 2 * y, 0)

        fun fire(player: Player, team: CastleWarsTeam, catapult: Location, x: Int, y: Int) {
            val aim = target(team, x, y)
            val land = platform.rl.Rolls.with(player) { Location(aim.x + RandomFunction.random(-1, 1), aim.y + RandomFunction.random(-1, 1), 0) } // academy: the player's rolls (research/rl/kernel's port)
            val distance = catapult.getDistance(land).toInt()
            val speed = 60 + distance * 5
            Projectile.create(catapult, land, ROCK_GFX, 80, 0, 0, speed, 25, distance).send()
            playAudio(player, 1440)
            sendMessage(player, "You fire the catapult!")
            runWorldTask(maxOf(1, speed / 30)) {
                sendGraphics(IMPACT_GFX, land)
                for (victim in RegionManager.getLocalPlayers(land, 1)) {
                    if (CastleWarsGame.teamOf(victim) == null || victim.location.z != 0) continue
                    val skilled = isQuestComplete(player, content.data.Quests.CATAPULT_CONSTRUCTION) // academy: Catapult Construction's reward
                    if (skilled && CastleWarsGame.teamOf(victim) == team) continue // academy: no friendly fire once the quest is done
                    victim.impactHandler.manualHit(player, platform.rl.Rolls.with(player) { RandomFunction.random(8, 24) }.let { if (skilled) it * 9 / 5 else it }, ImpactHandler.HitsplatType.NORMAL) // academy: 12.5% to 22.5% of the target's life after Catapult Construction
                    sendMessage(victim, "You are hit by a catapult rock!")
                }
            }
        }
    }

    override fun defineInterfaceListeners() {
        onOpen(IFACE) { player, _ -> draw(player); true }
        onClose(IFACE) { player, _ -> removeAttributes(player, ATTR_CATAPULT, ATTR_X, ATTR_Y); true }
        on(IFACE) { player, _, _, button, _, _ ->
            var x = getAttribute(player, ATTR_X, 15)
            var y = getAttribute(player, ATTR_Y, 15)
            when (button) {
                LEFT -> x--
                RIGHT -> x++
                UP -> y++
                DOWN -> y--
                CLOSE -> { closeInterface(player); return@on true }
                FIRE -> {
                    val team = CastleWarsGame.teamOf(player)
                    val catapult = getAttribute<Location?>(player, ATTR_CATAPULT, null)
                    closeInterface(player)
                    if (team == null || catapult == null) return@on true
                    if (!player.location.withinDistance(catapult, 3)) {
                        sendMessage(player, "You have moved too far from the catapult.")
                        return@on true
                    }
                    if ((getScenery(catapult)?.id ?: -1) !in CastleWars.catapults) {
                        sendMessage(player, "The catapult is out of action.")
                        return@on true
                    }
                    if (!removeItem(player, CastleWars.cwRock)) {
                        sendMessage(player, "You need a rock to fire the catapult.")
                        return@on true
                    }
                    fire(player, team, catapult, x, y)
                    return@on true
                }
                else -> return@on true
            }
            setAttribute(player, ATTR_X, x.coerceIn(0, CastleWars.catapultRange))
            setAttribute(player, ATTR_Y, y.coerceIn(0, CastleWars.catapultRange))
            draw(player)
            return@on true
        }
    }

    private fun draw(player: Player) {
        val x = getAttribute(player, ATTR_X, 15)
        val y = getAttribute(player, ATTR_Y, 15)
        // the cross's middle on the step's square of the pad, y counting up from the bottom
        val px = PAD_X + (2 * x + 1) * PAD_W / 62 - CROSS_W / 2
        val py = PAD_Y + (2 * (30 - y) + 1) * PAD_H / 62 - CROSS_H / 2
        PacketRepository.send(RepositionChild::class.java, ChildPositionContext(player, IFACE, CROSS, px, py))
        for ((digits, n) in listOf(X_DIGITS to x, Y_DIGITS to y)) {
            sendItemOnInterface(player, IFACE, digits[0], DIGIT_ITEMS[n / 10])
            sendItemOnInterface(player, IFACE, digits[1], DIGIT_ITEMS[n % 10])
        }
    }
}
