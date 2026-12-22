package content

import MockPlayer
import TestUtils
import content.event.random.RandomEvents
import content.event.random.SecurityGuardNPC
import core.api.*
import core.game.node.entity.combat.CombatStyle
import core.game.system.timer.impl.AntiMacro
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The Security Guard as he was (2006-2014): fair game from the start, attacks a player who ignores him, gives a gift for a word. */
class SecurityGuardTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun guard(p: MockPlayer): SecurityGuardNPC {
        p.location = Location.create(3222, 3260, 0) // Lumbridge's fields, away from any bank
        TestUtils.advanceTicks(2, false)
        AntiMacro.forceEvent(p, RandomEvents.SECURITY_GUARD)
        TestUtils.advanceTicks(2, false)
        return AntiMacro.getEventNpc(p) as SecurityGuardNPC
    }

    @Test fun he_can_be_fought_from_the_start_by_his_own_player_only() {
        TestUtils.getMockPlayer("guardmine").use { p -> TestUtils.getMockPlayer("guardother").use { other ->
            val guard = guard(p)
            assertTrue(guard.isAttackable(p, CombatStyle.MELEE, false), "his own player")
            assertFalse(guard.isAttackable(other, CombatStyle.MELEE, false), "anyone else")
            assertFalse(guard.properties.combatPulse.isAttacking, "he does not start the fight")
        } }
    }

    @Test fun ignored_for_a_minute_he_attacks_and_a_word_calls_him_off() {
        TestUtils.getMockPlayer("guardignore").use { p ->
            val guard = guard(p)
            TestUtils.advanceTicks(SecurityGuardNPC.CALL_TICKS * SecurityGuardNPC.CALLS.size - 10, false)
            assertFalse(guard.properties.combatPulse.isAttacking, "still calling")
            TestUtils.advanceTicks(15, false)
            assertTrue(guard.properties.combatPulse.isAttacking, "ignored for a minute")
            guard.talkTo(guard)
            assertFalse(guard.properties.combatPulse.isAttacking, "a word calls him off")
            TestUtils.advanceTicks(5, false)
            assertFalse(guard.properties.combatPulse.isAttacking, "and he waits again")
        }
    }

    @Test fun he_gives_his_book_once() {
        TestUtils.getMockPlayer("guardbook").use { p ->
            repeat(2) {
                guard(p).let { it.talkTo(it) }
                val dialogue = p.dialogueInterpreter
                dialogue.handle(-1, -1)
                TestUtils.advanceTicks(6, false)
                assertEquals(1, amountInInventory(p, Items.SECURITY_BOOK_9003), "one book, however often he comes")
                assertNull(AntiMacro.getEventNpc(p), "gone once he has given it")
            }
        }
    }
}
