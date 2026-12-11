package content

import TestUtils
import content.minigame.roguesden.RoguesDen
import content.minigame.roguesden.RoguesDenPuzzles
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Rogues' Den: who the doorway lets in, what obstacles cost, the centre safe's roll, the gear door and the crate. */
class RoguesDenTest {
    companion object {
        init {
            TestUtils.preTestSetup()
        }
    }

    private fun rogue(p: Player, thieving: Int = 60, agility: Int = 60) {
        p.skills.setStaticLevel(Skills.THIEVING, thieving)
        p.skills.setLevel(Skills.THIEVING, thieving)
        p.skills.setStaticLevel(Skills.AGILITY, agility)
        p.skills.setLevel(Skills.AGILITY, agility)
    }

    @Test
    fun the_doorway_takes_the_jewel_and_nothing_else() {
        TestUtils.getMockPlayer("rd-entry").use { p ->
            p.inventory.clear()
            p.equipment.clear()
            assertEquals(RoguesDen.Entry.NO_JEWEL, RoguesDen.entryCheck(p))
            p.inventory.add(Item(RoguesDen.JEWEL))
            assertEquals(RoguesDen.Entry.OK, RoguesDen.entryCheck(p))
            p.inventory.add(Item(995, 1))
            assertEquals(RoguesDen.Entry.CARRYING, RoguesDen.entryCheck(p))
        }
    }

    @Test
    fun brian_wants_fifty_in_both_skills() {
        TestUtils.getMockPlayer("rd-levels").use { p ->
            rogue(p, thieving = 49, agility = 60)
            assertEquals("Thieving", RoguesDen.missingSkill(p))
            rogue(p, thieving = 50, agility = 49)
            assertEquals("Agility", RoguesDen.missingSkill(p))
            rogue(p, thieving = 50, agility = 50)
            assertEquals(null, RoguesDen.missingSkill(p))
        }
    }

    @Test
    fun obstacles_drain_levels_and_refuse_when_short() {
        TestUtils.getMockPlayer("rd-spend").use { p ->
            rogue(p, agility = 60)
            RoguesDen.enter(p)
            try {
                assertEquals(0, p.skills.getLevel(Skills.PRAYER))
                assertTrue(RoguesDen.spend(p, Skills.AGILITY, 57))
                assertEquals(3, p.skills.getLevel(Skills.AGILITY))
                assertFalse(RoguesDen.spend(p, Skills.AGILITY, RoguesDen.BARS_COST))
                assertEquals(3, p.skills.getLevel(Skills.AGILITY))
                assertEquals(57, RoguesDen.run(p)!!.agilitySpent)
            } finally {
                RoguesDen.inside.remove(p)
            }
        }
    }

    @Test
    fun the_centre_safe_rolls_on_thieving() {
        TestUtils.getMockPlayer("rd-safe").use { p ->
            rogue(p, thieving = 70)
            RoguesDen.enter(p)
            try {
                assertEquals(RoguesDen.Prize.NOTHING, RoguesDen.safeRoll(p, roll = 150, coin = true, prize = 0))
                assertEquals(RoguesDen.Prize.KIT, RoguesDen.safeRoll(p, roll = 150, coin = false, prize = 0))
                assertEquals(69, p.skills.getLevel(Skills.THIEVING)) // the other half costs a level
                assertEquals(RoguesDen.Prize.KIT, RoguesDen.safeRoll(p, roll = 10, prize = 2))
                assertEquals(RoguesDen.Prize.CRATE, RoguesDen.safeRoll(p, roll = 10, prize = 3))
                assertEquals(RoguesDen.Prize.GEM, RoguesDen.safeRoll(p, roll = 10, prize = 7))
                assertEquals(12.0, RoguesDen.experiencePerLevel(RoguesDen.run(p)!!, RoguesDen.Exit.SAFE))
                RoguesDen.run(p)!!.forfeited = true
                assertEquals(0.0, RoguesDen.experiencePerLevel(RoguesDen.run(p)!!, RoguesDen.Exit.SAFE))
            } finally {
                RoguesDen.inside.remove(p)
            }
        }
    }

    @Test
    fun a_crate_gives_the_chosen_piece_once() {
        TestUtils.getMockPlayer("rd-crate").use { p ->
            p.inventory.clear()
            RoguesDen.setPendingCrates(p, 1)
            assertTrue(RoguesDen.openCrate(p, 5553))
            assertEquals(1, p.inventory.getAmount(5553))
            assertEquals(0, RoguesDen.pendingCrates(p))
            assertFalse(RoguesDen.openCrate(p, 5554))
        }
    }

    @Test
    fun the_gear_door_undoes_its_scramble_in_reverse() {
        repeat(20) {
            val turns = RoguesDenPuzzles.scramble()
            val dials = IntArray(9)
            turns.forEach { (i, cw) -> RoguesDen.turn(dials, i, cw) }
            assertTrue(dials.any { it != 0 })
            turns.reversed().forEach { (i, cw) -> RoguesDen.turn(dials, i, !cw) }
            assertTrue(dials.all { it == 0 })
        }
    }

    @Test
    fun the_rogue_set_doubles_pickpocket_loot() {
        TestUtils.getMockPlayer("rd-double").use { p ->
            p.equipment.clear()
            val loot = arrayListOf(Item(995, 9))
            assertFalse(RoguesDen.doubleLoot(p, loot, roll = 0))
            p.equipment.replace(Item(5554), core.game.container.impl.EquipmentContainer.SLOT_HAT)
            assertTrue(RoguesDen.doubleLoot(p, loot, roll = 14))
            assertEquals(2, loot.size)
            assertFalse(RoguesDen.doubleLoot(p, loot, roll = 15))
        }
    }

    @Test
    fun leaving_puts_levels_back_and_keeps_the_jewel() {
        TestUtils.getMockPlayer("rd-leave").use { p ->
            rogue(p, agility = 60)
            p.inventory.clear()
            p.inventory.add(Item(RoguesDen.JEWEL), Item(RoguesDen.FLASH_POWDER, 3))
            RoguesDen.enter(p)
            RoguesDen.spend(p, Skills.AGILITY, 10)
            RoguesDen.leave(p, RoguesDen.Exit.LOGOUT)
            assertEquals(60, p.skills.getLevel(Skills.AGILITY))
            assertEquals(0, p.inventory.getAmount(RoguesDen.FLASH_POWDER))
            assertEquals(1, p.inventory.getAmount(RoguesDen.JEWEL))
            assertEquals(RoguesDen.START, p.location)
            assertEquals(null, RoguesDen.run(p))
        }
    }
}
