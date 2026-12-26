package content

import TestUtils
import content.data.Quests
import content.quest.asafirstresort.AsAFirstResort
import content.quest.asafirstresort.AsAFirstResortListeners
import core.api.addItem
import core.api.finishQuest
import core.api.getAttribute
import core.api.getVarbit
import core.api.inInventory
import core.api.startQuest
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

/** As a First Resort...: the stage drives the town's morphs, Seegud's stones and their fires, the gates and the shore. */
class AsAFirstResortTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(AsAFirstResort())
            AsAFirstResortListeners().defineListeners()
        }
        const val THERMAL = 4
        val THERMAL_PIT = Scenery(29180, Location(2579, 2865, 0))
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.AS_A_FIRST_RESORT), stage)
    /** Starts the quest on an account that meets its requirements: Zogre Flesh Eaters, 48 Hunter, 51 Firemaking, 58 Woodcutting. */
    private fun start(p: Player) {
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.ZOGRE_FLESH_EATERS), 100)
        p.skills.setStaticLevel(Skills.HUNTER, 48); p.skills.setStaticLevel(Skills.FIREMAKING, 51); p.skills.setStaticLevel(Skills.WOODCUTTING, 58)
        assertTrue(startQuest(p, Quests.AS_A_FIRST_RESORT))
    }
    /** Uses an item on a scenery the player stands beside, and waits out the walk and the action's lock. */
    private fun useOn(p: Player, item: Int, scenery: Scenery) {
        InteractionListeners.run(Item(item), scenery, IntType.SCENERY, p)
        TestUtils.advanceTicks(4, false)
    }

    @Test
    fun a_deadfall_you_set_takes_your_fever_grass() {
        // the kebbit step: "This isn't your trap!" on the player's own deadfall (the owner check ran the other way)
        TestUtils.getMockPlayer("afr-bait").use { p ->
            p.location = Location.create(2550, 2859, 0)
            addItem(p, Items.KNIFE_946); addItem(p, Items.LOGS_1511); addItem(p, Items.FEVER_GRASS_12574)
            val boulder = core.api.getScenery(Location.create(2549, 2860, 0))!!
            content.skill.hunter.HunterManager().login(p) // what a login gives every player
            val hunter = content.skill.hunter.HunterManager.getInstance(p)
            hunter.register(content.skill.hunter.Traps.DEAD_FALL, boulder, boulder.transform(28937))
            val wrapper = hunter.traps.last()
            content.skill.hunter.HunterPlugin.HuntingItemUseWithHandler().handle(core.game.interaction.NodeUsageEvent(p, 0, Item(Items.FEVER_GRASS_12574), wrapper.`object`))
            assertTrue(wrapper.isBaited)
            assertFalse(inInventory(p, Items.FEVER_GRASS_12574))
        }
    }

    @Test
    fun the_stage_drives_chargurrs_spit_and_the_opening() {
        TestUtils.getMockPlayer("afr-stage").use { p ->
            start(p)
            assertEquals(AsAFirstResort.TESS, AsAFirstResort.stage(p))
            AsAFirstResort.setStage(p, AsAFirstResort.SPIT_BUILT)
            assertEquals(1, getVarbit(p, AsAFirstResort.VB_SPIT))
            assertEquals(1, getVarbit(p, AsAFirstResort.VB_FIRE))
            AsAFirstResort.setStage(p, AsAFirstResort.FIRE_LIT)
            assertEquals(3, getVarbit(p, AsAFirstResort.VB_SPIT))
            assertEquals(2, getVarbit(p, AsAFirstResort.VB_FIRE))
            assertEquals(0, getVarbit(p, AsAFirstResort.VB_OPEN))
            finishQuest(p, Quests.AS_A_FIRST_RESORT)
            assertEquals(1, getVarbit(p, AsAFirstResort.VB_OPEN))
            assertEquals(AsAFirstResort.VARBIT_COMPLETE, getVarbit(p, AsAFirstResort.VARBIT))
            AsAFirstResort.VB_POOLS.forEach { assertEquals(3, getVarbit(p, it)) }
        }
    }

    /** "Unlocked after clearing the insects from the spa pools" (the wiki); an account past them has it at its next login. */
    @Test
    fun clearing_the_pools_unlocks_shaping_up() {
        TestUtils.getMockPlayer("afr-music").use { p ->
            start(p)
            AsAFirstResort.setStage(p, AsAFirstResort.SWAPPED)
            assertFalse(p.musicPlayer.hasUnlocked(468))
            AsAFirstResort.setStage(p, AsAFirstResort.BUGS_CLEARED)
            assertTrue(p.musicPlayer.hasUnlocked(468))
        }
        TestUtils.getMockPlayer("afr-music2").use { p ->
            stage(p, AsAFirstResort.COMPLETE)
            p.questRepository.syncronizeTab(p) // what a login does
            assertTrue(p.musicPlayer.hasUnlocked(468))
        }
    }

    @Test
    fun the_childrens_swap_never_keeps_a_stone_and_the_helper_gets_each_answer() {
        TestUtils.getMockPlayer("afr-stones").use { p ->
            val key = AsAFirstResort.stones(p)
            for (s in 0 until 5) assertTrue(key[s] != AsAFirstResort.SEEGUD_MEANING[s])
            assertEquals(key.toList(), AsAFirstResort.stones(p).toList())
            AsAFirstResort.writeAnswers(p)
            val thermal = getAttribute(p, AsAFirstResort.answerAttr(THERMAL), "")
            assertEquals("eucalyptus logs, " + AsAFirstResort.FUEL_NAMES[key[2]], thermal)
        }
    }

    @Test
    fun seeguds_own_key_fails_and_the_swapped_key_clears_the_thermal_bath() {
        TestUtils.getMockPlayer("afr-fires").use { p ->
            start(p)
            stage(p, AsAFirstResort.STONES_TOLD)
            addItem(p, Items.TINDERBOX_590)
            addItem(p, Items.EUCALYPTUS_LOGS_12581, 2)
            addItem(p, Items.TANSYMUM_12576)
            p.location = Location(2579, 2864, 0)
            useOn(p, Items.EUCALYPTUS_LOGS_12581, THERMAL_PIT)
            useOn(p, Items.TANSYMUM_12576, THERMAL_PIT)
            useOn(p, Items.TINDERBOX_590, THERMAL_PIT)
            assertEquals(AsAFirstResort.MISCHIEF, AsAFirstResort.stage(p))
            p.dialogueInterpreter.close() // the laughing child's dialogue
            TestUtils.advanceTicks(4, false) // the failed fire dies out

            stage(p, AsAFirstResort.SWAPPED)
            val plant = AsAFirstResort.FUEL[AsAFirstResort.stones(p)[2]]
            addItem(p, plant)
            useOn(p, Items.EUCALYPTUS_LOGS_12581, THERMAL_PIT)
            useOn(p, plant, THERMAL_PIT)
            useOn(p, Items.TINDERBOX_590, THERMAL_PIT)
            assertEquals(3, getVarbit(p, AsAFirstResort.VB_POOLS[THERMAL]))
        }
    }

    @Test
    fun the_bank_opens_when_the_quest_starts_for_a_new_account() {
        TestUtils.getMockPlayer("afr-bank").use { p ->
            val banker = Scenery(29085, Location(2555, 2837, 0))
            assertTrue(AsAFirstResort.bankClosed(p, banker))
            start(p)
            assertFalse(AsAFirstResort.bankClosed(p, banker))
            assertFalse(AsAFirstResort.platypusPets(p))
        }
    }

    @Test
    fun a_platypus_released_at_the_shore_counts_and_swims_there() {
        TestUtils.getMockPlayer("afr-shore").use { p ->
            start(p)
            stage(p, AsAFirstResort.TESS_TAUGHT)
            p.location = Location(2612, 2863, 0)
            addItem(p, Items.PLATYPUS_12547)
            useOn(p, Items.PLATYPUS_12547, Scenery(29112, Location(2612, 2862, 0)))
            assertFalse(inInventory(p, Items.PLATYPUS_12547))
            assertEquals(1, getAttribute(p, AsAFirstResort.ATTR_RELEASED, 0))
            assertEquals(1, getVarbit(p, AsAFirstResort.VB_RELEASED[0]))
        }
    }

    @Test
    fun the_helper_serves_a_pools_missing_fuels_then_the_tinderbox() {
        TestUtils.getMockPlayer("afr-pool").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.AS_A_FIRST_RESORT), AsAFirstResort.SWAPPED)
            val pool = AsAFirstResort.POOL_KEYS.indexOf("thermal")
            val want = AsAFirstResort.wanted(pool, AsAFirstResort.stones(p))
            val fuels = AsAFirstResort.FUEL.indices.filter { want and (1 shl it) != 0 }.map { AsAFirstResort.FUEL[it] }
            val clicks = AsAFirstResort.poolClicks(p, "thermal")!!
            assertEquals(fuels + org.rs09.consts.Items.TINDERBOX_590, clicks.map { it["use"] })
            assertEquals(listOf(2579, 2865), listOf(clicks[0]["x"], clicks[0]["y"]))
            // one fuel already in: only the rest, then the tinderbox
            core.api.setAttribute(p, AsAFirstResort.pitAttr(pool), 1 shl AsAFirstResort.FUEL.indexOf(fuels[0]))
            assertEquals(fuels.drop(1) + org.rs09.consts.Items.TINDERBOX_590, AsAFirstResort.poolClicks(p, "thermal")!!.map { it["use"] })
        }
    }

    @Test
    fun the_kebbit_hunt_sets_and_baits_the_trap_before_the_grass_and_fetches_a_far_kebbit_first() {
        TestUtils.getMockPlayer("afr-kebbits").use { p ->
            stage(p, AsAFirstResort.TESS_TAUGHT)
            p.location = Location.create(2551, 2860, 0)
            // the boulder beside the salt-water spring (28935 on the live map; the test map may not read this square)
            if (core.api.getScenery(Location.create(2549, 2860, 0))?.id != 28935) core.game.node.scenery.SceneryBuilder.add(Scenery(28935, Location.create(2549, 2860, 0), 10, 0))
            content.skill.hunter.HunterManager().login(p) // what logging in attaches
            fun move() = AsAFirstResortListeners.kebbitMove(p)!!
            fun action() = move()["action"]
            fun target() = move()["target"] as Map<*, *>
            val boulder = core.api.getScenery(Location.create(2549, 2860, 0))!!
            fun setTrap() {
                val set = Scenery(content.skill.hunter.Traps.DEAD_FALL.settings.objectIds[0], boulder.location, boulder.type, boulder.rotation)
                content.skill.hunter.HunterManager.getInstance(p).traps.add(content.skill.hunter.TrapWrapper(p, content.skill.hunter.Traps.DEAD_FALL, set))
            }
            // the map's own kebbits out of the way: each case places its own
            core.game.world.map.RegionManager.getLocalNPCs(Location.create(2549, 2860, 0), 40).filter { it.id in AsAFirstResort.KEBBIT_NPCS }.forEach { it.clear() }
            // a kebbit in the lure's reach of the boulder: to the boulder, the trap, its bait, then the grass, then the wait
            val near = core.game.node.entity.npc.NPC(AsAFirstResort.KEBBIT_NPCS[0], Location.create(2552, 2862, 0)).also { it.isWalks = false; it.init() }
            try {
                assertEquals(mapOf("travel" to true), action())
                val side = Location.create(target()["x"] as Int, target()["y"] as Int, 0)
                assertTrue(side.getDistance(boulder.location) <= 1.5 && core.game.world.map.RegionManager.isTeleportPermitted(side), "$side")
                p.location = side
                assertEquals(mapOf("option" to "Set-trap"), action())
                setTrap()
                assertEquals(mapOf("use" to "Fever grass"), action())
                content.skill.hunter.HunterManager.getInstance(p).traps.single().isBaited = true
                p.equipment.replace(Item(Items.RUNE_SCIMITAR_1333), core.api.EquipmentSlot.WEAPON.ordinal)
                assertEquals(mapOf("item" to "Rune scimitar", "option" to "Remove"), action())
                p.equipment.replace(null, core.api.EquipmentSlot.WEAPON.ordinal)
                assertEquals(mapOf("use" to "Tinderbox", "on" to "Fever grass"), action())
                p.equipment.replace(Item(Items.SMOULDERING_FEVER_GRASS_12578), core.api.EquipmentSlot.WEAPON.ordinal)
                assertEquals(mapOf("wait" to true), action())
            } finally { near.clear() }
            // a kebbit far from any boulder: fetched with the grass unlit and the trap not yet set, lit in its reach
            content.skill.hunter.HunterManager.getInstance(p).traps.clear()
            p.equipment.replace(null, core.api.EquipmentSlot.WEAPON.ordinal)
            val far = core.game.node.entity.npc.NPC(AsAFirstResort.KEBBIT_NPCS[1], Location.create(2549, 2879, 0)).also { it.isWalks = false; it.init() }
            try {
                assertEquals(mapOf("travel" to true), action())
                assertEquals(2879, target()["y"])
                p.location = Location.create(2549, 2876, 0)
                assertEquals(mapOf("use" to "Tinderbox", "on" to "Fever grass"), action())
                p.equipment.replace(Item(Items.SMOULDERING_FEVER_GRASS_12578), core.api.EquipmentSlot.WEAPON.ordinal)
                // lit: led to the nearest deadfall boulder (the tile beside it), where the trap comes next
                assertEquals(mapOf("travel" to true), action())
                val to = Location.create(target()["x"] as Int, target()["y"] as Int, 0)
                assertTrue((-1..1).any { dx -> (-1..1).any { dy -> core.api.getScenery(to.transform(dx, dy, 0))?.id?.let { it in content.skill.hunter.Traps.DEAD_FALL.settings.nodeIds } == true } }, "$to")
            } finally { far.clear() }
            // all four caught: nothing more to do
            AsAFirstResort.VB_KEBBITS.forEach { core.api.setVarbit(p, it, 1) }
            assertEquals(null, AsAFirstResortListeners.kebbitMove(p))
        }
    }

    @Test
    fun the_bird_hunt_fetches_a_bird_lays_the_snare_by_it_then_lights_the_tansymum() {
        TestUtils.getMockPlayer("afr-birds").use { p ->
            stage(p, AsAFirstResort.TESS_TAUGHT)
            p.location = Location.create(2540, 2838, 0)
            content.skill.hunter.HunterManager().login(p)
            fun action() = AsAFirstResortListeners.lureMove(p, true)!!["action"]
            core.game.world.map.RegionManager.getLocalNPCs(p.location, 40).filter { it.id in AsAFirstResort.BIRD_NPCS }.forEach { it.clear() }
            val bird = core.game.node.entity.npc.NPC(AsAFirstResort.BIRD_NPCS[0], Location.create(2540, 2850, 0)).also { it.isWalks = false; it.init() }
            try {
                assertEquals(mapOf("travel" to true), action())
                p.location = Location.create(2540, 2847, 0)
                assertEquals(mapOf("item" to "Bird snare", "option" to "Lay"), action())
                val snare = Scenery(content.skill.hunter.Traps.BIRD_SNARE.settings.objectIds[0], p.location, 10, 0)
                content.skill.hunter.HunterManager.getInstance(p).traps.add(content.skill.hunter.TrapWrapper(p, content.skill.hunter.Traps.BIRD_SNARE, snare))
                assertEquals(mapOf("use" to "Tinderbox", "on" to "Tansymum"), action())
                p.equipment.replace(Item(Items.SMOULDERING_TANSYMUM_12580), core.api.EquipmentSlot.WEAPON.ordinal)
                assertEquals(mapOf("wait" to true), action())
            } finally { bird.clear() }
            AsAFirstResort.VB_BIRDS.forEach { core.api.setVarbit(p, it, 1) }
            assertEquals(null, AsAFirstResortListeners.lureMove(p, true))
        }
    }
}
