package core.agent

import TestUtils
import content.skill.magic.Lunar
import content.skill.magic.Modern
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

import platform.agent.BotScripts
import platform.agent.Fixtures
import platform.agent.Spells
class AgentToolsTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** cast_spell's names land on the buttons SpellListeners dispatches those spells on. */
    @Test fun spellNamesMatchRegisteredButtons() {
        val modern = Spells.names(192)
        Assertions.assertEquals(Modern.HIGH_ALCHEMY, modern["high level alchemy"])
        Assertions.assertEquals(Modern.VARROCK_TELEPORT, modern["varrock teleport"])
        Assertions.assertEquals(Modern.APE_ATOLL_TELEPORT, modern["ape atoll teleport"])
        Assertions.assertEquals(Modern.SUPERHEAT, modern["superheat item"])
        Assertions.assertEquals(Modern.CHARGE_AIR_ORB, modern["charge air orb"])
        Assertions.assertEquals(Modern.BONES_TO_PEACHES, modern["bones to peaches"])
        Assertions.assertEquals(Lunar.OURANIA_TELEPORT, Spells.names(430)["ourania teleport"])
        val dg = Spells.names(content.minigame.dungeoneering.DgSpellbook.IFACE) // Daemonheim's book: its own buttons, not the standard book's
        Assertions.assertEquals(content.minigame.dungeoneering.DgSpellbook.HOME, dg["home teleport"])
        Assertions.assertEquals(46, dg["high level alchemy"])
    }

    /** Fixtures need the world's own config key, and are refused on a world of the public worlds' group (Express's,
     *  which Normal, Quest and Beta share) whatever it says. */
    @Test fun fixturesNeedTheConfigKeyAndNeverRunInThePublicWorldsGroup() {
        Assertions.assertTrue(Fixtures.allowed(true, "dev"))
        Assertions.assertFalse(Fixtures.allowed(false, "dev"))
        Assertions.assertFalse(Fixtures.allowed(true, "express"))
    }

    /** bot_scripts reads the native scripts and ranks by what they do. */
    @Test fun botScriptsFindWillows() {
        @Suppress("UNCHECKED_CAST")
        val top = (BotScripts.search("willow woodcutting", 1)["results"] as List<Map<String, Any?>>).single()
        Assertions.assertEquals("DraynorWillows.kt", top["file"])
        Assertions.assertEquals(listOf(listOf(3084, 3225, 3091, 3239), listOf(3092, 3245, 3092, 3242)), top["areas"])
    }
}
