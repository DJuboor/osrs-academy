package content

import TestUtils
import content.data.Quests
import content.quest.cabinfever.CabinFever
import content.quest.cabinfever.CabinFeverBattle
import content.quest.cabinfever.CabinFeverItems as I
import content.quest.cabinfever.CabinFeverListeners
import content.quest.cabinfever.CabinFeverShip
import content.quest.cabinfever.CabinFeverShip.Shot
import core.api.finishQuest
import core.api.getVarbit
import core.api.hasRequirement
import core.api.isQuestComplete
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Cabin Fever: the stage numbering, the lockers, the hull, the plunder, the cannon's loading rules and the gates. */
class CabinFeverTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            if (QuestRepository.getQuests()[Quests.CABIN_FEVER] == null) QuestRepository.register(CabinFever())
            CabinFeverListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.CABIN_FEVER), stage)

    @Test
    fun every_stage_is_short_of_complete_and_doubles_to_the_quest_config() {
        assertEquals(10, CabinFever.configValue(CabinFever.STARTED))
        assertEquals(30, CabinFever.configValue(CabinFever.SAILED))
        assertEquals(130, CabinFever.configValue(CabinFever.SINK))
        assertEquals(140, CabinFever.configValue(CabinFever.COMPLETE))
        assertTrue(CabinFever.SINK < CabinFever.COMPLETE)
    }

    @Test
    fun the_lockers_give_only_what_the_stage_needs() {
        TestUtils.getMockPlayer("cf-lockers").use { p ->
            stage(p, CabinFever.SAILED)
            CabinFeverShip.resetForFirstSailing(p)
            CabinFeverShip.gunLocker(p, 4); CabinFeverShip.gunLocker(p, 4)
            assertEquals(1, p.inventory.getAmount(I.FUSE))
            CabinFeverShip.gunLocker(p, 5)
            assertEquals(0, p.inventory.getAmount(I.RAMROD))
            repeat(6) { CabinFeverShip.repairLocker(p, 3) }
            assertEquals(4, p.inventory.getAmount(I.ROPE))
            stage(p, CabinFever.REPAIR_HULL)
            repeat(5) { for (b in 4..7) CabinFeverShip.repairLocker(p, b) }
            assertEquals(6, p.inventory.getAmount(I.PLANK))
            assertEquals(30, p.inventory.getAmount(I.TACKS))
            assertEquals(3, p.inventory.getAmount(I.SWAMP_PASTE))
            assertEquals(1, p.inventory.getAmount(I.HAMMER))
        }
    }

    @Test
    fun three_holes_planked_and_sealed_make_the_hull_sound() {
        TestUtils.getMockPlayer("cf-hull").use { p ->
            stage(p, CabinFever.SAILED)
            CabinFeverShip.resetForFirstSailing(p)
            p.inventory.add(Item(I.PLANK, 6), Item(I.TACKS, 30), Item(I.SWAMP_PASTE, 3), Item(I.HAMMER))
            assertFalse(CabinFeverShip.repairHole(p, CabinFeverShip.VB_HOLE_1)) // their cannon still fires
            stage(p, CabinFever.REPAIR_HULL)
            for (hole in CabinFeverShip.HOLES) {
                CabinFeverShip.repairHole(p, hole)
                assertEquals(1, getVarbit(p, hole))
                CabinFeverShip.repairHole(p, hole)
                assertEquals(2, getVarbit(p, hole))
            }
            assertEquals(CabinFever.HULL_REPAIRED, CabinFever.stage(p))
            assertEquals(CabinFeverShip.VB_HOLE_2, CabinFeverShip.holeAt(Location.create(1816, 4832, 0)))
        }
    }

    @Test
    fun ten_loads_stored_end_the_plundering_and_a_looted_stash_waits_to_restock() {
        TestUtils.getMockPlayer("cf-plunder").use { p ->
            stage(p, CabinFever.PLUNDER)
            CabinFeverShip.resetForFirstSailing(p)
            assertTrue(CabinFeverShip.loot(p, CabinFeverShip.Stash.CHEST))
            assertFalse(CabinFeverShip.loot(p, CabinFeverShip.Stash.CHEST))
            assertTrue(CabinFeverShip.loot(p, CabinFeverShip.Stash.CRATE))
            assertTrue(CabinFeverShip.loot(p, CabinFeverShip.Stash.BARREL))
            assertEquals(6, p.inventory.getAmount(I.PLUNDER))
            CabinFeverShip.storePlunder(p)
            CabinFeverShip.restockStash(p, CabinFeverShip.Stash.CHEST)
            CabinFeverShip.restockStash(p, CabinFeverShip.Stash.CRATE)
            CabinFeverShip.loot(p, CabinFeverShip.Stash.CHEST); CabinFeverShip.loot(p, CabinFeverShip.Stash.CRATE)
            CabinFeverShip.storePlunder(p)
            assertEquals(10, getVarbit(p, CabinFeverShip.VB_STORED))
            assertEquals(1, p.inventory.getAmount(I.PLUNDER)) // the chest takes ten and no more
            assertEquals(CabinFever.PLUNDERED, CabinFever.stage(p))
        }
    }

    @Test
    fun a_looted_stash_restocks_while_the_player_goes_on_acting() {
        TestUtils.getMockPlayer("cf-restock").use { p ->
            stage(p, CabinFever.PLUNDER)
            CabinFeverShip.resetForFirstSailing(p)
            core.api.setAttribute(p, CabinFeverBattle.ATTR_RUN, CabinFeverBattle.Run(core.game.world.map.build.DynamicRegion.create(CabinFeverBattle.REGION)))
            assertTrue(CabinFeverShip.loot(p, CabinFeverShip.Stash.BARREL))
            CabinFeverBattle.restockLater(p, CabinFeverShip.Stash.BARREL)
            // the player's next action takes their pulse slot
            p.pulseManager.run(object : core.game.system.task.Pulse(1) { override fun pulse() = true })
            TestUtils.advanceTicks(CabinFeverShip.Stash.BARREL.respawnTicks + 3, false)
            assertEquals(0, getVarbit(p, CabinFeverShip.VB_BARREL))
        }
    }

    private fun load(p: Player, ammo: Int) {
        p.inventory.add(Item(I.GUNPOWDER), Item(ammo), Item(I.FUSE))
        CabinFeverShip.loadPowder(p)
        CabinFeverShip.ramrod(p)
        CabinFeverShip.loadAmmo(p, ammo)
        CabinFeverShip.fuseCannon(p)
    }

    @Test
    fun canister_loaded_in_order_hits_the_crew_and_an_uncleaned_barrel_bursts() {
        TestUtils.getMockPlayer("cf-canister").use { p ->
            stage(p, CabinFever.FIX_CANNON)
            CabinFeverShip.resetForFirstSailing(p)
            p.inventory.add(Item(I.BARREL), Item(I.RAMROD), Item(I.TINDERBOX))
            CabinFeverShip.repairCannon(p)
            assertEquals(CabinFever.CANNON_FIXED, CabinFever.stage(p))
            stage(p, CabinFever.SHOOT_CREW)
            load(p, I.CANISTER)
            assertEquals(CabinFeverShip.CANNON_READY, getVarbit(p, CabinFeverShip.VB_CANNON))
            assertEquals(Shot.CREW_MISSED, CabinFeverShip.fire(p, crewInFront = false))
            load(p, I.CANISTER) // powder into the fouled barrel
            assertEquals(Shot.BURST, CabinFeverShip.fire(p, crewInFront = true))
            assertEquals(CabinFeverShip.CANNON_BURST, getVarbit(p, CabinFeverShip.VB_CANNON))
            p.inventory.add(Item(I.BARREL))
            CabinFeverShip.repairCannon(p)
            load(p, I.CANISTER)
            assertEquals(Shot.CREW, CabinFeverShip.fire(p, crewInFront = true))
            assertEquals(CabinFever.CREW_SHOT, CabinFever.stage(p))
        }
    }

    @Test
    fun three_cannonball_hits_hole_the_enemy_hull_three_times() {
        TestUtils.getMockPlayer("cf-sink").use { p ->
            stage(p, CabinFever.SINK)
            CabinFeverShip.resetForFirstSailing(p)
            p.inventory.add(Item(I.BARREL), Item(I.RAMROD), Item(I.TINDERBOX))
            CabinFeverShip.repairCannon(p)
            repeat(3) {
                load(p, I.CANNON_BALL)
                assertEquals(Shot.HULL, CabinFeverShip.fire(p, crewInFront = false, hullHit = true))
                CabinFeverShip.ramrod(p) // clean it for the next shot
            }
            assertEquals(3, getVarbit(p, CabinFeverShip.VB_ENEMY_HULL))
        }
    }

    @Test
    fun the_island_needs_the_quest_and_the_pirates_the_book() {
        TestUtils.getMockPlayer("cf-gate").use { p ->
            assertFalse(hasRequirement(p, Quests.CABIN_FEVER, false))
            assertFalse(CabinFever.canSailWithBill(p))
            assertTrue(CabinFeverListeners.needsBook(p))
            stage(p, CabinFever.SINK)
            finishQuest(p, Quests.CABIN_FEVER)
            assertTrue(isQuestComplete(p, Quests.CABIN_FEVER))
            assertTrue(hasRequirement(p, Quests.CABIN_FEVER, false))
            assertTrue(CabinFever.canSailWithBill(p))
            assertEquals(1, p.inventory.getAmount(I.BOOK))
            assertFalse(CabinFeverListeners.needsBook(p))
        }
    }

    /** The lit fuse reaches the keg whatever the player does next: a click or a step never drops the burn. */
    @Test
    fun the_fuse_burns_to_the_keg_while_the_player_acts() {
        TestUtils.getMockPlayer("cf-fuse").use { p ->
            val run = content.quest.cabinfever.CabinFeverBattle.Run(core.game.world.map.build.DynamicRegion.create(12850))
            p.setAttribute(content.quest.cabinfever.CabinFeverBattle.ATTR_RUN, run)
            content.quest.cabinfever.CabinFeverBattle.burnFuse(p)
            p.pulseManager.clear() // the player's next click
            TestUtils.advanceTicks(8, false)
            assertEquals(content.quest.cabinfever.CabinFever.SABOTAGED, p.questRepository.getStage(Quests.CABIN_FEVER))
        }
    }

    @Test
    fun the_enemy_hold_chest_is_plundered_from_the_walkable_tile_beside_it() {
        // the chest at the battle region's 31,40 has no front the engine's walk can reach; its tile east is open hold
        TestUtils.getMockPlayer("cf-chest").use { p ->
            val chest = core.game.node.scenery.Scenery(11231, core.game.world.map.Location.create(1823, 4840, 0))
            p.location = core.game.world.map.Location.create(1824, 4830, 0)
            val dest = core.game.interaction.InteractionListeners.getOverride(core.game.interaction.IntType.SCENERY.ordinal, 11231, "plunder")!!(p, chest)
            assertEquals(core.game.world.map.Location.create(1824, 4840, 0), dest)
        }
    }

    /** Branches that stopped right above the label they lead to (a label is a stage of its own) now run on into it. */
    @org.junit.jupiter.api.Test
    fun the_talks_that_stopped_short_now_run_on() {
        TestUtils.getMockPlayer("cabinfeverte-runon").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.cabinfever.BillTeachBattleDialogue() }, "shoot" to "howto"))
        }
    }
}
