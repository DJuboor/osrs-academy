package content.event.random

import core.ServerConstants
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction

/**
 * Instanced random events (Gravedigger, Pinball, Beekeeper, Evil Twin): each player gets a private copy of the
 * event's map region. The copy is taken whole (DynamicRegion.create(regionId)), so no engine change is needed;
 * tiles inside it keep their offset from the region's south-west corner.
 *
 * A mandatory event recaptures the player on login: logging out puts them back where they were taken from (the
 * region copy is thrown away), and logging in takes them straight back into a fresh copy, as in 2007-2009
 * (https://www.youtube.com/watch?v=VmyHHMWl47U).
 */
object RandomEventInstance {
    const val MANDATORY = "/save:mandatory-instanced-random"
    private const val LOGOUT_KEY = "random-event-instance-logout"
    private const val REGION_ATTR = "random-event-instance-region"

    /** Gravedigger's graveyard, the beehive field and the pinball room share region 7758 (1920-1983, 4992-5055). */
    const val REGION_GRAVEDIGGER_PINBALL_BEES = 7758

    /** Molly's room and the evil twin's pen (1856-1919, 5120-5183). */
    const val REGION_EVIL_TWIN = 7504

    fun create(player: Player, regionId: Int): DynamicRegion {
        clear(player)
        val region = DynamicRegion.create(regionId)
        setAttribute(player, REGION_ATTR, region)
        val base = region.baseLocation
        borders().register(ZoneBorders(base.x, base.y, base.x + 63, base.y + 63))
        registerLogoutListener(player, LOGOUT_KEY) { p ->
            val back = getAttribute<Location?>(p, "/save:original-loc", null)
            if (back != null) p.location = back
            clear(p)
        }
        return region
    }

    /** Throws the player's copy away (NPCs included) and stops the logout hook. */
    fun clear(player: Player) {
        clearLogoutListener(player, LOGOUT_KEY)
        val region = getAttribute<DynamicRegion?>(player, REGION_ATTR, null) ?: return
        removeAttribute(player, REGION_ATTR)
        val base = region.baseLocation
        borders().unregister(ZoneBorders(base.x, base.y, base.x + 63, base.y + 63))
        region.clear()
    }

    fun region(player: Player): DynamicRegion? = getAttribute<DynamicRegion?>(player, REGION_ATTR, null)

    /** The copy of a real tile inside the player's instance. */
    fun local(player: Player, real: Location): Location {
        val base = region(player)?.baseLocation ?: return real
        return base.transform(real.x and 63, real.y and 63, real.z)
    }

    fun makeMandatory(player: Player, event: RandomEvents) = setAttribute(player, MANDATORY, event.name)

    /** Called when the event is finished: the player is free and the copy is gone. */
    fun finish(player: Player) {
        removeAttribute(player, MANDATORY)
        clear(player)
    }

    /** LoginConfiguration calls this once per login. */
    @JvmStatic
    fun recapture(player: Player) {
        val name = getAttribute<String?>(player, MANDATORY, null) ?: return
        val event = try { RandomEvents.valueOf(name) } catch (_: Exception) { null }
        if (event == null) { removeAttribute(player, MANDATORY); return }
        event.npc.mandatoryInstanceRecapture(player)
    }

    fun spawn(region: DynamicRegion, npc: NPC, loc: Location, dir: Direction = Direction.SOUTH, walkRadius: Int = 0): NPC {
        npc.location = loc
        region.NPCs.add(npc)
        npc.isRespawn = false
        npc.isWalks = walkRadius != 0
        npc.direction = dir
        npc.walkRadius = walkRadius
        npc.init()
        return npc
    }

    private fun borders() = MapArea.zoneMaps[InstancedRandomEventBorders::class.java.simpleName + "MapArea"]!!

    /** Back to where the event found the player, wherever they are now. */
    fun originalLocation(player: Player): Location = getAttribute(player, "/save:original-loc", ServerConstants.HOME_LOCATION)!!
}

/**
 * Rules inside every instanced random event: no randoms, cannons, followers or teleports. The inventory stays open
 * (Gravedigger's coffins and the Beekeeper's flax need it); a death here is a safe death.
 */
class InstancedRandomEventBorders : MapArea {
    override fun defineAreaBorders(): Array<ZoneBorders> = arrayOf()

    override fun getRestrictions(): Array<ZoneRestriction> =
        arrayOf(ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON, ZoneRestriction.FOLLOWERS, ZoneRestriction.TELEPORT, ZoneRestriction.OFF_MAP)

    override fun canStartDeath(entity: Entity, killer: Entity): Boolean? = if (entity is Player) false else null
}
