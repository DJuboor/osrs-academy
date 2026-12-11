package content

import TestUtils
import content.area.barcrawl.BarcrawlManager
import content.quest.tearsofguthix.JunaDialogueFile
import core.api.getAttribute
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Juna's storytime: the player tells a story of something they finished (here the only one: the Barcrawl). */
class JunaStorytimeTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun theStoryIsOfSomethingFinished() {
        val p = TestUtils.getMockPlayer("juna-story")
        p.setAttribute("barcrawl-inst", BarcrawlManager().also { m -> (0 until 10).forEach { m.complete(it) } })
        JunaDialogueFile.getStory(p)
        val story = getAttribute<Any?>(p, JunaDialogueFile.ATTRIBUTE_JUNA_DIALOGUE, null) as JunaDialogueFile.JunaStories.JunaStory
        assertEquals("I completed my bar crawl card and earned access to the Barbarian Outpost agility course.", story.playerLine1)
    }
}
