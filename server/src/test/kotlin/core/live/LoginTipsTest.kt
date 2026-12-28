package core.live

import TestUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import platform.live.LoginTips
import java.io.File

/** The one tip a visit begins with. */
class LoginTipsTest {
    init { TestUtils.preTestSetup() }

    @Test fun eachVisitHasTheNextTipOfItsWorldAndNoneTwice() {
        val was = LoginTips.file
        val tips = File.createTempFile("login-tips", ".txt")
        LoginTips.file = { tips }
        try {
            TestUtils.getMockPlayer("tips-reader").use { p ->
                tips.writeText("# order matters\nexpress: First: a colon.\nauthentic: Another world's.\nexpress: Second.\n")
                assertEquals(listOf("First: a colon.", "Second.", null, null), List(4) { LoginTips.next(p, "express") })
                tips.appendText("express: Third.\n")
                assertEquals("Third.", LoginTips.next(p, "express"), "one added later")
                tips.delete()
                assertNull(LoginTips.next(p, "express"), "no file, no tip")
            }
        } finally { LoginTips.file = was; tips.delete() }
    }
}
