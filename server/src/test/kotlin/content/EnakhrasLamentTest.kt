package content

import TestUtils
import content.data.Quests
import content.quest.enakhraslament.EnakhraListeners
import content.quest.enakhraslament.EnakhrasLament
import core.api.getVarbit
import core.api.inInventory
import core.api.setVarbit
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Enakhra's Lament: the statue, the doors, the four rooms, the wall and the Camulet, walked through their listeners. */
class EnakhrasLamentTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(EnakhrasLament())
            EnakhraListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.ENAKHRAS_LAMENT), stage)
    /** An interaction runs once the player has walked up: stand on the nearest open tile that reaches the object. */
    private fun reach(p: Player, s: Scenery): Scenery {
        val l = s.location
        val around = (-3..3).flatMap { dx -> (-3..3).map { dy -> l.transform(dx, dy, 0) } }.filter { it != l }.sortedBy { it.getDistance(l) }
            .filter { val path = Pathfinder.find(it, s); path.isSuccessful && !path.isMoveNear && path.points.size <= 1 }
        p.location = around.firstOrNull { !RegionManager.isClipped(it) } ?: around.first()
        return s
    }
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location) {
        InteractionListeners.run(Item(item), reach(p, Scenery(scenery, loc)), IntType.SCENERY, p)
        TestUtils.advanceTicks(4, false)
    }
    private fun op(p: Player, scenery: Int, loc: Location, option: String) {
        InteractionListeners.run(scenery, IntType.SCENERY, option, p, reach(p, Scenery(scenery, loc)))
        TestUtils.advanceTicks(4, false)
    }

    @Test
    fun lazim_takes_the_first_block_of_sandstone() {
        TestUtils.getMockPlayer("el-stone").use { p ->
            stage(p, 10)
            p.inventory.add(Item(Items.SANDSTONE_10KG_6977))
            core.game.dialogue.DialogueLabeller.open(p, content.quest.enakhraslament.LazimStatueDialogue(), core.game.node.entity.npc.NPC(EnakhrasLament.LAZIM, p.location))
            // "I have some sandstone for you!", "Well, hand it over, then.", then the blocks' menu: the 10 kg block
            for (b in listOf(0, 0, 1, 0)) { if (p.dialogueInterpreter.dialogue != null) { p.dialogueInterpreter.handle(0, if (b == 0) 0 else b + 1); TestUtils.advanceTicks(2, false) } }
            assertEquals(10, core.api.getVarbit(p, EnakhrasLament.VB_CARRYING))
        }
    }

    @Test
    fun lazim_starts_the_quest_at_varbit_10() {
        TestUtils.getMockPlayer("enakhra-start").use { p ->
            listOf(Skills.CRAFTING to 50, Skills.FIREMAKING to 45, Skills.PRAYER to 43, Skills.MAGIC to 39).forEach { (s, l) -> p.skills.setStaticLevel(s, l); p.skills.setLevel(s, l) }
            startQuest(p, Quests.ENAKHRAS_LAMENT)
            assertEquals(EnakhrasLament.STARTED, EnakhrasLament.stage(p))
            assertEquals(EnakhrasLament.STARTED, getVarbit(p, EnakhrasLament.VARBIT))
        }
    }

    @Test
    fun the_chiselled_base_and_body_build_the_statue_on_the_flat_ground() {
        TestUtils.getMockPlayer("enakhra-statue").use { p ->
            stage(p, EnakhrasLament.STARTED)
            p.inventory.add(Item(Items.CHISEL_1755), Item(Items.SANDSTONE_32KG_6986))
            InteractionListeners.run(Item(Items.CHISEL_1755), p.inventory.getItem(Item(Items.SANDSTONE_32KG_6986)), IntType.ITEM, p)
            assertTrue(inInventory(p, Items.SANDSTONE_BASE_6988))
            val statue = Location.create(3189, 2925, 0)
            useOn(p, Items.SANDSTONE_BASE_6988, EnakhraListeners.STATUE, statue)
            assertEquals(1, getVarbit(p, EnakhrasLament.VB_STATUE))
            p.inventory.add(Item(Items.SANDSTONE_BODY_6987))
            useOn(p, Items.SANDSTONE_BODY_6987, EnakhraListeners.STATUE, statue)
            useOn(p, Items.CHISEL_1755, EnakhraListeners.STATUE, statue)
            assertEquals(3, getVarbit(p, EnakhrasLament.VB_STATUE))
        }
    }

    @Test
    fun a_big_sandstone_block_splits_for_lazim() {
        TestUtils.getMockPlayer("enakhra-split").use { p ->
            p.inventory.add(Item(Items.CHISEL_1755), Item(Items.SANDSTONE_10KG_6977))
            InteractionListeners.run(Item(Items.CHISEL_1755), p.inventory.getItem(Item(Items.SANDSTONE_10KG_6977)), IntType.ITEM, p)
            assertEquals(2, p.inventory.getAmount(Items.SANDSTONE_5KG_6975))
        }
    }

    @Test
    fun the_statues_last_limb_comes_off_without_a_choice() {
        // round 4: with one limb left the choice box had one option, which opens nothing, and the right leg stayed on
        TestUtils.getMockPlayer("enakhra-last-limb").use { p ->
            stage(p, EnakhrasLament.IN_TEMPLE)
            for (vb in intArrayOf(EnakhrasLament.VB_LEFT_ARM, EnakhrasLament.VB_RIGHT_ARM, EnakhrasLament.VB_LEFT_LEG)) setVarbit(p, vb, 1)
            p.inventory.add(Item(Items.CHISEL_1755))
            useOn(p, Items.CHISEL_1755, 10970, Location.create(3129, 9325, 0))
            assertEquals(1, getVarbit(p, EnakhrasLament.VB_RIGHT_LEG))
            assertTrue(inInventory(p, Items.STONE_RIGHT_LEG_7000))
        }
    }

    @Test
    fun a_limb_opens_its_own_door_only() {
        TestUtils.getMockPlayer("enakhra-limbs").use { p ->
            stage(p, EnakhrasLament.IN_TEMPLE)
            p.inventory.add(Item(Items.STONE_LEFT_LEG_6999))
            op(p, 11066, Location.create(3126, 9337, 0), "open") // north door wants the right arm
            assertFalse(getVarbit(p, EnakhrasLament.VB_RIGHT_ARM_LOCK) == 1)
            op(p, 11068, Location.create(3079, 9334, 0), "open")
            assertEquals(1, getVarbit(p, EnakhrasLament.VB_LEFT_LEG_LOCK))
            assertFalse(inInventory(p, Items.STONE_LEFT_LEG_6999))
        }
    }

    @Test
    fun six_braziers_each_take_their_own_fuel_and_four_rooms_open_the_barrier() {
        TestUtils.getMockPlayer("enakhra-rooms").use { p ->
            stage(p, EnakhrasLament.PUZZLES)
            setVarbit(p, EnakhrasLament.VB_BLOOD, 1, true)
            setVarbit(p, EnakhrasLament.VB_ICE, 1, true)
            setVarbit(p, EnakhrasLament.VB_SMOKE, 1, true)
            p.inventory.add(Item(Items.TINDERBOX_590), Item(Items.OAK_LOGS_1521))
            useOn(p, Items.OAK_LOGS_1521, 11011, EnakhraListeners.BRAZIER_TILES[0]) // the south-west one wants plain logs
            assertEquals(0, getVarbit(p, EnakhrasLament.VB_BRAZIERS[0]))
            for (i in 0 until 6) {
                p.inventory.add(Item(EnakhraListeners.BRAZIER_FUEL[i]))
                useOn(p, EnakhraListeners.BRAZIER_FUEL[i], 11011 + i, EnakhraListeners.BRAZIER_TILES[i])
                assertEquals(1, getVarbit(p, EnakhrasLament.VB_BRAZIERS[i]))
            }
            assertEquals(1, getVarbit(p, EnakhrasLament.VB_SHADOW))
            assertEquals(EnakhrasLament.TOP_FLOOR, EnakhrasLament.stage(p))
        }
    }

    @Test
    fun the_wall_takes_three_trimmed_loads() {
        TestUtils.getMockPlayer("enakhra-wall").use { p ->
            stage(p, EnakhrasLament.HELPING)
            p.inventory.add(Item(Items.CHISEL_1755))
            val wall = Location.create(3105, 9291, 1)
            repeat(3) {
                op(p, 11040, Location.create(3108, 9295, 1), "take-rock")
                useOn(p, Items.SANDSTONE_5KG_6975, 11027, wall)
                assertEquals(1, getVarbit(p, EnakhrasLament.VB_WALL_TRIM))
                useOn(p, Items.CHISEL_1755, 11027, wall)
            }
            assertEquals(3, getVarbit(p, EnakhrasLament.VB_WALL))
        }
    }

    @Test
    fun the_camulet_has_four_shared_charges_and_dung_restores_them() {
        TestUtils.getMockPlayer("enakhra-camulet").use { p ->
            setVarbit(p, EnakhrasLament.VB_CAMULET_USED, 4, true)
            assertEquals(0, EnakhrasLament.camuletCharges(p))
            p.inventory.add(Item(EnakhrasLament.CAMULET), Item(Items.UGTHANKI_DUNG_4601))
            InteractionListeners.run(p.inventory.getItem(Item(Items.UGTHANKI_DUNG_4601)), p.inventory.getItem(Item(EnakhrasLament.CAMULET)), IntType.ITEM, p)
            assertEquals(4, EnakhrasLament.camuletCharges(p))
            assertTrue(inInventory(p, Items.BUCKET_1925))
        }
    }

    /** Branches that stopped right above the label they lead to (a label is a stage of its own) now run on into it. */
    @org.junit.jupiter.api.Test
    fun the_talks_that_stopped_short_now_run_on() {
        TestUtils.getMockPlayer("enakhraslame-runon").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.enakhraslament.LazimStatueDialogue() }, "give1" to "given", "check_head" to "look", "right_3" to "right", "choose_head" to "whose"))
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.enakhraslament.PentynDialogue() }, "k_inedible" to "rejected"))
        }
    }
}
