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
    companion object { init { TestUtils.preTestSetup(); core.plugin.ClassScanner.loadContentInterface(InstancedRandomEventBorders()) } }

    @BeforeEach fun on() { ServerConstants.OPTIONAL_RANDOM_EVENTS = true }
    @AfterEach fun off() { ServerConstants.OPTIONAL_RANDOM_EVENTS = false }

    private val field = Location(3255, 3290, 0)
    private val waiting = listOf(RandomEvents.SANDWICH_LADY, RandomEvents.GENIE, RandomEvents.CERTER, RandomEvents.DRUNKEN_DWARF, RandomEvents.RICK_TURPENTINE,
        RandomEvents.OLD_MAN_GIFT, RandomEvents.CAPT_ARNAV, RandomEvents.JEKYLL, RandomEvents.KISS_THE_FROG, RandomEvents.BEEKEEPER, RandomEvents.CAPN_HAND, RandomEvents.SECURITY_GUARD)

    private val asking = listOf(RandomEvents.CANDLELIGHT, RandomEvents.MAZE, RandomEvents.MIME, RandomEvents.DRILL_DEMON, RandomEvents.EVIL_BOB, RandomEvents.SURPRISE_EXAM, RandomEvents.FREAKY_FORESTER,
        RandomEvents.PILLORY, RandomEvents.QUIZ_MASTER, RandomEvents.GRAVEDIGGER, RandomEvents.PRISON_PETE, RandomEvents.PINBALL, RandomEvents.EVIL_TWIN)

    private fun stand(p: MockPlayer) { Region.load(RegionManager.forId(field.regionId)); p.location = field; TestUtils.advanceTicks(2, false) }
    private fun come(p: MockPlayer, e: RandomEvents): RandomEventNPC {
        val npc = e.npc.create(p, e.loot, e.type)
        npc.init(); setAttribute(p, AntiMacro.EVENT_NPC, npc)
        return npc
    }
    private fun click(p: MockPlayer, npc: RandomEventNPC, option: Int = OptionalEvents.OPTION) { PacketProcessor.enqueue(Packet.NpcAction(p, option, npc.index)); TestUtils.advanceTicks(1, false) }

    @Test fun ignoredEveryWaitingEventLeavesAfterAMinuteWithNoHarm() {
        assertEquals((waiting + asking).toSet(), RandomEvents.values().filter { it.npc.waits }.toSet())
        for (e in waiting + asking) TestUtils.getMockPlayer("oe-${e.name.lowercase()}").use { p ->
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
        for (e in waiting + asking) TestUtils.getMockPlayer("od-${e.name.lowercase()}").use { p ->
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

    /** [p] clicks Talk-to on [npc] as the client does, and answers its question. */
    private fun answer(p: MockPlayer, npc: RandomEventNPC, yes: Boolean) {
        click(p, npc, 0)
        repeat(5) { if (p.dialogueInterpreter.dialogue == null) TestUtils.advanceTicks(1, false) }
        assertNotNull(p.dialogueInterpreter.dialogue, "it asks")
        for (b in listOf(0, if (yes) 2 else 3, 0)) { if (p.dialogueInterpreter.dialogue != null) p.dialogueInterpreter.handle(0, b) }
    }

    @Test fun oneThatTakesYouAsksFirstAndAYesTakesYou() {
        for (e in asking) TestUtils.getMockPlayer("oy-${e.name.lowercase()}").use { p ->
            stand(p)
            val npc = come(p, e)
            assertTrue((npc.interaction[0]?.name ?: "Talk-to").equals("talk-to", true), "${e.name}'s first option is its own Talk-to, or none")
            TestUtils.advanceTicks(15, false)
            assertEquals(field, p.location, "${e.name} waits for an answer")
            assertNull(getAttribute<Location?>(p, "/save:original-loc", null), e.name)
            answer(p, npc, true)
            assertEquals(0, getVarp(p, OptionalEvents.VARP), "${e.name}: no Dismiss while it casts")
            repeat(12) { if (p.location.withinDistance(field, 60)) TestUtils.advanceTicks(1, false) }
            assertFalse(p.location.withinDistance(field, 60), "${e.name} took its player")
            assertTrue(getAttribute<Location?>(p, "/save:original-loc", null)!!.withinDistance(field, 3), "${e.name} knows the way back")
        }
    }

    @Test fun aNoSendsItAwayWithNoHarm() {
        for (e in asking) TestUtils.getMockPlayer("on-${e.name.lowercase()}").use { p ->
            stand(p)
            val npc = come(p, e)
            answer(p, npc, false)
            TestUtils.advanceTicks(12, false)
            assertTrue(npc.finalized, e.name)
            assertNull(AntiMacro.getEventNpc(p), e.name)
            assertNull(p.dialogueInterpreter.dialogue, e.name)
            assertTrue(p.location.withinDistance(field, 3), e.name)
            assertNull(getAttribute<Location?>(p, "/save:original-loc", null), e.name)
        }
    }

    @Test fun someoneElsesEventDoesNotAskYou() {
        for (e in asking) TestUtils.getMockPlayer("ow-${e.name.lowercase()}").use { p -> TestUtils.getMockPlayer("ox-${e.name.lowercase()}").use { other ->
            stand(p); stand(other)
            val npc = come(p, e)
            click(other, npc, 0)
            TestUtils.advanceTicks(5, false)
            assertNull(other.dialogueInterpreter.dialogue, e.name)
            assertFalse(npc.finalized, e.name)
        } }
    }

    @Test fun aYesFromAPlaceEventsStayOutOfTakesNobody() {
        TestUtils.getMockPlayer("oe-place").use { p ->
            stand(p)
            val npc = come(p, RandomEvents.MAZE)
            click(p, npc, 0); TestUtils.advanceTicks(4, false)
            setAttribute(p, core.game.activity.Cutscene.ATTRIBUTE_CUTSCENE, "x") // as in an instance or a teleport-free place
            for (b in listOf(0, 2, 0)) p.dialogueInterpreter.dialogue?.let { p.dialogueInterpreter.handle(0, b) }
            removeAttribute(p, core.game.activity.Cutscene.ATTRIBUTE_CUTSCENE)
            TestUtils.advanceTicks(12, false)
            assertTrue(npc.finalized)
            assertTrue(p.location.withinDistance(field, 3))
        }
    }

    @Test fun offTheyTakeYouAtOnceAsBefore() {
        ServerConstants.OPTIONAL_RANDOM_EVENTS = false
        for (e in asking) TestUtils.getMockPlayer("of-${e.name.lowercase()}").use { p ->
            stand(p)
            come(p, e)
            assertEquals(0, getVarp(p, OptionalEvents.VARP), e.name)
            TestUtils.advanceTicks(12, false)
            assertFalse(p.location.withinDistance(field, 60), "${e.name} took its player")
        }
    }
}
