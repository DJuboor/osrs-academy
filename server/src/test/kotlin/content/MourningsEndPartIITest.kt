package content

import TestUtils
import content.data.Quests
import content.quest.mourningsendpartii.LightTemple
import content.quest.mourningsendpartii.LightTempleListeners
import content.quest.mourningsendpartii.MourningsEndPartII
import core.api.finishQuest
import core.api.getVarbit
import core.api.inInventory
import core.api.isQuestComplete
import core.api.setVarbit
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

/** Mourning's End Part II: the light engine's six settings, each player's own light, the stages and the rewards. */
class MourningsEndPartIITest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(MourningsEndPartII())
            LightTempleListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.MOURNINGS_END_PART_II), stage)

    private fun apply(solution: String, vararg extra: Pair<String, Int>): LightTemple.Light {
        val c = IntArray(LightTemple.PILLARS.size) { LightTemple.PILLARS[it].fixed }
        for (w in LightTemple.SOLUTIONS[solution]!!) c[LightTemple.BY_NAME[w.pillar]!!.index] = w.content
        for ((pillar, content) in extra) c[LightTemple.BY_NAME[pillar]!!.index] = content
        return LightTemple.trace(c)
    }

    private fun open(light: LightTemple.Light) = LightTemple.DOORS.filterIndexed { i, _ -> light.open(i) }.map { it.obj }.toSet()

    @Test
    fun eachSettingOpensItsDoor() {
        assertEquals(emptySet<Int>(), open(LightTemple.trace(IntArray(LightTemple.PILLARS.size) { LightTemple.PILLARS[it].fixed })), "nothing is open in an untouched temple")
        assertEquals(setOf(9785), open(apply("blue-door")))
        assertEquals(setOf(9782, 9783), open(apply("magenta-door")))
        assertEquals(setOf(9777), open(apply("yellow-door")))
        assertEquals(setOf(9776), open(apply("yellow-door", "1_1" to LightTemple.MIRROR + LightTemple.S)))
        assertEquals(setOf(9779), open(apply("cyan-door")))
        assertEquals(setOf(9780, 9781), open(apply("magenta-yellow-doors")))
        assertEquals(setOf(9787), open(apply("black-door")), "the red beam holds the cyan door until the last mirror is turned")
        val last = apply("black-door", "1_B" to LightTemple.MIRROR + LightTemple.W)
        assertEquals(setOf(9788), open(last))
        assertEquals(LightTemple.WHITE, last.final)
    }

    @Test
    fun theLightIsEachPlayersOwn() {
        TestUtils.getMockPlayer("mep2-a").use { a ->
            TestUtils.getMockPlayer("mep2-b").use { b ->
                LightTemple.set(a, LightTemple.BY_NAME["2_9"]!!, LightTemple.MIRROR + LightTemple.N)
                assertEquals(7, getVarbit(a, 1203), "a's white beam runs north from the source pillar")
                assertEquals(0, getVarbit(b, 1203), "b sees none of it")
                assertEquals(LightTemple.EMPTY, LightTemple.get(b, LightTemple.BY_NAME["2_9"]!!))
                assertEquals(listOf(LightTemple.HAND_MIRROR), LightTemple.reset(a))
                assertEquals(0, getVarbit(a, 1203))
            }
        }
    }

    @Test
    fun aPlayerGivenTheQuestCanLeaveTheDeathAltar() {
        TestUtils.getMockPlayer("mep2-given").use { p ->
            fun door(obj: Int) = LightTemple.DOORS.first { it.obj == obj }
            LightTemple.solve(p)
            assertTrue(LightTemple.doorOpen(p, door(9788)), "the black door, from the altar")
            LightTemple.set(p, LightTemple.BY_NAME["1_B"]!!, LightTemple.MIRROR + LightTemple.E)
            assertTrue(LightTemple.doorOpen(p, door(9787)), "the last mirror turned back opens the way on")
            LightTemple.solve(p)
            assertTrue(LightTemple.doorOpen(p, door(9787)), "a temple the player set stays as they set it")
        }
    }

    @Test
    fun theSolverNamesTheNextPillar() {
        TestUtils.getMockPlayer("mep2-solve").use { p ->
            assertEquals("2_9", LightTemple.nextMove(p, "blue-door")!!["pillar"])
            for (w in LightTemple.SOLUTIONS["blue-door"]!!) LightTemple.set(p, LightTemple.BY_NAME[w.pillar]!!, w.content)
            assertEquals(null, LightTemple.nextMove(p, "blue-door"))
            assertTrue(LightTemple.doorOpen(p, LightTemple.DOORS.first { it.obj == 9785 }))
        }
    }

    @Test
    fun collectorChestsCrystalAndRewards() {
        TestUtils.getMockPlayer("mep2-run").use { p ->
            stage(p, MourningsEndPartII.TEMPLE)
            assertEquals(mapOf(LightTemple.HAND_MIRROR to 4, 6641 to 1), LightTempleListeners.owed(p))
            setVarbit(p, MourningsEndPartII.VB_CHESTS[0], 1, true)
            assertEquals(6, LightTempleListeners.owed(p)[LightTemple.HAND_MIRROR])
            assertEquals(1, LightTempleListeners.owed(p)[6643])

            // the charged crystal among the black shards restores the safeguards
            p.inventory.add(Item(MourningsEndPartII.CHARGED_CRYSTAL))
            p.location = Location.create(1907, 4639, 2)
            InteractionListeners.run(Item(MourningsEndPartII.CHARGED_CRYSTAL), Scenery(9750, Location.create(1908, 4638, 2)), IntType.SCENERY, p)
            TestUtils.advanceTicks(3, false) // the use-with runs once the player has reached the shards
            assertEquals(MourningsEndPartII.SEALED, MourningsEndPartII.stage(p))
            assertEquals(1, getVarbit(p, MourningsEndPartII.VB_CRYSTAL))
            assertFalse(inInventory(p, MourningsEndPartII.CHARGED_CRYSTAL))

            val before = p.skills.getExperience(Skills.AGILITY)
            finishQuest(p, Quests.MOURNINGS_END_PART_II)
            assertTrue(isQuestComplete(p, Quests.MOURNINGS_END_PART_II))
            assertTrue(p.skills.getExperience(Skills.AGILITY) > before)
            assertTrue(inInventory(p, MourningsEndPartII.TRINKET))
            assertTrue(inInventory(p, MourningsEndPartII.DEATH_TALISMAN))
        }
    }
}
