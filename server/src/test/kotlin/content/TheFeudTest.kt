package content

import TestUtils
import content.data.Quests
import content.quest.thefeud.FeudHooks
import content.quest.thefeud.FeudListeners
import content.quest.thefeud.TheFeud
import core.api.getVarbit
import core.api.inInventory
import core.api.startQuest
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

/** The Feud: its stages are the cache's varbit, the gangs' bits, the hooks' item rules and the section each person says. */
class TheFeudTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(TheFeud())
            FeudListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_FEUD), stage)
    private val npc = NPC(FeudHooks.OPERATOR)

    @Test
    fun the_barman_is_spoken_to_across_his_bar() {
        TestUtils.getMockPlayer("feud-bar").use { p ->
            val barman = NPC(FeudHooks.BARMAN, Location.create(3363, 2956, 0))
            val dest = InteractionListeners.getOverride(IntType.NPC.ordinal, FeudHooks.BARMAN, "talk-to")?.invoke(p, barman)
            assertEquals(Location.create(3361, 2956, 0), dest)
        }
    }

    @Test
    fun starts_at_the_cache_varbit_first_value_and_needs_thirty_thieving() {
        TestUtils.getMockPlayer("feud-start").use { p ->
            p.skills.setStaticLevel(Skills.THIEVING, 30)
            startQuest(p, Quests.THE_FEUD)
            assertEquals(TheFeud.STARTED, TheFeud.stage(p))
            assertEquals(TheFeud.STARTED, getVarbit(p, TheFeud.VARBIT))
        }
    }

    @Test
    fun both_gangs_asked_in_either_order_moves_the_quest_on() {
        TestUtils.getMockPlayer("feud-gangs").use { p ->
            stage(p, TheFeud.DRUNK_TOLD)
            FeudHooks.varbit(p, npc, TheFeud.VB_TALK_GANGS, 1, 3) // the thug first
            assertEquals(TheFeud.DRUNK_TOLD, TheFeud.stage(p))
            FeudHooks.varbit(p, npc, TheFeud.VB_TALK_GANGS, 0, 1) // then a bandit
            assertEquals(TheFeud.GANGS_ASKED, TheFeud.stage(p))
        }
    }

    @Test
    fun the_camels_cost_five_hundred_and_give_two_receipts() {
        TestUtils.getMockPlayer("feud-camels").use { p ->
            stage(p, TheFeud.GANGS_ASKED)
            p.inventory.add(Item(Items.COINS_995, 600))
            assertFalse(FeudHooks.cond(p, npc, "s21.c455"))
            FeudHooks.varbit(p, npc, TheFeud.VARBIT, 3, 4)
            FeudHooks.act(p, npc, "s21.b463")
            assertEquals(TheFeud.CAMELS_BOUGHT, TheFeud.stage(p))
            assertEquals(2, p.inventory.getAmount(TheFeud.RECEIPT))
            assertEquals(100, p.inventory.getAmount(Items.COINS_995))
        }
    }

    /** The mayor stands in Pollnivneach as 1869, a form over 1870: his talk answers that id too (not "They don't seem interested in talking"). */
    @Test
    fun the_mayor_as_he_stands_in_the_world_is_spoken_to() {
        content.area.pollniv.AliTheMayorDialogue().init()
        TestUtils.getMockPlayer("feud-mayor").use { p ->
            stage(p, TheFeud.CHAMPION_DEAD)
            val mayor = NPC(1869, Location.create(3373, 2972, 0))
            assertTrue(p.dialogueInterpreter.open(mayor.id, mayor))
        }
    }

    @Test
    fun each_person_says_their_section_for_the_stage() {
        TestUtils.getMockPlayer("feud-entry").use { p ->
            stage(p, TheFeud.JOINED)
            assertEquals("s33", FeudHooks.entry(p, NPC(FeudHooks.OPERATOR)))
            stage(p, TheFeud.COAST_CLEAR)
            assertEquals("s55", FeudHooks.entry(p, NPC(FeudHooks.OPERATOR)))
            stage(p, TheFeud.TRAITOR_FOUND)
            assertEquals("s71", FeudHooks.entry(p, NPC(FeudHooks.HAG)))
            stage(p, 100)
            assertEquals(null, FeudHooks.entry(p, NPC(FeudHooks.HAG)))
            assertEquals("s116", FeudHooks.entry(p, NPC(FeudHooks.OPERATOR)))
        }
    }

    @Test
    fun the_disguise_is_the_headpiece_and_the_beard() {
        TestUtils.getMockPlayer("feud-disguise").use { p ->
            p.inventory.add(Item(TheFeud.HEADPIECE), Item(TheFeud.BEARD))
            InteractionListeners.run(Item(TheFeud.HEADPIECE), Item(TheFeud.BEARD), IntType.ITEM, p)
            assertTrue(inInventory(p, TheFeud.DISGUISE))
        }
    }

    @Test
    fun the_safe_opens_on_the_fibonacci_numbers_only() {
        assertEquals(listOf(1, 1, 2, 3, 5, 8), content.quest.thefeud.FeudSafe.COMBINATION)
        TestUtils.getMockPlayer("feud-safe").use { p ->
            stage(p, TheFeud.COAST_CLEAR)
            FeudHooks.varbit(p, npc, TheFeud.VARBIT, 14, 15)
            FeudHooks.act(p, npc, "s60.b996")
            assertEquals(TheFeud.JEWELS, TheFeud.stage(p))
            assertTrue(inInventory(p, TheFeud.JEWELS_ITEM))
        }
    }

    @Test
    fun the_mayors_door_stays_locked_for_a_new_account_until_the_keys() {
        TestUtils.getMockPlayer("feud-door").use { p ->
            stage(p, TheFeud.HEIST)
            InteractionListeners.run(6238, IntType.SCENERY, "open", p, Scenery(6238, Location.create(3370, 2971, 0)))
            assertEquals(0, getVarbit(p, TheFeud.VB_MAYORS_DOOR))
        }
    }

    @Test
    fun blackjacking_is_taught_at_the_operators_lesson() {
        TestUtils.getMockPlayer("feud-bj").use { p ->
            stage(p, TheFeud.CAUGHT)
            assertFalse(TheFeud.mayBlackjack(p))
            stage(p, TheFeud.PICKED)
            assertTrue(TheFeud.mayBlackjack(p))
        }
    }

    /** The urchin's distraction runs out: whoever missed it asks him again, until the pocket is picked. */
    @Test
    fun a_missed_distraction_is_asked_for_again() {
        TestUtils.getMockPlayer("feud-distract").use { p ->
            stage(p, TheFeud.CAUGHT)
            p.location = Location.create(3358, 2969, 0)
            val urchin = NPC(FeudHooks.URCHIN)
            val villager = NPC(1888, Location.create(3359, 2969, 0)).also { it.init() } // one is near, whoever else walks by
            /** Asks the urchin, who takes the villager nearest by: who that is. */
            fun ask(): NPC {
                assertEquals("s40", FeudHooks.entry(p, urchin))
                assertTrue(FeudHooks.talk(p, urchin))
                FeudHooks.varbit(p, urchin, TheFeud.VARBIT, 7, 8) // "Here I go!"
                return p.getAttribute<NPC?>(FeudHooks.ATTR_MARK, null)!!
            }
            fun pick(mark: NPC) { InteractionListeners.get(mark.getShownNPC(p).id, IntType.NPC.ordinal, "pickpocket")!!.invoke(p, mark) } // the click landed
            try {
                val late = ask()
                assertEquals(TheFeud.DISTRACTED, TheFeud.stage(p))
                core.api.setAttribute(late, FeudHooks.ATTR_DISTRACTED, core.api.getWorldTicks() - 1)
                pick(late)
                assertEquals(TheFeud.DISTRACTED, TheFeud.stage(p), "too late: he knows your tricks")
                pick(ask())
                assertEquals(TheFeud.PICKED, TheFeud.stage(p))
            } finally { villager.clear() }
        }
    }

    @Test
    fun the_blackjack_move_leads_a_watched_mark_to_a_quiet_spot_then_knocks_him_out() {
        TestUtils.getMockPlayer("feud-bj-move").use { p ->
            stage(p, TheFeud.LURED)
            p.location = Location.create(3358, 2969, 0)
            val mark = NPC(1888, Location.create(3359, 2969, 0)).also { it.init() }
            val watcher = NPC(1889, Location.create(3360, 2969, 0)).also { it.init() } // beside him, in plain sight
            try {
                // no lure going on: lure the nearest villager
                assertEquals(mapOf("option" to "Lure"), FeudListeners.blackjackMove(p)!!["action"])
                core.api.setAttribute(mark, FeudListeners.ATTR_LURED_BY, p)
                core.api.setAttribute(mark, FeudListeners.ATTR_LURED_UNTIL, core.api.getWorldTicks() + 20)
                // seen where he stands: lead him off
                val lead = FeudListeners.blackjackMove(p)!!
                assertEquals(mapOf("travel" to true), lead["action"], "$lead")
                val t = lead["target"] as Map<*, *>
                val spot = Location.create(t["x"] as Int, t["y"] as Int, 0)
                assertTrue(spot.getDistance(p.location) <= 10, "$spot is too far for the lure")
                // there, with him a step behind: knock him out
                p.location = spot
                mark.location = spot.transform(-1, 0, 0)
                assertFalse(FeudListeners.watched(p, mark, mark.location), "the spot $spot is watched")
                assertEquals(mapOf("option" to "Knock-Out"), FeudListeners.blackjackMove(p)!!["action"])
            } finally { mark.clear(); watcher.clear() }
        }
    }
}
