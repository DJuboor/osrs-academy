package tests

import content.event.random.RandomEventPlaces
import content.event.random.RandomEvents
import content.quest.dwarfcannon.DMCZone
import content.quest.shilovillage.AhZaRhoonArea
import content.quest.thetouristrap.MiningCampZone
import core.api.MapArea
import core.api.getAttribute
import core.game.node.entity.player.Player
import core.game.system.timer.impl.AntiMacro
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** No random event in a quest's place or near a bank; elsewhere they come as before. */
class RandomEventPlacesTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            if (MapArea.zoneMaps["AhZaRhoonAreaMapArea"] == null) ClassScanner.loadContentInterface(AhZaRhoonArea())
        }
        val camp: MiningCampZone by lazy { MiningCampZone().also { it.newInstance(null) } }
    }

    private val field = Location(3255, 3290, 0) // the cows east of Lumbridge: no bank, no quest
    private val campJail = Location(3285, 3034, 0)
    private val varrockWestBank = Location(3185, 3440, 0) // a step from the booths

    private fun load(l: Location) = Region.load(RegionManager.forId(l.regionId))
    private fun put(p: Player, l: Location) { load(l); val last = p.location; p.location = l; p.zoneMonitor.updateLocation(last) }
    private fun roll(p: Player) = AntiMacro().also { it.nextRandom = RandomEvents.GENIE }.run(p)

    @Test fun questZonesAreQuestPlaces() {
        assertTrue(RandomEventPlaces.questPlace(camp))
        assertTrue(RandomEventPlaces.questPlace(MapArea.zoneMaps["AhZaRhoonAreaMapArea"]!!)) // a Kotlin MapArea
        assertFalse(RandomEventPlaces.questPlace(DMCZone())) // Dwarf Cannon's list of places a cannon may not stand
    }

    @Test fun banksAreFoundByTheirScenery() {
        load(varrockWestBank); load(field)
        assertTrue(RandomEventPlaces.nearBank(varrockWestBank))
        assertFalse(RandomEventPlaces.nearBank(field))
    }

    // the camp above all: an event's teleport out with Ana in her barrel jails the player and puts The Tourist Trap back
    @Test fun noEventStartsInTheMiningCampOrAtABankButOneDoesInAField() {
        TestUtils.getMockPlayer("revplaces").use { p ->
            for (l in listOf(campJail, varrockWestBank)) {
                put(p, l)
                roll(p)
                assertNull(getAttribute<Any?>(p, AntiMacro.EVENT_NPC, null), "an event at $l")
            }
            put(p, field)
            roll(p)
            val npc = AntiMacro.getEventNpc(p)
            assertNotNull(npc, "no event in the field")
            // the player walks into the camp: the event leaves, with no penalty
            put(p, Location(3290, 3020, 0))
            npc!!.location = Location(3291, 3020, 0)
            npc.tick()
            assertTrue(npc.finalized)
            npc.clear()
        }
    }

}
