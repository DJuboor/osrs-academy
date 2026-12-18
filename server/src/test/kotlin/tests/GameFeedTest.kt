package tests

import TestUtils
import content.data.Quests
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import platform.live.GameFeed

/** What people do is written down for a Discord game feed where the world has it on (GameFeed), and what bots do is not. */
class GameFeedTest {
    companion object {
        init { TestUtils.preTestSetup(); GameFeed.on = { true } }
    }

    private fun lines(run: () -> Unit): List<Map<String, Any?>> {
        val out = ArrayList<Map<String, Any?>>()
        GameFeed.tap = { out.add(it) }
        try { run() } finally { GameFeed.tap = null }
        return out
    }

    @Test fun aWorldWithTheFeedOffWritesNothing() {
        TestUtils.getMockPlayer("feedoff").use { p ->
            p.setAttribute("tutorial:complete", true)
            val out = ArrayList<Map<String, Any?>>()
            GameFeed.tap = { out.add(it) }
            GameFeed.on = { false }
            try {
                GameFeed.died(p, null, false)
                GameFeed.obtained(p, 4151, 1, true)
            } finally { GameFeed.tap = null; GameFeed.on = { true } }
            Assertions.assertTrue(out.isEmpty())
        }
    }

    @Test fun aLevelGainedIsOneLineWithWhereItCameFrom() {
        TestUtils.getMockPlayer("feedlevel").use { p ->
            p.setAttribute("tutorial:complete", true)
            GameFeed().login(p)
            val got = lines { p.skills.addExperience(Skills.WOODCUTTING, 5000.0) }.filter { it["kind"] == "level" }
            Assertions.assertEquals(1, got.size)
            Assertions.assertEquals("Woodcutting", got[0]["skill"])
            Assertions.assertEquals(1, got[0]["from"])
            Assertions.assertEquals(p.skills.getStaticLevel(Skills.WOODCUTTING), got[0]["level"])
            Assertions.assertEquals(p.skills.totalLevel, got[0]["total"])
            Assertions.assertEquals(p.username, got[0]["player"])
            // more of the same level: nothing
            Assertions.assertTrue(lines { p.skills.addExperience(Skills.WOODCUTTING, 1.0) }.isEmpty())
        }
    }

    @Test fun eachMillionOfExperienceIsALine() {
        TestUtils.getMockPlayer("feedxp").use { p ->
            p.setAttribute("tutorial:complete", true)
            GameFeed().login(p)
            val got = lines { p.skills.addExperience(Skills.FISHING, 1_200_000.0) }
            Assertions.assertEquals(1, got.count { it["kind"] == "xp" && it["skill"] == "Fishing" })
            Assertions.assertEquals(1, got.count { it["kind"] == "totalxp" })
            Assertions.assertEquals(1L, GameFeed.millions(1_999_999.0))
        }
    }

    @Test fun aBotIsNeverWritten() {
        TestUtils.getMockPlayer("feedbot", isBot = true).use { bot ->
            bot.setAttribute("tutorial:complete", true)
            GameFeed().login(bot)
            val got = lines {
                bot.skills.addExperience(Skills.WOODCUTTING, 5000.0)
                GameFeed.died(bot, null, false)
                GameFeed.npcDrops(bot, NPC(1), listOf(Item(4151)))
                GameFeed.obtained(bot, 4151, 1, true)
                GameFeed.quests(bot)
            }
            Assertions.assertTrue(got.isEmpty(), got.toString())
            Assertions.assertFalse(GameFeed.counts(bot))
        }
    }

    @Test fun aDeathNamesItsKiller() {
        TestUtils.getMockPlayer("feeddeath").use { p ->
            val npc = NPC(1)
            val got = lines { GameFeed.died(p, npc, false); GameFeed.died(p, p, true) }
            Assertions.assertEquals(2, got.size)
            Assertions.assertEquals(mapOf("kind" to "npc", "name" to npc.name, "id" to 1, "combat" to npc.definition.combatLevel), got[0]["by"])
            Assertions.assertEquals(null, got[1]["by"])
            Assertions.assertEquals(true, got[1]["safe"])
        }
    }

