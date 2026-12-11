package content.skill.construction

import content.skill.construction.BuildHotspot
import content.skill.construction.HouseManager
import content.skill.construction.Room
import content.skill.construction.RoomProperties
import core.api.addDialogueAction
import core.api.impact
import core.api.sendDialogueOptions
import core.api.sendMessage
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.tools.RandomFunction

/**
 * The throne room's lever and floor, and the oubliette below it (2009 Throne room and Oubliette pages).
 *
 * Pull (owner only) works the floor under the 2x2 mat in the middle of the room on the guests standing on it: a steel
 * cage drops on them (pull again to let them out); a trapdoor drops them into the oubliette below; a lesser magic
 * circle holds them and then drops or releases them; a greater one can also expel them from the house.
 * Challenge-mode (owner only) sets challenge mode, PvP challenge mode or off. In challenge mode the oubliette's floor
 * hurts guests in the cage (spikes and flame pit 1-3, the tentacle pool 0-4; without it they just swim), its guard and
 * Rocnar fight, and only the owner may climb the oubliette's ladder. PvP challenge mode also lets everyone in the
 * dungeon fight each other (house deaths cost nothing).
 */
object ThroneRoom {
    val LEVERS = intArrayOf(13672, 13673, 13674)
    val OUBLIETTE_LADDERS = intArrayOf(13328, 13329, 13330)

    /** The floor built in the throne room: -1 none, else BuildHotspot.FLOOR's index (0 decoration .. 4 greater cage). */
    @JvmStatic fun floor(room: Room): Int = room.getHotspot(BuildHotspot.FLOOR)?.decorationIndex ?: -1

    /** Guests on the throne room's middle mat (room tiles 3-4 each way, the same under every rotation). */
    @JvmStatic fun onMat(house: HouseManager, lever: Location): List<Player> {
        val players = house.houseRegion.assemblePlayerList(lever.z)
        return players.filter {
            !Poh.isOwner(it, house) && it.location.chunkX == lever.chunkX && it.location.chunkY == lever.chunkY &&
                it.location.chunkOffsetX in 3..4 && it.location.chunkOffsetY in 3..4
        }
    }

    @JvmStatic fun oublietteBelow(house: HouseManager, at: Location): Location? {
        val room = house.rooms[3][at.chunkX][at.chunkY] ?: return null
        if (room.properties != RoomProperties.OUBILETTE) return null
        val base = house.dungeonRegion?.baseLocation ?: return null
        return base.transform(at.chunkX * 8 + RandomFunction.random(3, 5), at.chunkY * 8 + RandomFunction.random(3, 5), 0)
    }

    @JvmStatic fun cage(house: HouseManager, players: List<Player>) {
        val state = Poh.state(house)
        for (p in players) {
            p.walkingQueue.reset()
            p.pulseManager.clear()
            p.locks.lockMovement(100_000)
            state.caged.add(p)
            sendMessage(p, "You are trapped!")
        }
    }

    @JvmStatic fun release(house: HouseManager) {
        val state = Poh.state(house)
        for (p in state.caged) {
            p.locks.unlockMovement()
            sendMessage(p, "You are free to go.")
        }
        state.caged.clear()
    }

    /** Drops [players] into the oubliette below [at]; false if there's none. */
    @JvmStatic fun drop(house: HouseManager, at: Location, players: Collection<Player>): Boolean {
        if (oublietteBelow(house, at) == null) return false
        for (p in players.toList()) {
            p.locks.unlockMovement()
            Poh.state(house).caged.remove(p)
            sendMessage(p, "The floor gives way beneath you!")
            p.properties.teleportLocation = oublietteBelow(house, at)
        }
        Oubliette.watch(house)
        return true
    }

    @JvmStatic fun pull(owner: Player, house: HouseManager, lever: Location) {
        val room = house.getRoom(lever) ?: return
        val state = Poh.state(house)
        val held = state.caged.filter { Poh.inHouse(it, house) }
        when (floor(room)) {
            -1, 0 -> sendMessage(owner, "You pull the lever, but nothing happens.")
            1 -> if (held.isNotEmpty()) release(house) else cage(house, onMat(house, lever)).also { report(owner, state) }
            2 -> if (!drop(house, lever, onMat(house, lever))) sendMessage(owner, "There's no oubliette below to drop them into.")
            3, 4 -> {
                if (held.isEmpty()) { cage(house, onMat(house, lever)); report(owner, state); return }
                val greater = floor(room) == 4
                val options = mutableListOf("Drop them into the oubliette", "Release them")
                if (greater) options.add("Expel them from the house")
                sendDialogueOptions(owner, "What do you want to do with your prisoners?", *options.toTypedArray())
                addDialogueAction(owner) { _, button ->
                    when (button) {
                        2 -> if (!drop(house, lever, held)) sendMessage(owner, "There's no oubliette below to drop them into.")
                        3 -> release(house)
                        4 -> if (greater) { held.forEach { HouseManager.leave(it); it.locks.unlockMovement() }; state.caged.clear() }
                    }
                }
            }
        }
    }

