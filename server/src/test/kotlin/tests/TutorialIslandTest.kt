package tests

import MockPlayer
import MockSession
import TestUtils
import com.moandjiezana.toml.Toml
import content.area.tutisland.TutorialFireReceiver
import content.area.tutisland.TutorialInteractionReceiver
import content.area.tutisland.TutorialMagicTutorDialogueFile
import content.area.tutisland.TutorialStage
import content.quest.plaguecity.PlagueCityListeners
import core.api.getAttribute
import core.api.setAttribute
import core.game.dialogue.DialogueLabeller
import core.game.event.InteractionEvent
import core.game.event.LitFireEvent
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import content.interfaces.QuestTab
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import platform.scaling.Batching
import platform.scaling.Preset

/** Tutorial Island's stages with the academy's conveniences: each way the world offers to do a step passes it. */
class TutorialIslandTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun onStage(name: String, stage: Int) = TestUtils.getMockPlayer(name).also {
        it.flagTutComplete(false)
        setAttribute(it, "tutorial:stage", stage)
    }

    /** Apply [conf], then the test config's preset again. */
    private fun <T> with(conf: String, block: () -> T): T =
        try { Preset.apply(Toml().read(conf)); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }
    private val express = "[world]\npreset = \"express\""

    /** [p]'s packets written so far (the queue is flushed at the end of a tick; here, now). */
    private fun sent(p: MockPlayer): List<MockSession.Packet> {
        core.net.packet.PacketWriteQueue.flush()
        return (p.details.session as MockSession).receivedPackets.toList()
    }

    /** Whether [packets] open the run orb: an interface packet (walkable byte, window and child, count, id) whose id is 750. */
    private fun opensRunOrb(packets: List<MockSession.Packet>) = packets.any {
        it.payload.size == 9 && ((it.payload[7].toInt() and 0xFF) shl 8 or (it.payload[8].toInt() and 0xFF)) == Components.TOPSTAT_RUN_750
    }

    /** The run orb is not on screen before the step that teaches running (stage 25), as in 2009; that step puts it there. */
    @Test fun runOrbAppearsAtTheRunStep() {
        onStage("tut-orb", 24).use { p ->
            var from = sent(p).size
            p.interfaceManager.openInfoBars()
            assertFalse(opensRunOrb(sent(p).drop(from)), "no run orb before the run step")
            from = sent(p).size
            setAttribute(p, "tutorial:stage", 25)
            TutorialStage.load(p, 25)
            assertTrue(opensRunOrb(sent(p).drop(from)), "the run step shows it")
            p.flagTutComplete(true)
            setAttribute(p, "tutorial:stage", 3)
            from = sent(p).size
            p.interfaceManager.openInfoBars()
            assertTrue(opensRunOrb(sent(p).drop(from)), "off the island it is always there")
        }
    }

    /** Skippy's skip goes from the first stage to the magic tutor's (71), past the run step: that stage shows the run orb. */
    @Test fun skippingPastTheRunStepShowsTheRunOrb() {
        onStage("tut-skip-orb", 1).use { p ->
            val from = sent(p).size
            setAttribute(p, "tutorial:stage", 71)
            TutorialStage.load(p, 71)
            assertTrue(opensRunOrb(sent(p).drop(from)), "the magic tutor's stage shows the run orb")
        }
    }

    /** A new account's Hitpoints XP is level 10's on the world's curve: on Express's (divisor 10) 1,154 XP is level 11. */
    @Test fun newAccountsStartAtTenHitpointsOnEveryCurve() = with(express) {
        TestUtils.getMockPlayer("tut-hp").use { p ->
            val skills = Skills(p)
            assertEquals(10, skills.getStaticLevel(Skills.HITPOINTS))
            assertEquals(10, skills.getStaticLevelByExperience(Skills.HITPOINTS), "the level the XP says, which the client shows")
        }
    }

    /** A new character (every skill 1, Hitpoints 10, Dungeoneering counted) is not taken for a used one: it gets the
     *  island, where it was marked done and left standing on the island's tile. A used one skips it. */
    @Test fun aNewCharacterIsNotTakenForAUsedOne() {
        TestUtils.getMockPlayer("tut-new").use { p ->
            p.flagTutComplete(false)
            p.inventory.clear(); p.bank.clear()
            assertEquals(content.area.tutisland.TutorialLoginCheck.NEW_TOTAL, p.skills.totalLevel)
            content.area.tutisland.TutorialLoginCheck().login(p)
            assertFalse(getAttribute(p, "tutorial:complete", false), "a new character does the tutorial")
            p.skills.setStaticLevel(Skills.ATTACK, 2)
            content.area.tutisland.TutorialLoginCheck().login(p)
            assertTrue(getAttribute(p, "tutorial:complete", false), "a used one is let off")
        }
    }

    /** The batch dial gives nothing extra on Tutorial Island: logs, fish, ore and bars come one at a time until it is left. */
    @Test fun noBatchesOnTheIsland() = with(express) {
        onStage("tut-batch", 8).use { p ->
            val notedLogs = Item(Items.LOGS_1511).noteChange
            Batching.gathered(p, Items.LOGS_1511, 1)
            p.inventory.add(Item(Items.COPPER_ORE_436, 4), Item(Items.TIN_ORE_438, 4))
            Batching.process(p, listOf(Item(Items.COPPER_ORE_436), Item(Items.TIN_ORE_438)), Items.BRONZE_BAR_2349, 1)
            assertEquals(0, p.inventory.getAmount(notedLogs), "no noted logs on the island")
            assertEquals(0, p.inventory.getAmount(Item(Items.BRONZE_BAR_2349).noteChange), "no noted bars on the island")
            assertEquals(4, p.inventory.getAmount(Items.COPPER_ORE_436), "nor ore taken for them")
            p.flagTutComplete(true)
            Batching.gathered(p, Items.LOGS_1511, 1)
            assertEquals(Batching.batch - 1, p.inventory.getAmount(notedLogs), "off the island the batch comes")
        }
    }

    /** Where quests_complete is on, leaving the island by the Magic Instructor completes every quest, Plague City's teleport with it. */
    @Test fun leavingTheIslandCompletesTheQuestsWhereTheDialSaysSo() = with(express) {
        TestUtils.registerQuests()
        onStage("tut-leave", 71).use { p ->
            val d = TutorialMagicTutorDialogueFile()
            DialogueLabeller.open(p, d, NPC(NPCs.MAGIC_INSTRUCTOR_946, p.location))
            d.jumpTo = d.labelStageMap["leave:yes"]
            d.handle(0, 0)
            assertTrue(getAttribute(p, "tutorial:complete", false))
            val open = QuestRepository.getQuests().values.filter { p.questRepository.getStage(it) < 100 }.map { it.quest }
            assertTrue(open.isEmpty(), "quests left open: $open")
            assertTrue(getAttribute(p, PlagueCityListeners.ARDOUGNE_TELE_ATTRIBUTE, false), "Ardougne Teleport learnt")
        }
    }

    @Test fun logsLitWithLightPassTheFiremakingStep() {
        onStage("tut-light", 8).use { p ->
            TutorialFireReceiver.process(p, LitFireEvent(Items.LOGS_1511)) // Light skips stage 8's tinderbox-on-logs
            assertEquals(10, getAttribute(p, "tutorial:stage", 0))
        }
    }

    @Test fun runIsLockedUntilTheRunStep() {
        onStage("tut-run", 24).use { p ->
            assertTrue(TutorialStage.runLocked(p))
            setAttribute(p, "tutorial:stage", 25)
            assertFalse(TutorialStage.runLocked(p))
            setAttribute(p, "tutorial:stage", 3)
            p.flagTutComplete(true)
            assertFalse(TutorialStage.runLocked(p))
        }
    }

    @Test fun anvilsSmithPassesTheSmithingStep() {
        onStage("tut-smith", 41).use { p ->
            val anvil = Scenery(2783, Location.create(3083, 9499, 0))
            TutorialInteractionReceiver.process(p, InteractionEvent(anvil, "smith"))
            assertEquals(41, getAttribute(p, "tutorial:stage", 0), "no bar, no step")
            p.inventory.add(Item(Items.BRONZE_BAR_2349))
            TutorialInteractionReceiver.process(p, InteractionEvent(anvil, "smith"))
            assertEquals(42, getAttribute(p, "tutorial:stage", 0))
        }
    }

    @Test fun boothsOpenPassesTheBankStep() {
        onStage("tut-bank", 56).use { p ->
            TutorialInteractionReceiver.process(p, InteractionEvent(Scenery(3045, Location.create(3122, 3123, 0)), "open"))
            assertEquals(57, getAttribute(p, "tutorial:stage", 0))
        }
    }

    /** The island's Skippy offers Skip Tutorial, not Mudskipper Point's Sober-up. */
    @Test fun skippyOffersSkipTutorialNotSoberUp() {
        val def = core.cache.def.impl.NPCDefinition.forId(content.area.tutisland.SkippyNPC.TUTORIAL_SKIPPY)
        assertEquals("Skippy", def.name)
        val ops = def.options.filterNotNull().map { it.lowercase() }
        assertTrue("skip tutorial" in ops && ops.none { "sober" in it }, "options: $ops")
    }

    /** A step's hint has its blue title and its text in the middle of the box, whatever blank lines it was padded with. */
    @Test fun hintsKeepTheirTitleAndSitInTheMiddle() {
        val box = core.game.dialogue.DialogueInterpreter.hintBox("", "", "", "Game options", "Please click on the spanner.", "")!!
        assertEquals(listOf("Game options", "Please click on the spanner.", "", "", ""), box.toList())
        val four = core.game.dialogue.DialogueInterpreter.hintDrop(4)
        assertTrue(four in 1 until core.game.dialogue.DialogueInterpreter.hintDrop(1), "fewer lines sit lower")
        assertEquals(null, core.game.dialogue.DialogueInterpreter.hintBox("Title", "1", "2", "3", "4", "5"), "five lines scroll")
    }

    /** Every step's hint fits the plain box: none falls back to the scrolling one, whose text ran off its sides. */
    @Test fun everyStepsHintFitsThePlainBox() {
        onStage("tut-hints", 0).use { p ->
            for (stage in 0..80) {
                content.area.tutisland.sendStageDialog(p, stage)
                assertTrue(p.interfaceManager.chatbox?.id != 421, "stage $stage scrolls")
            }
        }
    }

    /** Nothing is worn before the dagger's step, and the island's anvil makes only the dagger. */
    @Test fun noEquippingBeforeItIsTaughtAndOnlyTheDaggerIsSmithed() {
        onStage("tut-equip", 42).use { p ->
            p.inventory.add(Item(Items.BRONZE_SWORD_1277))
            core.game.global.action.EquipHandler().handleEquip(p, p.inventory.get(p.inventory.getSlot(Item(Items.BRONZE_SWORD_1277))))
            assertEquals(0, p.equipment.getAmount(Items.BRONZE_SWORD_1277), "no sword before stage 46")
            setAttribute(p, "tutorial:stage", 48)
            core.game.global.action.EquipHandler().handleEquip(p, p.inventory.get(p.inventory.getSlot(Item(Items.BRONZE_SWORD_1277))))
            assertEquals(1, p.equipment.getAmount(Items.BRONZE_SWORD_1277), "the sword at its step")
            assertTrue(TutorialStage.smithingLocked(p, Items.BRONZE_MED_HELM_1139))
            assertFalse(TutorialStage.smithingLocked(p, Items.BRONZE_DAGGER_1205))
            p.flagTutComplete(true)
            assertFalse(TutorialStage.smithingLocked(p, Items.BRONZE_MED_HELM_1139))
        }
    }

    @Test fun learningTheRopesIsCompleteOnlyOffTheIsland() {
        assertTrue(QuestTab.tutorialLines(false).none { "COMPLETE" in it || "<str>" in it })
        assertTrue(QuestTab.tutorialLines(true).any { "QUEST COMPLETE" in it })
    }
}
