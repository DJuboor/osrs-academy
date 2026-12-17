package content

import TestUtils
import content.data.Quests
import content.quest.toktzketdill.*
import core.api.*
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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** TokTz-Ket-Dill: the varbit stages, the play's agreement and casting rules, slabs and pillars, the tunnels' materials, the end. */
class TokTzKetDillTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(TokTzKetDill())
            TokTzKetDillListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.TOKTZ_KET_DILL), stage)

    @Test
    fun the_quest_starts_at_its_first_varbit_value() {
        TestUtils.getMockPlayer("toktz-start").use { p ->
            for ((skill, level) in mapOf(Skills.CONSTRUCTION to 50, Skills.CRAFTING to 43, Skills.MINING to 41, Skills.STRENGTH to 45, Skills.ATTACK to 40)) p.skills.setStaticLevel(skill, level)
            startQuest(p, Quests.TOKTZ_KET_DILL)
            assertEquals(TokTzKetDill.STARTED, TokTzKetDill.stage(p))
            assertEquals(TokTzKetDill.STARTED, getVarbit(p, TokTzKetDill.VARBIT))
        }
    }

    /** A blast cast by hand finishes the fire monster; the crossbow the player wields is then good for the lava monster. */
    @Test
    fun the_lava_monster_takes_a_shot_after_a_hand_cast_spell() {
        TestUtils.getMockPlayer("toktz-shot").use { p ->
            core.game.node.entity.npc.NPCBehavior.register(intArrayOf(TokTzKetDill.FIRE_MONSTER, TokTzKetDill.LAVA_MONSTER), TunnelMonsterBehavior())
            val lava = core.game.node.entity.npc.NPC.create(TokTzKetDill.LAVA_MONSTER, p.location.transform(0, 3, 0))
            lava.init()
            try {
                p.equipment.replace(Item(org.rs09.consts.Items.RUNE_CROSSBOW_9185), 3)
                p.equipment.replace(Item(9144, 100), 13)
                p.properties.attackStyle = core.game.node.entity.combat.equipment.WeaponInterface.AttackStyle(
                    core.game.node.entity.combat.equipment.WeaponInterface.STYLE_RAPID, core.game.node.entity.combat.equipment.WeaponInterface.BONUS_RANGE)
                val pulse = p.properties.combatPulse
                pulse.style = core.game.node.entity.combat.CombatStyle.MAGIC // as the spent spell leaves it
                pulse.attack(lava)
                TestUtils.advanceTicks(3, false)
                assertEquals(core.game.node.entity.combat.CombatStyle.RANGE, pulse.style)
                assertTrue(pulse.isAttacking, "the shot is refused")
            } finally { lava.clear() }
        }
    }

    @Test
    fun the_play_is_agreed_only_with_every_addition_and_the_sometimes_foiled_ending() {
        TestUtils.getMockPlayer("toktz-plot").use { p ->
            Play.set(p, TokTzKetDill.ATTR_PLOT, 2)
            Play.set(p, TokTzKetDill.ATTR_HUR, 2)
            Play.set(p, TokTzKetDill.ATTR_MEJ, 2)
            Play.set(p, TokTzKetDill.ATTR_XIL, 1)
            assertTrue(Play.readyForEnding(p))
            Play.set(p, TokTzKetDill.ATTR_ENDING, 1)
            assertFalse(Play.agreed(p)) // Xil-Mor still objects to always being foiled
            Play.set(p, TokTzKetDill.ATTR_ENDING, 4)
            assertTrue(Play.agreed(p))
            Play.set(p, TokTzKetDill.ATTR_HUR, 1) // the rich TzHaar-Hur angers Mej-Kol
            assertTrue(Play.upset(p))
            Play.revert(p)
            assertEquals(2, Play.plot(p))
            assertEquals(0, Play.hur(p))
        }
    }

    @Test
    fun the_three_tunnels_are_walked_repaired_and_mined_through() {
        TestUtils.getMockPlayer("toktz-tunnels").use { p ->
            stage(p, TokTzKetDill.TUNNEL_1)
            p.location = Location.create(2512, 5168, 0)
            DillTunnels.enterFromCity(p)
            TestUtils.advanceTicks(4, false)
            p.inventory.add(Item(1275)) // a rune pickaxe
            p.skills.setStaticLevel(Skills.MINING, 99); p.skills.setLevel(Skills.MINING, 99)
            var jumps = 0
            /** From where the game's own path to it ends. */
            fun click(l: Location, act: (Scenery) -> Unit) {
                val there = getScenery(l)!!
                repeat(6) { // a long way is walked in parts
                    val path = core.game.world.map.path.Pathfinder.find(p, there)
                    path.points.lastOrNull()?.let { p.location = Location.create(it.x, it.y, p.location.z) }
                    if (path.isSuccessful && !path.isMoveNear) { act(there); TestUtils.advanceTicks(8, false); return }
                }
                throw AssertionError("${there.name} at ${DillTunnels.current(p)!!.source(l)} can't be reached: the way ends at ${DillTunnels.current(p)!!.source(p.location)}")
            }
            for (z in 0..2) {
                val run = DillTunnels.current(p)!!
                if (z == 0) click(run.local(Location.create(2078, 5662, 0))) { DillTunnels.pushRock(p, it) }
                fun repairs() {
                    while (DillTunnels.here(p, run).isNotEmpty()) { // what the quest helper says next, as a player goes by it
                        if (getAttribute(p, DillTunnels.ATTR_NEXT, 0) == DillTunnels.NEXT_HIDDEN) { // before the gap is shut, from its far side
                            if (!DillTunnels.beyondGap(run.source(p.location))) { click(run.local(DillTunnels.GAP)) { DillTunnels.jumpCaveIn(p, it) }; jumps++ }
                            fell(p, run, run.npcs.first { DillTunnels.GUARDS[DillTunnels.HIDDEN].at == run.source(it.location) })
                            continue
                        }
                        val next = TokTzKetDillListeners.puzzleRepairs(p)!!.first()
                        val tile = run.source(Location.create(next["x"] as Int, next["y"] as Int, next["z"] as Int))
                        if (next["option"] == "Jump-over") { click(run.local(tile)) { DillTunnels.jumpCaveIn(p, it) }; jumps++; continue }
                        val spot = DillTunnels.here(p, run).first { tile in it.tiles }
                        p.inventory.add(if (spot.pillar) Item(TokTzKetDill.PILLAR) else Item(TokTzKetDill.TREATED_PLANK, 1), Item(TokTzKetDill.TREATED_PLANK))
                        click(run.local(tile)) { DillTunnels.repair(p, Item(if (spot.pillar) TokTzKetDill.PILLAR else TokTzKetDill.TREATED_PLANK), it) }
                        assertTrue(spot !in DillTunnels.here(p, run) || spot.tiles.any { DillTunnels.key(it) in DillTunnels.repaired(p) }, "repaired ${spot.key}")
                        p.inventory.remove(Item(TokTzKetDill.PILLAR, 28)); p.fullRestore()
                    }
                }
                repairs()
                if (z > 0) {
                    for (npc in run.npcs.toList()) fell(p, run, npc)
                    val stone = DillTunnels.CROSSINGS.first { it.z == z }
                    click(run.local(stone.near.transform(0, 1, 0))) { DillTunnels.jumpStones(p) }
                    repairs()
                }
                assertEquals(DillTunnels.NEXT_MINE, getAttribute(p, DillTunnels.ATTR_NEXT, 0), "tunnel $z")
                val end = listOf(Location.create(2095, 5661, 0), Location.create(2075, 5682, 1), Location.create(2055, 5677, 2))[z]
                click(run.local(end)) { DillTunnels.mineThrough(p, it) }
                TestUtils.advanceTicks(10, false)
                assertEquals(listOf(TokTzKetDill.TUNNEL_2, TokTzKetDill.TUNNEL_3, TokTzKetDill.CHAMBER)[z], TokTzKetDill.stage(p), "mined through tunnel $z")
            }
            assertEquals(TokTzKetDill.CHAMBER, TokTzKetDill.stage(p))
            assertEquals(2, jumps, "over the third tunnel's cave-in and back, before its pillar")
        }
    }

    @Test
    fun the_quest_helper_names_the_pickaxe_until_the_armour_breaks_then_the_crushing_weapon() {
        TestUtils.getMockPlayer("toktz-lair").use { p ->
            val weapons = mapOf("armour" to "Rune pickaxe", "broken" to "Rune mace")
            stage(p, TokTzKetDill.CHAMBER)
            assertNull(DillTunnels.nextBlow(p, weapons), "outside the lair")
            DillTunnels.enterLair(p)
            assertEquals("Rune pickaxe", DillTunnels.nextBlow(p, weapons)!!["wield"])
            DillTunnels.current(p)!!.dill!!.transform(TokTzKetDill.DILL_BROKEN)
            assertEquals("Rune mace", DillTunnels.nextBlow(p, weapons)!!["wield"])
        }
    }

    private fun fell(p: Player, run: DillTunnels.Run, npc: core.game.node.entity.npc.NPC) {
        assertTrue(standsToHit(p, npc).isNotEmpty(), "nowhere to hit ${npc.name} at ${run.source(npc.location)} from, with a bow's or a spell's common reach")
        npc.clear(); DillTunnels.guardFell(p, npc)
    }

    /** The tiles the player can walk to and hit a tunnel monster from: a rapid crossbow for the lava monster, a spell for the fire monster. */
    private fun standsToHit(p: Player, npc: core.game.node.entity.npc.NPC): List<Location> {
        p.equipment.replace(Item(org.rs09.consts.Items.RUNE_CROSSBOW_9185), 3)
        p.properties.attackStyle = core.game.node.entity.combat.equipment.WeaponInterface.AttackStyle(
            core.game.node.entity.combat.equipment.WeaponInterface.STYLE_RAPID, core.game.node.entity.combat.equipment.WeaponInterface.BONUS_RANGE)
        val style = if (npc.id == TokTzKetDill.FIRE_MONSTER) core.game.node.entity.combat.CombatStyle.MAGIC else core.game.node.entity.combat.CombatStyle.RANGE
        val here = p.location
        return (-10..10).flatMap { dx -> (-10..10).map { dy -> npc.location.transform(dx, dy, 0) } }.filter { to ->
            p.location = here
            core.game.world.map.path.Pathfinder.find(p, to).let { it.isSuccessful && !it.isMoveNear } && run {
                p.location = to
                style.swingHandler.canSwing(p, npc) != core.game.node.entity.combat.InteractionType.NO_INTERACT
            }
        }.also { p.location = here }
    }

    @Test
    fun the_tourist_guide_from_the_library_is_read() {
        TestUtils.getMockPlayer("toktz-guide").use { p ->
            stage(p, TokTzKetDill.RELDO)
            val guide = Item(TokTzKetDill.TOURIST_GUIDE)
            p.inventory.add(guide)
            assertTrue(InteractionListeners.run(TokTzKetDill.TOURIST_GUIDE, IntType.ITEM, "read", p, guide))
            repeat(6) { if (p.dialogueInterpreter.dialogue != null) p.dialogueInterpreter.handle(0, 2) } // the first choice
            assertEquals(TokTzKetDill.GUIDE, TokTzKetDill.stage(p))
        }
    }

    @Test
    fun each_miner_must_take_its_own_role_changed_to_suit_it() {
        TestUtils.getMockPlayer("toktz-cast").use { p ->
            fun cast(m: String, role: Int, mod: Int) { setAttribute(p, TokTzKetDill.ATTR_ROLE + m, role); setAttribute(p, TokTzKetDill.ATTR_MOD + m, mod) }
            cast(TokTzKetDill.MINER_MOR, 1, 0); cast(TokTzKetDill.MINER_KOL, 2, 1); cast(TokTzKetDill.MINER_JOK, 3, 1); cast(TokTzKetDill.MINER_KLAG, 4, 1)
            assertTrue(Play.castRight(p))
            cast(TokTzKetDill.MINER_JOK, 3, 2) // letting Ket-Jok beat the TzHaar-Xil
            assertFalse(Play.castRight(p))
        }
    }

    @Test
    fun slabs_need_the_magma_lesson_and_a_chisel_with_a_hammer_makes_a_pillar() {
        TestUtils.getMockPlayer("toktz-slab").use { p ->
            p.skills.setStaticLevel(Skills.MINING, 41)
            p.skills.setStaticLevel(Skills.CRAFTING, 43)
            p.inventory.add(Item(1275))
            stage(p, TokTzKetDill.PLAY)
            // the option's handler, run as it is when the player has walked to the vein (the walk itself is the engine's)
            InteractionListeners.get(9376, IntType.SCENERY.ordinal, "mine")!!.invoke(p, Scenery(9376, Location.create(2535, 5197, 0)))
            TestUtils.advanceTicks(5, false)
            assertFalse(inInventory(p, TokTzKetDill.STONE_SLAB))
            p.inventory.add(Item(TokTzKetDill.STONE_SLAB), Item(TokTzKetDill.CHISEL), Item(TokTzKetDill.HAMMER))
            InteractionListeners.run(Item(TokTzKetDill.CHISEL), Item(TokTzKetDill.STONE_SLAB), IntType.ITEM, p)
            assertTrue(inInventory(p, TokTzKetDill.PILLAR))
            assertFalse(inInventory(p, TokTzKetDill.STONE_SLAB))
        }
    }

    @Test
    fun the_tunnels_take_the_walkthroughs_planks_and_pillars() {
        fun count(z: Int, pillar: Boolean) = DillTunnels.SPOTS.filter { it.z == z && it.pillar == pillar }
            .sumOf { if (pillar) 1 else if (it.wall) it.tiles.size else 2 }
        assertEquals(listOf(6, 6, 2), (0..2).map { count(it, false) })
        assertEquals(listOf(4, 6, 7), (0..2).map { count(it, true) })
    }

    @Test
    fun finishing_gives_the_2009_rewards() {
        TestUtils.getMockPlayer("toktz-done").use { p ->
            stage(p, TokTzKetDill.KILLED)
            val before = p.skills.getExperience(Skills.CONSTRUCTION)
            finishQuest(p, Quests.TOKTZ_KET_DILL)
            assertTrue(isQuestComplete(p, Quests.TOKTZ_KET_DILL))
            assertEquals(TokTzKetDill.VARBIT_COMPLETE, getVarbit(p, TokTzKetDill.VARBIT))
            assertTrue(p.skills.getExperience(Skills.CONSTRUCTION) > before)
        }
    }

    /** Ket-Grol sends the player to the library, whose cave entrance on the city's west side did nothing. */
    @Test
    fun the_cave_entrance_on_the_west_side_leads_to_the_library_and_back() {
        content.area.tzhaar.TzhaarListeners().defineListeners()
        TestUtils.getMockPlayer("toktz-library").use { p ->
            fun through(x: Int, y: Int) {
                val entrance = core.game.world.map.RegionManager.getObject(x, y, 0, 31292)!!
                InteractionListeners.get(31292, IntType.SCENERY.ordinal, "go-through")!!.invoke(p, entrance)
                TestUtils.advanceTicks(3, false)
            }
            through(2435, 5145)
            assertEquals(Location.create(2475, 5214, 0), p.location)
            assertFalse(core.game.world.map.RegionManager.isClipped(p.location))
            through(2476, 5213)
            assertEquals(Location.create(2437, 5146, 0), p.location)
            assertFalse(core.game.world.map.RegionManager.isClipped(p.location))
        }
    }
}
