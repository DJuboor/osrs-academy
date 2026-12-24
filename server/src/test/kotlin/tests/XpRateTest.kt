package tests

import TestUtils
import core.ServerConstants
import com.moandjiezana.toml.Toml
import core.api.getVarp
import core.game.node.entity.skill.Skills
import core.game.system.config.ServerConfigParser
import platform.scaling.Preset
import platform.scaling.XpRate
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/** The XP rate the academy client's Skill Calculator reads (XpRate.VARP): the player's multiplier times the world's. */
class XpRateTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test fun sentAtLoginInHundredthsWithBothMultipliers() {
        val world = ServerConstants.XP_MULTIPLIER
        Preset.apply(Toml().read("[world]\npreset = \"express\"")) // which pays Smithing's actions x3
        ServerConstants.XP_MULTIPLIER = 4.0
        try {
            TestUtils.getMockPlayer("xprate").use { p ->
                p.skills.experienceMultiplier = 2.5
                XpRate().login(p)
                Assertions.assertEquals(1000, getVarp(p, XpRate.VARP))
                Assertions.assertEquals(3000, getVarp(p, XpRate.SKILL_VARPS + Skills.SMITHING))
                Assertions.assertEquals(1000, getVarp(p, XpRate.SKILL_VARPS + Skills.COOKING))
            }
        } finally {
            Preset.apply(ServerConfigParser.tomlData!!)
            ServerConstants.XP_MULTIPLIER = world
        }
    }
}
