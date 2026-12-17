package content

import TestUtils
import content.data.Quests
import content.quest.undergroundpass.*
import core.api.finishQuest
import core.api.getAttribute
import core.api.getScenery
import core.api.getVarp
import core.api.isQuestComplete
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery as SceneryObj

/** Underground Pass: the stage changes that the pass's objects make, and the rewards at the end. */
class UndergroundPassTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(UndergroundPass())
            UndergroundPassListeners().defineListeners()
            IbansLairListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.UNDERGROUND_PASS), stage)
    /** Uses [item] on the object at [loc] with the player standing beside it: scenery use-with runs once the walk there ends. */
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location) {
        p.location = Location(loc.x - 1, loc.y, loc.z)
        InteractionListeners.run(Item(item), getScenery(loc) ?: Scenery(scenery, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(12, false)
    }

    @Test
    fun the_furnace_eats_the_four_orbs_and_the_well_opens() {
        // Given a player past the portcullis holding the four orbs of light
        TestUtils.getMockPlayer("up-orbs").use { p ->
            stage(p, UndergroundPass.PAST_PORTCULLIS)
            UndergroundPass.ORBS.forEach { p.inventory.add(Item(it)) }
            // When each orb goes into the furnace, Then the orbs are gone and the well lets you down
            UndergroundPass.ORBS.forEach { useOn(p, it, SceneryObj.FURNACE_3294, Location(2454, 9683, 0)) }
            assertEquals(UndergroundPass.WELL_OPEN, UndergroundPass.stage(p))
            assertEquals(0, UndergroundPass.ORBS.sumOf { p.inventory.getAmount(it) })
        }
    }

    @Test
    fun three_badges_and_the_horn_in_the_second_well_open_the_great_doors() {
        // Given the paladins' badges and the unicorn's horn, When each is thrown into the well
        TestUtils.getMockPlayer("up-well").use { p ->
            stage(p, UndergroundPass.WELL_OPEN)
            val well = Location(2373, 9718, 0)
            UndergroundPass.BADGES.forEach { p.inventory.add(Item(it)); useOn(p, it, SceneryObj.WELL_32023, well) }
            assertEquals(UndergroundPass.WELL_OPEN, UndergroundPass.stage(p))  // not yet: the horn is missing
            p.inventory.add(Item(Items.UNICORN_HORN_1487))
            useOn(p, Items.UNICORN_HORN_1487, SceneryObj.WELL_32023, well)
            // Then the doors open
            assertEquals(UndergroundPass.DOORS_OPEN, UndergroundPass.stage(p))
        }
    }

    @Test
    fun the_doll_takes_its_four_elements_and_ends_iban_in_the_well() {
        // Given the doll, the shadow, the ashes and the dove, and Kalrag dying at your feet
        TestUtils.getMockPlayer("up-doll").use { p ->
            stage(p, UndergroundPass.HAVE_DOLL)
            p.inventory.add(Item(Items.DOLL_OF_IBAN_1492), Item(Items.IBANS_SHADOW_1500), Item(Items.IBANS_ASHES_1502), Item(Items.IBANS_DOVE_1496))
            for (element in intArrayOf(Items.IBANS_SHADOW_1500, Items.IBANS_ASHES_1502, Items.IBANS_DOVE_1496))
                InteractionListeners.run(Item(element), Item(Items.DOLL_OF_IBAN_1492), IntType.ITEM, p)
            assertEquals(3, UndergroundPass.elementsDone(p))
            KalragBehavior().onDeathFinished(NPC(NPCs.KALRAG_997), p)
            // Then the doll is complete, and in the temple's well it finishes Iban and leaves his staff
            assertTrue(getAttribute(p, UndergroundPass.ATTR_BLOOD, false))
            assertEquals(UndergroundPass.DOLL_COMPLETE, UndergroundPass.stage(p))
            useOn(p, Items.DOLL_OF_IBAN_1492, SceneryObj.WELL_3359, Location(2136, 4647, 1))
            TestUtils.advanceTicks(40)
            assertEquals(UndergroundPass.IBAN_DEAD, UndergroundPass.stage(p))
            assertEquals(0, p.inventory.getAmount(Items.DOLL_OF_IBAN_1492))
            assertEquals(1, p.inventory.getAmount(Items.IBANS_STAFF_1409))
        }
    }

    @Test
    fun koftik_waits_where_the_falling_temple_throws_the_player() {
        val spawns = org.json.simple.parser.JSONParser().parse(java.io.FileReader(java.io.File(core.ServerConstants.CONFIG_PATH, "npc_spawns.json"))) as org.json.simple.JSONArray
        val at = Regex("""\{(\d+),(\d+),(\d+)""").findAll(spawns.map { it as org.json.simple.JSONObject }.first { it["npc_id"] == "1209" }["loc_data"].toString())
            .map { Location(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt()) }.toList()
        val cavern = content.quest.undergroundpass.IbansLairListeners.EXIT_CAVERN
        assertTrue(at.any { it.z == cavern.z && it.withinDistance(cavern, 3) }, "Koftik stands at $at")
    }

    @Test
    fun king_lathas_pays_five_points_the_runes_and_the_config_says_complete() {
        TestUtils.getMockPlayer("up-done").use { p ->
            stage(p, UndergroundPass.IBAN_DEAD)
            val before = p.questRepository.points
            finishQuest(p, Quests.UNDERGROUND_PASS)
            assertTrue(isQuestComplete(p, Quests.UNDERGROUND_PASS))
            assertEquals(before + 5, p.questRepository.points)
            assertEquals(15, p.inventory.getAmount(Items.DEATH_RUNE_560))
            assertEquals(30, p.inventory.getAmount(Items.FIRE_RUNE_554))
            assertEquals(UndergroundPass.VARP_COMPLETE, getVarp(p, UndergroundPass.VARP))
        }
    }

    @Test
    fun both_well_room_doors_open_from_the_landing_west_of_them() {
        TestUtils.getMockPlayer("up-welldoors").use { p ->
            p.location = Location(2010, 4711, 1) // beside the Well of Voyage
            for (y in listOf(4711, 4712)) {
                val door = getScenery(2015, y, 1)!!
                val dest = InteractionListeners.getOverride(IntType.SCENERY.ordinal, door.id, "open")?.invoke(p, door)
                assertEquals(IbansLairListeners.WELL_ROOM_DOOR_INSIDE, dest, "door ${door.id}")
                val path = core.game.world.map.path.Pathfinder.find(p.location, dest!!)
                assertTrue(path.isSuccessful && !path.isMoveNear, "door ${door.id}: the landing is walked to")
            }
        }
    }

    /** Branches that stopped right above the label they lead to (a label is a stage of its own) now run on into it. */
    @org.junit.jupiter.api.Test
    fun the_talks_that_stopped_short_now_run_on() {
        TestUtils.getMockPlayer("undergroundp-runon").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.undergroundpass.NiloofDialogue() }, "first_no_room" to "first_thanks"))
        }
    }
}
