package content

import TestUtils
import content.data.Quests
import content.quest.missingmymummy.*
import content.quest.missingmymummy.MissingMyMummy.Companion as Q
import content.quest.missingmymummy.MummyTomb.Colour
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/**
 * Missing My Mummy: the locs the code names stand at their tiles in the cache, the floor puzzle's colours and its
 * always-crossable floor are the 2009 wiki's, and the quest plays from the scroll to the end, restoring all 25 parts.
 */
class MissingMyMummyTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(MissingMyMummy())
            MummyListeners().defineListeners()
            MummyListeners().startup()
        }
    }

    private fun stage(p: Player, s: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.MISSING_MY_MUMMY), s)
    private fun at(x: Int, y: Int) = Location.create(x, y, 0)

    @Test
    fun every_loc_the_code_names_stands_at_its_tile() {
        val fixed = listOf(
            MummyIds.PYRAMID_DOOR to MummyIds.PYRAMID_DOOR_AT, MummyIds.STAIRS_UP to MummyIds.STAIRS_OUT_AT,
            MummyIds.STAIRS_DOWN to MummyIds.STAIRS_DOWN_AT, MummyIds.IMPOSING_DOOR to MummyIds.IMPOSING_DOOR_AT,
            MummyIds.SKELETONS[0] to MummyIds.SKELETON_AT[0], MummyIds.SKELETONS[1] to MummyIds.SKELETON_AT[1],
            MummyIds.SKELETONS[3] to MummyIds.SKELETON_AT[3], MummyIds.SKELETONS[5] to MummyIds.SKELETON_AT[5],
            MummyIds.SKELETONS[10] to MummyIds.SKELETON_AT[10],
            MummyIds.ODD_MARKINGS[0] to at(1524, 4979), MummyIds.ODD_MARKINGS[2] to at(1478, 4979),
            // the tomb level as 575 places it, before any copy is dressed
            MummyIds.STAIRS_UP to MummyTomb.STAIRS_UP_AT, MummyIds.HOLE_TOMB to MummyTomb.HOLE_AT,
            MummyIds.HOLE_PIT_A to at(1547, 4830), MummyIds.HOLE_PIT_B to at(1548, 4826),
            MummyIds.SARCOPHAGUS_FULL to MummyTomb.SARCOPHAGUS_AT, MummyIds.SHELVES_EMPTY to MummyTomb.SHELVES_AT,
            MummyIds.BROKEN_CHAIR to MummyTomb.CHAIR_AT, MummyIds.BROKEN_TABLE to MummyTomb.TABLE_AT,
            MummyIds.BROKEN_JUG to MummyTomb.JUG_AT, MummyIds.BROKEN_POT to MummyTomb.POT_AT,
            MummyIds.STATUE_BASE to MummyTomb.STATUE_BASE_AT, MummyIds.TUMEKENS_PYRAMID to at(1496, 4809),
            MummyIds.TUMEKENS_IMAGE to MummyTomb.IMAGE_AT,
        ) + MummyTomb.STATUES_AT.map { (id, loc) -> id to loc } + MummyTomb.SCONCES.map { MummyIds.SCONCE to it }
        val wrong = fixed.filter { (id, loc) -> RegionManager.getObject(loc.x, loc.y, loc.z, id) == null }.map { (id, loc) -> "$id at $loc: ${RegionManager.getObject(loc)?.id}" }
        assertTrue(wrong.isEmpty(), "$wrong")
        val tiles = (0 until 12).flatMap { x -> (0 until 12).map { y -> RegionManager.getObject(at(1486 + x, 4825 + y))?.id } }
        assertTrue(tiles.all { it in MummyIds.TILE_BLUE..MummyIds.TILE_BLUE + 3 }, "$tiles")
    }

    @Test
    fun the_floor_colours_raise_and_trap_as_the_wiki_tables_them() {
        assertEquals(listOf(Colour.RED, Colour.GREEN, Colour.YELLOW, Colour.BLUE), listOf(Colour.BLUE, Colour.RED, Colour.GREEN, Colour.YELLOW).map { it.raises })
        val traps = Colour.values().flatMap { a -> Colour.values().filter { a.trap(it) }.map { a to it } }.toSet()
        assertEquals(setOf(Colour.GREEN to Colour.RED, Colour.RED to Colour.BLUE, Colour.BLUE to Colour.YELLOW, Colour.YELLOW to Colour.GREEN), traps)
    }

    @Test
    fun every_floor_laid_can_be_crossed_on_one_safe_pair() {
        val pairs = listOf(setOf(Colour.BLUE, Colour.GREEN), setOf(Colour.RED, Colour.YELLOW))
        for (seed in 0L until 300L) {
            val grid = MummyTomb.newGrid(java.util.Random(seed))
            val crossable = pairs.any { pair ->
                // neither colour of a pair raises the other or traps the step between them
                assertTrue(pair.none { a -> pair.any { b -> a.raises == b || a.trap(b) } })
                val seen = HashSet<Pair<Int, Int>>()
                val queue = ArrayDeque((0 until 12).filter { grid[it][11] in pair }.map { it to 11 })
                seen += queue
                var reached = false
                while (queue.isNotEmpty()) {
                    val (x, y) = queue.removeFirst()
                    if (y == 0) { reached = true; break }
                    for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                        val n = x + dx to y + dy
                        if (n.first !in 0..11 || n.second !in 0..11 || n in seen || grid[n.first][n.second] !in pair) continue
                        seen += n; queue += n
                    }
                }
                reached
            }
            assertTrue(crossable, "seed $seed")
        }
    }

    @Test
    fun the_quest_plays_from_the_upper_level_to_the_end() {
        TestUtils.getMockPlayer("mummy-play").use { p ->
            for (s in listOf(Skills.CONSTRUCTION, Skills.COOKING, Skills.CRAFTING, Skills.MAGIC, Skills.PRAYER)) p.skills.setStaticLevel(s, 99)
            p.skills.prayerPoints = 99.0

            // the skeleton in the north-east alcove rises and leaves the hand
            stage(p, Q.STARTED)
            p.location = MummyIds.UPPER_ARRIVE
            val looter = MummyCombat.rummage(p, MummyIds.SKELETONS[5])
            assertEquals(MummyIds.SKELETON_LOOTERS[5], looter?.id)
            assertNotNull(looter)
            MummyCombat.looterFell(p, looter!!)
            assertNotNull(GroundItemManager.get(MummyIds.MUMMY_HAND, looter.location, p))
            looter.clear()

            // the stairs: barred by the guard, then by the voice, then open once Leela has read the scroll
            MummyListeners.downStairs(p)
            assertNull(MummyTomb.current(p))
            core.api.setAttribute(p, MissingMyMummy.ATTR_GOLEM, true)
            MummyListeners.downStairs(p)
            assertNull(MummyTomb.current(p))
            stage(p, Q.READ_SCROLL)
            MummyListeners.downStairs(p); TestUtils.advanceTicks(2, false)
            val run = MummyTomb.current(p)
            assertNotNull(run)
            assertTrue(p.location.regionId != MummyTomb.SQUARE, "the player is in their own copy")
            assertEquals(MummyIds.SARCOPHAGUS_EMPTY, RegionManager.getObject(run!!.local(MummyTomb.SARCOPHAGUS_AT))?.id)

            // body: the mummy whole and the four jars
            p.inventory.add(Item(MummyIds.SENLITENS_MUMMY))
            MummyIds.CANOPIC_JARS.forEach { p.inventory.add(Item(it)) }
            MummyTomb.fillSarcophagus(p, MummyIds.SENLITENS_MUMMY)
            repeat(4) { MummyTomb.placeJar(p) }
            assertEquals(MummyIds.SARCOPHAGUS_FULL, RegionManager.getObject(run.local(MummyTomb.SARCOPHAGUS_AT))?.id)
            assertEquals(MummyIds.SHELVES_FULL, RegionManager.getObject(run.local(MummyTomb.SHELVES_AT))?.id)
            assertEquals(24, Q.percent(p))

            // body double: furniture, wine, grain
            p.inventory.add(Item(Items.HAMMER_2347), Item(Items.SAW_8794), Item(MummyIds.SPICED_WINE_ITEM), Item(MummyIds.POT_OF_GRAIN_ITEM))
            MummyTomb.repairFurniture(p); MummyTomb.replaceWine(p); MummyTomb.replaceGrain(p)
            assertEquals(MummyIds.REGAL_CHAIR, RegionManager.getObject(run.local(MummyTomb.CHAIR_AT))?.id)

            // spirit: the five broken statues
            MummyIds.BROKEN_STATUES.keys.forEach { MummyTomb.prayAtBroken(p, it) }
            assertEquals(5, Q.count(p, Q.STATUE, 5))

            // the statue needs the queen's likeness first: the shadows
            p.inventory.add(Item(Items.KNIFE_946), Item(Items.WILLOW_LOGS_1519))
            MummyTomb.statue(p)
            assertEquals(0, Q.count(p, Q.USHABTI, 3))
            MummyIds.SHADOWS.forEach { MummyTomb.shadowFell(p, NPC(it)) }
            assertEquals(MummyIds.TUMEKENS_IMAGE_FLAMING, RegionManager.getObject(run.local(MummyTomb.IMAGE_AT))?.id)
            assertNotNull(run.queen)
            assertEquals(MummyIds.PHARAOH_QUEEN, run.queen!!.id)
            repeat(3) { MummyTomb.statue(p) }
            assertEquals(MummyIds.USHABTI, RegionManager.getObject(run.local(MummyTomb.STATUE_BASE_AT))?.id)
            assertEquals(Q.RESTORED, Q.stage(p))

            // name and personality, handed to her
            for ((part, item) in listOf(Q.NAME_COPY to MummyIds.COPIED_PAPYRUS, Q.NAME to MummyIds.NAME_PAPYRUS, Q.PERSONALITY to MummyIds.SCROLL_OF_PRAISE)) {
                p.inventory.add(Item(item)); p.inventory.remove(Item(item)); Q.restore(p, part, "name")
            }
            assertTrue(Q.fullyRestored(p))
            assertEquals(100, Q.percent(p))

            MummyTomb.upStairs(p); TestUtils.advanceTicks(2, false)
            assertNull(MummyTomb.current(p))
            assertEquals(MummyIds.BELOW_STAIRS_DOWN, p.location)

            val coins = p.inventory.getAmount(Items.COINS_995)
            p.questRepository.getQuest(Quests.MISSING_MY_MUMMY).finish(p)
            assertEquals(100, Q.stage(p))
            assertEquals(coins + 5000, p.inventory.getAmount(Items.COINS_995))
        }
    }
}
