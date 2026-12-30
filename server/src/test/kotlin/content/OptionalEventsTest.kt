package content

import MockPlayer
import TestUtils
import content.event.random.*
import core.ServerConstants
import core.api.*
import core.game.system.timer.impl.AntiMacro
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** With world.optional_random_events an event that waits to be spoken to can be ignored or dismissed ([OptionalEvents]). */
class OptionalEventsTest {
    companion object { init { TestUtils.preTestSetup() } }

    @BeforeEach fun on() { ServerConstants.OPTIONAL_RANDOM_EVENTS = true }
    @AfterEach fun off() { ServerConstants.OPTIONAL_RANDOM_EVENTS = false }

    private val field = Location(3255, 3290, 0)
    private val waiting = listOf(RandomEvents.SANDWICH_LADY, RandomEvents.GENIE, RandomEvents.CERTER, RandomEvents.DRUNKEN_DWARF, RandomEvents.RICK_TURPENTINE,
        RandomEvents.OLD_MAN_GIFT, RandomEvents.CAPT_ARNAV, RandomEvents.JEKYLL, RandomEvents.KISS_THE_FROG, RandomEvents.BEEKEEPER, RandomEvents.CAPN_HAND, RandomEvents.SECURITY_GUARD)

    private fun stand(p: MockPlayer) { Region.load(RegionManager.forId(field.regionId)); p.location = field; TestUtils.advanceTicks(2, false) }
    private fun come(p: MockPlayer, e: RandomEvents): RandomEventNPC {
        val npc = e.npc.create(p, e.loot, e.type)
        npc.init(); setAttribute(p, AntiMacro.EVENT_NPC, npc)
        return npc
    }
    private fun click(p: MockPlayer, npc: RandomEventNPC, option: Int = OptionalEvents.OPTION) { PacketProcessor.enqueue(Packet.NpcAction(p, option, npc.index)); TestUtils.advanceTicks(1, false) }

    @Test fun ignoredEveryWaitingEventLeavesAfterAMinuteWithNoHarm() {
        assertEquals(waiting.toSet(), RandomEvents.values().filter { it.npc.waits }.toSet())
        for (e in waiting) TestUtils.getMockPlayer("oe-${e.name.lowercase()}").use { p ->
            stand(p)
            addItem(p, Items.ABYSSAL_WHIP_4151)
            val hp = p.skills.lifepoints
            val npc = come(p, e)
            TestUtils.advanceTicks(90, false)
            assertFalse(npc.finalized, "${e.name} stays about a minute")
            TestUtils.advanceTicks(20, false)
            assertTrue(npc.finalized, "${e.name} left")
            assertFalse(npc.isActive, "${e.name} is gone")
            assertFalse(p.inCombat(), e.name)
            assertEquals(field, p.location, e.name)
            assertEquals(1, amountInInventory(p, Items.ABYSSAL_WHIP_4151), e.name)
            assertEquals(hp, p.skills.lifepoints, e.name)
            assertEquals(0, getVarp(p, OptionalEvents.VARP), e.name)
        }
    }

    @Test fun everyWaitingEventCanBeDismissedByItsOwnPlayerOnly() {
        for (e in waiting) TestUtils.getMockPlayer("od-${e.name.lowercase()}").use { p ->
            TestUtils.getMockPlayer("oo-${e.name.lowercase()}").use { other ->
                stand(p); stand(other)
                val npc = come(p, e)
                assertEquals(npc.index, getVarp(p, OptionalEvents.VARP), e.name)
                assertEquals(0, getVarp(other, OptionalEvents.VARP), e.name)
                assertNull(npc.interaction[OptionalEvents.OPTION], "${e.name} has a fifth option of its own")
                click(other, npc)
                assertFalse(npc.finalized, "${e.name}: someone else's click")
                click(p, npc)
                assertTrue(npc.finalized, e.name)
                TestUtils.advanceTicks(5, false)
                assertFalse(npc.isActive, e.name)
                assertNull(AntiMacro.getEventNpc(p), e.name)
                assertEquals(0, getVarp(p, OptionalEvents.VARP), e.name)
            }
        }
    }

    @Test fun itsMinuteStandsStillWhileItIsAnswered() {
        TestUtils.getMockPlayer("oe-answer").use { p ->
            stand(p)
            val npc = come(p, RandomEvents.GENIE)
            TestUtils.advanceTicks(50, false)
            npc.talkTo(npc)
            assertNotNull(p.dialogueInterpreter.dialogue)
            TestUtils.advanceTicks(100, false)
            assertFalse(npc.finalized, "it waits for the answer")
            closeDialogue(p); p.dialogueInterpreter.close()
            TestUtils.advanceTicks(60, false)
            assertTrue(npc.finalized)
        }
    }

    @Test fun offTheyWaitThreeMinutesAndPunishAsBefore() {
        ServerConstants.OPTIONAL_RANDOM_EVENTS = false
        TestUtils.getMockPlayer("oe-off").use { p ->
            stand(p)
            addItem(p, Items.ABYSSAL_WHIP_4151)
            val npc = come(p, RandomEvents.GENIE)
            assertEquals(0, getVarp(p, OptionalEvents.VARP))
            click(p, npc)
            assertFalse(npc.finalized, "no Dismiss")
            TestUtils.advanceTicks(250, false)
            assertFalse(npc.finalized)
            TestUtils.advanceTicks(60, false)
            assertTrue(npc.finalized)
            assertEquals(1, amountInInventory(p, Items.ABYSSAL_WHIP_4152))
            assertNotEquals(field, p.location)
        }
    }
}
