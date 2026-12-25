package tests

import TestUtils
import content.clue.ClueScrollPlugin
import content.clue.SearchClues
import core.api.*
import core.cache.def.impl.ItemDefinition
import core.game.event.NPCKillEvent
import core.game.interaction.Option
import core.game.node.entity.npc.NPC
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The search, dig and key clues (Treasure Trails remainder): each stands on this map and pays out as 2009's did. */
class SearchCluesTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            if (ClueScrollPlugin.getClueScrolls()[SearchClues.CLUES.first().id] !is SearchClues) SearchClues().newInstance(null)
        }
    }

    @Test fun everyClueIsItsOwnClueScrollItem() {
        val ids = SearchClues.CLUES.map { it.id }
        Assertions.assertEquals(ids.size, ids.toSet().size, "one clue a scroll")
        for (c in SearchClues.CLUES) {
            Assertions.assertTrue(ItemDefinition.forId(c.id).name.startsWith("Clue scroll"), "${c.id} is a clue scroll")
            Assertions.assertTrue(ClueScrollPlugin.getClueScrolls()[c.id] is SearchClues, "${c.id} (${c.text}) is registered as this clue, not another's")
            if (c.key != -1) Assertions.assertTrue(ItemDefinition.forId(c.key).name.startsWith("Key"))
        }
    }

    @Test fun everySearchClueHasItsObjectOnTheMap() {
        val missing = SearchClues.CLUES.filter { !it.dig && RegionManager.getObject(it.at) == null }.map { "${it.id} ${it.at}: ${it.text}" }
        Assertions.assertTrue(missing.isEmpty(), "no object to search at: $missing")
    }

    @Test fun searchingTheObjectWithTheScrollIsTheStep() {
        val c = SearchClues.CLUES.first { !it.dig && it.key == -1 }
        TestUtils.getMockPlayer("searchclue").use { p ->
            addItem(p, c.id)
            p.location = c.at
            val clue = ClueScrollPlugin.getClueScrolls()[c.id]!!
            Assertions.assertTrue(clue.interact(p, RegionManager.getObject(c.at)!!, Option("Search", 0)))
            Assertions.assertFalse(inInventory(p, c.id), "the scroll is used")
            Assertions.assertTrue(inInventory(p, c.level.casketId) || p.inventory.itemCount() > 0, "a casket or the next scroll")
        }
    }

    @Test fun aDigClueIsDugWithinATile() {
        val c = SearchClues.CLUES.first { it.dig }
        TestUtils.getMockPlayer("digclue").use { p ->
            addItem(p, c.id)
            (ClueScrollPlugin.getClueScrolls()[c.id] as SearchClues).dug(p)
            Assertions.assertFalse(inInventory(p, c.id))
        }
    }

    @Test fun aKeyClueIsLockedUntilItsCreatureDropsTheKey() {
        val c = SearchClues.CLUES.first { it.key != -1 }
        TestUtils.getMockPlayer("keyclue").use { p ->
            addItem(p, c.id)
            p.location = c.at
            val clue = ClueScrollPlugin.getClueScrolls()[c.id]!!
            val obj = RegionManager.getObject(c.at)!!
            clue.interact(p, obj, Option("Search", 0))
            Assertions.assertTrue(inInventory(p, c.id), "locked without the key")

            val npc = NPC(NPCs.forName(c.keyFrom!!), c.at)
            SearchClues.KeyDrops.process(p, NPCKillEvent(npc))
            val dropped = core.game.node.item.GroundItemManager.getItems().any { it.id == c.key && it.location == c.at }
            Assertions.assertTrue(dropped, "the ${c.keyFrom} drops the key")
            addItem(p, c.key)
            clue.interact(p, obj, Option("Search", 0))
            Assertions.assertFalse(inInventory(p, c.id), "the key opens it")
            Assertions.assertFalse(inInventory(p, c.key), "and is used up")
        }
    }

    @Test fun aChallengeQuestionComesAsAScrollToRead() {
        val c = content.clue.TextClues.CLUES.first { it.question != null }
        TestUtils.getMockPlayer("challengescroll").use { p ->
            addItem(p, c.id)
            content.clue.TextClues(c).interact(p, NPC(c.npcs[0], p.location), Option("Talk-to", 0))
            val scroll = content.clue.TextClues.challengeScroll(c)
            Assertions.assertTrue(inInventory(p, scroll), "the person hands over a challenge scroll")
            Assertions.assertTrue(inInventory(p, c.id), "the clue stays until the answer")
            Assertions.assertTrue(content.clue.TextClues.readChallenge(p, scroll))
        }
    }

    @Test fun aHardCluesPersonGivesAPuzzleBoxAndTakesItBackSolved() {
        val c = content.clue.TextClues.CLUES.first { it.level == content.clue.ClueLevel.HARD && it.question == null }
        TestUtils.getMockPlayer("puzzlebox").use { p ->
            addItem(p, c.id)
            val clue = content.clue.TextClues(c)
            clue.interact(p, NPC(c.npcs[0], p.location), Option("Talk-to", 0))
            val box = content.clue.PuzzleBox.held(p)
            Assertions.assertNotNull(box, "the person hands over a puzzle box")
            Assertions.assertFalse(content.clue.PuzzleBox.solved(p, box!!), "scrambled")
            clue.interact(p, NPC(c.npcs[0], p.location), Option("Talk-to", 0))
            Assertions.assertTrue(inInventory(p, c.id), "an unsolved box is not the step")

            content.clue.PuzzleBox.open(p, box)
            Assertions.assertTrue(content.clue.PuzzleBox.isOpen(p))
            for (slot in content.clue.PuzzleBox.solution(p)) content.clue.PuzzleBox.click(p, slot)
            Assertions.assertTrue(content.clue.PuzzleBox.solved(p, box), "the co-pilot's clicks solve it")
            clue.interact(p, NPC(c.npcs[0], p.location), Option("Talk-to", 0))
            Assertions.assertFalse(inInventory(p, box), "the box goes back")
            Assertions.assertFalse(inInventory(p, c.id), "and the step is done")
        }
    }

    private object NPCs {
        fun forName(name: String): Int = core.cache.def.impl.NPCDefinition.getDefinitions().values.first { it.name.equals(name, true) }.id
    }
}
