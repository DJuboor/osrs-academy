package content

import TestUtils
import content.data.Quests
import content.quest.legacyofseergaze.*
import core.api.getScenery
import core.api.getVarbit
import core.api.setAttribute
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

/** Legacy of Seergaze: its varbits by stage, the hideout's stores, the furnace house, the flail and the pyres. */
class LegacyOfSeergazeTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(LegacyOfSeergaze())
            SeergazeListeners().defineListeners()
            SeergazeNpcListeners().defineListeners()
            core.game.node.entity.npc.NPCBehavior.register(SeergazeCombat.GUARD_IDS, BodyguardBehavior())
        }
    }

    private val Q = LegacyOfSeergaze.Companion
    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.LEGACY_OF_SEERGAZE), stage)
    /** The object as the map has it (its shape decides where it is reached from), under the id a varbit shows there. */
    private fun obj(id: Int, loc: Location): Scenery {
        val onMap = core.game.world.map.RegionManager.getObject(loc.x, loc.y, loc.z) ?: return Scenery(id, loc)
        return if (onMap.id == id) onMap else onMap.transform(id)
    }
    /** Puts the player where the walk to the object ends: an option or use-with walks there before it runs. */
    private fun standBy(p: Player, o: Scenery) {
        p.location = o.location.transform(-1, 0, 0)
        core.game.interaction.DestinationFlag.OBJECT.getDestination(p, o)?.let { p.location = it }
    }
    private fun click(p: Player, id: Int, option: String, loc: Location, ticks: Int = 3) {
        val o = obj(id, loc)
        standBy(p, o)
        InteractionListeners.run(id, IntType.SCENERY, option, p, o)
        TestUtils.advanceTicks(ticks, false)
    }
    private fun useOn(p: Player, item: Int, id: Int, loc: Location, ticks: Int = 3) {
        val o = obj(id, loc)
        standBy(p, o)
        InteractionListeners.run(p.inventory.getItem(Item(item)) ?: Item(item), o, IntType.SCENERY, p)
        TestUtils.advanceTicks(ticks, false)
    }
    private fun search(p: Player, id: Int, loc: Location) = click(p, id, "search", loc)

    @Test
    fun the_quest_list_varbit_is_a_fifth_and_complete_is_500() {
        TestUtils.getMockPlayer("seer-varbit").use { p ->
            stage(p, Q.TALKED_DREZEL)
            LegacyOfSeergaze.sync(p)
            assertEquals(50, getVarbit(p, Q.VARBIT))
            assertEquals(1, getVarbit(p, Q.VB_STAIRWAY))
            stage(p, 100)
            LegacyOfSeergaze.sync(p)
            assertEquals(500, getVarbit(p, Q.VARBIT))
            assertEquals(6, getVarbit(p, Q.VB_FURNACE))
        }
    }

    @Test
    fun the_crude_table_gives_the_evidence_only_after_drezel_asks() {
        TestUtils.getMockPlayer("seer-table").use { p ->
            val table = Location(3406, 3491, 2)
            stage(p, Q.FOUGHT)
            search(p, SeergazeListeners.CRUDE_TABLE, table)
            assertFalse(p.inventory.contains(Q.GLOVE, 1))
            stage(p, Q.SEARCH_TABLE)
            search(p, SeergazeListeners.CRUDE_TABLE, table)
            assertTrue(p.inventory.contains(Q.GLOVE, 1))
            assertTrue(p.inventory.contains(Q.BOOK_PAGE, 1))
        }
    }

    @Test
    fun the_bunk_bed_holds_the_combat_book_during_the_research() {
        TestUtils.getMockPlayer("seer-book").use { p ->
            stage(p, Q.RESEARCH)
            search(p, SeergazeListeners.BUNK_BED, Location(3631, 9632, 0))
            assertTrue(p.inventory.contains(Q.COMBAT_BOOK, 1))
        }
    }

    @Test
    fun the_furnace_rooms_door_is_barred_from_the_street_only() {
        TestUtils.getMockPlayer("seer-furnace-door").use { p ->
            stage(p, Q.FIND_FURNACE)
            val at = Location.create(3633, 3323, 0)
            fun open() { InteractionListeners.run(30503, IntType.SCENERY, "open", p, getScenery(at)!!); TestUtils.advanceTicks(3, false) }
            p.location = Location.create(3632, 3323, 0)
            open(); assertEquals(30503, getScenery(at)?.id)
            p.location = at // inside: the door is on its own tile's west edge
            open(); assertTrue(getScenery(at)?.id != 30503)
        }
    }

    @Test
    fun the_furnace_is_cleared_filled_and_lit() {
        TestUtils.getMockPlayer("seer-furnace").use { p ->
            stage(p, Q.FIND_FURNACE)
            p.skills.setStaticLevel(Skills.MINING, 40)
            p.skills.setLevel(Skills.MINING, 40)
            search(p, SeergazeListeners.TROUGH, Location(3635, 3324, 2))
            assertEquals(1, LegacyOfSeergaze.furnace(p))
            p.inventory.add(Item(Items.BRONZE_PICKAXE_1265))
            repeat(3) { click(p, 30505, "excavate", Location(3635, 3325, 0), 8) } // the walk, then four ticks of digging
            assertEquals(4, LegacyOfSeergaze.furnace(p))
            p.inventory.add(Item(Items.COAL_453), Item(Items.TINDERBOX_590))
            useOn(p, Items.COAL_453, 30508, Location(3635, 3325, 0))
            useOn(p, Items.TINDERBOX_590, 30509, Location(3635, 3325, 0), 5)
            assertEquals(6, LegacyOfSeergaze.furnace(p))
            assertEquals(Q.FURNACE_LIT, LegacyOfSeergaze.stage(p))
        }
    }

    @Test
    fun the_flail_is_sickle_emerald_enchanted_then_chain_and_rod() {
        TestUtils.getMockPlayer("seer-flail").use { p ->
            stage(p, Q.MAKE_FLAIL)
            p.skills.setStaticLevel(Skills.CRAFTING, 50)
            p.skills.setLevel(Skills.CRAFTING, 50)
            p.inventory.add(Item(Items.CHISEL_1755), Item(Items.EMERALD_1605), Item(Q.SICKLE_B), Item(Q.CHAIN), Item(Items.ROD_OF_IVANDIS10_7639))
            InteractionListeners.run(Item(Items.EMERALD_1605), Item(Q.SICKLE_B), IntType.ITEM, p)
            assertTrue(p.inventory.contains(Q.SICKLE_EMERALD, 1))
            p.inventory.remove(Item(Q.SICKLE_EMERALD))
            p.inventory.add(Item(Q.SICKLE_ENCHANTED)) // Lvl-2 Enchant's map turns one into the other
            InteractionListeners.run(Item(Q.CHAIN), Item(Q.SICKLE_ENCHANTED), IntType.ITEM, p)
            assertTrue(p.inventory.contains(Q.FLAIL_30, 1))
            assertFalse(p.inventory.contains(Items.ROD_OF_IVANDIS10_7639, 1))
        }
    }

    @Test
    fun a_vyre_corpse_burnt_on_teak_pyre_logs_leaves_the_ornate_key() {
        TestUtils.getMockPlayer("seer-pyre").use { p ->
            stage(p, Q.CREMATE)
            p.skills.setStaticLevel(Skills.FIREMAKING, 45)
            p.skills.setLevel(Skills.FIREMAKING, 45)
            p.inventory.add(Item(Items.TEAK_PYRE_LOGS_6211), Item(Q.VYRE_CORPSE), Item(Items.TINDERBOX_590))
            val stand = Location(3416, 9951, 0)
            useOn(p, Items.TEAK_PYRE_LOGS_6211, SeergazePyres.STAND, stand)
            useOn(p, Q.VYRE_CORPSE, 30470, stand)
            click(p, 30478, "light", stand, 12) // the walk, then the pyre's eight ticks
            assertEquals(Q.GOT_KEY, LegacyOfSeergaze.stage(p))
            assertFalse(p.inventory.contains(Q.VYRE_CORPSE, 1))
        }
    }

    @Test
    fun the_bodyguards_kneel_one_by_one_and_leave_together() {
        TestUtils.getMockPlayer("seer-guards").use { p ->
            stage(p, Q.AMBUSH)
            p.location = Location(3409, 3486, 2)
            SeergazeScenes.spawnGuards(p, false)
            val guards = core.game.world.repository.Repository.npcs.filter { it.isActive && SeergazeScenes.owned(it, p) }
            assertEquals(2, guards.size)
            SeergazeScenes.guardDefeated(p, guards[0])
            assertTrue(SeergazeScenes.kneeling(guards[0]))
            assertEquals(Q.AMBUSH, LegacyOfSeergaze.stage(p))
            SeergazeScenes.guardDefeated(p, guards[1])
            assertEquals(Q.FOUGHT, LegacyOfSeergaze.stage(p))
            SeergazeScenes.clearGuards(p)
        }
    }

    @Test
    fun a_bodyguard_poison_or_recoil_finishes_counts_as_beaten() {
        TestUtils.getMockPlayer("seer-poison").use { p ->
            stage(p, Q.AMBUSH)
            p.location = Location(3409, 3486, 2)
            SeergazeScenes.spawnGuards(p, false)
            val guards = core.game.world.repository.Repository.npcs.filter { it.isActive && SeergazeScenes.owned(it, p) }
            for (g in guards) {
                g.impactHandler.manualHit(p, g.skills.lifepoints, core.game.node.entity.combat.ImpactHandler.HitsplatType.POISON)
                TestUtils.advanceTicks(3, false)
            }
            assertEquals(Q.FOUGHT, LegacyOfSeergaze.stage(p))
            SeergazeScenes.clearGuards(p)
        }
    }

    @Test
    fun only_the_flail_hurts_a_vyrewatch_and_only_its_kill_leaves_a_corpse() {
        TestUtils.getMockPlayer("seer-vyre").use { p ->
            val vyre = core.game.node.entity.npc.NPC.create(7691, Location(3638, 3327, 0))
            val state = core.game.node.entity.combat.BattleState(p, vyre)
            state.style = core.game.node.entity.combat.CombatStyle.MELEE
            state.estimatedHit = 40
            assertFalse(SeergazeCombat.flailBlow(vyre, p, state))
            assertEquals(0, state.estimatedHit)
            p.equipment.replace(Item(Q.FLAIL_30), core.game.container.impl.EquipmentContainer.SLOT_WEAPON)
            state.estimatedHit = 40
            assertTrue(SeergazeCombat.flailBlow(vyre, p, state))
            assertEquals(SeergazeCombat.FLAIL_MAX_ON_VYRE, state.estimatedHit)
            val drops = ArrayList<Item>()
            SeergazeCombat.flailKill(p, drops)
            assertEquals(Q.VYRE_CORPSE, drops.single().id)
            assertEquals(Q.FLAIL_30 + 1, p.equipment[core.game.container.impl.EquipmentContainer.SLOT_WEAPON].id)
        }
    }

    @Test
    fun the_hideout_stores_open_with_flaygians_request() {
        TestUtils.getMockPlayer("seer-stores").use { p ->
            stage(p, Q.MAKE_CHAIN)
            setAttribute(p, Q.ATTR_BARS, false)
            search(p, SeergazeListeners.BARREL, Location(3624, 9647, 0))
            assertEquals(2, p.inventory.getAmount(Items.SILVER_BAR_2355))
            search(p, SeergazeListeners.CRATE, Location(3632, 9619, 0))
            assertTrue(p.inventory.contains(Q.CHAIN_MOULD, 1))
        }
    }

    /** Branches that stopped right above the label they lead to (a label is a stage of its own) now run on into it. */
    @org.junit.jupiter.api.Test
    fun the_talks_that_stopped_short_now_run_on() {
        TestUtils.getMockPlayer("legacyofseer-runon").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.legacyofseergaze.DrezelSeergazeDialogue("start") }, "no-corpse" to "suggest-opts"))
        }
    }
}
