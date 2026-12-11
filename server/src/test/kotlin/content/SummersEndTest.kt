package content

import TestUtils
import content.data.Quests
import content.quest.summersend.*
import core.api.getVarbit
import core.api.inInventory
import core.api.setVarbit
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Summer's End: the stage's varbit, the cave mouth, the corpse's tools between the worlds, the ring in the rubble, the rewards. */
class SummersEndTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(SummersEnd())
            QuestRepository.register(content.quest.spiritofsummer.SpiritOfSummer())
            SummersEndListeners().defineListeners()
        }
    }

    /** The repository's setter alone leaves the varbit behind: the quest's own updateVarps carries it, as its setStage does. */
    private fun stage(p: Player, stage: Int) {
        val quest = p.questRepository.getQuest(Quests.SUMMERS_END)
        p.questRepository.setStageNonmonotonic(quest, stage)
        quest.updateVarps(p)
    }
    /** The option's handler, run as it is when the player has walked to the scenery (the walk itself is the engine's). */
    private fun click(p: Player, id: Int, option: String, loc: Location) {
        InteractionListeners.get(id, IntType.SCENERY.ordinal, option)!!.invoke(p, Scenery(id, loc))
        TestUtils.advanceTicks(5, false)
    }

    @Test
    fun the_stage_is_the_varbit_and_complete_is_35() {
        TestUtils.getMockPlayer("se-varbit").use { p ->
            stage(p, SummersEnd.LURE)
            assertEquals(SummersEnd.LURE, getVarbit(p, SummersEnd.VARBIT))
            stage(p, SummersEnd.COMPLETE)
            assertEquals(SummersEnd.VARBIT_COMPLETE, getVarbit(p, SummersEnd.VARBIT))
        }
    }

    @Test
    fun the_cave_mouth_collapses_with_a_pickaxe_only_while_luring() {
        TestUtils.getMockPlayer("se-collapse").use { p ->
            p.skills.setStaticLevel(Skills.MINING, 45)
            p.skills.setLevel(Skills.MINING, 45)
            p.inventory.add(Item(Items.BRONZE_PICKAXE_1265))
            val mouth = Location.create(3209, 3780, 0)
            click(p, BeastRealm.ENTRANCE_OPEN, "collapse", mouth)
            assertEquals(0, getVarbit(p, SummersEnd.VARBIT_CAVE))
            stage(p, SummersEnd.LURE)
            click(p, BeastRealm.ENTRANCE_OPEN, "collapse", mouth)
            assertEquals(1, getVarbit(p, SummersEnd.VARBIT_CAVE))
        }
    }

    @Test
    fun the_corpse_gives_its_tools_in_one_world_then_the_other() {
        TestUtils.getMockPlayer("se-corpse").use { p ->
            val real = Location.create(2885, 4375, 2)
            click(p, BeastRealm.CORPSE, "loot", real)
            assertTrue(inInventory(p, Items.SPADE_952))
            assertTrue(inInventory(p, Items.MITHRIL_AXE_1355))
            p.inventory.clear()
            click(p, BeastRealm.CORPSE, "loot", real)
            assertFalse(inInventory(p, Items.SPADE_952))
        }
    }

    @Test
    fun the_rubble_returns_a_lost_ring_once_the_quest_is_under_way() {
        TestUtils.getMockPlayer("se-rubble").use { p ->
            click(p, SummersEndListeners.RUBBLE, "search", SummersEndListeners.RUBBLE_TILE)
            assertFalse(inInventory(p, Items.JENNICAS_RING_13566))
            stage(p, SummersEnd.LURE)
            click(p, SummersEndListeners.RUBBLE, "search", SummersEndListeners.RUBBLE_TILE)
            assertTrue(inInventory(p, Items.JENNICAS_RING_13566))
        }
    }

    @Test
    fun pyres_outside_the_realm_only_warn_of_smoke() {
        TestUtils.getMockPlayer("se-smoke").use { p ->
            p.inventory.add(Item(Items.CURSED_WILLOW_LOGS_13756))
            InteractionListeners.get(Items.CURSED_WILLOW_LOGS_13756, BeastRealm.FIRE_PIT, IntType.SCENERY.ordinal)!!.invoke(p, Item(Items.CURSED_WILLOW_LOGS_13756), Scenery(BeastRealm.FIRE_PIT, Location.create(2893, 4388, 2)))
            assertTrue(inInventory(p, Items.CURSED_WILLOW_LOGS_13756))
        }
    }

    @Test
    fun the_quest_rewards_its_2009_experience() {
        TestUtils.getMockPlayer("se-reward").use { p ->
            stage(p, SummersEnd.DESTROYED)
            val before = p.skills.getExperience(Skills.FIREMAKING)
            p.questRepository.getQuest(Quests.SUMMERS_END).finish(p)
            assertTrue(p.skills.getExperience(Skills.FIREMAKING) - before >= 15000.0)
            assertEquals(SummersEnd.VARBIT_COMPLETE, getVarbit(p, SummersEnd.VARBIT))
            setVarbit(p, SummersEnd.VARBIT_CAVE, 0)
        }
    }

    @Test
    fun the_blessed_ring_passes_the_weak_and_invisible_portals_and_gives_their_experience_once() {
        TestUtils.getMockPlayer("se-weak").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.SPIRIT_OF_SUMMER), 100)
            p.skills.setStaticLevel(Skills.THIEVING, 60)
            p.skills.setLevel(Skills.THIEVING, 60)
            val rogues = content.quest.spiritofsummer.SpiritRealm.PORTALS.single { it.key == "rogues-castle" }
            fun ring() { content.quest.spiritofsummer.SpiritRealm.operateRing(p); TestUtils.advanceTicks(10, false) }

            p.location = rogues.real
            ring()
            assertEquals(rogues.real, p.location, "the unblessed ring took the player through")

            stage(p, SummersEnd.COMPLETE)
            val before = p.skills.getExperience(Skills.THIEVING)
            ring()
            assertEquals(rogues.realm.transform(0, 1, 0), p.location)
            assertTrue(content.quest.spiritofsummer.SpiritRealm.inRealm(p))
            val gained = p.skills.getExperience(Skills.THIEVING) - before
            assertTrue(gained > 0.0, "no experience for the first pass")
            ring()
            assertEquals(rogues.real.transform(0, 1, 0), p.location)
            p.location = rogues.real
            ring()
            assertEquals(gained, p.skills.getExperience(Skills.THIEVING) - before, "experience again on a second pass")
        }
    }
}
