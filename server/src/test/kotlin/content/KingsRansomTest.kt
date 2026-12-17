package content

import TestUtils
import content.data.Quests
import content.quest.kingsransom.KingsRansom
import content.quest.kingsransom.KingsRansomListeners
import content.quest.kingsransom.KnightWaves
import content.quest.kingsransom.Transcript
import core.api.getVarbit
import core.api.setAttribute
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** King's Ransom: the transcript's sections, the stages on the quest's varbit, the lock, and who has Piety. */
class KingsRansomTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(KingsRansom())
            KingsRansomListeners().run { defineListeners(); defineDestinationOverrides() }
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.KINGS_RANSOM), stage)

    @Test
    fun every_section_the_quest_plays_is_in_the_transcript() {
        val sections = Transcript.sections
        for (key in listOf(
            "Strange things are afoot/Talking to Gossip", "Peril at the End House/Talking to the Guard",
            "Breaking and entering/Returning to the guard with the evidence", "Snooping around/Asking Gossip about the Sinclairs",
            "Devil's Advocate/Talking to Anna", "Ace Detective, part 2/Hobbes' testimony", "Ace Detective, part 2/Mary's testimony",
            "Trials and Tribulations/The court is in session", "Trials and Tribulations/Talking to Hobbes",
            "(In)justice has prevailed/Searching the statue near Camelot castle", "The Round Tables have turned/Talking to Merlin",
            "The Round Tables have turned/Talking to the knights after rescuing Merlin/Sir Kay",
            "The Round Tables have turned/Talking to the knights after talking to Merlin/Reaching for the vent",
            "Prison Break/Solving the riddle and finding the grail", "The King in the Stone/Talking to Wizard Cromperty",
            "Infiltrating the Black Knights' Fortress... again/Talking to King Arthur with a spare disguise",
            "Back at the Round Table/Talking to King Arthur", "Post-quest dialogue/Talking to Squire",
        )) assertTrue(sections[key]?.isNotEmpty() == true, key)
        assertEquals("You need a lockpick of some kind to open this door.", Transcript.box("The Round Tables have turned/Trying to open the doors without a lockpick"))
    }

    @Test
    fun the_varbit_carries_the_stage_and_ninety_when_done() {
        TestUtils.getMockPlayer("ransom-varbit").use { p ->
            stage(p, KingsRansom.JAILED)
            p.questRepository.getQuest(Quests.KINGS_RANSOM).updateVarps(p)
            assertEquals(45, getVarbit(p, KingsRansom.VARBIT))
            assertEquals(2, getVarbit(p, KingsRansom.VB_WINDOW))
            stage(p, 100)
            p.questRepository.getQuest(Quests.KINGS_RANSOM).updateVarps(p)
            assertEquals(90, getVarbit(p, KingsRansom.VARBIT))
        }
    }

    @Test
    fun the_mansion_window_lets_in_whoever_stands_at_it() {
        TestUtils.getMockPlayer("ransom-window").use { p ->
            stage(p, KingsRansom.INVESTIGATE)
            p.location = Location.create(2748, 3577, 0) // the window's own tile, outside the wall: where a click on it walks to
            assertTrue(KingsRansomListeners.window(p, "break"))
            TestUtils.advanceTicks(2, false)
            assertEquals(Location.create(2747, 3577, 0), p.location)
            assertTrue(KingsRansomListeners.window(p, "break"))
            TestUtils.advanceTicks(2, false)
            assertEquals(Location.create(2749, 3577, 0), p.location)
        }
    }

    /** The player clicks the servant the box shows (Pierre, 807) on the box's own NPC (6186), walled in at 1821,4271. */
    @Test
    fun anna_is_spoken_to_through_the_bars_wherever_she_stands_in_her_cell() {
        TestUtils.getMockPlayer("kr-anna").use { p ->
            stage(p, KingsRansom.SEE_ANNA)
            p.location = Location.create(2736, 3469, 0)
            core.game.world.map.Region.load(core.game.world.map.RegionManager.forId(p.location.regionId))
            val anna = core.game.node.entity.npc.NPC(6178, Location.create(2739, 3465, 0))
            core.game.interaction.InteractionListeners.run(6178, core.game.interaction.IntType.NPC, "talk-to", p, anna)
            TestUtils.advanceTicks(8, false)
            org.junit.jupiter.api.Assertions.assertNotNull(p.dialogueInterpreter.dialogue, "Anna answers")
        }
    }

    @Test
    fun a_player_who_walked_off_before_the_verdict_gets_it_from_the_judge() {
        TestUtils.getMockPlayer("kr-verdict").use { p ->
            stage(p, KingsRansom.TRIAL)
            p.location = Location.create(1819, 4273, 0)
            for (v in intArrayOf(KingsRansom.VB_PROOF_POISON, KingsRansom.VB_PROOF_DAGGER, KingsRansom.VB_PROOF_NIGHT, KingsRansom.VB_COURT_THREAD)) core.api.setVarbit(p, v, 1)
            val judge = core.game.node.scenery.Scenery(KingsRansomListeners.JUDGE, Location.create(1819, 4275, 0))
            core.game.interaction.InteractionListeners.get(KingsRansomListeners.JUDGE, core.game.interaction.IntType.SCENERY.ordinal, "talk-to")!!.invoke(p, judge)
            repeat(40) { if (p.dialogueInterpreter.dialogue != null) p.dialogueInterpreter.handle(0, 2) }
            assertEquals(KingsRansom.ACQUITTED, KingsRansom.stage(p))
        }
    }

    @Test
    fun the_lock_opens_by_the_presses_the_guide_is_given() {
        TestUtils.getMockPlayer("kr-lock").use { p ->
            stage(p, KingsRansom.MERLIN_OUT)
            KingsRansomListeners.openLock(p)
            for (press in KingsRansomListeners.lockClicks(p)!!) KingsRansomListeners.lockButton(p, press["component"] as Int)
            assertEquals(KingsRansom.CELL_OPEN, KingsRansom.stage(p))
        }
    }

    @Test
    fun a_called_witness_is_spoken_to_from_the_floor_of_the_court() {
        TestUtils.getMockPlayer("kr-court").use { p ->
            stage(p, KingsRansom.TRIAL)
            p.location = Location.create(1820, 4269, 0)
            core.game.world.map.Region.load(core.game.world.map.RegionManager.forId(p.location.regionId))
            core.api.setVarbit(p, KingsRansom.VB_WITNESS, 2)
            val box = core.game.node.entity.npc.NPC(KingsRansomListeners.WITNESS, Location.create(1821, 4271, 0))
            core.game.interaction.InteractionListeners.run(807, core.game.interaction.IntType.NPC, "talk-to", p, box)
            TestUtils.advanceTicks(6, false)
            assertEquals(Location.create(1819, 4271, 0), p.location)
            org.junit.jupiter.api.Assertions.assertNotNull(p.dialogueInterpreter.dialogue, "Pierre answers")
        }
    }

    @Test
    fun the_lock_marks_right_misplaced_and_wrong_tumblers() {
        val colours = KingsRansomListeners.judge(intArrayOf(1, 2, 3, 4), intArrayOf(1, 3, 5, 4))
        assertEquals(colours[0], colours[3])           // right height, right tumbler
        assertFalse(colours[1] == colours[0])          // 3 belongs to another tumbler
        assertFalse(colours[2] == colours[1])          // 5 belongs to none
        assertTrue(KingsRansomListeners.judge(intArrayOf(2, 2, 2, 2), intArrayOf(2, 2, 2, 2)).distinct().size == 1)
    }

    @Test
    fun the_statue_needs_scroll_grail_and_granite() {
        TestUtils.getMockPlayer("ransom-free").use { p ->
            stage(p, KingsRansom.SCROLL)
            p.inventory.add(Item(KingsRansomListeners.SCROLL_ITEM), Item(KingsRansomListeners.HOLY_GRAIL))
            KingsRansomListeners.freeArthur(p)
            assertEquals(KingsRansom.SCROLL, KingsRansom.stage(p))
            p.inventory.add(Item(6979))
            KingsRansomListeners.freeArthur(p)
            TestUtils.advanceTicks(9, false)
            assertEquals(KingsRansom.ARTHUR_FREE, KingsRansom.stage(p))
            assertEquals(0, p.inventory.getAmount(6979))
        }
    }

    @Test
    fun a_new_account_earns_piety_in_the_knight_waves() {
        TestUtils.getMockPlayer("ransom-piety").use { p ->
            stage(p, 100)
            assertFalse(KnightWaves.prayersUnlocked(p, false))
            setAttribute(p, KnightWaves.ATTR_DONE, true)
            assertTrue(KnightWaves.prayersUnlocked(p, false))
        }
    }

    /** Through the door the first knight steps forward and attacks; beaten, the next follows. */
    @Test
    fun the_knight_waves_start_when_a_knight_goes_in() {
        KnightWaves().defineListeners()
        TestUtils.getMockPlayer("ransom-waves").use { p ->
            stage(p, 100)
            core.api.setVarbit(p, KnightWaves.VB_RULES, 1)
            for (skill in intArrayOf(core.game.node.entity.skill.Skills.HITPOINTS, core.game.node.entity.skill.Skills.DEFENCE)) p.skills.setStaticLevel(skill, 99)
            p.skills.lifepoints = 99 // long enough in the fight for it to be seen
            p.location = KnightWaves.OUTSIDE
            TestUtils.advanceTicks(2, false)
            val door = core.game.world.map.RegionManager.getObject(Location.create(2751, 3507, 2))
                ?: core.game.node.scenery.Scenery(KnightWaves.DOORS[0], Location.create(2751, 3507, 2))
            KnightWaves.enter(p, door)
            repeat(10) { if (KnightWaves.knightOf(p) == null) TestUtils.advanceTicks(1, false) }
            assertTrue(KnightWaves.inRoom(p), "inside the training grounds: ${p.location}")
            val knight = KnightWaves.knightOf(p)
            assertTrue(knight != null, "a knight steps forward")
            assertEquals(KnightWaves.WAVES[0].npc, knight!!.id)
            // the knight attacks at once (a level-3 character falls in a few hits, and Merlin takes it out)
            var fought = false
            repeat(10) { TestUtils.advanceTicks(1, false); fought = fought || knight.properties.combatPulse.isAttacking }
            assertTrue(fought, "the knight fights")
        }
    }

    /** Wave after wave: each knight beaten brings the next even while the player keeps clicking, and the eighth gives
     *  Chivalry and Piety. */
    @Test
    fun every_knight_beaten_brings_the_next_and_the_last_gives_the_prayers() {
        KnightWaves().defineListeners()
        core.game.node.entity.npc.NPCBehavior.register(KnightWaves.KNIGHT_IDS, content.quest.kingsransom.WaveKnightBehavior()) // as ClassScanner does
        TestUtils.getMockPlayer("wavesall").use { p ->
            stage(p, 100)
            core.api.setVarbit(p, KnightWaves.VB_RULES, 1)
            for (skill in intArrayOf(core.game.node.entity.skill.Skills.HITPOINTS, core.game.node.entity.skill.Skills.DEFENCE)) p.skills.setStaticLevel(skill, 99)
            p.skills.lifepoints = 99
            p.location = KnightWaves.OUTSIDE
            TestUtils.advanceTicks(2, false)
            KnightWaves.enter(p, core.game.node.scenery.Scenery(KnightWaves.DOORS[0], Location.create(2751, 3507, 2)))
            for ((i, wave) in KnightWaves.WAVES.withIndex()) {
                var knight = KnightWaves.knightOf(p)
                repeat(15) { if (knight == null) { TestUtils.advanceTicks(1, false); knight = KnightWaves.knightOf(p) } }
                assertEquals(wave.npc, knight?.id, "wave ${i + 1}: ${wave.name} steps forward")
                p.skills.lifepoints = 99
                knight!!.finalizeDeath(p)
                // the player acts at once, as a person does: a step queued in their own action slot
                core.api.runTask(p, 1) { }
            }
            repeat(10) { if (!KnightWaves.done(p)) TestUtils.advanceTicks(1, false) }
            assertTrue(KnightWaves.done(p), "Sir Lancelot beaten: the waves are done")
            assertTrue(KnightWaves.prayersUnlocked(p, false), "Chivalry and Piety unlocked")
        }
    }
}
