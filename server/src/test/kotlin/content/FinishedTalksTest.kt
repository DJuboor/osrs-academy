package content

import MockSession
import TestUtils
import content.data.Quests
import content.event.random.PrisonPeteDialogueFile
import content.event.random.PrisonPeteListeners
import content.quest.recruitmentdrive.RecruitmentDrive
import content.quest.recruitmentdrive.SirRenItchwoodDialogueFile
import content.quest.zogreflesheaters.SithikIntsDialogueFile
import content.quest.zogreflesheaters.SithikIntsOgreFormDialogueFile
import content.quest.zogreflesheaters.ZavisticRarveDialogueFile
import content.quest.zogreflesheaters.ZavisticRarveDialogueFileNoIntro
import content.quest.zogreflesheaters.ZogreFleshEaters
import core.api.getAttribute
import core.api.openDialogue
import core.api.setAttribute
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** Upstream dialogue left unfinished ("too lazy"): Zavistic's and Sithik's repeats, Sir Ren's final clue, Prison Pete's sentence. */
class FinishedTalksTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            if (QuestRepository.getQuests()[Quests.ZOGRE_FLESH_EATERS] == null) QuestRepository.register(ZogreFleshEaters())
            if (QuestRepository.getQuests()[Quests.RECRUITMENT_DRIVE] == null) QuestRepository.register(RecruitmentDrive())
            PrisonPeteListeners().defineListeners()
        }
    }

    private fun stage(p: Player, q: Quests, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(q), stage)

    /** Everything sent to [p]'s client since the last call, as text. */
    private fun sent(p: Player): String {
        core.net.packet.PacketWriteQueue.flush()
        val session = p.details.session as MockSession
        val text = session.receivedPackets.joinToString("\n") { String(it.payload, Charsets.ISO_8859_1) }
        session.receivedPackets.clear()
        return text
    }

    /** Clicks through [n] continues. */
    private fun next(p: Player, n: Int) = repeat(n) { if (p.dialogueInterpreter.dialogue != null) p.dialogueInterpreter.handle(0, 1) }

    /** Picks option [i] (1-based) of the menu on screen. */
    private fun pick(p: Player, i: Int) = p.dialogueInterpreter.handle(0, i + 1)

    @Test
    fun zavistic_says_he_has_seen_the_necromancy_book_only_the_second_time() {
        TestUtils.getMockPlayer("talks-zavistic").use { p ->
            stage(p, Quests.ZOGRE_FLESH_EATERS, 3)
            p.inventory.add(Item(Items.NECROMANCY_BOOK_4837))
            val zavistic = NPC(NPCs.ZAVISTIC_RARVE_2059)
            for (time in 1..2) {
                sent(p)
                openDialogue(p, ZavisticRarveDialogueFileNoIntro(), zavistic)
                pick(p, 3) // I have an item that I'd like you to look at.
                next(p, 8)
                val said = sent(p)
                assertTrue(said.contains("Ok, so he's researching necromancy"), "the book's talk did not play ($time)")
                assertEquals(time == 2, said.contains("Yeah, you've shown me this before"), "shown before on time $time")
                p.dialogueInterpreter.close()
            }
            assertTrue(ZavisticRarveDialogueFile.shown(p, ZavisticRarveDialogueFile.SHOWN_NECRO))
        }
    }

    @Test
    fun a_tower_advisor_names_the_tower_for_the_players_level() {
        content.area.seers.RangingGuildPlugin().newInstance(null)
        TestUtils.getMockPlayer("talks-towers").use { p ->
            for ((level, tower) in listOf(49 to "north", 50 to "east", 60 to "south", 70 to "west")) {
                p.skills.setStaticLevel(Skills.RANGE, level)
                assertTrue(p.dialogueInterpreter.open(684, NPC(684)), "no one to talk to")
                next(p, 3)
                sent(p)
                next(p, 1)
                assertTrue(sent(p).contains("on the $tower tower"), "$tower at $level")
                next(p, 1)
                assertEquals(null, p.dialogueInterpreter.dialogue, "still talking")
            }
        }
    }

    @Test
    fun sithik_greets_a_returning_nosy_player_and_his_ogre_form_too() {
        TestUtils.getMockPlayer("talks-sithik").use { p ->
            stage(p, Quests.ZOGRE_FLESH_EATERS, 4)
            val sithik = NPC(NPCs.SITHIK_INTS_2061)
            openDialogue(p, SithikIntsDialogueFile(), sithik)
            next(p, 3)
            pick(p, 2) // What do you do?
            next(p, 2)
            p.dialogueInterpreter.close()
            assertTrue(getAttribute(p, SithikIntsDialogueFile.ATTR_ASKED, false))
            sent(p)
            openDialogue(p, SithikIntsDialogueFile(), sithik)
            next(p, 3)
            val again = sent(p)
            assertTrue(again.contains("What do you want now?"), "no greeting for a returning player")
            assertTrue(again.contains("Why do you spend most of your time in bed?"), "no second menu")
            p.dialogueInterpreter.close()

            stage(p, Quests.ZOGRE_FLESH_EATERS, 7)
            val ogre = NPC(NPCs.SITHIK_INTS_2062)
            openDialogue(p, SithikIntsOgreFormDialogueFile(), ogre)
            assertTrue(sent(p).contains("what's happened to me"))
            p.dialogueInterpreter.close()
            openDialogue(p, SithikIntsOgreFormDialogueFile(), ogre)
            assertTrue(sent(p).contains("Arghhhh..what do you want now"), "no greeting for a second visit")
            p.dialogueInterpreter.close()
        }
    }

    @Test
    fun sir_ren_offers_the_final_clue_after_the_second_and_it_spells_the_answer() {
        TestUtils.getMockPlayer("talks-sirren").use { p ->
            val ren = NPC(NPCs.SIR_REN_ITCHOOD_2287)
            setAttribute(p, SirRenItchwoodDialogueFile.attributeClueNumber, 2) // LAST
            openDialogue(p, SirRenItchwoodDialogueFile(), ren)
            next(p, 1)
            val first = sent(p)
            assertTrue(first.contains("Can I have a different clue?") && !first.contains("Can I have the final clue?"))
            pick(p, 2) // a different clue
            next(p, 3)
            p.dialogueInterpreter.close()

            openDialogue(p, SirRenItchwoodDialogueFile(), ren)
            next(p, 1)
            val menu = sent(p)
            assertTrue(menu.contains("Can I have the final clue?") && !menu.contains("Can I have a different clue?"))
            pick(p, 2) // the final clue
            next(p, 2)
            assertTrue(sent(p).contains("Lo! my final speech is now"), "LAST's final clue")
            p.dialogueInterpreter.close()
        }
    }

    @Test
    fun prison_petes_sentence_counts_down_and_once_served_the_door_lets_you_walk_out() {
        TestUtils.getMockPlayer("talks-pete").use { p ->
            var clock = 1_000_000L
            PrisonPeteListeners.now = { clock }
            try {
                setAttribute(p, "/save:original-loc", Location.create(3222, 3218, 0))
                PrisonPeteListeners.sentence(p)
                setAttribute(p, PrisonPeteListeners.attributeCurrentBalloonIndex, 2) // the lever pulled
                assertEquals(15, PrisonPeteListeners.minutesLeft(p))
                clock += 6 * 60_000L
                assertEquals(9, PrisonPeteListeners.minutesLeft(p))
                p.location = Location.create(2086, 4459, 0)
                val door = Scenery(26188, Location.create(2086, 4458, 0))
                sent(p)
                InteractionListeners.get(26188, IntType.SCENERY.ordinal, "open")!!.invoke(p, door)
                assertTrue(sent(p).contains("They'll let you out in 9 minutes"))
                p.dialogueInterpreter.close()

                clock += 9 * 60_000L
                assertTrue(PrisonPeteListeners.served(p))
                openDialogue(p, PrisonPeteDialogueFile(), NPC(NPCs.PRISON_PETE_3118))
                assertTrue(sent(p).contains("You've served your sentence"))
                p.dialogueInterpreter.close()
                InteractionListeners.get(26188, IntType.SCENERY.ordinal, "open")!!.invoke(p, door)
                assertEquals(Location.create(3222, 3218, 0), p.properties.teleportLocation)
                assertFalse(PrisonPeteListeners.served(p), "the sentence was not cleared")
            } finally { PrisonPeteListeners.now = System::currentTimeMillis }
        }
    }
}