    private fun report(owner: Player, state: PohState) {
        sendMessage(owner, if (state.caged.isEmpty()) "You pull the lever, but nobody is caught." else "You trap ${state.caged.size} ${if (state.caged.size == 1) "guest" else "guests"}.")
    }

    @JvmStatic fun setChallenge(owner: Player, house: HouseManager, mode: Int) {
        Poh.state(house).challenge = mode
        val text = when (mode) {
            PohState.CHALLENGE -> "The dungeon is now in challenge mode."
            PohState.PVP -> "The dungeon is now in PvP challenge mode."
            else -> "Challenge mode is now off."
        }
        for (z in 0 until 4) for (p in house.houseRegion.assemblePlayerList(z) + (house.dungeonRegion?.assemblePlayerList(z) ?: emptyList())) {
            sendMessage(p, text)
            PohZone.step(p, house)
        }
    }
}

/** The oubliette's floor hurting guests in its cage while challenge mode is on. */
object Oubliette {
    /** OUBLIETTE_FLOOR's decoration under [loc]'s room: 0 spikes, 1 tentacle pool, 2 flame pit, 3 Rocnar, -1 none. */
    @JvmStatic fun floor(house: HouseManager, loc: Location): Int {
        val room = house.getRoom(loc) ?: return -1
        if (room.properties != RoomProperties.OUBILETTE) return -1
        return room.getHotspot(BuildHotspot.OUBLIETTE_FLOOR)?.decorationIndex ?: -1
    }

    @JvmStatic fun inPit(house: HouseManager, p: Player) =
        Poh.inDungeon(p.location, house) && p.location.chunkOffsetX in 3..4 && p.location.chunkOffsetY in 3..4 && floor(house, p.location) >= 0

    /** One tick of the floor's harm on [p]; the damage done. */
    @JvmStatic fun hurt(house: HouseManager, p: Player): Int {
        if (Poh.isOwner(p, house) || Poh.state(house).challenge == PohState.OFF || !inPit(house, p)) return 0
        val hit = when (floor(house, p.location)) {
            0, 2 -> RandomFunction.random(1, 4)
            1 -> RandomFunction.random(0, 5)
            else -> return 0
        }
        impact(p, hit)
        return hit
    }

    /** Starts the floor's pulse for [house] if it isn't running. */
    @JvmStatic fun watch(house: HouseManager) {
        val state = Poh.state(house)
        if (state.games["oubliette"] != null) return
        state.games["oubliette"] = true
        GameWorld.Pulser.submit(object : Pulse(3) {
            override fun pulse(): Boolean {
                val dungeon = house.dungeonRegion
                if (!house.isLoaded || dungeon == null) { state.games.remove("oubliette"); return true }
                val inside = dungeon.assemblePlayerList(0).filter { inPit(house, it) && !Poh.isOwner(it, house) }
                if (inside.isEmpty()) { state.games.remove("oubliette"); return true }
                inside.forEach { hurt(house, it) }
                return false
            }
        })
    }
}

class ThroneRoomListener : InteractionListener {
    override fun defineListeners() {
        on(ThroneRoom.LEVERS, IntType.SCENERY, "pull") { player, node ->
            val house = Poh.houseAt(player) ?: return@on true
            if (!Poh.isOwner(player, house)) { sendMessage(player, "Only the house owner can pull the lever."); return@on true }
            ThroneRoom.pull(player, house, node.location)
            true
        }
        on(ThroneRoom.LEVERS, IntType.SCENERY, "challenge-mode") { player, _ ->
            val house = Poh.houseAt(player) ?: return@on true
            if (!Poh.isOwner(player, house)) { sendMessage(player, "Only the house owner can do that."); return@on true }
            sendDialogueOptions(player, "Set the dungeon to:", "Challenge mode", "PvP challenge mode", "Off")
            addDialogueAction(player) { p, button ->
                when (button) {
                    2 -> ThroneRoom.setChallenge(p, house, PohState.CHALLENGE)
                    3 -> ThroneRoom.setChallenge(p, house, PohState.PVP)
                    4 -> ThroneRoom.setChallenge(p, house, PohState.OFF)
                }
            }
            true
        }
    }
}
