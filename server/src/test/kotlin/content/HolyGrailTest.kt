package content

import TestUtils
import content.data.Quests
import content.quest.holygrail.HolyGrail
import content.quest.holygrail.HolyGrailListeners
import core.api.finishQuest
import core.api.getVarp
import core.api.isQuestComplete
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Holy Grail: the start, the whistle's two crossings, the feather, the Grail's rule and the rewards at the end. */
class HolyGrailTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(HolyGrail())
            QuestRepository.register(content.quest.merlinsquest.MerlinCrystal()) // Arthur's requirement
            HolyGrailListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.HOLY_GRAIL), stage)
    private fun done(p: Player, q: Quests) = p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }

    @Test
    fun arthur_starts_the_quest_at_its_first_config_value_for_a_knight_with_20_attack() {
        TestUtils.getMockPlayer("grail-start").use { p ->
            done(p, Quests.MERLINS_CRYSTAL)
            assertFalse(startQuest(p, Quests.HOLY_GRAIL))
            p.skills.setStaticLevel(Skills.ATTACK, 20)
            assertTrue(startQuest(p, Quests.HOLY_GRAIL))
            assertEquals(HolyGrail.STARTED, HolyGrail.stage(p))
            assertEquals(HolyGrail.STARTED, getVarp(p, HolyGrail.VARP))
        }
    }

    @Test
    fun the_whistle_crosses_to_the_dying_realm_then_the_healed_one_and_back() {
        TestUtils.getMockPlayer("grail-whistle").use { p ->
            p.inventory.add(Item(HolyGrail.WHISTLE))
            // Anywhere else it makes no noise
            p.location = Location(3222, 3222, 0)
            InteractionListeners.run(HolyGrail.WHISTLE, IntType.ITEM, "blow", p, p.inventory.getItem(Item(HolyGrail.WHISTLE)))
            assertEquals(Location(3222, 3222, 0), p.location)
            // Under the tower on Karamja, before Percival is home: the dying land
            stage(p, HolyGrail.SPOKEN_CRONE)
            p.location = Location(2741, 3235, 0)
            HolyGrailListeners.blowWhistle(p)
            TestUtils.advanceTicks(3, false)
            assertEquals(HolyGrail.DYING_REALM, p.location)
            // In the realm it goes back
            HolyGrailListeners.blowWhistle(p)
            TestUtils.advanceTicks(3, false)
            assertEquals(HolyGrail.UNDER_TOWER, p.location)
            // Once Percival has his whistle: the healed land
            stage(p, HolyGrail.GIVEN_WHISTLE)
            HolyGrailListeners.blowWhistle(p)
            TestUtils.advanceTicks(3, false)
            assertEquals(HolyGrail.HEALED_REALM, p.location)
        }
    }

    @Test
    fun the_feather_points_at_the_sack_in_the_goblin_village() {
        assertEquals("The feather points to the northeast.", HolyGrailListeners.featherPoints(Location(2757, 3478, 0)))
        assertEquals("The feather points to the north.", HolyGrailListeners.featherPoints(Location(2964, 3380, 0)))
        assertEquals("The feather points to somewhere nearby.", HolyGrailListeners.featherPoints(Location(2958, 3502, 0)))
        assertEquals("The feather points at the sacks.", HolyGrailListeners.featherPoints(Location(2961, 3505, 0)))
    }

    @Test
    fun the_grail_stays_on_its_table_until_percival_is_home_and_only_one_is_taken() {
        TestUtils.getMockPlayer("grail-take").use { p ->
            stage(p, HolyGrail.FINDING_PERCIVAL)
            HolyGrailListeners.takeGrail(p)
            assertEquals(0, p.inventory.getAmount(HolyGrail.GRAIL))
            stage(p, HolyGrail.GIVEN_WHISTLE)
            HolyGrailListeners.takeGrail(p)
            HolyGrailListeners.takeGrail(p)
            assertEquals(1, p.inventory.getAmount(HolyGrail.GRAIL))
        }
    }

    @Test
    fun the_sack_only_opens_for_someone_looking_for_percival() {
        TestUtils.getMockPlayer("grail-sack").use { p ->
            stage(p, HolyGrail.SPOKEN_CRONE)
            p.location = Location(2961, 3505, 0)
            HolyGrailListeners.openSack(p)
            assertEquals(null, core.api.findLocalNPC(p, HolyGrail.SIR_PERCIVAL))
        }
    }

    @Test
    fun arthur_pays_two_points_prayer_and_defence_xp_and_the_config_says_complete() {
        TestUtils.getMockPlayer("grail-done").use { p ->
            stage(p, HolyGrail.GIVEN_WHISTLE)
            val points = p.questRepository.points
            val prayer = p.skills.getExperience(Skills.PRAYER)
            val defence = p.skills.getExperience(Skills.DEFENCE)
            assertFalse(isQuestComplete(p, Quests.HOLY_GRAIL))
            finishQuest(p, Quests.HOLY_GRAIL)
            assertTrue(isQuestComplete(p, Quests.HOLY_GRAIL))
            assertEquals(points + 2, p.questRepository.points)
            assertTrue(p.skills.getExperience(Skills.PRAYER) >= prayer + 11000.0)
            assertTrue(p.skills.getExperience(Skills.DEFENCE) >= defence + 15300.0)
            assertEquals(HolyGrail.VARP_COMPLETE, getVarp(p, HolyGrail.VARP))
        }
    }
}
