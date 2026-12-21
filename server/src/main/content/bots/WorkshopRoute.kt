package content.bots

import core.game.bots.Script
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import core.game.world.repository.Repository
import platform.agent.nav.Nav
import platform.bots.minigames.Scan

/** Re-evaluate after each trip. A closed door, depletion or a player taking the anvil can change the next leg. */
internal fun Player.atWorkshop(centre: Location, radius: Int, matches: (Scenery) -> Boolean): Scenery? {
    val (x, y) = centre.x to centre.y
    val choices = Scan.objects(x - radius, y - radius, x + radius, y + radius, centre.z, matches)
    val visitors = if (choices.size > 1) Repository.players.filter {
        it != null && it !== this && it.isActive && !it.isArtificial && it.location.withinMaxnormDistance(centre, radius + 1)
    } else emptyList()
    val station = choices.filter { obj -> visitors.none { it.location.withinMaxnormDistance(obj.location, 1) } }
        .minByOrNull { location.getDistance(it.location) } ?: return null
    if (location.withinMaxnormDistance(station.location, 1)) {
        faceLocation(station.location)
        return station
    }
    if (Nav.planner != null) Nav.travel(this, station.location, reach = 1, run = true)
    else if (location.z == centre.z) Pathfinder.find(this, station.location).walk(this)
    return null
}

internal fun Script.enRoute() = Nav.travelling(bot) || bot.walkingQueue.isMoving

internal fun Player.bankOutput(id: Int) {
    bank.addItem(inventory.getSlot(Item(id)), inventory.getAmount(id))
}
