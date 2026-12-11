package core.live

import TestUtils
import content.data.Quests
import core.game.node.entity.skill.Skills
import org.json.simple.JSONValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.live.Progress
import java.io.File

class ProgressTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** What a player arrives with is no milestone; a level gained and a quest stage reached after are, each with the
     *  ticks played (a quest stage with what it rose from). */
    @Test fun aLevelAndAQuestStageGainedAreMilestonesWithTheTicksPlayed() {
        val name = "prog" + System.nanoTime().toString(36).takeLast(6) // the log outlives a test run
        val p = TestUtils.getMockPlayer(name)
        try {
            p.skills.addExperience(Skills.WOODCUTTING, 2_000.0)
            val progress = Progress()
            progress.login(p)
            Progress.check(p) // nothing has changed since login
            p.skills.addExperience(Skills.WOODCUTTING, 50_000.0) // the engine's level-up writes the level's milestone
            platform.market.CoinFlow.into(p, "drops", 500)
            platform.market.CoinFlow.outOf(p, "shops", 120)
            p.questRepository.setStage(p.questRepository.getQuest(Quests.COOKS_ASSISTANT), 10)
            Progress.check(p)
            @Suppress("UNCHECKED_CAST")
            val mine = File("data/logs/live/progress.jsonl").readLines().mapNotNull { JSONValue.parse(it) as? Map<String, Any?> }.filter { it["player"] == name }
            assertEquals("quest", mine.last()["type"])
            assertTrue(mine.dropLast(1).all { it["type"] == "level" && it["what"] == "Woodcutting" }, "levels then the quest: $mine")
            val wc = mine[0]
            assertEquals("Woodcutting", wc["what"])
            assertTrue((wc["value"] as Number).toInt() > 1, "a level past what it came with: $wc")
            assertEquals(10, (mine.last()["value"] as Number).toInt()); assertEquals(0, (mine.last()["from"] as Number).toInt())
            assertTrue((wc["played"] as Number).toInt() >= 0)
            // the quest's line carries the coins had in and out by where, the combat stats and the gear's bonus totals
            val q = mine.last()
            assertEquals(mapOf("in:drops" to 500L, "out:shops" to 120L), (q["coins"] as Map<*, *>).mapValues { (it.value as Number).toLong() })
            assertEquals(7, (q["stats"] as List<*>).size); assertEquals(15, (q["bonus"] as List<*>).size)
            // and the world's dials as a sum, so records from different rates are never pooled
            assertEquals(platform.scaling.Preset.fingerprint, q["dials"]); assertEquals(12, (q["dials"] as String).length)
        } finally {
            p.close()
        }
    }

    /** Kills are the account's, not the session's: after a relog the count carries on, and the first kill is a milestone once. */
    @Test fun aKillCountCarriesOverARelog() {
        val name = "kill" + System.nanoTime().toString(36).takeLast(6)
        val p = TestUtils.getMockPlayer(name)
        try {
            val progress = Progress()
            progress.login(p)
            Progress.killed(p, "Rat")
            progress.logout(p); progress.login(p)
            repeat(9) { Progress.killed(p, "Rat") }
            @Suppress("UNCHECKED_CAST")
            val mine = File("data/logs/live/progress.jsonl").readLines().mapNotNull { JSONValue.parse(it) as? Map<String, Any?> }.filter { it["player"] == name && it["type"] == "kill" }
            assertEquals(listOf(1, 10), mine.map { (it["value"] as Number).toInt() })
        } finally {
            p.close()
        }
    }

    /** An RL arena character is kitted, not played: nothing it does is a milestone. */
    @Test fun anArenaCharacterLogsNoMilestones() {
        val name = "aren" + System.nanoTime().toString(36).takeLast(6)
        val p = TestUtils.getMockPlayer(name)
        try {
            p.setAttribute(platform.rl.Duel.ARENA, true)
            Progress().login(p)
            Progress.killed(p, "Rat")
            Progress.levelled(p, Skills.ATTACK, 60)
            assertTrue(File("data/logs/live/progress.jsonl").readLines().none { it.contains("\"$name\"") })
        } finally {
            p.close()
        }
    }
}
