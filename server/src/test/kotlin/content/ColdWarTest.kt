package content

import TestUtils
import content.data.Quests
import content.quest.coldwar.*
import core.api.getVarbit
import core.api.setAttribute
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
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

/** Cold War: its config numbering, the bird hide, the greeting's helper answer, the bongos, the suit's table and the Ice Lords' pen. */
class ColdWarTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(ColdWar())
            ColdWarListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.COLD_WAR), stage)

    @Test
    fun larry_starts_the_quest_at_its_first_config_value() {
        TestUtils.getMockPlayer("cw-start").use { p ->
            for (s in listOf(Skills.HUNTER to 10, Skills.AGILITY to 30, Skills.CRAFTING to 30, Skills.CONSTRUCTION to 34, Skills.THIEVING to 15))
                p.skills.setStaticLevel(s.first, s.second)
            startQuest(p, Quests.COLD_WAR)
            assertEquals(ColdWar.STARTED, ColdWar.stage(p))
            assertEquals(5, getVarbit(p, ColdWar.VARBIT))
        }
    }

    @Test
    fun every_stage_sends_the_quests_own_config_value() {
        val configs = listOf(ColdWar.STARTED, ColdWar.OBSERVE, ColdWar.OBSERVED, ColdWar.INSTRUMENTS, ColdWar.DOORS, ColdWar.ESCAPED, ColdWar.COMPLETE)
            .map { ColdWar.configValue(it) }
        assertEquals(listOf(5, 10, 15, 115, 120, 130, 135), configs)
    }

    @Test
    fun planks_build_the_hide_and_the_spade_covers_it() {
        // Given a player on the iceberg's ridge with the hide's materials
        TestUtils.getMockPlayer("cw-hide").use { p ->
            stage(p, ColdWar.STARTED)
            p.location = Location(2663, 3990, 1)
            p.inventory.add(Item(ColdWarIds.OAK_PLANK, 10), Item(ColdWarIds.STEEL_NAILS, 10), Item(ColdWarIds.HAMMER), Item(ColdWarIds.SPADE))
            val hide = Scenery(ColdWarIds.HIDE_MULTI, Location(2664, 3990, 1))
            // When the planks go on the snow patch, then the spade on the structure
            InteractionListeners.run(Item(ColdWarIds.OAK_PLANK), hide, IntType.SCENERY, p)
            TestUtils.advanceTicks(5, false) // the use runs once the player has walked up; building locks for 3 ticks
            assertEquals(1, getVarbit(p, ColdWarIds.VARBIT_HIDE))
            assertEquals(0, p.inventory.getAmount(ColdWarIds.OAK_PLANK))
            assertEquals(0, p.inventory.getAmount(ColdWarIds.STEEL_NAILS))
            InteractionListeners.run(Item(ColdWarIds.SPADE), hide, IntType.SCENERY, p)
            TestUtils.advanceTicks(2, false)
            // Then the hide is finished and the penguins can be watched
            assertEquals(ColdWar.OBSERVE, ColdWar.stage(p))
            assertEquals(2, getVarbit(p, ColdWarIds.VARBIT_HIDE))
        }
    }

    @Test
    fun quest_helper_gets_the_players_own_greeting_in_order() {
        TestUtils.getMockPlayer("cw-greet").use { p ->
            stage(p, ColdWar.ZOO_TEST)
            setAttribute(p, ColdWar.ATTR_EMOTES, 527)
            val clicks = Greeting.puzzleClicks(p)!!
            assertEquals(listOf(5, 2, 7), clicks.map { it["component"] })
            assertEquals("Cheer", clicks[0]["option"])
        }
    }

    @Test
    fun mahogany_and_leather_make_bongos_only_once_the_bards_are_known() {
        TestUtils.getMockPlayer("cw-bongos").use { p ->
            p.inventory.add(Item(ColdWarIds.MAHOGANY_PLANK), Item(ColdWarIds.LEATHER))
            stage(p, ColdWar.AGILITY)
            InteractionListeners.run(Item(ColdWarIds.MAHOGANY_PLANK), Item(ColdWarIds.LEATHER), IntType.ITEM, p)
            assertEquals(0, p.inventory.getAmount(ColdWarIds.BONGOS))
            stage(p, ColdWar.INSTRUMENTS)
            InteractionListeners.run(Item(ColdWarIds.MAHOGANY_PLANK), Item(ColdWarIds.LEATHER), IntType.ITEM, p)
            assertEquals(1, p.inventory.getAmount(ColdWarIds.BONGOS))
            assertEquals(0, p.inventory.getAmount(ColdWarIds.LEATHER))
        }
    }

    @Test
    fun the_crafting_table_offers_the_penguin_once_larry_hands_over_the_book() {
        TestUtils.getMockPlayer("cw-table").use { p ->
            stage(p, ColdWar.PLANS)
            assertFalse(ColdWarItems.canMakeSuit(p))
            stage(p, ColdWar.MAKE_SUIT)
            assertTrue(ColdWarItems.canMakeSuit(p))
        }
    }

    @Test
    fun the_ice_lords_hold_the_pen_until_enough_of_them_are_dead() {
        // Given a caught player in the pen who owes the Ice Lords two kills
        TestUtils.getMockPlayer("cw-pen").use { p ->
            stage(p, ColdWar.CAUGHT)
            setAttribute(p, ColdWar.ATTR_ICELORDS_NEEDED, 2)
            setAttribute(p, ColdWar.ATTR_ICELORD_KILLS, 1)
            p.location = Location(2640, 10424, 0)
            val door = Scenery(ColdWarIds.ICELORD_PEN_DOOR, Location(2639, 10424, 0))
            InteractionListeners.run(ColdWarIds.ICELORD_PEN_DOOR, IntType.SCENERY, "open", p, door)
            TestUtils.advanceTicks(2, false)
            assertEquals(Location(2640, 10424, 0), p.location)
            // When the second one dies, the door lets them out
            setAttribute(p, ColdWar.ATTR_ICELORD_KILLS, 2)
            InteractionListeners.run(ColdWarIds.ICELORD_PEN_DOOR, IntType.SCENERY, "open", p, door)
            TestUtils.advanceTicks(2, false)
            assertEquals(ColdWarIds.PIT_OUTSIDE, p.location)
        }
    }

    /** A person inside the zoo's penguin pen walks out; only going in takes the suit. */
    @Test
    fun a_person_in_the_penguin_pen_walks_out() {
        TestUtils.getMockPlayer("cw-pen").use { p ->
            val gate = core.game.node.scenery.Scenery(ColdWarIds.ZOO_GATE, core.game.world.map.Location.create(2594, 3266, 0))
            // the handler itself, where the walk to the gate leaves each: a tile outside it, a tile inside it
            val open = core.game.interaction.InteractionListeners.get(ColdWarIds.ZOO_GATE, core.game.interaction.IntType.SCENERY.ordinal, "open")!!
            p.location = core.game.world.map.Location.create(2594, 3265, 0)
            open.invoke(p, gate)
            assertEquals(null, p.properties.teleportLocation, "a person was let in")
            p.location = core.game.world.map.Location.create(2594, 3267, 0)
            open.invoke(p, gate)
            assertEquals(3265, p.properties.teleportLocation?.y, "a person inside was kept in")
        }
    }

    /** Branches that stopped right above the label they lead to (a label is a stage of its own) now run on into it. */
    @org.junit.jupiter.api.Test
    fun the_talks_that_stopped_short_now_run_on() {
        TestUtils.getMockPlayer("coldwartest-runon").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.coldwar.LarryDialogue() }, "suspicious" to "next_step", "warning" to "no_penguins", "sheep_agents" to "know_outpost"))
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.coldwar.ZooPenguinDialogue() }, "rumpel" to "need"))
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.coldwar.SheepDialogue() }, "harmless" to "give_report"))
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.coldwar.KgpDialogue() }, "pablo" to "reports"))
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.coldwar.NoodleDialogue() }, "give_id" to "check_report"))
        }
    }
}
