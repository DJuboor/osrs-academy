package content.skill.hunter

import TestUtils
import core.ServerConstants
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Hunter at the real game's pace, a host's switch (HunterPace): the trap hunts the creature. */
class HunterPaceTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            HunterNPC().newInstance(null) // the world's own creatures are ours, as after a start
        }
        /** The Piscatoris boulders. */
        private val TICKS = Integer.getInteger("hunter.ticks", 2500)
        private val BOULDERS = listOf(2306 to 3542, 2316 to 3523, 2318 to 3561, 2330 to 3553, 2342 to 3545, 2348 to 3524, 2350 to 3564, 2361 to 3577, 2363 to 3538)
        private fun wake() { for (x in 35..37) for (y in 54..56) RegionManager.forId((x shl 8) or y).flagActive() } // a creature stands still in a region asleep
    }

    @BeforeEach fun on() { ServerConstants.HUNTER_OSRS_PACE = true }
    @AfterEach fun off() { ServerConstants.HUNTER_OSRS_PACE = false }

    private fun wakeAt(at: Location) = at.region.flagActive()

    private fun hunter(name: String, level: Int, body: (Player, HunterManager) -> Unit) = TestUtils.getMockPlayer(name).use { p ->
        p.skills.setStaticLevel(Skills.HUNTER, level)
        p.skills.setLevel(Skills.HUNTER, level)
        HunterManager().login(p)
        val m = HunterManager.getInstance(p)
        try { body(p, m) } finally { m.logout(p) }
    }

    private fun creature(id: Int, at: Location): NPC = NPC.create(id, at).also { at.region.flagActive(); it.isWalks = true; it.setAttribute("spawned:npc", true); it.init() }

    private fun deadfall(p: Player, m: HunterManager, at: Location): TrapWrapper {
        p.inventory.add(Item(Items.LOGS_1511))
        val boulder = RegionManager.getObject(at)!!
        assertEquals(19205, boulder.id, "a boulder at $at")
        val set = boulder.transform(19206)
        SceneryBuilder.remove(boulder)
        m.register(Traps.DEAD_FALL, boulder, SceneryBuilder.add(set))
        return m.traps.last()
    }

    private fun box(p: Player, m: HunterManager, at: Location): TrapWrapper {
        m.register(Traps.BOX_TRAP, Item(Items.BOX_TRAP_10008), SceneryBuilder.add(Scenery(19187, at)))
        return m.traps.last()
    }

    /** Catches an hour of a player at each boulder in turn, one deadfall reset 10 ticks after each try. */
    private fun kebbitsAnHour(p: Player, m: HunterManager, ticks: Int): Double {
        wake()
        // the world's own kebbits, made anew: the test's world spawned them before HunterNPC was registered
        val npcs = BOULDERS.flatMap { RegionManager.getLocalNPCs(Location.create(it.first, it.second, 0), 20) }.filter { it.id == 5089 }.distinct()
            .map { old -> old.properties.spawnLocation.also { old.clear() } }.map { creature(5089, it) }
        assertTrue(npcs.size >= 8 && npcs.all { it is HunterNPC }, "${npcs.size} kebbits")
        var caught = 0
        for ((x, y) in BOULDERS) {
            val at = Location.create(x, y, 0)
            p.location = at.transform(3, 3, 0)
            var trap: TrapWrapper? = null
            var wait = 0
            val start = caught
            repeat(ticks) {
                if (it % 20 == 0) wake()
                val t = trap
                if (t == null) { if (--wait < 0) { p.inventory.clear(); trap = deadfall(p, m, at) } }
                else if (t !in m.traps) { trap = null; wait = 10 }
                else if (t.isCaught) { caught++; m.deregister(t); t.type.settings.clear(t, 1); trap = null; wait = 10 }
                m.process(p, core.game.event.TickEvent(GameWorld.ticks))
                TestUtils.advanceTicks(1, false)
            }
            println("PACE on=${HunterPace.on} $x,$y ${(caught - start) * 6000 / ticks} an hour")
            trap?.let { if (it in m.traps) { m.deregister(it); it.type.settings.clear(it, 1) } }
        }
        return caught * 6000.0 / (ticks * BOULDERS.size)
    }

    @Test fun wildKebbitsComeAboutTwiceAsOften() = hunter("pacekebbit", 28) { p, m ->
        val real = kebbitsAnHour(p, m, TICKS)
        ServerConstants.HUNTER_OSRS_PACE = false
        val before = kebbitsAnHour(p, m, TICKS)
        println("PACE wild kebbits an hour at 28: $before before, $real now")
        assertTrue(real > before * 1.3 && real in 50.0..130.0, "$before before, $real now")
    }

    @Test fun aBoxTrapDrawsOnlyWhatIsWithinTwoTiles() = hunter("pacebox", 80) { p, m ->
        val at = Location.create(2556, 2922, 0)
        p.location = at.transform(4, 0, 0)
        wakeAt(at)
        RegionManager.getLocalNPCs(at, 12).forEach { it.clear() } // the world's own would stand in the way
        repeat(20) { for ((off, drawn) in listOf(2 to true, 4 to false)) {
            val npc = creature(5080, at.transform(-off, 0, 0)).also { it.isWalks = false }
            val trap = box(p, m, at)
            var came = false
            repeat(8) { m.process(p, core.game.event.TickEvent(0)); TestUtils.advanceTicks(1, false); came = came || trap.isBusy || trap.isCaught || trap.isFailed || npc.location == at }
            assertEquals(drawn, came, "$off tiles away")
            TestUtils.advanceTicks(5, false)
            m.deregister(trap); trap.type.settings.clear(trap, 1); npc.clear()
        } }
    }

    @Test fun aDeadfallStandsAWhileBeforeItDraws() = hunter("pacearms", 99) { p, m ->
        val at = Location.create(2350, 3564, 0)
        p.location = at.transform(3, 3, 0)
        val trap = deadfall(p, m, at)
        val spot = trap.hook.locations[0]
        val npc = creature(5089, spot).also { it.isWalks = false }
        repeat(HunterPace.DEADFALL_ARMS - 1) {
            Traps.DEAD_FALL.catchNpc(trap, npc)
            m.process(p, core.game.event.TickEvent(0)); TestUtils.advanceTicks(1, false)
            assertFalse(trap.isBusy || trap.isCaught, "tick $it")
        }
        repeat(8) { m.process(p, core.game.event.TickEvent(0)); TestUtils.advanceTicks(1, false) }
        assertTrue(trap.isBusy || trap.isCaught || trap !in m.traps, "it stood on the trap")
        TestUtils.advanceTicks(4, false)
        npc.clear()
    }

    @Test fun aLogoutAsADeadfallFallsLeavesTheBoulder() = hunter("pacelogout", 99) { p, m ->
        val at = Location.create(2350, 3564, 0)
        for (ticks in 0..4) {
            val trap = deadfall(p, m, at)
            val npc = creature(5089, trap.hook.locations[0]).also { it.isWalks = false }
            Traps.DEAD_FALL.settings.catchNpc(trap, Traps.DEAD_FALL.forNpc(npc), npc)
            TestUtils.advanceTicks(ticks, false)
            m.logout(p)
            TestUtils.advanceTicks(5, false)
            assertEquals(19205, RegionManager.getObject(at)?.id, "$ticks ticks into the catch")
            npc.clear()
        }
    }

    @Test fun aDeadfallStandsBesideOtherTrapsButOnlyOne() = hunter("pacelimit", 40) { p, m ->
        box(p, m, Location.create(2350, 3560, 0))
        assertFalse(m.exceedsTrapLimit(Traps.DEAD_FALL), "a box trap is out")
        ServerConstants.HUNTER_OSRS_PACE = false
        assertTrue(m.exceedsTrapLimit(Traps.DEAD_FALL), "the source engine's rule")
        ServerConstants.HUNTER_OSRS_PACE = true
        deadfall(p, m, Location.create(2350, 3564, 0))
        assertTrue(m.exceedsTrapLimit(Traps.DEAD_FALL), "a second deadfall")
        assertFalse(m.exceedsTrapLimit(Traps.BOX_TRAP), "a third trap at 40")
    }

    @Test fun caughtCreaturesAreBackInTheirOwnTime() {
        assertEquals(6, HunterPace.back(Traps.BIRD_SNARE, 5073))
        assertEquals(7, HunterPace.back(Traps.BOX_TRAP, 5080))
        assertEquals(10, HunterPace.back(Traps.DEAD_FALL, 5089))
        assertEquals(null, HunterPace.back(Traps.IMP_BOX, 708))
        val npc = creature(5098, Location.create(2370, 3580, 0))
        HunterPace.backIn(npc, 7)
        assertEquals(7, npc.respawnTick - GameWorld.ticks)
        ServerConstants.HUNTER_OSRS_PACE = false
        HunterPace.backIn(npc, 50)
        assertEquals(7, npc.respawnTick - GameWorld.ticks, "off, nothing changes")
        npc.clear()
    }

    @Test fun aKebbitIsBackFourSecondsAfterTheFalconLeavesIt() = hunter("pacefalcon", 99) { p, _ ->
        FalconryActivityPlugin.FalconryPlugin().newInstance(null)
        for (retrieved in listOf(true, false)) {
            p.location = Location.create(2375, 3585, 0)
            p.inventory.clear(); p.equipment.clear()
            p.equipment.replace(Item(10024), core.game.container.impl.EquipmentContainer.SLOT_WEAPON)
            val kebbit = creature(5098, p.location.transform(2, 0, 0)).also { it.isWalks = false }
            p.pulseManager.run(FalconryCatchPulse(p, kebbit, FalconCatch.SPOTTED_KEBBIT))
            var ticks = 0
            var falcon: NPC? = null
            while (falcon == null && ticks++ < 15) { TestUtils.advanceTicks(1, false); falcon = RegionManager.getLocalNPCs(p.location, 10).firstOrNull { it.id == 5094 } }
            TestUtils.advanceTicks(30, false)
            assertTrue(kebbit.isInvisible, "the falcon is still on it")
            if (retrieved) (core.cache.def.impl.NPCDefinition.forId(5094).handlers["option:retrieve"] as core.game.interaction.OptionHandler).handle(p, falcon!!, "retrieve")
            else { ticks = 0; while (falcon!!.isActive && ticks++ < 100) TestUtils.advanceTicks(1, false) }
            assertFalse(falcon!!.isActive)
            assertTrue(kebbit.respawnTick - GameWorld.ticks in 6..7, "back in ${kebbit.respawnTick - GameWorld.ticks}")
            kebbit.clear()
        }
    }

    @Test fun aButterflyIsBackInThreeToFourSeconds() = hunter("pacebutterfly", 85) { p, _ ->
        for (s in listOf(Skills.AGILITY)) { p.skills.setStaticLevel(s, 80); p.skills.setLevel(s, 80) }
        p.location = Location.create(2375, 3585, 0)
        val butterfly = creature(5084, p.location.transform(1, 0, 0)).also { it.isWalks = false }
        var tries = 0
        while (!butterfly.isInvisible && tries++ < 200) { if (tries % 6 == 1) BNetTypes.SAPPHIRE_GLACIALIS.handle(p, butterfly); TestUtils.advanceTicks(1, false) }
        assertTrue(butterfly.isInvisible && butterfly.respawnTick - GameWorld.ticks in 4..6, "back in ${butterfly.respawnTick - GameWorld.ticks}")
        butterfly.clear()
    }

    @Test fun aBirdLeavesFiveToTenFeathers() {
        val swift = (Traps.getNode(5073)!![1] as TrapNode).rewards
        assertEquals((5..10).toSet(), (1..500).map { HunterPace.loot(Traps.BIRD_SNARE, swift)[0].amount }.toSet())
        ServerConstants.HUNTER_OSRS_PACE = false
        assertEquals(8, HunterPace.loot(Traps.BIRD_SNARE, swift)[0].amount)
    }
}
