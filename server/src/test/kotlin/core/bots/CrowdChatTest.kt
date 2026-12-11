package core.bots

import MockPlayer
import TestUtils
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.bots.minigames.CrowdChat

/** Crowd bots' public chat (platform.bots.minigames.CrowdChat): a region's lines a minute are capped, and fewer as people gather and talk. */
class CrowdChatTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val ge = Location(3164, 3487, 0)

    @BeforeEach fun clear() = CrowdChat.clear()

    /** Every one of [bots] tries to speak every tick of a minute from [start]: the lines let through. */
    private fun minute(bots: Int, start: Int, advert: Boolean = false): Int =
        (start until start + CrowdChat.MINUTE_TICKS).sumOf { t -> (1..bots).count { CrowdChat.allow(ge, advert, t) } }

    private fun <T> withPeople(n: Int, at: Location = ge, body: (List<MockPlayer>) -> T): T {
        val people = (1..n).map { TestUtils.getMockPlayer("crowdchat$it").also { p -> p.location = at } }
        try { return body(people) } finally { people.forEach { it.close() } }
    }

    @Test fun sixHundredBotsInOneRegionSayAtMostSixLinesAMinute() {
        assertEquals(CrowdChat.PER_MINUTE, minute(600, 0))
        assertEquals(CrowdChat.PER_MINUTE, minute(600, CrowdChat.MINUTE_TICKS), "the next minute has its own budget")
        // another region keeps its own
        assertEquals(true, CrowdChat.allow(Location(3222, 3218, 0), advert = false, now = 2 * CrowdChat.MINUTE_TICKS - 1))
    }

    @Test fun theBudgetFallsAsPeopleArriveAndAdvertsStopInACrowd() {
        assertEquals(listOf(6, 3, 1, 0), listOf(0, 5, 20, 30).map { CrowdChat.budget(it) })
        assertEquals(3, withPeople(5) { minute(600, 0) }, "halved with five people there")
        CrowdChat.clear()
        withPeople(20) {
            assertEquals(0, minute(600, 0, advert = true), "no adverts with twenty people there")
            assertEquals(1, minute(600, CrowdChat.MINUTE_TICKS), "one line a minute of other chat")
        }
        CrowdChat.clear()
        assertEquals(6, withPeople(20, at = Location(3222, 3218, 0)) { minute(600, 0) }, "people elsewhere leave this region's budget alone")
    }

    @Test fun peopleTalkingLeaveTheBotsLessToSay() {
        withPeople(1) { (p) ->
            repeat(4) { CrowdChat.heard(p, now = 0) }
            // one present and four lines said: five people's worth, half the budget
            assertEquals(3, minute(600, 0))
        }
    }
}
