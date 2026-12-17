package content

import TestUtils
import content.data.Quests
import content.quest.darknessofhallowvale.*
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion as Q
import core.api.getAttribute
import core.api.getVarbit
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.io.FileReader

/** Darkness of Hallowvale: the stage changes its objects and items make, in the quest's order, and the route's tiles. */
class DarknessOfHallowvaleTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(DarknessOfHallowvale())
            HallowvaleListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DARKNESS_OF_HALLOWVALE), stage)
    /** The use runs once the player has walked up, so the player stands on a tile that reaches it (north unless given). */
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location, from: Location = loc.transform(0, 1, 0)) {
        p.location = from
        InteractionListeners.run(Item(item), Scenery(scenery, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(12, false)
    }

    @Test
    fun the_quest_starts_at_config_ten() {
        TestUtils.getMockPlayer("hallow-start").use { p ->
            // Veliaf asks for In Aid of the Myreque and the quest's levels
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.IN_AID_OF_THE_MYREQUE), 100)
            for ((skill, level) in REQUIRED_SKILLS) p.skills.setStaticLevel(skill, level)
            startQuest(p, Quests.DARKNESS_OF_HALLOWVALE)
            assertEquals(Q.STARTED, Q.stage(p))
            assertEquals(10, getVarbit(p, Q.VARBIT))
        }
    }

    @Test
    fun planks_and_nails_mend_the_boat_then_the_chute() {
        TestUtils.getMockPlayer("hallow-boat").use { p ->
            stage(p, Q.STARTED)
            p.inventory.add(Item(Q.HAMMER), Item(Q.PLANK, 2), Item(1539, 8))
            // the chute first does nothing: the boat is mended before it
            useOn(p, Q.PLANK, 12947, Location(3523, 3175, 0))
            assertEquals(Q.STARTED, Q.stage(p))
            useOn(p, Q.PLANK, 12944, Location(3523, 3177, 0), Location(3523, 3176, 0))
            assertEquals(Q.BOAT_FIXED, Q.stage(p))
            assertEquals(1, getVarbit(p, Q.VB_BOAT))
            useOn(p, Q.PLANK, 12947, Location(3523, 3175, 0))
            assertEquals(Q.CHUTE_FIXED, Q.stage(p))
            assertEquals(0, p.inventory.getAmount(Q.PLANK))
            assertEquals(0, p.inventory.getAmount(1539))
        }
    }

    @Test
    fun a_knife_unhooks_the_hideout_latch() {
        TestUtils.getMockPlayer("hallow-latch").use { p ->
            stage(p, Q.FOLLOW_SYMBOLS)
            p.inventory.add(Item(Q.KNIFE))
            useOn(p, Q.KNIFE, 17980, Location(3640, 3253, 0))
            assertTrue(getAttribute(p, Q.ATTR_LATCH, false))
        }
    }

    @Test
    fun the_sketches_go_north_first() {
        TestUtils.getMockPlayer("hallow-sketch").use { p ->
            stage(p, Q.SKETCHING)
            p.inventory.add(Item(Q.CHARCOAL), Item(Q.PAPYRUS, 3))
            p.location = HallowvaleCourse.WEST_MARKER
            InteractionListeners.run(Item(Q.CHARCOAL), Item(Q.PAPYRUS), IntType.ITEM, p)
            TestUtils.advanceTicks(5, false)
            assertEquals(Q.SKETCHING, Q.stage(p))
            assertEquals(0, p.inventory.getAmount(Q.SKETCH_2))
            p.location = HallowvaleCourse.NORTH_MARKER
            InteractionListeners.run(Item(Q.CHARCOAL), Item(Q.PAPYRUS), IntType.ITEM, p)
            TestUtils.advanceTicks(5, false)
            assertEquals(Q.NORTH_SKETCHED, Q.stage(p))
            assertEquals(1, p.inventory.getAmount(Q.SKETCH_1))
            assertEquals(2, p.inventory.getAmount(Q.PAPYRUS))
        }
    }

    @Test
    fun the_ornate_key_in_the_statue_opens_the_laboratory() {
        TestUtils.getMockPlayer("hallow-statue").use { p ->
            stage(p, Q.MESSAGE_SHOWN)
            p.inventory.add(Item(Q.LARGE_ORNATE_KEY))
            useOn(p, Q.LARGE_ORNATE_KEY, 18127, Location(3641, 3304, 0))
            assertEquals(Q.STATUE_KEYED, Q.stage(p))
            assertEquals(0, p.inventory.getAmount(Q.LARGE_ORNATE_KEY))
            assertEquals(1, getVarbit(p, Q.VB_STATUE))
        }
    }

    @Test
    fun the_book_lies_where_only_telekinetic_grab_reaches() {
        assertTrue(HallowvaleListeners.isBookTile(Location(HallowvaleListeners.BOOK_TILE_X, HallowvaleListeners.BOOK_TILE_Y, 0)))
        assertFalse(HallowvaleListeners.isBookTile(Location(3628, 9690, 0)))
    }

    @Test
    fun the_message_from_the_fireplace_fills_whole_book_lines() {
        val lines = HallowvaleBooks.wrap(listOf("To the hopeful reader:", "-Mauritys Guile"))
        assertEquals(listOf("To the hopeful reader:", "", "-Mauritys Guile"), lines)
        assertTrue(HallowvaleBooks.FIREPLACE_MESSAGE.isNotEmpty())
    }

    /** Every crossing of the sickle route lands where the RuneLite transport row for the same click does. */
    @Test
    fun the_route_agrees_with_the_transport_table() {
        val root = JSONParser().parse(FileReader(File("data/academy/transports.json"))) as JSONObject
        val rows = HashSet<String>()
        for ((_, group) in root["transports"] as JSONObject) for (r in group as JSONArray) {
            val row = r as JSONArray
            val a = row[0] as JSONArray; val b = row[1] as JSONArray
            rows.add("${a[0]},${a[1]},${a[2]}>${b[0]},${b[1]},${b[2]}")
        }
        for (c in HallowvaleCourse.CROSSINGS) {
            val key = "${c.from.x},${c.from.y},${c.from.z}>${c.to.x},${c.to.y},${c.to.z}"
            assertTrue(key in rows, "${c.name} (${c.id} ${c.option}) $key has no transport row")
        }
    }
}
