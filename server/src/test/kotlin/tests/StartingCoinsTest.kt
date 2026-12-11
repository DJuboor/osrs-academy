package tests

import TestUtils
import com.moandjiezana.toml.Toml
import core.api.setAttribute
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.scaling.Preset
import platform.scaling.StartingCoins

class StartingCoinsTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** Express gives no starting coins since its coin drops grew. */
    @Test fun expressGivesNoStartingCoins() {
        try {
            Preset.apply(Toml().read("[world]\npreset = \"express\""))
            assertEquals(0, (Preset.dials["starting_coins"] as Number).toInt())
        } finally {
            Preset.apply(ServerConfigParser.tomlData!!)
        }
    }

    /** Starting coins go into the bank once the tutorial is done, once only, and never into the backpack. */
    @Test fun theStartingCoinsAreBankedOnceWhenTheTutorialEnds() {
        try {
            Preset.apply(Toml().read("[world]\npreset = \"express\"\nstarting_coins = 1000000"))
            val p = TestUtils.getMockPlayer("coins" + System.nanoTime().toString(36).takeLast(5))
            try {
                setAttribute(p, "/save:tutorial:complete", false) // a mock player starts past the tutorial
                StartingCoins.grant(p) // still on Tutorial Island: nothing
                assertEquals(0, p.bank.getAmount(Items.COINS_995))
                setAttribute(p, "/save:tutorial:complete", true)
                StartingCoins.grant(p)
                StartingCoins.grant(p) // the second time: nothing more
                val coins = (Preset.dials["starting_coins"] as Number).toInt()
                assertEquals(coins, p.bank.getAmount(Items.COINS_995))
                assertEquals(0, p.inventory.getAmount(Items.COINS_995))
            } finally {
                p.close()
            }
        } finally {
            Preset.apply(ServerConfigParser.tomlData!!)
        }
    }

    /** An alt (an agent login with an owner, "<owner> <role><n>") gets none; a person with a name of that shape does. */
    @Test fun anAltGetsNoStartingCoins() {
        try {
            Preset.apply(Toml().read("[world]\npreset = \"express\"\nstarting_coins = 1000000"))
            val coins = (Preset.dials["starting_coins"] as Number).toInt()
            val tag = System.nanoTime().toString(36).takeLast(4)
            TestUtils.getMockPlayer("o$tag miner1").use { alt ->
                val own = alt.details.session
                alt.details.session = platform.agent.AgentSession(alt.username)
                setAttribute(alt, "/save:tutorial:complete", true)
                StartingCoins.grant(alt)
                assertEquals(0, alt.bank.getAmount(Items.COINS_995))
                alt.details.session = own
            }
            TestUtils.getMockPlayer("p$tag miner1").use { person ->
                setAttribute(person, "/save:tutorial:complete", true)
                StartingCoins.grant(person)
                assertEquals(coins, person.bank.getAmount(Items.COINS_995))
            }
        } finally {
            Preset.apply(ServerConfigParser.tomlData!!)
        }
    }

    /** The tutorial's end empties the bank for its starter kit: the starting coins are there after it. */
    @Test fun theCoinsSurviveTheTutorialsOwnBankReset() {
        try {
            Preset.apply(Toml().read("[world]\npreset = \"express\"\nstarting_coins = 1000000"))
            val p = TestUtils.getMockPlayer("coins" + System.nanoTime().toString(36).takeLast(5))
            try {
                setAttribute(p, "/save:tutorial:complete", false)
                platform.agent.Tutorial.skip(p)
                val coins = (Preset.dials["starting_coins"] as Number).toInt()
                assertEquals(coins + 25, p.bank.getAmount(Items.COINS_995), "the dial's coins beside the starter 25")
            } finally {
                p.close()
            }
        } finally {
            Preset.apply(ServerConfigParser.tomlData!!)
        }
    }
}
