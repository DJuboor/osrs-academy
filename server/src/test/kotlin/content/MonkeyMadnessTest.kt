package content

import TestUtils
import content.data.Quests
import content.quest.grandtree.TheGrandTree
import content.quest.tree.TreeGnomeVillage
import content.quest.monkeymadness.*
import core.api.finishQuest
import core.api.getAttribute
import core.api.getVarp
import core.api.isQuestComplete
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** Monkey Madness: the amulet's making, the greegree's disguise, the sigil's summons and the demon's death, and the reward. */
class MonkeyMadnessTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(MonkeyMadness())
            QuestRepository.register(TheGrandTree())
            QuestRepository.register(TreeGnomeVillage())
            MonkeyMadnessListeners().defineListeners()
            content.quest.monkeymadness.ReinitialisationPanel().defineInterfaceListeners() // the panel's clicks
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.MONKEY_MADNESS), stage)
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location) {
        p.location = Location(loc.x - 1, loc.y, loc.z)
        InteractionListeners.run(Item(item), Scenery(scenery, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(6, false)
    }

    @Test
    fun the_wall_of_flame_casts_the_enchanted_bar_in_the_mould_and_wool_strings_it() {
        TestUtils.getMockPlayer("mm-amulet").use { p ->
            stage(p, MonkeyMadness.MET_ZOOKNOCK)
            p.inventory.add(Item(Items.ENCHANTED_BAR_4007), Item(Items.MAMULET_MOULD_4020), Item(Items.BALL_OF_WOOL_1759))
            useOn(p, Items.ENCHANTED_BAR_4007, MonkeyMadnessListeners.WALL_OF_FLAME[0], MonkeyMadnessListeners.TEMPLE_DOWN.transform(2, 0, 0))
            assertEquals(1, p.inventory.getAmount(Items.MSPEAK_AMULET_4022))
            assertEquals(0, p.inventory.getAmount(Items.ENCHANTED_BAR_4007))
            assertEquals(1, p.inventory.getAmount(Items.MAMULET_MOULD_4020))   // the mould is kept
            InteractionListeners.run(p.inventory.getItem(Item(Items.BALL_OF_WOOL_1759)), p.inventory.getItem(Item(Items.MSPEAK_AMULET_4022)), IntType.ITEM, p)
            assertEquals(1, p.inventory.getAmount(Items.MSPEAK_AMULET_4021))
            assertEquals(0, p.inventory.getAmount(Items.BALL_OF_WOOL_1759))
        }
    }

    /** Shot at Marim's gate, a human wakes in the jail though an archer attacks them meanwhile: an attack ends what a player
     *  is doing, but not a scene that holds them still. */
    @Test
    fun a_human_shot_at_the_gate_wakes_in_the_jail_though_an_archer_attacks() {
        TestUtils.getMockPlayer("mm-shot").use { p ->
            stage(p, MonkeyMadness.BOAT)
            p.location = Location(2721, 2764, 0)
            MonkeyMadnessListeners.knockOut(p, Items.IRON_ARROWP_885, "You have been hit by poisoned arrows and knocked out!")
            TestUtils.advanceTicks(1, false)
            NPC(NPCs.MONKEY_ARCHER_1456, Location(2718, 2760, 0)).properties.combatPulse.setCombatFlags(p)
            TestUtils.advanceTicks(10, false)
            assertEquals(MonkeyMadnessListeners.JAIL_CELL, p.location)
            assertFalse(getAttribute(p, "mm:knocked", false), "awake")
            assertEquals(1, getAttribute(p, MonkeyMadness.ATTR_CAUGHT, 0))
        }
    }

    /** Marim's gate stands in the town's southern row (y 2766): a human opening it from that row is on the way out, not shot. */
    @Test
    fun a_human_leaves_marim_by_the_bamboo_gate_from_its_own_row() {
        TestUtils.getMockPlayer("mm-gate").use { p ->
            stage(p, MonkeyMadness.MET_GARKOR)
            p.location = Location(2722, 2766, 0)
            InteractionListeners.run(4788, IntType.SCENERY, "open", p, Scenery(4788, Location(2721, 2766, 0)))
            TestUtils.advanceTicks(6, false)
            assertFalse(getAttribute(p, "mm:knocked", false), "knocked out at ${p.location}")
            assertTrue(p.location.y >= 2765 && p.location.x in 2715..2727, "at ${p.location}")
        }
    }

    @Test
    fun a_greegree_makes_a_karamjan_monkey_on_the_atoll_and_nowhere_else() {
        TestUtils.getMockPlayer("mm-greegree").use { p ->
            stage(p, MonkeyMadness.GREEGREE)
            p.equipment.replace(Item(Items.MONKEY_GREEGREE_4031), 3)
            p.location = MonkeyMadnessListeners.ATOLL_LANDING
            MonkeyMadnessListeners.refreshForm(p)
            assertTrue(MonkeyMadnessListeners.isKaramjanMonkey(p))
            // Then the monkeys neither aggress nor can be hit by the disguise
            val archer = NPC(NPCs.MONKEY_ARCHER_1457, Location(2747, 2782, 0))
            assertFalse(ApeAtollBehavior().canSelectTarget(archer, p))
            assertFalse(ApeAtollBehavior().canBeAttackedBy(archer, p, CombatStyle.MELEE, false))
            // And off the atoll Zooknock's spell fades
            p.location = Location(3222, 3218, 0)
            MonkeyMadnessListeners.refreshForm(p)
            assertFalse(MonkeyMadnessListeners.isMonkey(p))
            assertTrue(ApeAtollBehavior().canSelectTarget(archer, p))
        }
    }

    @Test
    fun the_sigil_summons_the_squad_to_the_ledge_and_the_demons_death_moves_the_quest_on() {
        TestUtils.getMockPlayer("mm-ledge").use { p ->
            stage(p, MonkeyMadness.SIGIL)
            p.location = Location(2807, 2763, 0)
            MonkeyMadnessListeners.summonToLedge(p)
            TestUtils.advanceTicks(8, false)
            assertEquals(MonkeyMadnessListeners.LEDGE, p.location)
            @Suppress("UNCHECKED_CAST")
            val npcs = getAttribute<ArrayList<NPC>?>(p, "mm:ledge-npcs", null)!!
            assertEquals(MonkeyMadnessListeners.SQUAD_ON_LEDGE.size + 1, npcs.size)
            val demon = npcs.first { it.id == NPCs.JUNGLE_DEMON_1472 }
            assertEquals(p, demon.getAttribute<Player?>(MonkeyMadnessListeners.ATTR_OWNER, null))
            JungleDemonBehavior().onDeathFinished(demon, p)
            assertEquals(MonkeyMadness.DEMON_DEAD, MonkeyMadness.stage(p))
            MonkeyMadnessListeners.clearLedge(p)
            assertTrue(npcs.none { it.isActive })
        }
    }

    /** A tile no one can stand on (solid, or an object on it). */
    private fun blocked(l: Location) = core.game.world.map.RegionManager.getClippingFlag(l) and 0x200100 != 0

    @Test
    fun the_arenas_trapdoors_drop_to_the_plantation_its_cracks_lead_back_and_the_statue_holds_bonzara() {
        TestUtils.getMockPlayer("mm-plantation").use { p ->
            // stood beside [id] on [from], with the loc on its own tile [at]
            fun use(id: Int, option: String, at: Location, from: Location): Location {
                p.location = from
                InteractionListeners.run(id, IntType.SCENERY, option, p, core.game.world.map.RegionManager.getObject(at.x, at.y, at.z, id) ?: Scenery(id, at))
                TestUtils.advanceTicks(8, false) // the step up to it, then the climb
                assertFalse(blocked(p.location), "$id put you on a blocked tile ${p.location}")
                return p.location
            }
            // each corner: the arena's trapdoor down beside the crack below it, and the crack back up beside the trapdoor
            val corners = listOf(Triple(5799, Location(2696, 9212, 1), 5794 to Location(2696, 9211, 0)), Triple(5800, Location(2741, 9205, 1), 5795 to Location(2740, 9205, 0)),
                Triple(5801, Location(2690, 9163, 1), 5796 to Location(2691, 9163, 0)), Triple(5802, Location(2736, 9159, 1), 5797 to Location(2736, 9160, 0)))
            for ((trapdoor, trapdoorAt, c) in corners) {
                val (crack, crackAt) = c
                val down = use(trapdoor, "open", trapdoorAt, MonkeyMadnessListeners.PLANTATION_CRACKS[crack]!!)
                assertEquals(MonkeyMadnessListeners.PLANTATION_TRAPDOORS[trapdoor], down)
                assertEquals(0, down.z)
                val up = use(crack, "enter", crackAt, down)
                assertEquals(MonkeyMadnessListeners.PLANTATION_CRACKS[crack], up)
                assertEquals(1, up.z)
                assertTrue(up.getDistance(down) <= 3.5, "crack $crack and trapdoor $trapdoor are not one corner")
            }
            // the statue's foot: in to Bonzara, who is there, and out again
            val inside = use(MonkeyMadnessListeners.STATUE_CRACK, "enter", Location(2715, 9185, 0), MonkeyMadnessListeners.STATUE_FOOT)
            assertEquals(MonkeyMadnessListeners.BONZARA_ROOM, inside)
            assertTrue(core.game.world.map.RegionManager.getLocalNPCs(inside, 4).any { it.id == NPCs.BONZARA_1468 }, "Bonzara is not in the statue")
            assertEquals(MonkeyMadnessListeners.STATUE_FOOT, use(MonkeyMadnessListeners.BONZARA_CRACK, "enter", Location(2415, 9907, 0), inside))
            // and his help out lands west of Marim, on open ground
            MonkeyMadnessListeners.leaveLedge(p)
            TestUtils.advanceTicks(8, false)
            assertEquals(MonkeyMadnessListeners.LEDGE_EXIT, p.location)
            assertFalse(blocked(p.location))
        }
    }

    @Test
    fun the_jail_guards_patrol_the_corridor_outside_the_cell() {
        // the cell's tiles: everywhere a prisoner walks from where they wake without the door
        val cell = HashSet<Location>().apply { add(MonkeyMadnessListeners.JAIL_CELL) }
        val todo = ArrayDeque(cell)
        while (todo.isNotEmpty()) {
            val l = todo.removeFirst()
            for (d in arrayOf(core.game.world.map.Direction.NORTH, core.game.world.map.Direction.EAST, core.game.world.map.Direction.SOUTH, core.game.world.map.Direction.WEST)) {
                val n = l.transform(d.stepX, d.stepY, 0)
                if (n !in cell && cell.size < 60 && d.canMoveFrom(l.z, l.x, l.y) { z, x, y -> core.game.world.map.RegionManager.getClippingFlag(z, x, y) }) { cell.add(n); todo.add(n) }
            }
        }
        assertTrue(cell.size < 60, "the cell is open to the corridor: ${cell.size} tiles")
        for (stop in MonkeyMadnessListeners.JAIL_PATROL) assertFalse(stop in cell, "a patrol stop $stop is inside the cell")
        val guards = core.game.world.map.RegionManager.getLocalNPCs(Location(2772, 2798, 0), 12).filter { it.id in JailCorridorArea.GUARDS }
        assertEquals(2, guards.size, "the jail guards' spawns")
        for (g in guards) assertFalse(g.properties.spawnLocation in cell, "guard ${g.id} spawns inside the cell at ${g.properties.spawnLocation}")
    }

    @Test
    fun one_jail_guard_is_on_duty_at_a_time_and_the_other_waits_in_the_guardroom() {
        core.plugin.ClassScanner.loadContentInterface(JailCorridorArea())
        TestUtils.getMockPlayer("mm-jail-shift").use { p ->
            p.location = MonkeyMadnessListeners.JAIL_CELL // a player nearby keeps the region ticking
            val guards = core.game.world.map.RegionManager.getLocalNPCs(Location(2772, 2798, 0), 12).filter { it.id in JailCorridorArea.GUARDS }
            assertEquals(2, guards.size, "the jail guards' spawns")
            val shift = JailGuardBehavior()
            guards.forEach { it.behavior = shift } // as ClassScanner gives them at startup
            val onDuty = HashSet<Int>()
            val inGuardroom = HashSet<Int>()
            var clear = 0 // ticks the corridor south of its north end had no guard: the prisoner's way out
            repeat(600) { t ->
                TestUtils.advanceTicks(1, false)
                val inCorridor = guards.filter { JailCorridorArea.BORDERS.insideBorder(it.location) }
                if (t > 60) assertTrue(inCorridor.size <= 1, "tick $t: both guards in the corridor at ${guards.map { it.location }}")
                inCorridor.forEach { onDuty.add(it.id) }
                guards.filter { it.location == JailGuardBehavior.GUARDROOM[it.id] }.forEach { inGuardroom.add(it.id) }
                if (guards.none { it.location.x in 2771..2773 && it.location.y in 2792..2799 }) clear++
            }
            assertEquals(setOf(1431, 1432), onDuty, "both guards take a shift")
            assertEquals(setOf(1431, 1432), inGuardroom, "both guards wait their turn in the guardroom")
            assertTrue(clear > 30, "the corridor's south end is never clear: $clear ticks")
        }
    }

    @Test
    fun the_storerooms_light_floor_wakes_the_sleeping_monkey_and_his_comrades_jail_a_human() {
        core.plugin.ClassScanner.loadContentInterface(StoreroomArea())
        TestUtils.getMockPlayer("mm-storeroom").use { p ->
            stage(p, MonkeyMadness.GREEGREE)
            assertTrue(core.game.world.map.RegionManager.getLocalNPCs(Location(2760, 2771, 0), 2).any { it.id == Storeroom.SLEEPING_MONKEY }, "no sleeping monkey")
            // the dark floor along the walls is safe
            p.properties.teleportLocation = Location(2768, 2768, 0)
            TestUtils.advanceTicks(2, false)
            assertEquals(null, getAttribute<Any?>(p, Storeroom.ATTR_ALARM, null))
            // the light square in the middle wakes him: his comrades come in and one that reaches the human jails them
            p.properties.teleportLocation = Location(2763, 2768, 0)
            TestUtils.advanceTicks(2, false)
            @Suppress("UNCHECKED_CAST")
            val comrades = getAttribute<List<NPC>?>(p, Storeroom.ATTR_ALARM, null)
            assertTrue(comrades != null && comrades.isNotEmpty() && comrades.all { it.id in Storeroom.COMRADES }, "no one came")
            TestUtils.advanceTicks(20, false)
            assertEquals(MonkeyMadnessListeners.JAIL_CELL, p.location)
            assertTrue(comrades!!.none { it.isActive })
        }
    }

    @Test
    fun karam_kills_a_storeroom_ninja_monkey_and_leaves_its_bones() {
        TestUtils.getMockPlayer("mm-karam").use { p ->
            stage(p, MonkeyMadness.GREEGREE)
            p.equipment.replace(Item(Items.MONKEY_GREEGREE_4031), 3)
            p.location = Location(2768, 2768, 0)
            MonkeyMadnessListeners.refreshForm(p)
            // talking to the sleeping monkey wakes him too; a monkey in disguise is not arrested
            val sleeper = core.game.world.map.RegionManager.getLocalNPCs(Location(2760, 2771, 0), 2).first { it.id == Storeroom.SLEEPING_MONKEY }
            InteractionListeners.run(Storeroom.SLEEPING_MONKEY, IntType.NPC, "talk-to", p, sleeper)
            var waited = 0
            while (getAttribute<Any?>(p, Storeroom.ATTR_ALARM, null) == null && waited++ < 20) TestUtils.advanceTicks(1, false)
            @Suppress("UNCHECKED_CAST")
            val comrades = getAttribute<List<NPC>?>(p, Storeroom.ATTR_ALARM, null)!!
            val stood = p.location
            TestUtils.advanceTicks(Storeroom.KARAM_AFTER + 4, false)
            assertEquals(stood, p.location, "a monkey was arrested")
            val dead = comrades.first()
            assertFalse(dead.isActive)
            assertTrue(core.game.node.item.GroundItemManager.getItems().any { it.id == Storeroom.BONES && it.location == dead.location }, "no bones where Karam struck")
        }
    }

    @Test
    fun the_quest_needs_the_grand_tree_and_tree_gnome_village() {
        TestUtils.getMockPlayer("mm-reqs").use { p ->
            val quest = p.questRepository.getQuest(Quests.MONKEY_MADNESS)
            assertFalse(quest.hasRequirements(p))
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_GRAND_TREE), 100)
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.TREE_GNOME_VILLAGE), 100)
            p.questRepository.incrementPoints(7)   // their quest points: the requirement check counts those too
            assertTrue(quest.hasRequirements(p))
        }
    }

    @Test
    fun narnode_pays_three_points_coins_and_diamonds_and_the_config_says_complete() {
        TestUtils.getMockPlayer("mm-done").use { p ->
            stage(p, MonkeyMadness.DISMISSED)
            val before = p.questRepository.points
            finishQuest(p, Quests.MONKEY_MADNESS)
            assertTrue(isQuestComplete(p, Quests.MONKEY_MADNESS))
            assertEquals(before + 3, p.questRepository.points)
            assertEquals(10000, p.inventory.getAmount(Items.COINS_995))
            assertEquals(3, p.inventory.getAmount(Items.DIAMOND_1601))
            assertEquals(MonkeyMadness.VARP_COMPLETE, getVarp(p, MonkeyMadness.VARP))
        }
    }

    @Test
    fun the_reinitialisation_puzzle_solves_by_walking_its_gap_back() {
        TestUtils.getMockPlayer("mm-puzzle").use { p ->
            stage(p, MonkeyMadness.HANGAR)
            ReinitialisationPanel.open(p)
            val iface = core.game.component.Component(org.rs09.consts.Components.TRAIL_PUZZLE_363)
            // the player's own slides first, off the answer: the answer follows them
            for (s in 0..24) if (s != ReinitialisationPanel.solution(p).first()) core.game.interaction.InterfaceListeners.run(p, iface, 155, 6, s, -1)
            var clicks = 0
            while (ReinitialisationPanel.solution(p).isNotEmpty() && clicks < 400) {
                core.game.interaction.InterfaceListeners.run(p, iface, 155, 6, ReinitialisationPanel.solution(p).first(), -1); clicks++
            }
            println("mm: puzzle solved in $clicks clicks")
            assertTrue(getAttribute(p, MonkeyMadness.ATTR_REINITIALISED, false), "not solved after $clicks clicks")
        }
    }

    @Test
    fun daeros_training_pays_as_listed_at_any_xp_rate() {
        val old = core.ServerConstants.XP_MULTIPLIER
        core.ServerConstants.XP_MULTIPLIER = 5.0
        try {
            TestUtils.getMockPlayer("mm-training").use { p ->
                DaeroDialogue.train(p, Skills.ATTACK, Skills.DEFENCE, Skills.STRENGTH, Skills.HITPOINTS)
                assertEquals(35_000.0, p.skills.getExperience(Skills.ATTACK), 0.01)
                assertEquals(35_000.0, p.skills.getExperience(Skills.DEFENCE), 0.01)
                assertEquals(20_000.0, p.skills.getExperience(Skills.STRENGTH), 0.01)
                DaeroDialogue.train(p, Skills.ATTACK, Skills.DEFENCE, Skills.STRENGTH, Skills.HITPOINTS)
                assertEquals(35_000.0, p.skills.getExperience(Skills.ATTACK), 0.01, "once")
            }
        } finally { core.ServerConstants.XP_MULTIPLIER = old }
    }

    /** Branches that stopped right above the label they lead to (a label is a stage of its own) now run on into it. */
    @org.junit.jupiter.api.Test
    fun the_talks_that_stopped_short_now_run_on() {
        TestUtils.getMockPlayer("monkeymadnes-runon").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.monkeymadness.LumoDialogue() }, "again" to "escape"))
        }
    }
}
