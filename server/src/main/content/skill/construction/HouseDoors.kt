package content.skill.construction

import core.api.animate
import core.api.getUsedOption
import core.api.handleAutowalkDoor
import core.api.rewardXP
import core.api.sendMessage
import core.game.global.action.DoorActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.tools.RandomFunction

/**
 * The dungeon's doors (oak, steel-plated, marble) and the oubliette's cage doors. The owner opens them; to a guest
 * they are locked, and he gets through by picking the lock (Thieving) or forcing it (Strength), as the 2009 Dungeon
 * and Oubliette pages say. Picking or forcing a cage door gives 10-20 xp by cage (20 for the bone cage, 2009 page).
 * The success chance grows with the level and falls with the door's tier; the cache gives no level requirements.
 * These listeners take the doors from PickableDoorHandler, which ran "open" and "pick-lock" on them as world doors.
 */
class HouseDoors : InteractionListener {
    companion object {
        /** Dungeon doors by tier: oak, steel-plated, marble (left and right leaves). */
        @JvmField val DUNGEON = arrayOf(intArrayOf(13344, 13345), intArrayOf(13346, 13347), intArrayOf(13348, 13349))
        /** Cage doors by tier: oak, oak and steel, steel, spiked, bone. */
        @JvmField val CAGE = intArrayOf(13314, 13317, 13320, 13323, 13326)

        @JvmStatic fun tier(id: Int): Int = CAGE.indexOf(id).takeIf { it >= 0 } ?: DUNGEON.indexOfFirst { id in it }

        /** The chance to pick or force a door of [tier] at [level] (cage tiers 0-4, dungeon doors 0-2 scaled to match). */
        @JvmStatic fun chance(level: Int, tier: Int, cage: Boolean): Double {
            val t = if (cage) tier else tier * 2
            return (0.2 + (level - 10 - 15 * t) / 60.0).coerceIn(0.05, 0.95)
        }

        @JvmStatic fun xp(tier: Int, cage: Boolean): Double = if (cage) 10.0 + 2.5 * tier else 15.0 + 10.0 * tier

        /** A guest's try at [door]: true if he got through. */
        @JvmStatic fun attempt(player: Player, door: Scenery, force: Boolean, roll: Double = RandomFunction.RANDOM.nextDouble()): Boolean {
            val cage = door.id in CAGE
            val tier = tier(door.id)
            val skill = if (force) Skills.STRENGTH else Skills.THIEVING
            sendMessage(player, if (force) "You try to force the lock..." else "You attempt to pick the lock...")
            animate(player, if (force) 2554 else 2246)
            if (roll >= chance(player.skills.getLevel(skill), tier, cage)) {
                sendMessage(player, if (force) "You fail to force the lock." else "You fail to pick the lock.")
                return false
            }
            sendMessage(player, if (force) "You force the lock open." else "You manage to pick the lock.")
            rewardXP(player, skill, xp(tier, cage))
            handleAutowalkDoor(player, door)
            return true
        }
    }

    override fun defineListeners() {
        val ids = DUNGEON.flatMap { it.toList() }.toIntArray() + CAGE
        on(ids, IntType.SCENERY, "open") { player, node ->
            val door = node as Scenery
            val house = Poh.houseAt(player)
            if (house != null && !Poh.isOwner(player, house)) {
                sendMessage(player, "The door is locked.")
                return@on true
            }
            val second = DoorActionHandler.getSecondDoor(door, player)
            DoorActionHandler.open(door, second, door.id + if (door.id in CAGE) 1 else 6, second?.let { it.id + 6 } ?: -1, true, 500, false)
            true
        }
        on(ids, IntType.SCENERY, "pick-lock", "force") { player, node ->
            val house = Poh.houseAt(player)
            if (house != null && Poh.isOwner(player, house)) {
                sendMessage(player, "It's your house; you have the key.")
                return@on true
            }
            attempt(player, node as Scenery, getUsedOption(player) == "force")
            true
        }
    }
}
