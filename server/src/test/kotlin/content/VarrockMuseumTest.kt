package content

import MockSession
import TestUtils
import content.area.alkharid.RogueTrader
import content.area.alkharid.Runedoku
import content.area.varrock.*
import core.api.getVarbit
import core.api.setVarbit
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The museum's kudos and quiz data, the clerk's lessons, the stories' kudos, and Rogue Trader's runes puzzle. */
class VarrockMuseumTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test fun everyDisplayHasAPoolWithOneRightAnswerEach() {
        assertEquals(14, MuseumData.QUIZ.size)
        for (d in MuseumData.QUIZ) {
            assertTrue(d.questions.size >= 3, d.key)
            d.questions.forEach { assertTrue(it.correct in it.answers.indices, "${d.key}: ${it.text}") }
        }
        assertEquals(14, MuseumData.QUIZ.map { it.plaque }.toSet().size)
    }

    /** The quiz kept its flags in varbits this cache lacks, all one bit of varp 0, so a right answer
     *  wiped "agreed" and no display could count past one. Every display answered three times right pays its 2 kudos. */
    @Test fun theQuizCountsEveryDisplayToTheEnd() {
        TestUtils.getMockPlayer("vm-quiz").use { p ->
            NaturalHistory.agree(p)
            for (d in MuseumData.QUIZ) repeat(3) {
                NaturalHistory.study(p, d.plaque)
                val q = d.questions[core.api.getAttribute(p, "vm:quiz:question", 0)]
                NaturalHistory.answer(p, 29 + q.correct)
            }
            MuseumData.QUIZ.forEach { assertTrue(NaturalHistory.done(p, it), it.key) }
            assertEquals(28, Kudos.total(p))
            assertTrue(NaturalHistory.allDone(p))
        }
    }

    /** The plaque's screen has no pictures of its own: each display's case is sent to it (IF_SETMODEL, 130, the model last). */
    @Test fun aPlaqueIsSentThePictureOfItsDisplay() {
        TestUtils.getMockPlayer("vm-plaque").use { p ->
            NaturalHistory.agree(p)
            val got = (p.session as MockSession).receivedPackets
            fun pictures(key: String): List<Int> {
                NaturalHistory.study(p, MuseumData.QUIZ.first { it.key == key }.plaque)
                core.net.packet.PacketWriteQueue.flush(); got.clear()
                NaturalHistory.draw(p); core.net.packet.PacketWriteQueue.flush()
                return got.filter { it.opcode == 130 }.map { java.nio.ByteBuffer.wrap(it.payload).getInt(it.payload.size - 4) }
            }
            assertEquals(listOf(25564), pictures("TERRORBIRD"))
            assertEquals(setOf(25739, 25741, 25740, 25561), pictures("SEASLUG").toSet())
            for (d in MuseumData.QUIZ) assertTrue(pictures(d.key).isNotEmpty(), d.key)
        }
    }

    @Test fun kudosAddsUpToTheMuseumsTotal() {
        assertEquals(50 + 28 + 80, Kudos.MAX)
    }

    @Test fun clerkTeachesEachThresholdOnce() {
        TestUtils.getMockPlayer("vm-clerk").use { p ->
            setVarbit(p, Kudos.VB_KUDOS, 160)
            val before = p.skills.getExperience(Skills.MINING)
            Kudos.teachClerkLesson(p)
            assertEquals(3500.0, p.skills.getExperience(Skills.MINING) - before, 0.01)
            assertEquals(null, Kudos.clerkLesson(p))
        }
    }

    @Test fun storyIsToldOnce() {
        TestUtils.getMockPlayer("vm-story").use { p ->
            val ds = Stories.ALL.first { it.key == "Demon Slayer" }
            assertFalse(Stories.told(p, ds))
            setVarbit(p, ds.varbit, 1)
            assertTrue(Stories.told(p, ds))
        }
    }

    @Test fun runedokuGeneratesSolvableGridsAndChecksThem() {
        for ((n, box) in listOf(4 to 2, 9 to 3)) {
            val (grid, given) = Runedoku.generate(n, box, n * n)
            assertTrue(given.all { it })
            assertTrue(Runedoku.solved(n, box, grid))
            val broken = grid.copyOf().also { val t = it[0]; it[0] = it[1]; it[1] = t }
            assertFalse(Runedoku.solved(n, box, broken))
        }
    }

    @Test fun runedokuAnswerPressedInOrderOpensTheCasket() {
        TestUtils.getMockPlayer("rt-runedoku").use { p ->
            assertEquals(null, Runedoku.puzzleClicks(p)) // no lock open
            Runedoku.open(p, true)
            val clicks = Runedoku.puzzleClicks(p)!!
            for (c in clicks) Runedoku.click(p, c["interface"] as Int, c["component"] as Int)
            assertEquals(null, Runedoku.puzzleClicks(p)) // the lock gave: its game is gone
            assertTrue(core.api.getAttribute(p, RogueTrader.ATTR_LARGE, false))
        }
    }

    @Test fun carpetFareHalvesWithTheDiscount() {
        TestUtils.getMockPlayer("rt-fare").use { p ->
            assertEquals(200, RogueTrader.carpetFare(p))
            core.api.setAttribute(p, RogueTrader.ATTR_DISCOUNT, true)
            assertEquals(100, RogueTrader.carpetFare(p))
        }
    }
}
