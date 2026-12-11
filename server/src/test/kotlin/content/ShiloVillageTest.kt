package content

import TestUtils
import content.data.Quests
import content.quest.shilovillage.*
import content.quest.junglepotion.JunglePotion
import content.quest.shilovillage.NazastaroolNPCBehavior
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery as SceneryObj

/** Shilo Village: the stage changes its objects make, the tomb's doors and guardians, and the rewards at the end. */
class ShiloVillageTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(ShiloVillage())
            QuestRepository.register(JunglePotion())
            ShiloVillageListeners().defineListeners()
            AhZaRhoonListeners().defineListeners()
            BerviriusTombListeners().defineListeners()
            RashiliyiaTombListeners().defineListeners()
        }
        const val MOUND = 2921; const val MOUND_Y = 2999
        val TOMB_BASE = Location(2880, 9472, 0)  // region 11668, Rashiliyia's tomb
    }

    private fun stage(p: Player) = getQuestStage(p, Quests.SHILO_VILLAGE)
    private fun setStage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.SHILO_VILLAGE), stage)
    private fun skill(p: Player, skill: Int, level: Int) { p.skills.setStaticLevel(skill, level); p.skills.setLevel(skill, level) }

    /** Clicks [option] on the object at [loc] (the real one if the map has it) from [stand], a walkable tile beside it: the listener runs once the walk there ends. */
    private fun click(p: Player, scenery: Int, loc: Location, option: String, stand: Location = Location(loc.x - 1, loc.y, loc.z)) {
        p.location = stand
        InteractionListeners.run(scenery, IntType.SCENERY, option, p, getScenery(loc)?.takeIf { it.id == scenery } ?: Scenery(scenery, loc))
        TestUtils.advanceTicks(6, false)
    }

    /** Uses [item] on the object at [loc] with the player standing on [stand] beside it. */
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location, stand: Location = Location(loc.x - 1, loc.y, loc.z)) {
        p.location = stand
        InteractionListeners.run(Item(item), getScenery(loc)?.takeIf { it.id == scenery } ?: Scenery(scenery, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(6, false)
    }

    /** Presses continue (0) or picks option [n] (1-based) on the open dialogue, in order; the interpreter passes button - 1 to the file. */
    private fun dialogue(p: Player, vararg buttons: Int) {
        for (b in buttons) { p.dialogueInterpreter.handle(0, if (b == 0) 0 else b + 1); TestUtils.advanceTicks(2, false) }
    }

    @Test
    fun the_mound_takes_the_spade_the_candle_and_the_rope_and_the_fissure_leads_down_to_ah_za_rhoon() {
        TestUtils.getMockPlayer("sh-mound").use { p ->
            setStage(p, ShiloVillage.SHILO_SHOW_BELT)
            skill(p, Skills.AGILITY, 32)
            p.inventory.add(Item(Items.SPADE_952), Item(Items.LIT_CANDLE_33), Item(Items.ROPE_954))
            val mound = Location(MOUND, MOUND_Y, 0)
            click(p, SceneryObj.MOUND_OF_EARTH_2217, mound, "look-at")
            assertEquals(ShiloVillage.SHILO_FOUND_MOUND, stage(p))
            useOn(p, Items.SPADE_952, SceneryObj.MOUND_OF_EARTH_2217, mound)
            TestUtils.advanceTicks(30, false)
            assertEquals(ShiloVillage.SHILO_DUG_MOUND, stage(p))
            useOn(p, Items.LIT_CANDLE_33, SceneryObj.FISSURE_2218, mound)
            dialogue(p, 0)
            assertEquals(ShiloVillage.SHILO_ILLUMINATED, stage(p))
            assertEquals(0, p.inventory.getAmount(Items.LIT_CANDLE_33))
            useOn(p, Items.ROPE_954, SceneryObj.FISSURE_2218, mound)
            dialogue(p, 0)
            assertEquals(ShiloVillage.SHILO_ROPED, stage(p))
            click(p, SceneryObj.FISSURE_2219, mound, "search")
            dialogue(p, 0, 1, 0)
            TestUtils.advanceTicks(12, false)
            assertEquals(ShiloVillage.SHILO_ENTER_CAVERN, stage(p))
            assertEquals(Location(2898, 9401, 0), p.location)
        }
    }

    @Test
    fun the_pommel_becomes_beads_and_the_beads_a_necklace_and_the_shard_a_key_once_the_bone_lock_is_known() {
        TestUtils.getMockPlayer("sh-craft").use { p ->
            setStage(p, ShiloVillage.SHILO_ENTER_BERVI)
            skill(p, Skills.CRAFTING, 20)
            p.inventory.add(Item(Items.CHISEL_1755), Item(Items.SWORD_POMMEL_623), Item(Items.BRONZE_WIRE_1794), Item(Items.BONE_SHARD_604))
            InteractionListeners.run(Item(Items.CHISEL_1755), Item(Items.SWORD_POMMEL_623), IntType.ITEM, p)
            dialogue(p, 0)
            assertEquals(1, p.inventory.getAmount(Items.BONE_BEADS_618))
            InteractionListeners.run(Item(Items.BRONZE_WIRE_1794), Item(Items.BONE_BEADS_618), IntType.ITEM, p)
            dialogue(p, 0)
            assertEquals(1, p.inventory.getAmount(Items.BEADS_OF_THE_DEAD_616))
            // the shard only becomes a key after the bone lock on the tomb door has been seen
            InteractionListeners.run(Item(Items.CHISEL_1755), Item(Items.BONE_SHARD_604), IntType.ITEM, p)
            assertEquals(0, p.inventory.getAmount(Items.BONE_KEY_605))
            click(p, SceneryObj.ANCIENT_DOOR_37438, Location(2916, 3091, 0), "search")
            assertTrue(getAttribute(p, ShiloVillage.ATTR_FOUND_RASHI_TOMB, false))
            InteractionListeners.run(Item(Items.CHISEL_1755), Item(Items.BONE_SHARD_604), IntType.ITEM, p)
            assertEquals(1, p.inventory.getAmount(Items.BONE_KEY_605))
        }
    }

    @Test
    fun the_tomb_door_the_gate_the_three_bones_and_the_three_nazastarools_lead_to_the_remains() {
        TestUtils.getMockPlayer("sh-tomb").use { p ->
            setStage(p, ShiloVillage.SHILO_ENTER_BERVI)
            p.equipment.replace(Item(Items.BEADS_OF_THE_DEAD_616), 2)  // the amulet slot
            click(p, SceneryObj.ANCIENT_DOOR_37442, Location(2916, 3091, 0), "enter")
            assertEquals(ShiloVillage.SHILO_UNLOCK_RASHI, stage(p))
            assertEquals(Location(2929, 9525, 0), p.location)
            val gate = TOMB_BASE.transform(48, 44, 0)
            click(p, SceneryObj.ANCIENT_METAL_GATE_2255, gate, "open", stand = gate.transform(0, 1, 0))
            assertEquals(ShiloVillage.SHILO_ENTER_W_BEADS, stage(p))
            val door = TOMB_BASE.transform(12, 8, 0)
            p.inventory.add(Item(Items.BONES_526, 3))
            repeat(3) { useOn(p, Items.BONES_526, SceneryObj.TOMB_DOORS_2246, door, stand = door.transform(0, -1, 0)) }
            assertEquals(3, getAttribute(p, ShiloVillage.ATTR_BONES_IN_DOOR, 0))
            assertEquals(0, p.inventory.getAmount(Items.BONES_526))
            click(p, SceneryObj.TOMB_DOORS_2249, door, "open", stand = door.transform(0, -1, 0))
            assertEquals(ShiloVillage.SHILO_UNLOCK_TOMB, stage(p))
            // the dolmen wakes Nazastarool; each form's death brings the next, the ghost leaves the remains
            p.location = TOMB_BASE.transform(14, 14, 0)
            val naz = NazastaroolNPCBehavior()
            // (each death's dialogue queues the next form with a strong script, which must run out before another dialogue can open)
            skill(p, Skills.HITPOINTS, 99); p.skills.lifepoints = 99
            naz.onDeathFinished(NPC(NPCs.NAZASTAROOL_507), p); dialogue(p, 0); TestUtils.advanceTicks(5, false)
            assertEquals(1, getAttribute(p, ShiloVillage.ATTR_DEFEATED_NAZA, 0))
            naz.onDeathFinished(NPC(NPCs.NAZASTAROOL_508), p); dialogue(p, 0); TestUtils.advanceTicks(5, false)
            assertEquals(2, getAttribute(p, ShiloVillage.ATTR_DEFEATED_NAZA, 0))
            naz.onDeathFinished(NPC(NPCs.NAZASTAROOL_509), p); dialogue(p, 0, 0)
            assertEquals(3, getAttribute(p, ShiloVillage.ATTR_DEFEATED_NAZA, 0))
            assertEquals(ShiloVillage.SHILO_DEFEAT_NAZA, stage(p))
            val remains = GroundItemManager.get(Items.RASHILIYIA_CORPSE_609, TOMB_BASE.transform(13, 15, 0), p)
            assertTrue(remains != null)
            InteractionListeners.run(Items.RASHILIYIA_CORPSE_609, IntType.GROUNDITEM, "take", p, remains!!)
            TestUtils.advanceTicks(3, false)
            assertEquals(ShiloVillage.SHILO_GET_CORPSE, stage(p))
            assertEquals(1, p.inventory.getAmount(Items.RASHILIYIA_CORPSE_609))
        }
    }

    @Test
    fun without_the_beads_the_queen_ambushes_whoever_enters() {
        TestUtils.getMockPlayer("sh-ambush").use { p ->
            setStage(p, ShiloVillage.SHILO_UNLOCK_RASHI)
            val hp = p.skills.lifepoints
            click(p, SceneryObj.ANCIENT_DOOR_37442, Location(2916, 3091, 0), "enter")
            TestUtils.advanceTicks(16, false)
            assertTrue(p.skills.lifepoints < hp)
            assertFalse(p.inventory.containsItem(Item(Items.RASHILIYIA_CORPSE_609)))
        }
    }

    @Test
    fun the_quest_needs_jungle_potion_crafting_20_and_agility_32() {
        TestUtils.getMockPlayer("sh-reqs").use { p ->
            val quest = p.questRepository.getQuest(Quests.SHILO_VILLAGE)
            assertFalse(quest.hasRequirements(p))
            finishQuest(p, Quests.JUNGLE_POTION)
            skill(p, Skills.CRAFTING, 20); skill(p, Skills.AGILITY, 32)
            assertTrue(quest.hasRequirements(p))
        }
    }

    @Test
    fun the_reward_is_two_points_crafting_xp_and_the_config_says_complete() {
        TestUtils.getMockPlayer("sh-done").use { p ->
            setStage(p, ShiloVillage.SHILO_GET_CORPSE)
            val points = p.questRepository.points
            val xp = p.skills.getExperience(Skills.CRAFTING)
            finishQuest(p, Quests.SHILO_VILLAGE)
            assertTrue(isQuestComplete(p, Quests.SHILO_VILLAGE))
            assertEquals(points + 2, p.questRepository.points)
            assertEquals(xp + 3875.0, p.skills.getExperience(Skills.CRAFTING), 0.01)
            assertEquals(15, getVarp(p, ShiloVillage.SHILO_STAGE_VARP))
        }
    }
}