    @Test fun anNpcsDropIsWrittenOnceThoughTheCollectionLogIsToldToo() {
        TestUtils.getMockPlayer("feeddrop").use { p ->
            val got = lines {
                GameFeed.npcDrops(p, NPC(1), listOf(Item(4151), Item(995, 30), null))
                GameFeed.obtained(p, 4151, 1, true) // the same whip, from CollectionLog.obtain
                GameFeed.obtained(p, 4708, 1, true) // a Barrows chest's hood: no NPC dropped it
            }
            Assertions.assertEquals(listOf(4151, 995, 4708), got.map { it["item"] })
            Assertions.assertEquals("Abyssal whip", got[0]["name"])
            Assertions.assertEquals(30, got[1]["amount"])
            Assertions.assertEquals(null, got[2]["from"])
        }
    }

    @Test fun aFinishedQuestIsALineWithTheQuestPoints() {
        TestUtils.getMockPlayer("feedquest").use { p ->
            GameFeed().login(p)
            val quest = p.questRepository.getQuest(Quests.COOKS_ASSISTANT)
            val got = lines {
                p.questRepository.setStage(quest, 100)
                p.questRepository.syncPoints()
                GameFeed.quests(p)
                GameFeed.quests(p) // looked at again: nothing new
            }
            Assertions.assertEquals(1, got.size)
            Assertions.assertEquals("Cook's Assistant", got[0]["quest"])
            Assertions.assertEquals(p.questRepository.points, got[0]["qp"])
            Assertions.assertEquals(false, got[0]["all"])
        }
    }

    @Test fun aDropCarriesItsChance() {
        // an abyssal demon's whip: on its own table, rare
        val whip = GameFeed.killChance(NPC(1615), 4151)
        Assertions.assertTrue(whip > 0.0 && whip < 0.02, "whip $whip")
        Assertions.assertTrue(GameFeed.killChance(NPC(1615), 4151, 3) > whip * 2.9)
        // nothing of the kind on a man's table, and no table at all
        Assertions.assertEquals(0.0, GameFeed.killChance(NPC(1), 11694))
        Assertions.assertEquals(0.0, GameFeed.killChance(null, 4151))
        // a Barrows piece: likelier with every brother killed; with all six about 1 in 350 at the plain rates
        Assertions.assertTrue(GameFeed.barrowsChance(6) > GameFeed.barrowsChance(1) && GameFeed.barrowsChance(1) > 0.0)
        Assertions.assertEquals(0.0, GameFeed.barrowsChance(0))
        if (platform.scaling.Drops.multiplier <= 1.0) Assertions.assertEquals(350.0, 1 / GameFeed.barrowsChance(6), 5.0)
        // a hard casket's ranger... the robin hood hat is on the hard table alone; a third-age piece on the rare one
        val robin = GameFeed.casketChance(2581)
        val thirdAge = GameFeed.casketChance(10330)
        Assertions.assertTrue(robin > 0.0 && robin < 0.2, "robin $robin")
        Assertions.assertTrue(thirdAge > 0.0 && thirdAge < robin, "third age $thirdAge")
        Assertions.assertEquals(0.0, GameFeed.casketChance(4151))
        TestUtils.getMockPlayer("feedodds").use { p ->
            val got = lines {
                GameFeed.npcDrops(p, NPC(1615), listOf(Item(4151)))
                GameFeed.obtained(p, 4708, 1, true)
            }
            Assertions.assertEquals(Math.round(10.0 / whip) / 10.0, got[0]["odds"])
            Assertions.assertEquals("kill", got[0]["per"])
            Assertions.assertEquals(listOf("Barrows Chests"), got[1]["sources"])
            Assertions.assertEquals("chest", got[1]["per"])
        }
    }
}
