package content

import TestUtils
import content.data.Quests
import content.skill.slayer.SlayerEquipmentFlags
import content.quest.smokingkills.AliCatDialogue
import content.quest.smokingkills.Cave
import content.quest.smokingkills.CatolaxDialogue
import content.quest.smokingkills.SmokingKills
import content.quest.smokingkills.SmokingKillsListeners
import content.quest.smokingkills.SumonaQuestDialogue
import core.api.addItem
import core.api.finishQuest
import core.api.getAttribute
import core.api.getVarbit
import core.api.inInventory
import core.api.isQuestComplete
import core.api.setAttribute
import core.api.startQuest
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import content.skill.slayer.PointsRate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Smoking Kills: the stages its well, tomb, earmuffs and barrier move through, and what the end pays. */
class SmokingKillsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(SmokingKills())
            SmokingKillsListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.SMOKING_KILLS), stage)

    /** The option's handler, run as it is when the player has walked to the scenery (the walk itself is the engine's). */
    private fun click(p: Player, scenery: Scenery, option: String) {
        InteractionListeners.get(scenery.id, IntType.SCENERY.ordinal, option)!!.invoke(p, scenery)
    }

    @Test
    fun the_stage_is_two_fifths_of_the_cache_varbit_from_start_to_finish() {
        TestUtils.getMockPlayer("sk-start").use { p ->
            for (q in arrayOf(Quests.THE_RESTLESS_GHOST, Quests.ICTHLARINS_LITTLE_HELPER)) p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(q), 100)
            p.skills.setStaticLevel(Skills.SLAYER, 35)
            p.skills.setStaticLevel(Skills.CRAFTING, 25)
            p.properties.combatLevel = 85
            startQuest(p, Quests.SMOKING_KILLS)
            assertEquals(SmokingKills.STARTED, SmokingKills.stage(p))
            assertEquals(10, getVarbit(p, SmokingKills.VARBIT))
            SmokingKills.setStage(p, SmokingKills.ALI_CAT)
            assertEquals(20, getVarbit(p, SmokingKills.VARBIT))
            SmokingKills.setStage(p, SmokingKills.MISTRESS_DEAD)
            assertEquals(200, getVarbit(p, SmokingKills.VARBIT))
            finishQuest(p, Quests.SMOKING_KILLS)
            assertEquals(250, getVarbit(p, SmokingKills.VARBIT))
            assertTrue(isQuestComplete(p, Quests.SMOKING_KILLS))
            assertEquals(1, p.questRepository.points)
            assertTrue(p.skills.getExperience(Skills.SLAYER) >= 5000.0)
            assertTrue(inInventory(p, SmokingKills.MASKED_EARMUFFS))
        }
    }

    @Test
    fun every_dialogue_opens_at_every_stage() {
        TestUtils.getMockPlayer("sk-talk").use { p ->
            for (s in intArrayOf(0, 4, 8, 20, 30, 40, 60, 70, 80, 100)) {
                stage(p, s)
                DialogueLabeller.open(p, SumonaQuestDialogue(), NPC(SmokingKillsListeners.SUMONA, p.location))
                DialogueLabeller.open(p, AliCatDialogue(), NPC(SmokingKillsListeners.ALI_CAT_NPC, p.location))
                DialogueLabeller.open(p, CatolaxDialogue(), NPC(SmokingKillsListeners.CATOLAX, p.location))
            }
        }
    }

    @Test
    fun the_tomb_opens_only_once_the_ali_cat_has_spoken_and_its_pickaxe_is_taken_once() {
        TestUtils.getMockPlayer("sk-tomb").use { p ->
            val door = Scenery(SmokingKillsListeners.SEALED_DOOR, SmokingKillsListeners.ULLEK_DOOR)
            p.location = SmokingKillsListeners.OUTSIDE_TOMB
            stage(p, SmokingKills.ALI_CAT)
            click(p, door, "search")
            assertEquals(SmokingKills.ALI_CAT, SmokingKills.stage(p))
            stage(p, SmokingKills.FIND_CATOLAX)
            click(p, door, "search")
            assertEquals(SmokingKills.IN_TOMB, SmokingKills.stage(p))
            click(p, Scenery(31327, Location(3485, 9234, 0)), "search")
            assertTrue(inInventory(p, SmokingKills.STEEL_PICKAXE))
            assertEquals(1, getVarbit(p, SmokingKills.VB_PICKAXE))
        }
    }

    @Test
    fun levers_disarm_their_half_of_the_middle_path() {
        TestUtils.getMockPlayer("sk-lever").use { p ->
            assertEquals(0, SmokingKillsListeners.floorTrap(Location(3487, 9245, 0)))
            assertEquals(1, SmokingKillsListeners.floorTrap(Location(3488, 9252, 0)))
            assertEquals(-1, SmokingKillsListeners.floorTrap(Location(3487, 9249, 0)))
            assertFalse(SmokingKillsListeners.floorDisarmed(p, 0))
            click(p, Scenery(31357, Location(3480, 9260, 0)), "pull")
            assertTrue(SmokingKillsListeners.floorDisarmed(p, 0))
            assertFalse(SmokingKillsListeners.floorDisarmed(p, 1))
            click(p, Scenery(31357, Location(3495, 9260, 0)), "pull")
            assertTrue(SmokingKills.bothLevers(p))
        }
    }

    @Test
    fun earmuffs_and_a_face_mask_join_only_after_catolax_and_count_as_both() {
        TestUtils.getMockPlayer("sk-muffs").use { p ->
            p.skills.setStaticLevel(Skills.CRAFTING, 25)
            setAttribute(p, "slayer-manager", content.skill.slayer.SlayerManager()) // attached at login in game
            addItem(p, SmokingKills.EARMUFFS)
            addItem(p, SmokingKills.FACE_MASK)
            stage(p, SmokingKills.IN_TOMB)
            InteractionListeners.run(Item(SmokingKills.EARMUFFS), Item(SmokingKills.FACE_MASK), IntType.ITEM, p)
            assertFalse(inInventory(p, SmokingKills.MASKED_EARMUFFS))
            stage(p, SmokingKills.LEARNED)
            InteractionListeners.run(Item(SmokingKills.EARMUFFS), Item(SmokingKills.FACE_MASK), IntType.ITEM, p)
            assertTrue(inInventory(p, SmokingKills.MASKED_EARMUFFS))
            p.inventory.clear()
            p.equipment.replace(Item(SmokingKills.MASKED_EARMUFFS), 0)
            assertTrue(SmokingKills.protectedHead(p))
            assertTrue(SlayerEquipmentFlags.hasEarmuffs(p) && SlayerEquipmentFlags.hasFaceMask(p))
        }
    }

    @Test
    fun a_banshee_voice_opens_the_barrier_and_the_fight() {
        TestUtils.getMockPlayer("sk-barrier").use { p ->
            val barrier = Scenery(SmokingKillsListeners.WAVERING_BARRIER, Location(3355, 9428, 0))
            p.location = Location(3358, 9427, 0)
            stage(p, SmokingKills.IN_DUNGEON)
            click(p, barrier, "pass")
            assertEquals(SmokingKills.IN_DUNGEON, SmokingKills.stage(p))
            addItem(p, SmokingKills.BANSHEE_VOICE)
            click(p, barrier, "pass")
            assertEquals(SmokingKills.MISTRESS, SmokingKills.stage(p))
            assertFalse(inInventory(p, SmokingKills.BANSHEE_VOICE))
        }
    }

    @Test
    fun a_cave_is_its_guardians_until_the_guardian_is_dead() {
        TestUtils.getMockPlayer("sk-cave").use { p ->
            assertEquals(Cave.KURASK, Cave.nearest(Location(3276, 4372, 0)))
            assertEquals(Cave.TUROTH, Cave.nearest(Location(3082, 4334, 0)))
            assertFalse(Cave.BASILISK.dead(p))
            setAttribute(p, SmokingKills.ATTR_BOSSES, 1 shl Cave.BASILISK.ordinal)
            assertTrue(Cave.BASILISK.dead(p))
            assertEquals(2, getAttribute(p, SmokingKills.ATTR_BOSSES, 0))
        }
    }

    @Test
    fun points_are_halved_until_the_quest_is_done() {
        TestUtils.getMockPlayer("sk-points").use { p ->
            p.details.accountInfo.joinDate = java.sql.Timestamp.valueOf("2027-01-01 00:00:00") // an account, not a bot
            assertEquals(10, PointsRate.of(p, 20))
            finishQuest(p, Quests.SMOKING_KILLS)
            assertEquals(20, PointsRate.of(p, 20))
        }
    }
}
