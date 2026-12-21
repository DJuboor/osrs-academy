package content

import TestUtils
import content.bots.SeersFlax
import content.bots.atWorkshop
import platform.bots.minigames.Scan
import content.bots.VarrockSmither
import content.scenery.DoorManagingPlugin
import content.scenery.FieldPickingPlugin
import content.scenery.LadderManagingPlugin
import core.game.bots.Script
import core.game.world.map.Location
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.agent.nav.Nav
import platform.agent.nav.NavTicker

class WorkshopRoutesTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            ClassScanner.definePlugins(DoorManagingPlugin(), LadderManagingPlugin(), FieldPickingPlugin())
            ClassScanner.loadContentInterface(NavTicker())
            Nav.init(listOf(12597, 12853, 10805, 10806, 11061, 11062))
        }
    }

    private fun run(script: Script, done: () -> Boolean) {
        val p = script.bot
        val path = mutableListOf<String>()
        repeat(750) { tick ->
            if (done()) return
            if (tick % 40 == 0) path.add("${p.location} nav=${Nav.travelling(p)} moving=${p.walkingQueue.isMoving} pulse=${p.pulseManager.current}")
            if (!p.pulseManager.hasPulseRunning() && p.scripts.getActiveScript() == null) script.tick()
            TestUtils.advanceTicks(1, false)
        }
        error("Stuck at ${p.location} bag ${p.inventory.toArray().filterNotNull().groupingBy { it.id }.eachCount()} via $path")
    }

    @Test fun playerKeepsOtherItemsAndCanResumeUpstairs() {
        TestUtils.getMockPlayer("Spinning").use { p ->
            val spinner = SeersFlax()
            spinner.bot = p
            spinner.init(true)
            spinner.setLevel(core.game.node.entity.skill.Skills.CRAFTING, 10)
            p.inventory.add(core.game.node.item.Item(995, 30))
            p.inventory.add(core.game.node.item.Item(1779))
            p.location = Location(2711, 3471, 1)
            run(spinner) { p.bank.getAmount(1777) == 1 }
            assertEquals(30, p.inventory.getAmount(995))
            assertEquals(0, p.location.z)
        }
    }

    @Test fun aVisitorClaimsTheSmithsFirstChoiceDuringTheWalk() {
        TestUtils.getMockPlayer("WestVisitor").use { visitor ->
            TestUtils.getMockPlayer("WestWorker", isBot = true).use { smith ->
                val forge = Location(3186, 3425, 0)
                val anvils = Scan.objects(3183, 3422, 3189, 3428, 0) { it.name.equals("Anvil", true) }
                assertTrue(anvils.size > 1)
                visitor.location = Location(3185, 3434, 0)
                smith.location = Location(3189, 3436, 0)
                val first = anvils.minByOrNull { smith.location.getDistance(it.location) }!!
                assertNull(smith.atWorkshop(forge, 3) { it in anvils })
                TestUtils.advanceTicks(1, false)
                visitor.location = (-1..1).flatMap { x -> (-1..1).map { y -> first.location.transform(x, y, 0) } }
                    .first { at -> core.game.world.map.RegionManager.isTeleportPermitted(at) &&
                        anvils.any { !it.location.withinMaxnormDistance(at, 1) } }
                repeat(150) {
                    if (!Nav.travelling(smith) && !smith.walkingQueue.isMoving) {
                        val station = smith.atWorkshop(forge, 3) { it.name.equals("Anvil", true) }
                        if (station != null) {
                            assertNotEquals(first.location, station.location)
                            assertFalse(station.location.withinMaxnormDistance(visitor.location, 1))
                            return
                        }
                    }
                    TestUtils.advanceTicks(1, false)
                }
                error("Smith stopped at ${smith.location} when the visitor arrived at ${visitor.location}")
            }
        }
    }

    @Test fun theSpinnersDoorClosesAfterTheWalkStarts() {
        TestUtils.getMockPlayer("DoorVisitor").use { visitor ->
            TestUtils.getMockPlayer("FlaxRunner", isBot = true).use { p ->
                val spinner = SeersFlax()
                spinner.bot = p
                spinner.init(false)
                p.location = Location(2738, 3444, 0)
                repeat(28) { p.inventory.add(core.game.node.item.Item(1779)) }
                fun door() = Scan.objects(2714, 3471, 2716, 3473, 0) { it.name.equals("Door", true) }.single()
                visitor.location = Location(2716, 3472, 0)
                if (door().definition.options[0] == "Open") {
                    core.game.global.action.DoorActionHandler.handleDoor(visitor, door())
                    TestUtils.advanceTicks(2, false)
                }
                assertEquals("Close", door().definition.options[0])
                spinner.tick()
                TestUtils.advanceTicks(2, false)
                assertTrue(Nav.travelling(p) || p.walkingQueue.isMoving)
                core.game.global.action.DoorActionHandler.handleDoor(visitor, door())
                TestUtils.advanceTicks(2, false)
                assertEquals("Open", door().definition.options[0])
                run(spinner) { p.bank.getAmount(1777) == 28 }
                assertEquals(0, p.location.z)
                assertFalse(p.inventory.contains(1779, 1))
            }
        }
    }

    @Test fun westBank() {
        TestUtils.getMockPlayer("WestSmith", isBot = true).use { p ->
            val smith = VarrockSmither()
            smith.bot = p
            smith.init(false)
            p.location = Location(3189, 3436, 0)
            val bars = p.bank.getAmount(2353)
            run(smith) { p.bank.getAmount(41) >= 26 * 15 }
            assertEquals(1, p.inventory.getAmount(2347))
            assertEquals(bars - 26, p.bank.getAmount(2353) + p.inventory.getAmount(2353))
        }
    }

    @Test fun seersRoundTrip() {
        TestUtils.getMockPlayer("VillageFlax", isBot = true).use { p ->
            val spinner = SeersFlax()
            spinner.bot = p
            spinner.init(false)
            p.location = Location(2738, 3444, 0)
            run(spinner) { p.bank.getAmount(1777) >= 28 && p.inventory.getAmount(1779) > 0 }
            assertEquals(0, p.location.z)
            assertTrue(p.location.withinDistance(Location(2738, 3444, 0), 8))
        }
    }
}
