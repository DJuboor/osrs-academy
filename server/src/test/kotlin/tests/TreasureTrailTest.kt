package tests

import TestUtils
import content.clue.*
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.RegionManager
import org.json.simple.JSONObject
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.File

/** Treasure Trails by OSRS's rules: a trail for each level at once, its length, one casket at its end, and the scrolls' names. */
class TreasureTrailTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            val clues = ClueScrollPlugin.getClueScrolls().values
            if (clues.none { it is EmoteCluePlugin }) EmoteCluePlugin().newInstance(null)
            if (clues.none { it is MapCluePlugin }) MapCluePlugin().newInstance(null)
            if (clues.none { it is CoordinateCluePlugin }) CoordinateCluePlugin().newInstance(null)
            if (clues.none { it is TextClues }) TextClues().newInstance(null)
            if (clues.none { it is SearchClues }) SearchClues().newInstance(null)
        }
        private val LENGTHS = mapOf(ClueLevel.EASY to 2..4, ClueLevel.MEDIUM to 3..5, ClueLevel.HARD to 4..6)
        private val CLUES get() = ClueScrollPlugin.getClueScrolls().values

        private fun trails(p: Player) = TreasureTrailManager(p).also { p.setAttribute("tt-manager", it) }
        private fun carried(p: Player) = p.inventory.toArray().filterNotNull().single()

        /** Solves a trail to its casket from [first]: the steps it took. */
        private fun walk(p: Player, first: ClueScrollPlugin): Int {
            addItem(p, first.clueId)
            var steps = 0
            while (true) {
                val clue = ClueScrollPlugin.getClueScrolls()[carried(p).id] ?: return steps
                assertEquals(first.level, clue.level, "a trail stays on its level")
                val given = clue.reward(p)
                assertNotEquals(clue.clueId, given.id, "the next clue is another one")
                steps++
            }
        }
    }

    @Test fun aTrailIsAsLongAsOSRSsAndEndsInItsOneCasket() {
        for ((level, lengths) in LENGTHS) TestUtils.getMockPlayer("trail-$level").use { p ->
            trails(p)
            val seen = HashSet<Int>()
            repeat(200) {
                seen += walk(p, CLUES.first { it.level == level })
                assertEquals(level.casket.id, carried(p).id, "$level ends in its reward casket")
                p.inventory.clear()
            }
            assertEquals(lengths.toSet(), seen, "$level trail lengths")
        }
    }

    @Test fun aTrailOfEachLevelRunsAtOnceAndGoesOnAfterALogin() {
        TestUtils.getMockPlayer("trail-relog").use { p ->
            val before = trails(p)
            for (level in LENGTHS.keys) {
                val clue = CLUES.first { it.level == level }
                assertFalse(before.hasClue(level))
                addItem(p, clue.clueId)
                clue.reward(p)
                assertTrue(before.hasClue(level), "the next $level clue is held")
            }
            val save = JSONObject()
            before.savePlayer(p, save)
            val after = trails(p)
            after.parsePlayer(p, org.json.simple.parser.JSONParser().parse(save.toJSONString()) as JSONObject)
            for (level in LENGTHS.keys) {
                val (a, b) = before.getTrail(level) to after.getTrail(level)
                assertEquals(listOf(a.clueId, a.stage, a.length), listOf(b.clueId, b.stage, b.length), "$level trail")
                assertEquals(1, b.stage)
                assertTrue(b.length in LENGTHS[level]!!)
                assertNull(after.openStepCasket(level), "a casket is a reward")
            }
        }
    }

    @Test fun aSaveFromBeforeKeepsItsPlaceAndItsStepCasket() {
        val medium = CLUES.first { it.level == ClueLevel.MEDIUM }
        TestUtils.getMockPlayer("trail-old").use { p ->
            val tt = trails(p)
            tt.parsePlayer(p, org.json.simple.parser.JSONParser().parse(
                """{"treasureTrails":{"completedClues":["3","2","1"],"trail":{"clueId":"${medium.clueId}","length":"4","stage":"2"}}}""") as JSONObject)
            assertEquals(2, tt.getTrail(ClueLevel.MEDIUM).stage)
            assertEquals(4, tt.getTrail(ClueLevel.MEDIUM).length)
            assertEquals(3, tt.getCompletedClues(ClueLevel.EASY))
            addItem(p, ClueLevel.MEDIUM.casket.id)
            assertTrue(tt.hasClue(ClueLevel.MEDIUM), "a casket between two steps holds a clue")
            ClueLevel.open(p, p.inventory.get(0))
            assertEquals(ClueLevel.MEDIUM, ClueScrollPlugin.getClueScrolls()[carried(p).id]?.level, "the next clue")
            assertEquals(2, tt.getTrail(ClueLevel.MEDIUM).stage)
            assertNull(tt.openStepCasket(ClueLevel.MEDIUM), "once")
        }
        TestUtils.getMockPlayer("trail-done").use { p ->
            val tt = trails(p)
            tt.parsePlayer(p, org.json.simple.parser.JSONParser().parse(
                """{"treasureTrails":{"completedClues":["0","0","0"],"trail":{"clueId":"${medium.clueId}","length":"4","stage":"4"}}}""") as JSONObject)
            assertNull(tt.openStepCasket(ClueLevel.MEDIUM), "the trail was over: its casket is the reward")
        }
    }

    @Test fun aScrollBoxIsOpenedForOneClueOfALevelAtATimeAndThePlayerHasRoomForTwo() = TestUtils.getMockPlayer("scroll-box").use { p ->
        val tt = trails(p)
        for (level in LENGTHS.keys) {
            val box = ScrollBoxes.box(level)
            assertEquals(2, ScrollBoxes.room(p, level))
            addItem(p, box.id, 2)
            assertEquals(1, p.inventory.toArray().count { it?.id == box.id }, "$level boxes stack")
            assertEquals(0, ScrollBoxes.room(p, level))
            assertFalse(ScrollBoxPlugin().createDrop(box, p, null, null))
            ScrollBoxes.open(p, p.inventory.getItem(box))
            assertEquals(1, p.inventory.getAmount(box.id))
            assertTrue(tt.hasClue(level))
            assertEquals(0, ScrollBoxes.room(p, level), "the scroll counts")
            ScrollBoxes.open(p, p.inventory.getItem(box))
            assertEquals(1, p.inventory.getAmount(box.id), "no second $level clue")
        }
        assertEquals(3, tt.heldSlots().size)
        repeat(100) { tt.incrementClues(ClueLevel.EASY) }
        assertEquals(1, ScrollBoxes.room(p, ClueLevel.EASY), "one more at 100 caskets")
        assertEquals(listOf(2, 3, 4), listOf(49, 50, 150).map { ScrollBoxes.cap(ClueLevel.HARD, it) })
    }

    @Test fun clueScrollsPastALevelsOneBecomeBoxesAndNoneIsLost() = TestUtils.getMockPlayer("scroll-extras").use { p ->
        val tt = trails(p)
        val easy = CLUES.filter { it.level == ClueLevel.EASY }.map { it.clueId }
        val hard = CLUES.first { it.level == ClueLevel.HARD }.clueId
        tt.step(ClueScrollPlugin.getClueScrolls()[easy[0]])
        val on = tt.getTrail(ClueLevel.EASY).clueId
        val others = easy.filter { it != on }
        for (id in others.take(3) + on) p.bank.add(Item(id))
        addItem(p, others[3])
        p.bank.add(Item(hard, 3))
        ScrollBoxes.boxExtras(p)
        assertEquals(listOf(on), easy.filter { p.bank.getAmount(it) + p.inventory.getAmount(it) > 0 }, "the trail's own stays")
        assertEquals(4, p.bank.getAmount(ScrollBoxes.box(ClueLevel.EASY)))
        assertEquals(1, p.bank.getAmount(hard))
        assertEquals(2, p.bank.getAmount(ScrollBoxes.box(ClueLevel.HARD)))
        ScrollBoxes.boxExtras(p)
        assertEquals(4, p.bank.getAmount(ScrollBoxes.box(ClueLevel.EASY)), "once")
    }

    /** tools/cache names the scrolls and gives them Check steps by its own lists; item_configs gives the server's names. */
    @Test fun everyClueIsNamedForItsLevel() {
        val edits = File("tools/cache/src/Edits.kt").readText()
        val names = (org.json.simple.parser.JSONParser().parse(File("data/configs/item_configs.json").readText()) as List<*>)
            .associate { (it as JSONObject)["id"].toString().toInt() to it["name"] }
        for (level in LENGTHS.keys) {
            val ids = CLUES.filter { it.level == level }.map { it.clueId }.toSet()
            val listed = Regex("""val ${level.name}_CLUES = listOf\(([\d,\s]+)\)""").find(edits)!!.groupValues[1].split(',').map { it.trim().toInt() }
            assertEquals(ids, listed.toSet(), "$level clues in tools/cache")
            assertEquals(ids.size, listed.size)
            val name = level.name.lowercase()
            for (id in ids) assertEquals("Clue scroll ($name)", names[id], "$id")
            assertEquals("Reward casket ($name)", names[level.casket.id])
        }
        for (c in TextClues.CLUES) if (c.question != null) {
            val id = TextClues.challengeScroll(c)
            assertEquals("Challenge scroll (${c.level.name.lowercase()})", names[id], "${c.id} asks on $id")
        }
        for (c in SearchClues.CLUES) if (c.key != -1) assertEquals("Key (medium)", names[c.key])
    }

    @Test fun everyDigClueCanBeStoodOn() {
        val blocked = SearchClues.CLUES.filter { c -> c.dig && (-1..1).all { dx -> (-1..1).all { dy -> !RegionManager.isTeleportPermitted(c.at.transform(dx, dy, 0)) } } }
        assertEquals(emptyList<String>(), blocked.map { "${it.id} ${it.at}: ${it.text}" })
    }
}
