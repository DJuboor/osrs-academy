package content.skill.construction

import content.skill.construction.HouseManager
import content.skill.construction.RoomProperties
import core.api.adjustLevel
import core.api.getWorldTicks
import core.api.impact
import core.api.rewardXP
import core.api.sendMessage
import core.api.stun
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.tools.RandomFunction

/**
 * The dungeon's traps (corridor and junction trap spaces). Outside building mode each trap is swapped for its hidden
 * twin (the cache's "Spike hidden" and so on, its id + 5), so guests can't see it. A guest stepping on one rolls to
 * dodge on Agility (the 2009 rule: "players with a high Agility level may evade"; dodging the marble and teleport traps
 * gives 15 and 20 Agility xp); a dodged trap is disarmed for the rest of the house's load. The owner walks over his
 * own traps. Effects follow the 2009 pages: the man trap does 9-12 and holds you, the tangle vine holds you, the
 * marble trap drains 3 Agility, the teleport trap sends you to the oubliette (or the dungeon's start without one).
 */
object DungeonTraps {
    enum class Trap(val shown: Int, val tier: Int, val dodgeXp: Double) {
        SPIKE(13356, 0, 8.0), MAN(13357, 1, 10.0), TANGLE(13358, 2, 12.0), MARBLE(13359, 3, 15.0), TELEPORT(13360, 4, 20.0);
        val hidden get() = shown + 5
        companion object {
            fun forObject(id: Int) = values().firstOrNull { it.shown == id || it.hidden == id }
        }
    }

    private const val LAST = "poh:trap-tick"

    /** Hides the house's built traps (house load, building mode off). */
    @JvmStatic fun hide(house: HouseManager) {
        if (house.isBuildingMode) return
        val dungeon = house.dungeonRegion as? DynamicRegion ?: return
        for (x in 0 until 8) for (y in 0 until 8) {
            if (house.rooms[3][x][y] == null) continue
            val chunk = dungeon.chunks[x][y][0] ?: continue
            val swap = ArrayList<Scenery>()
            for (row in chunk.objects) for (col in row) for (o in col) if (o != null && Trap.values().any { it.shown == o.id }) swap.add(o)
            for (o in swap) SceneryBuilder.replace(o, o.transform(o.id + 5))
        }
    }

    /** The trap under [loc], if any. */
    @JvmStatic fun trapAt(loc: Location): Scenery? {
        for (t in Trap.values()) {
            RegionManager.getObject(loc.x, loc.y, loc.z, t.hidden, -1)?.let { return it }
            RegionManager.getObject(loc.x, loc.y, loc.z, t.shown, -1)?.let { return it }
        }
        return null
    }

    /** [player] stepped onto a tile of [house]: springs a trap there on a guest. */
    @JvmStatic fun step(player: Player, house: HouseManager) {
        if (house.isBuildingMode || Poh.isOwner(player, house) || !Poh.inDungeon(player.location, house)) return
        val obj = trapAt(player.location) ?: return
        val trap = Trap.forObject(obj.id) ?: return
        if (player.getAttribute(LAST, -10) + 3 > getWorldTicks()) return
        player.setAttribute(LAST, getWorldTicks())
        spring(player, house, trap, obj)
    }

    /** The chance to dodge [trap] at Agility [level]. */
    @JvmStatic fun dodgeChance(level: Int, trap: Trap): Double = level.toDouble() / (level + 60 + 20 * trap.tier)

    @JvmStatic fun spring(player: Player, house: HouseManager, trap: Trap, obj: Scenery, roll: Double = RandomFunction.RANDOM.nextDouble()) {
        if (roll < dodgeChance(player.skills.getLevel(Skills.AGILITY), trap)) {
            sendMessage(player, "You spot a trap and step around it, disarming it.")
            rewardXP(player, Skills.AGILITY, trap.dodgeXp)
            SceneryBuilder.remove(obj)
            return
        }
        when (trap) {
            Trap.SPIKE -> {
                sendMessage(player, "Spikes shoot up from the floor!")
                impact(player, RandomFunction.random(3, 9))
            }
            Trap.MAN -> {
                sendMessage(player, "A man trap snaps shut on your leg!")
                impact(player, RandomFunction.random(9, 13))
                stun(player, 5, false)
            }
            Trap.TANGLE -> {
                sendMessage(player, "Vines spring up and tangle around you!")
                stun(player, 8, false)
            }
            Trap.MARBLE -> {
                sendMessage(player, "A marble block drops on your foot!")
                adjustLevel(player, Skills.AGILITY, -3)
                impact(player, RandomFunction.random(2, 6))
            }
            Trap.TELEPORT -> {
                sendMessage(player, "You step on a teleport trap!")
                player.walkingQueue.reset()
                player.properties.teleportLocation = teleportTarget(house)
            }
        }
    }

    /** Where the teleport trap sends a guest: the oubliette's floor, else the dungeon's stairs room, else the portal. */
    @JvmStatic fun teleportTarget(house: HouseManager): Location {
        val base = house.dungeonRegion?.baseLocation ?: return house.enterLocation
        val rooms = house.rooms[3]
        for (x in 0 until 8) for (y in 0 until 8) if (rooms[x][y]?.properties == RoomProperties.OUBILETTE) return base.transform(x * 8 + 3, y * 8 + 3, 0)
        for (x in 0 until 8) for (y in 0 until 8) if (rooms[x][y]?.properties == RoomProperties.DUNGEON_STAIRS) return base.transform(x * 8 + 2, y * 8 + 3, 0)
        return house.enterLocation
    }
}
