package content

import TestUtils
import content.data.Quests
import content.quest.throneofmiscellania.*
import core.api.getAttribute
import core.api.setAttribute
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** Throne of Miscellania: the pen, the heir's rounds, and the kingdom's days at 2009's rates. */
class ThroneOfMiscellaniaTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(ThroneOfMiscellania())
            QuestRepository.register(content.quest.royaltrouble.RoyalTrouble())
            ThroneListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) =
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THRONE_OF_MISCELLANIA), stage)

    @Test
    fun vargas_crowns_the_engaged_and_supported_after_the_treaty() {
        TestUtils.getMockPlayer("throne-crown").use { p ->
            stage(p, ThroneOfMiscellania.SIGNED)
            setAttribute(p, Courtship.ATTR_PARTNER, Courtship.ASTRID)
            Courtship.advance(p, 4)
            MiscKingdom.setApproval(p, ThroneOfMiscellania.APPROVAL_NEEDED)
            core.game.dialogue.DialogueLabeller.open(p, VargasDialogue(), core.game.node.entity.npc.NPC(NPCs.KING_VARGAS_1373, p.location))
            repeat(20) { if (p.dialogueInterpreter.dialogue != null) { p.dialogueInterpreter.handle(0, 0); TestUtils.advanceTicks(2, false) } }
            assertTrue(core.api.isQuestComplete(p, Quests.THRONE_OF_MISCELLANIA))
        }
    }

    @Test
    fun ghrim_corrects_the_awful_anthem() {
        TestUtils.getMockPlayer("throne-anthem").use { p ->
            stage(p, ThroneOfMiscellania.AWFUL_ANTHEM)
            p.inventory.add(Item(Items.AWFUL_ANTHEM_3894))
            core.game.dialogue.DialogueLabeller.open(p, GhrimDialogue(), core.game.node.entity.npc.NPC(NPCs.ADVISOR_GHRIM_1375, p.location))
            repeat(8) { if (p.dialogueInterpreter.dialogue != null) { p.dialogueInterpreter.handle(0, 0); TestUtils.advanceTicks(2, false) } }
            assertTrue(p.inventory.contains(Items.GOOD_ANTHEM_3895, 1))
            assertEquals(ThroneOfMiscellania.GOOD_ANTHEM, core.api.getQuestStage(p, Quests.THRONE_OF_MISCELLANIA))
        }
    }

    @Test
    fun the_giant_nib_on_any_logs_makes_the_giant_pen() {
        TestUtils.getMockPlayer("throne-pen").use { p ->
            stage(p, ThroneOfMiscellania.PEN)
            p.inventory.add(Item(Items.GIANT_NIB_3897), Item(Items.YEW_LOGS_1515))
            InteractionListeners.run(Item(Items.GIANT_NIB_3897), Item(Items.YEW_LOGS_1515), IntType.ITEM, p)
            assertTrue(p.inventory.contains(Items.GIANT_PEN_3898, 1))
            assertFalse(p.inventory.contains(Items.GIANT_NIB_3897, 1))
        }
    }

    @Test
    fun island_work_claims_the_yield_without_taking_old_coal() {
        TestUtils.getMockPlayer("throne-ore").use { p ->
            stage(p, ThroneOfMiscellania.STARTED)
            ThroneListeners().login(p)
            p.inventory.add(Item(Items.COAL_453))
            fun mined() = core.game.event.ResourceProducedEvent(Items.COAL_453, 1, p).also { p.dispatch(it) }
            p.location = core.game.world.map.Location.create(2527, 3848, 0)
            val before = MiscKingdom.approval(p)
            assertTrue(mined().claimed)
            assertEquals(before + 1, MiscKingdom.approval(p))
            TestUtils.advanceTicks(3, false)
            assertEquals(1, p.inventory.getAmount(Items.COAL_453))
            p.location = core.game.world.map.Location.create(3200, 3200, 0)
            assertFalse(mined().claimed)
        }
    }

    @Test
    fun the_rake_used_on_the_castle_herbs_weeds_them_for_approval() {
        // the 2009 patches have no options in the cache: the rake is used on them
        TestUtils.getMockPlayer("throne-rake").use { p ->
            stage(p, ThroneOfMiscellania.STARTED)
            p.inventory.add(Item(Items.RAKE_5341))
            p.location = core.game.world.map.Location.create(2527, 3848, 0)
            val before = MiscKingdom.approval(p)
            InteractionListeners.run(Item(Items.RAKE_5341), core.game.node.scenery.Scenery(15084, core.game.world.map.Location.create(2526, 3848, 0)), IntType.SCENERY, p)
            TestUtils.advanceTicks(12, false)
            assertTrue(p.inventory.contains(Items.WEEDS_6055, 1))
            assertEquals(before + 1, MiscKingdom.approval(p))
        }
    }

    @Test
    fun a_man_courts_the_princess_and_a_woman_the_prince_and_the_choice_is_kept() {
        TestUtils.getMockPlayer("throne-heir").use { p ->
            stage(p, ThroneOfMiscellania.STARTED)
            Courtship.choose(p)
            val heir = if (p.isMale) NPCs.PRINCESS_ASTRID_1372 else NPCs.PRINCE_BRAND_1371
            assertEquals(heir, Courtship.partnerNpc(p))
            assertEquals(if (p.isMale) "astrid" else "brand", getAttribute(p, "/save:throne:partner", ""))
        }
    }

    @Test
    fun a_round_is_done_when_its_three_questions_are_answered_well() {
        TestUtils.getMockPlayer("throne-round").use { p ->
            stage(p, ThroneOfMiscellania.STARTED)
            Courtship.advance(p, 1)
            assertEquals("question", Courtship.route(p, Courtship.partnerNpc(p)))
            for (q in 0..2) Courtship.setFlag(p, q)
            assertEquals(-1, Courtship.pickQuestion(p))
            Courtship.setFlag(p, Courtship.GIFT); Courtship.setFlag(p, Courtship.EMOTE)
            assertEquals("formal", Courtship.route(p, Courtship.partnerNpc(p)))
        }
    }

    @Test
    fun a_day_pays_a_tenth_of_the_coffers_capped_and_approval_drifts_to_a_quarter() {
        assertEquals(Pair(10_005, 120 * 127 / 100), MiscKingdom.day(100_000, 127, 50_000))
        assertEquals(50_000, MiscKingdom.day(5_000_000, 127, 50_000).first)
        assertEquals(75_000, MiscKingdom.day(5_000_000, 127, 75_000).first)
        assertEquals(MiscKingdom.START_APPROVAL, MiscKingdom.decay(MiscKingdom.START_APPROVAL, false))
        assertTrue(MiscKingdom.decay(127, false) < 127)
        assertTrue(MiscKingdom.decay(127, true) >= MiscKingdom.decay(127, false))
    }

    @Test
    fun the_regents_days_are_caught_up_and_stop_thirty_days_after_the_last_visit() {
        TestUtils.getMockPlayer("throne-days").use { p ->
            stage(p, ThroneOfMiscellania.COMPLETE)
            val today = 20_000L
            setAttribute(p, MiscKingdom.ATTR_COFFER, 1_000_000)
            setAttribute(p, MiscKingdom.ATTR_APPROVAL, 127)
            setAttribute(p, MiscKingdom.ATTR_DAY, today - 3)
            setAttribute(p, MiscKingdom.ATTR_VISIT, today)
            MiscKingdom.catchUp(p, today)
            assertTrue(MiscKingdom.coffer(p) < 1_000_000)
            assertTrue(MiscKingdom.points(p) > 0)
            assertEquals(today, getAttribute(p, MiscKingdom.ATTR_DAY, 0L))

            val coffer = MiscKingdom.coffer(p)
            setAttribute(p, MiscKingdom.ATTR_DAY, today + 40)
            setAttribute(p, MiscKingdom.ATTR_VISIT, today)
            MiscKingdom.catchUp(p, today + 100) // away for 100 days: nothing past day 30, and the past days are already run
            assertEquals(coffer, MiscKingdom.coffer(p))
        }
    }

    @Test
    fun a_regent_with_no_day_kept_is_counted_from_the_next_look() {
        TestUtils.getMockPlayer("throne-noday").use { p ->
            stage(p, ThroneOfMiscellania.COMPLETE)
            setAttribute(p, MiscKingdom.ATTR_COFFER, 1_000_000)
            MiscKingdom.catchUp(p, 20_000L)
            assertEquals(1_000_000, MiscKingdom.coffer(p), "no day is owed yet")
            setAttribute(p, MiscKingdom.ATTR_VISIT, 20_000L)
            MiscKingdom.catchUp(p, 20_001L)
            assertTrue(MiscKingdom.coffer(p) < 1_000_000 && MiscKingdom.points(p) > 0, "the subjects gather from then on")
        }
    }

    @Test
    fun collected_points_buy_what_the_workers_are_set_to() {
        TestUtils.getMockPlayer("throne-collect").use { p ->
            stage(p, ThroneOfMiscellania.COMPLETE)
            setAttribute(p, MiscKingdom.Work.MINING.attr, 10)
            val got = MiscKingdom.resources(p, 100_000)
            assertTrue((got[Items.COAL_453] ?: 0) > 0)
        }
    }

    @Test
    fun a_raked_patch_grows_back_whatever_the_player_does_meanwhile() {
        TestUtils.getMockPlayer("throne-regrow").use { p ->
            stage(p, ThroneOfMiscellania.STARTED)
            p.inventory.add(Item(Items.RAKE_5341))
            p.location = core.game.world.map.Location.create(2527, 3848, 0)
            InteractionListeners.run(Item(Items.RAKE_5341), core.game.node.scenery.Scenery(15084, core.game.world.map.Location.create(2526, 3848, 0)), IntType.SCENERY, p)
            TestUtils.advanceTicks(20, false)
            assertEquals(3, core.api.getVarbit(p, 2139)) // raked clear
            p.pulseManager.run(object : core.game.system.task.Pulse(1) { override fun pulse() = true }) // the player's next action
            TestUtils.advanceTicks(ThroneListeners.REGROW_TICKS + 5, false)
            assertEquals(0, core.api.getVarbit(p, 2139)) // weedy again
        }
    }

    /** Branches that stopped right above the label they lead to (a label is a stage of its own) now run on into it. */
    @org.junit.jupiter.api.Test
    fun the_talks_that_stopped_short_now_run_on() {
        TestUtils.getMockPlayer("throneofmisc-runon").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.throneofmiscellania.HeirDialogue() }, "anthem-lost" to "anthem-copy"))
        }
    }

    @Test
    fun a_regent_cuts_the_islands_trees_and_kjallak_takes_the_hardwood() {
        TestUtils.getMockPlayer("throne-trees").use { p ->
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.WOODCUTTING, 99); p.skills.setLevel(core.game.node.entity.skill.Skills.WOODCUTTING, 99)
            p.inventory.add(Item(Items.RUNE_AXE_1359))
            ThroneListeners().login(p)
            val woodcutting = content.skill.woodcutting.WoodcuttingListener()
            fun may(tree: content.skill.woodcutting.WoodcuttingNode) =
                woodcutting.checkWoodcuttingRequirements(p, tree, core.game.node.scenery.Scenery(tree.id, p.location))
            val miscellania = core.game.world.map.Location.create(2550, 3869, 0)
            val etceteria = core.game.world.map.Location.create(2594, 3874, 0)
            p.location = miscellania
            assertFalse(may(content.skill.woodcutting.WoodcuttingNode.MAPLE_TREE_1), "a stranger's axe is refused")
            stage(p, 100)
            assertTrue(may(content.skill.woodcutting.WoodcuttingNode.MAPLE_TREE_1))
            p.location = etceteria
            assertFalse(may(content.skill.woodcutting.WoodcuttingNode.MAHOGANY), "Etceteria's wait for Royal Trouble")
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.ROYAL_TROUBLE), 100)
            assertTrue(may(content.skill.woodcutting.WoodcuttingNode.MAHOGANY))
            val before = MiscKingdom.approval(p)
            val tree = core.game.node.scenery.Scenery(9034, p.location)
            assertTrue(core.game.event.ResourceProducedEvent(Items.MAHOGANY_LOGS_6332, 1, tree).also { p.dispatch(it) }.claimed)
            assertEquals(before + 1, MiscKingdom.approval(p))
        }
    }
}
