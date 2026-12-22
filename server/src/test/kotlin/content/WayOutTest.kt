package content

import TestUtils
import core.api.getScenery
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll

/**
 * Doors that refuse from one side only must still let out whoever stands inside, and a ladder, stair or tunnel must land
 * where it does in the real game. A door stands on an edge of its own tile, so the player at it is on that very tile on
 * one of its two sides: code that took the tile for the other side shut people in. Landings are OSRS's and 2004's.
 */
class WayOutTest {
    companion object { init { Sweep.boot() } }

    private fun at(x: Int, y: Int, z: Int = 0) = Location.create(x, y, z)

    private fun <T> withPlayer(name: String, run: (Player) -> T): T = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER).use { p ->
        for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
        run(p)
    }

    /** Clicks option [option] of the object [id] on [tile] from [from], as the client does, and returns where the player ends up. */
    private fun click(p: Player, id: Int, tile: Location, from: Location, option: Int = 0): Location {
        p.dialogueInterpreter.close(); p.interfaceManager.closeChatbox(); p.unlock(); p.walkingQueue.reset()
        p.location = from
        TestUtils.advanceTicks(1, false)
        PacketProcessor.enqueue(Packet.SceneryAction(p, option, id, tile.x, tile.y))
        TestUtils.advanceTicks(12, false)
        return p.location
    }

    /** A door that asks something on the way in: the object, its tile, inside, outside. */
    private class Exit(val name: String, val id: Int, val tile: Location, val inside: Location, val outside: Location)
    private val exits = listOf(
        Exit("Edgeville's brass key shed", 1804, at(3115, 3450), at(3115, 3450), at(3115, 3449)),
        Exit("Velrak's cell", 31838, at(2931, 9689), at(2931, 9689), at(2931, 9690)),
        Exit("the other Taverley cell", 31838, at(2931, 9695), at(2931, 9695), at(2931, 9694)),
        Exit("the Fishing Contest", 47, at(2642, 3442), at(2642, 3442), at(2643, 3442)),
        Exit("the Fishing Contest, other half", 48, at(2642, 3441), at(2642, 3441), at(2643, 3441)),
        Exit("the Phoenix weapon store", 2398, at(3251, 3386), at(3251, 3385), at(3251, 3386)),
        Exit("Brimhaven's treasure room", 2621, at(2764, 3197), at(2764, 3197), at(2763, 3197)),
        Exit("Brimhaven's side room", 2622, at(2781, 3197), at(2781, 3197), at(2781, 3196)),
        Exit("Shilo Village", 2259, at(2875, 2952), at(2874, 2952), at(2875, 2952)),
        Exit("Shilo Village, other half", 2260, at(2875, 2953), at(2874, 2953), at(2875, 2953)),
    )

    @Test fun a_door_that_asks_for_something_outside_lets_you_out_from_inside() = assertAll(exits.map { e -> {
        withPlayer("wo-${e.id}-${e.tile.y}") { p ->
            assertEquals(e.outside, click(p, e.id, e.tile, e.inside), "out of ${e.name}")
            assertEquals(e.outside, click(p, e.id, e.tile, e.outside), "into ${e.name} without what it asks for")
        }
    } })

    @Test fun wydin_asks_for_the_apron_at_the_shop_side_only() = withPlayer("wo-wydin") { p ->
        assertEquals(at(3012, 3204), click(p, 2069, at(3012, 3204), at(3011, 3204)), "back into the shop")
        assertEquals(at(3012, 3204), click(p, 2069, at(3012, 3204), at(3012, 3204)), "without an apron")
    }

    @Test fun the_sheep_pen_opens_from_inside_without_the_gear() = withPlayer("wo-sheep") { p ->
        // it swings open rather than walking you through, so the shut gate is gone from its tile
        click(p, 167, at(2594, 3361), at(2595, 3361))
        assertEquals(null, getScenery(at(2594, 3361))?.id?.takeIf { it == 167 })
    }

    /** A ladder, stair, rope, tunnel or gangplank: the object, its tile, from, to. */
    private class Way(val id: Int, val tile: Location, val from: Location, val to: Location)
    private val ways = listOf(
        // Dorgesh-Kaan: two stairs a few tiles apart led to each other's landing, and the long southern flight nowhere
        Way(22937, at(2738, 5278), at(2738, 5277), at(2738, 5281, 1)), Way(22938, at(2738, 5279, 1), at(2738, 5281, 1), at(2738, 5277)),
        Way(22937, at(2713, 5278), at(2713, 5277), at(2713, 5281, 1)), Way(22938, at(2713, 5279, 1), at(2713, 5281, 1), at(2713, 5277)),
        Way(22937, at(2731, 5306), at(2730, 5306), at(2734, 5306, 1)), Way(22938, at(2732, 5306, 1), at(2734, 5306, 1), at(2730, 5306)),
        Way(22941, at(2722, 5252, 1), at(2722, 5255, 1), at(2722, 5249, 3)), Way(22942, at(2722, 5250, 3), at(2722, 5249, 3), at(2722, 5255, 1)),
        // the Red Axe's stairs in Keldagrim
        Way(34040, at(2865, 10222), at(2865, 10221), at(2865, 10224, 1)), Way(34041, at(2865, 10223, 1), at(2865, 10224, 1), at(2865, 10221)),
        // Sophanem's roofs: two floors at once
        Way(20356, at(3308, 2803), at(3309, 2803), at(3307, 2803, 2)), Way(20357, at(3308, 2803, 2), at(3307, 2803, 2), at(3309, 2803)),
        Way(20356, at(3279, 2771, 1), at(3279, 2772, 1), at(3279, 2770, 3)), Way(20357, at(3279, 2771, 3), at(3279, 2770, 3), at(3279, 2772, 1)),
        Way(20356, at(3283, 2771, 1), at(3283, 2772, 1), at(3283, 2770, 3)), Way(20357, at(3283, 2771, 3), at(3283, 2770, 3), at(3283, 2772, 1)),
        // the Agility Arena's ropes go straight up
        Way(3610, at(2760, 9557), at(2759, 9557), at(2760, 9557, 3)), Way(3610, at(2783, 9591), at(2782, 9591), at(2783, 9591, 3)),
        Way(3610, at(2806, 9579), at(2805, 9579), at(2806, 9579, 3)),
        // Port Tyras' ship, Entrana's magic door
        Way(17408, at(2142, 3123), at(2142, 3122), at(2142, 3125, 1)), Way(17409, at(2142, 3124, 1), at(2142, 3125, 1), at(2142, 3122)),
        Way(2407, at(2874, 9750), at(2873, 9750), at(3250, 3772)),
        // the Underground Pass: the unicorn's tunnel, and the mud under the well
        Way(3218, at(2401, 9611), at(2401, 9610), at(2371, 9666)), Way(3219, at(2371, 9665), at(2371, 9666), at(2401, 9610)),
        Way(3307, at(2423, 9661), at(2424, 9660), at(2418, 9674)),
    )

    @Test fun climbs_and_tunnels_land_where_they_should() = assertAll(ways.map { w -> {
        withPlayer("wo-${w.id}-${w.tile.x}-${w.tile.z}") { p -> assertEquals(w.to, click(p, w.id, w.tile, w.from), "${w.id} at ${w.tile}") }
    } })

    /** The Underground Pass's locks: the object, its tile, and the tiles its door stands between. */
    private class Lock(val id: Int, val door: Location, val a: Location, val b: Location)
    private val locks = listOf(2381, 2384, 2387, 2390, 2393).flatMap { x -> listOf( // the slaves' cells, five on each side of the corridor
        Lock(3266, at(x, 9655), at(x, 9655), at(x, 9654)), Lock(3266, at(x, 9656), at(x, 9656), at(x, 9657))) } + listOf(
        Lock(3268, at(2380, 9619), at(2380, 9619), at(2381, 9619)), Lock(3268, at(2404, 9620), at(2404, 9620), at(2403, 9620))) // the thief's way round the beams

    @Test fun a_picked_lock_in_the_underground_pass_lets_you_through_that_door() = assertAll(locks.map { l -> {
        withPlayer("wo-lock-${l.door.x}-${l.door.y}") { p ->
            fun pick(from: Location, to: Location) = (1..40).any { click(p, l.id, l.door, from) == to } // the lock may resist
            assertEquals(true, pick(l.a, l.b), "from ${l.a} to ${l.b}")
            assertEquals(true, pick(l.b, l.a), "from ${l.b} to ${l.a}")
        }
    } })
}
