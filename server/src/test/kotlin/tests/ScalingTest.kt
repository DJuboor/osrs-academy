package tests

import TestUtils
import com.moandjiezana.toml.Toml
import core.game.node.entity.skill.Skills
import core.game.system.config.ServerConfigParser
import platform.scaling.Preset
import platform.scaling.Scaling
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The pace's derived numbers, Slayer task counts and the points-bought XP reward, per preset. */
class ScalingTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun <T> at(preset: String, block: () -> T): T =
        try { Preset.apply(Toml().read("[world]\npreset = \"$preset\"")); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }

    @Test fun expressPace() = at("express") {
        assertEquals(13_034_431.0, Scaling.xpTo99(7.0))
        assertEquals(50.0, Scaling.levelling, 1e-9)
        assertEquals(7.07, Scaling.playing, 0.01)
        assertTrue(Scaling.perAction in 300.0..350.0, "per action ${Scaling.perAction}")
        assertEquals(50.0 / Scaling.perAction, Scaling.slayerTaskSize, 0.002) // the table's 0.153 is C / K
        assertEquals(16, Scaling.count(106)) // an ogre task
        assertEquals(5, Scaling.count(15)) // never under 5
        assertEquals(6, Scaling.count(40)) // a God Wars boss room's killcount
    }

    @Test fun authenticLeavesTasksAsTheyWere() = at("authentic") {
        assertEquals(1.0, Scaling.levelling)
        assertEquals(106, Scaling.count(106))
        assertEquals(3, Scaling.count(3))
    }

    @Test fun researchStretchesWaitsForPeople() {
        at("express") { assertEquals(200, Scaling.waits(200)) }
        at("research") {
            val drop = core.game.node.item.GroundItem(core.game.node.item.Item(526), core.game.world.map.Location(3222, 3222, 0))
            assertEquals(1200, drop.decayTime - drop.ticks) // 2 minutes at 100 ms, as 200 ticks at 600 ms
        }
    }

    @Test fun farmingCountsGameTimeAndGrowsFaster() {
        at("authentic") { assertEquals(160 * 60_000L, Scaling.farmMillis(160)) } // a fruit tree stage, as it was
        at("express") { assertEquals(21.3, 6 * Scaling.farmMillis(160) / 60_000.0, 0.1) } // a whole fruit tree: 960 min x 400/600 / 30
    }

    @Test fun respawnsComeFaster() {
        at("authentic") { assertEquals(17, Scaling.respawn(17)) }
        at("express") { assertEquals(9, Scaling.respawn(17)); assertEquals(1, Scaling.respawn(1)) }
    }

    @Test fun minigamesPayMorePoints() {
        at("authentic") { assertEquals(4, Scaling.minigamePoints(4)) }
        at("express") { assertEquals(20, Scaling.minigamePoints(4)) } // a won veteran game: void's 250 points in 13 games
    }

    @Test fun errandsCountAsDone() = at("express") {
        TestUtils.getMockPlayer("errands").use { p ->
            content.area.barcrawl.BarcrawlManager().login(p) // the Barcrawl's own login listener, as at a real login
            platform.scaling.Errands().complete(p)
            assertTrue(content.area.barcrawl.BarcrawlManager.getInstance(p).isFinished)
            assertTrue(p.savedData.activityData.hasKilledKolodion())
            assertEquals(3, core.api.getAttribute(p, content.quest.barbariantraining.BarbarianTraining.attributeRod, 0))
            assertEquals(0, core.api.getAttribute(p, content.quest.barbariantraining.BarbarianTraining.attributeSpear, 0)) // Tai Bwo Wannai Trio first
        }
    }

    @Test fun limitsPassInGameTime() {
        at("authentic") { assertEquals(false, platform.scaling.TimeGates.fast) }
        at("express") { assertEquals(10.0, platform.scaling.TimeGates.speed, 1e-9) } // the dial and nothing else: a week in about 17 hours
        at("research") { assertEquals(10.0, platform.scaling.TimeGates.speed, 1e-9) }
    }

    @Test fun slayerPointsLadderAndWhatPointsBuy() {
        fun ladder() = content.skill.slayer.Master.values().map { Scaling.slayerTable(it)[0] }
        fun prices() = listOf(Scaling.pointPrice(30), Scaling.pointPrice(100), Scaling.pointPrice(75), Scaling.goodsPrice(35), Scaling.goodsPrice(400))
        at("authentic") {
            assertEquals(content.skill.slayer.Master.values().map { it.taskPoints[0] }, ladder()) // 2009's: Turael 0 ... Duradel 15
            assertEquals(listOf(30, 100, 75, 35, 400), prices())
        }
        at("classic") { assertEquals(10.0, Scaling.slayerPoints); assertEquals(listOf(30, 100, 75, 35, 400), prices()) } // 2009's on every preset
        at("express") {
            assertEquals(40.0, Scaling.slayerPoints) // doubled
            assertEquals(listOf(6, 6, 8, 12, 14, 15), ladder().sorted())
            assertEquals(6, Scaling.slayerTable(content.skill.slayer.Master.TURAEL)[0])
            assertEquals(listOf(30, 100, 75, 35, 400), prices()) // cancel, block, ring; runes or ammunition, 10,000 XP: 2009's
        }
    }

    @Test fun xpBoughtWithMinigameTokensIsAsListed() = at("express") {
        TestUtils.getMockPlayer("fogxp").use { p ->
            p.skills.setStaticLevel(Skills.ATTACK, 99)
            p.inventory.add(core.game.node.item.Item(content.minigame.fistofguthix.FistOfGuthix.TOKEN, 10))
            val before = p.skills.getExperience(Skills.ATTACK)
            val xp = content.minigame.fistofguthix.FogShop.xpFor(p, Skills.ATTACK, 10)
            assertTrue(content.minigame.fistofguthix.FogShop.train(p, Skills.ATTACK, 10))
            assertEquals(xp.toDouble(), p.skills.getExperience(Skills.ATTACK) - before, 0.01) // not x25
        }
    }

    @Test fun bought10000XpIsAsListed() = at("express") {
        TestUtils.getMockPlayer("slayerxp").use { p ->
            p.skills.addExperienceAsListed(Skills.SLAYER, 10_000.0)
            assertEquals(10_000.0, p.skills.getExperience(Skills.SLAYER), 0.01)
        }
    }
}
