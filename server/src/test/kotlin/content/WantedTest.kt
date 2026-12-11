package content

import MockSession
import TestUtils
import content.data.Quests
import content.quest.wanted.*
import core.api.getAttribute
import core.api.setAttribute
import core.game.event.NPCKillEvent
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** Wanted!: the stages its conversations set, the Commorb's price, the essence deal, the hunt's clues, the ranks. */
class WantedTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(Wanted())
            WantedListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.WANTED), stage)
    private fun done(p: Player, q: Quests) = p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }
    private fun talk() = WantedTalk(emptyList())

    @Test
    fun a_scene_closed_before_its_last_line_still_leads_on() {
        // Solus's last stand: the fight comes after the scene; walking off mid-scene (an Attack click) must not lose it
        TestUtils.getMockPlayer("wanted-scene-closed").use { p ->
            var fought = false
            val scene = WantedRules.Scene()
            scene.after = { fought = true }
            WantedRules.scene(p, null, scene, listOf(S("Savant", "Take him out now!"), S("Savant", "This might be your only chance!")))
            TestUtils.advanceTicks(2, false)
            p.dialogueInterpreter.close()
            assertTrue(fought, "the scene's outcome was lost with its dialogue")
        }
    }

    @Test
    fun sir_tiffys_jobs_question_opens_the_offer() {
        TestUtils.getMockPlayer("wanted-offer").use { p ->
            p.questRepository.incrementPoints(32)
            done(p, Quests.RECRUITMENT_DRIVE); done(p, Quests.THE_LOST_TRIBE); done(p, Quests.PRIEST_IN_PERIL)
            core.api.openDialogue(p, content.area.falador.SirTiffyCashienAfterRecruitmentDriveQuestDialogueFile(), NPC(NPCs.SIR_TIFFY_CASHIEN_2290, p.location))
            p.dialogueInterpreter.handle(0, 0) // his greeting, then the menu: "Do you have any jobs for me yet?" is its first
            p.dialogueInterpreter.handle(0, 2)
            TestUtils.advanceTicks(3, false)
            // the offer is its own talk, open after his has closed (it was closed by the dialogue that opened it)
            assertTrue(p.dialogueInterpreter.dialogue?.file is WantedTalk)
        }
    }

    @Test
    fun tiffy_and_amik_walk_the_stages_in_order() {
        TestUtils.getMockPlayer("wanted-stages").use { p ->
            // what Sir Tiffy asks before he offers the quest: 32 quest points and three quests
            p.questRepository.incrementPoints(32)
            done(p, Quests.RECRUITMENT_DRIVE); done(p, Quests.THE_LOST_TRIBE); done(p, Quests.PRIEST_IN_PERIL)
            WantedRules.chose(p, null, "Yes.")
            assertEquals(Wanted.STARTED, Wanted.stage(p))
            WantedRules.chose(p, null, "Ask about the Wanted! Quest")
            assertEquals(Wanted.PLAN, Wanted.stage(p))
            WantedRules.chose(p, null, "Yes please!") // the squire joke: no progress
            assertEquals(Wanted.PLAN, Wanted.stage(p))
            assertTrue(getAttribute(p, Wanted.ATTR_SQUIRE, false))
            WantedRules.chose(p, null, "No, not right now...")
            assertEquals(Wanted.DECLINED, Wanted.stage(p))
            WantedRules.chose(p, null, "Ask about the Wanted! Quest")
            assertEquals(Wanted.CRISIS, Wanted.stage(p))
            WantedRules.chose(p, null, "Sure, I'll help you!")
            assertEquals(Wanted.DEPUTISED, Wanted.stage(p))
            WantedRules.chose(p, null, "Ask about the Wanted! Quest")
            assertEquals(Wanted.NEED_ORB, Wanted.stage(p))
        }
    }

    @Test
    fun a_lost_commorb_is_lent_again_when_tiffy_is_asked_about_the_quest() {
        TestUtils.getMockPlayer("wanted-lost-orb").use { p ->
            done(p, Quests.RECRUITMENT_DRIVE)
            stage(p, Wanted.HUNT)
            WantedRules.chose(p, null, "Ask about the Wanted! Quest")
            assertTrue(WantedRules.hasOrb(p))
            WantedRules.chose(p, null, "Ask about the Wanted! Quest") // asked again: still one
            assertEquals(1, p.inventory.getAmount(Wanted.COMMORB))
        }
    }

    @Test
    fun the_commorb_costs_ten_thousand_coins_or_three_components() {
        TestUtils.getMockPlayer("wanted-orb").use { p ->
            stage(p, Wanted.NEED_ORB)
            p.inventory.add(Item(Items.COINS_995, 9000))
            WantedRules.chose(p, null, "Buy One")
            assertFalse(WantedRules.said(p, null, "Sir Tiffy Cashien", "Here, take this Communications Orb, or 'CommOrb' for short.", talk()))
            assertFalse(WantedRules.hasOrb(p))
            p.inventory.add(Item(Items.LAW_RUNE_563), Item(Items.ENCHANTED_GEM_4155), Item(Items.MOLTEN_GLASS_1775))
            WantedRules.chose(p, null, "Have One Made")
            assertTrue(WantedRules.said(p, null, "Sir Tiffy Cashien", "Here, take this Communications Orb, or 'CommOrb' for short.", talk()))
            assertTrue(WantedRules.hasOrb(p))
            assertEquals(9000, p.inventory.getAmount(Items.COINS_995))
            assertEquals(0, p.inventory.getAmount(Items.LAW_RUNE_563))
            assertEquals(Wanted.INVESTIGATE, Wanted.stage(p))
        }
    }

    @Test
    fun the_mage_takes_twenty_essence_of_one_kind_and_points_east() {
        TestUtils.getMockPlayer("wanted-mage").use { p ->
            stage(p, Wanted.INVESTIGATE)
            p.inventory.add(Item(Items.PURE_ESSENCE_7936, 19))
            assertTrue(WantedRules.cond(p, null, "If the player has less than 20 essence:"))
            p.inventory.add(Item(Items.PURE_ESSENCE_7936, 1))
            assertTrue(WantedRules.cond(p, null, "If the player has 20 essence:"))
            WantedRules.said(p, null, "Player", "I have your essences right here, take them.", talk())
            assertEquals(0, p.inventory.getAmount(Items.PURE_ESSENCE_7936))
            assertEquals(Wanted.HUNT, Wanted.stage(p))
            // the noted essence Savant hands back at the sixth place is the same kind
            assertEquals(Items.PURE_ESSENCE_7937, WantedRules.box(p, "Savant transfers the item to you.", "Pure essence detail.png"))
            assertEquals(20, p.inventory.getAmount(Items.PURE_ESSENCE_7937))
        }
    }

    @Test
    fun clues_never_send_the_player_to_the_same_place_twice_and_name_the_item() {
        TestUtils.getMockPlayer("wanted-clues").use { p ->
            val seen = HashSet<Place>()
            repeat(Place.RANDOM.size) {
                WantedHunt.drawClue(p)
                val clue = Clue.values()[getAttribute(p, Wanted.ATTR_CLUE, -1)]
                assertTrue(seen.add(clue.place), "${clue.place} drawn twice")
                assertEquals(clue.place.ordinal, getAttribute(p, Wanted.ATTR_TARGET, -1))
                assertTrue(WantedRules.cond(p, null, "If the item is ${clue.key}:"))
            }
            assertEquals(Place.RANDOM.toSet(), seen)
        }
    }

    @Test
    fun the_summoned_knight_leaves_the_essence_clue() {
        TestUtils.getMockPlayer("wanted-knight").use { p ->
            stage(p, Wanted.HUNT)
            setAttribute(p, Wanted.ATTR_SCANS, 5)
            WantedHunt.knightDone(p)
            assertEquals(6, Wanted.scans(p))
            assertEquals(Place.ESSENCE_MINE.ordinal, getAttribute(p, Wanted.ATTR_TARGET, -1))
        }
    }

    @Test
    fun black_knight_kills_after_recruitment_drive_raise_the_rank_and_open_the_armoury_by_rank() {
        TestUtils.getMockPlayer("wanted-rank").use { p ->
            val knight = NPC(NPCs.BLACK_KNIGHT_178, Location(2909, 9690, 0))
            WantedKills.process(p, NPCKillEvent(knight))
            assertEquals(0, Wanted.kills(p)) // not a White Knight's friend yet
            done(p, Quests.RECRUITMENT_DRIVE)
            repeat(100) { WantedKills.process(p, NPCKillEvent(knight)) }
            assertEquals("Novice", Wanted.rankName(p))
            assertEquals(1, WantedArmoury.RANK_OF[Items.WHITE_CHAINBODY_6615])
            assertTrue((WantedArmoury.RANK_OF[Items.WHITE_PLATEBODY_6617] ?: 0) > Wanted.rank(p))
            setAttribute(p, Wanted.ATTR_KILLS, 1300)
            assertEquals("Master", Wanted.rankName(p))
        }
    }

    @Test
    fun the_squire_menu_offers_all_three_answers() {
        // the transcript set the squire explanation beside its menu; the generator puts it under its option
        val menu = WantedScript.L105().filterIsInstance<Sel>().first()
        assertEquals(listOf("What does being a Squire entail?", "Yes please!", "No, not right now..."), menu.opts.map { it.text })
        assertNull(menu.opts.firstOrNull { it.text.startsWith("quest=") })
    }

    /** Whether [text] went to [p]'s client since the last call (a box's line is an interface string). */
    private fun shown(p: Player, text: String): Boolean {
        core.net.packet.PacketWriteQueue.flush()
        val session = p.details.session as MockSession
        val seen = session.receivedPackets.any { String(it.payload, Charsets.ISO_8859_1).contains(text) }
        session.receivedPackets.clear()
        return seen
    }

    @Test
    fun the_commorbs_playback_plays_its_dossiers_and_records_inside_the_castle() {
        TestUtils.getMockPlayer("wanted-files").use { p ->
            p.location = Location.create(2970, 3340, 0) // in the White Knights' Castle
            shown(p, "")
            WantedRules.playback(p)
            p.dialogueInterpreter.handle(0, 2) // Current Assignment
            p.dialogueInterpreter.handle(0, 2) // Dossier on Solus Dellagar
            assertTrue(shown(p, "CLASSIFIED"), "the dossier did not play")
            p.dialogueInterpreter.close()

            WantedRules.playback(p)
            p.dialogueInterpreter.handle(0, 2) // Current Assignment
            p.dialogueInterpreter.handle(0, 3) // Solus Observation Record 1
            assertTrue(shown(p, "Observation Orb #BK-LD-577786 Record begins..."), "the record did not play")
            p.dialogueInterpreter.close()

            WantedRules.playback(p)
            p.dialogueInterpreter.handle(0, 2) // Current Assignment
            p.dialogueInterpreter.handle(0, 5) // Related Dossiers
            p.dialogueInterpreter.handle(0, 3) // Zamorakian Research Mage
            assertTrue(shown(p, "CLASSIFIED"), "the mage's dossier did not play")
            p.dialogueInterpreter.close()

            p.location = Location.create(2965, 3380, 0) // Falador's square: the records are classified out here
            WantedRules.playback(p)
            p.dialogueInterpreter.handle(0, 2)
            p.dialogueInterpreter.handle(0, 4) // Solus Observation Record 2
            assertFalse(shown(p, "Record begins"), "a record played outside the castle")
            p.dialogueInterpreter.close()
        }
    }
}
