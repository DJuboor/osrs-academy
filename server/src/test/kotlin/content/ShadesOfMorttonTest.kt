package content

import TestUtils
import content.data.Quests
import content.minigame.shadesofmortton.LoarShadeNPCBehavior
import content.minigame.shadesofmortton.MorttonPyres
import content.minigame.shadesofmortton.MorttonTemple
import content.minigame.shadesofmortton.ShadeCatacombs
import content.quest.shadesofmortton.ShadesOfMortton
import content.quest.shadesofmortton.ShadesOfMorttonListeners
import core.api.finishQuest
import core.api.getVarp
import core.api.isQuestComplete
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Shades of Mort'ton: the diary's start, the serum, the five shades, the sacred flame, pyre logs, keys and the end. */
class ShadesOfMorttonTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(ShadesOfMortton())
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.SHADES_OF_MORTTON), stage)
    private fun done(p: Player, q: Quests) = p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }

    @Test
    fun the_diarys_last_page_starts_the_quest_at_its_first_config_value_for_someone_with_the_requirements() {
        TestUtils.getMockPlayer("shades-start").use { p ->
            ShadesOfMorttonListeners.searchShelf(p)
            assertTrue(p.inventory.containsItem(Item(ShadesOfMortton.DIARY)))
            ShadesOfMorttonListeners.startByDiary(p)
            assertEquals(0, ShadesOfMortton.stage(p))
            done(p, Quests.PRIEST_IN_PERIL)
            p.skills.setStaticLevel(Skills.CRAFTING, 20)
            p.skills.setStaticLevel(Skills.HERBLORE, 15)
            p.skills.setStaticLevel(Skills.FIREMAKING, 5)
            ShadesOfMorttonListeners.startByDiary(p)
            assertEquals(ShadesOfMortton.READ_DIARY, ShadesOfMortton.stage(p))
            assertEquals(ShadesOfMortton.READ_DIARY, getVarp(p, ShadesOfMortton.VARP))
            assertTrue(ShadesOfMortton.knowsSerum(p))
        }
    }

    @Test
    fun the_first_serum_moves_the_quest_on_and_the_table_gives_its_herbs_once() {
        TestUtils.getMockPlayer("shades-serum").use { p ->
            stage(p, ShadesOfMortton.READ_DIARY)
            ShadesOfMortton.madePotion(p, Item(ShadesOfMortton.SERUM_207[1]))
            assertEquals(ShadesOfMortton.MADE_SERUM, ShadesOfMortton.stage(p))
            ShadesOfMorttonListeners.searchTable(p)
            ShadesOfMorttonListeners.searchTable(p)
            assertEquals(2, p.inventory.getAmount(ShadesOfMortton.GRIMY_TARROMIN))
            assertEquals(ShadesOfMortton.SERUM_207[2], ShadesOfMortton.doseDown(ShadesOfMortton.SERUM_207, ShadesOfMortton.SERUM_207[1]))
            assertEquals(ShadesOfMortton.VIAL, ShadesOfMortton.doseDown(ShadesOfMortton.SERUM_207, ShadesOfMortton.SERUM_207[3]))
        }
    }

    @Test
    fun five_loar_shades_count_one_stage_each_and_no_further() {
        TestUtils.getMockPlayer("shades-kills").use { p ->
            stage(p, ShadesOfMortton.KILL_SHADES)
            val behavior = LoarShadeNPCBehavior()
            repeat(7) { behavior.onDeathFinished(NPC(1241), p) }
            assertEquals(ShadesOfMortton.KILLED_5, ShadesOfMortton.stage(p))
        }
    }

    @Test
    fun olive_oil_is_sanctified_only_with_ten_percent_sanctity_and_oils_logs_by_the_dose() {
        TestUtils.getMockPlayer("shades-oil").use { p ->
            stage(p, ShadesOfMortton.CAN_LIGHT_ALTAR)
            p.inventory.add(Item(ShadesOfMortton.OLIVE_OIL[1]))
            MorttonTemple.sanctifyOil(p, p.inventory.get(0))
            assertTrue(p.inventory.containsItem(Item(ShadesOfMortton.OLIVE_OIL[1])))
            MorttonTemple.setSanctity(p, 300)
            MorttonTemple.sanctifyOil(p, p.inventory.get(0))
            assertTrue(p.inventory.containsItem(Item(ShadesOfMortton.SACRED_OIL[1])))
            assertEquals(300 - 27 * 3, MorttonTemple.sanctity(p))
            assertEquals(ShadesOfMortton.CREATED_SACRED_OIL, ShadesOfMortton.stage(p))

            p.inventory.add(Item(ShadesOfMortton.LOGS))
            MorttonPyres.oilLogs(p, p.inventory.get(0), p.inventory.get(1))
            assertTrue(p.inventory.containsItem(Item(3438)))
            assertTrue(p.inventory.containsItem(Item(ShadesOfMortton.SACRED_OIL[3])))
            assertEquals(ShadesOfMortton.CREATED_PYRE_LOGS, ShadesOfMortton.stage(p))
        }
    }

    @Test
    fun shade_spirits_leave_their_keys_or_coins_and_chests_roll_inside_their_tables() {
        val loar = MorttonPyres.REMAINS[0]
        assertTrue(MorttonPyres.reward(loar, 0).first in 3450..3452)
        assertEquals(ShadesOfMortton.COINS, MorttonPyres.reward(loar, 999).first)
        val fiyr = MorttonPyres.REMAINS[4]
        assertTrue(MorttonPyres.reward(fiyr, 0).first in 3465..3469)
        for (tier in ShadeCatacombs.TIERS) {
            assertTrue(ShadeCatacombs.roll(tier, 5, 0).amount >= 1)
            assertTrue(ShadeCatacombs.roll(tier, 1, tier.roll - 1).amount >= 1)
        }
    }

    @Test
    fun finishing_gives_three_quest_points_and_2000_crafting_and_herblore_xp() {
        TestUtils.getMockPlayer("shades-end").use { p ->
            stage(p, ShadesOfMortton.LIT_PYRE)
            val crafting = p.skills.getExperience(Skills.CRAFTING)
            val herblore = p.skills.getExperience(Skills.HERBLORE)
            val points = p.questRepository.points
            finishQuest(p, Quests.SHADES_OF_MORTTON)
            assertTrue(isQuestComplete(p, Quests.SHADES_OF_MORTTON))
            assertEquals(points + 3, p.questRepository.points)
            assertTrue(p.skills.getExperience(Skills.CRAFTING) >= crafting + 2000.0)
            assertTrue(p.skills.getExperience(Skills.HERBLORE) >= herblore + 2000.0)
            assertEquals(ShadesOfMortton.VARP_COMPLETE, getVarp(p, ShadesOfMortton.VARP))
            assertFalse(ShadesOfMortton.flag(p, "lair"))
            assertTrue(ShadeCatacombs.knowsLair(p))
        }
    }

    @Test
    fun the_helper_names_the_nearest_temple_wall_still_low() {
        TestUtils.getMockPlayer("som-walls").use { p ->
            p.location = core.game.world.map.Location.create(3503, 3314, 0)
            val click = content.minigame.shadesofmortton.MorttonTemple.nextWall(p)!!.single()
            org.junit.jupiter.api.Assertions.assertTrue((click["object"] as Int) in content.minigame.shadesofmortton.MorttonTemple.WALLS, "$click")
            org.junit.jupiter.api.Assertions.assertTrue(click["option"] in listOf("Repair", "Reinforce"), "$click")
        }
    }

    @Test
    fun the_cremation_is_served_logs_remains_light_and_logs_again_once_the_pyre_is_cleared() {
        TestUtils.getMockPlayer("som-pyre").use { p ->
            stage(p, ShadesOfMortton.LOGS_ON_PYRE)
            p.skills.setStaticLevel(Skills.FIREMAKING, 50)
            p.inventory.add(Item(3438), Item(MorttonPyres.REMAINS[0].item), Item(ShadesOfMortton.TINDERBOX))
            fun action() = MorttonPyres.cremateMove(p)!!["action"]
            assertEquals(mapOf("use" to "Pyre logs"), action()) // no pyre of this player's yet
            stage(p, ShadesOfMortton.CREATED_PYRE_LOGS)
            MorttonPyres.addLogs(p, p.inventory.getItem(Item(3438)), core.api.getScenery(MorttonPyres.QUEST_PYRE) ?: core.game.node.scenery.Scenery(MorttonPyres.PYRE, MorttonPyres.QUEST_PYRE))
            assertEquals(ShadesOfMortton.LOGS_ON_PYRE, ShadesOfMortton.stage(p))
            assertEquals(mapOf("use" to "Loar remains"), action())
            MorttonPyres.addRemains(p, p.inventory.getItem(Item(MorttonPyres.REMAINS[0].item)), MorttonPyres.QUEST_PYRE)
            assertEquals(mapOf("option" to "Light"), action())
            MorttonPyres.pyres.clear() // left too long: cleared, logs and all
            val again = MorttonPyres.cremateMove(p)!!
            assertEquals(mapOf("use" to "Pyre logs"), again["action"])
            assertEquals(listOf(mapOf("item" to "Pyre logs", "id" to 3438)), again["items"]) // a spare load, from the bank
        }
    }

    @Test
    fun the_helper_lights_the_altar_then_uses_a_carried_olive_oil_on_its_flame() {
        TestUtils.getMockPlayer("som-altar").use { p ->
            p.inventory.add(Item(ShadesOfMortton.OLIVE_OIL[1]))
            val altar = core.api.getScenery(MorttonTemple.ALTAR)!!
            core.game.node.scenery.SceneryBuilder.replace(altar, altar.transform(MorttonTemple.ALTAR_UNLIT))
            assertEquals(mapOf("option" to "Light"), MorttonTemple.altarMove(p)!!["action"])
            val lit = core.api.getScenery(MorttonTemple.ALTAR)!!
            core.game.node.scenery.SceneryBuilder.replace(lit, lit.transform(MorttonTemple.ALTAR_LIT))
            val move = MorttonTemple.altarMove(p)!!
            assertEquals(mapOf("use" to core.api.getItemName(ShadesOfMortton.OLIVE_OIL[1])), move["action"])
            assertEquals(core.api.getScenery(MorttonTemple.ALTAR)!!.definition.name, (move["target"] as Map<*, *>)["name"])
        }
    }
}
